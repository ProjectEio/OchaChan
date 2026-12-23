import 'dart:convert';
import 'dart:io';
import 'dart:isolate';
import 'dart:math';

import 'package:archive/archive.dart' as zip;
import 'package:fast_gbk/fast_gbk.dart' show gbk;

import 'document.dart';
import 'native.dart';
import 'trust.dart';

typedef Progress = void Function(int bytes, int total, String file);

final _pluginId = RegExp(r'^[a-z][a-z0-9_-]{0,59}$');
final _gameId = RegExp(r'^g-[0-9a-f-]+$');
final _extension = RegExp(r'^[a-z0-9]{1,16}(\.[a-z0-9]{1,12})?$');

// Same relative path rules as ocha_valid_path_n, before writing any files.
bool _validPath(String path) {
  const limit = 1024, slash = 0x2f, backslash = 0x5c, colon = 0x3a;
  if (path.length > limit) return false;
  var start = 0;
  for (var i = 0; i <= path.length; i++) {
    if (i == path.length || path.codeUnitAt(i) == slash) {
      final length = i - start;
      if (length == 0 ||
          length == 1 && path.startsWith('.', start) ||
          length == 2 && path.startsWith('..', start)) {
        return false;
      }
      start = i + 1;
    } else {
      final c = path.codeUnitAt(i);
      if (c < 32 || c == backslash || c == colon) return false;
    }
  }
  // A UTF-16 code unit needs at most three UTF-8 bytes.
  return path.length * 3 <= limit || utf8.encode(path).length <= limit;
}

String _validId(String id) {
  if (!_pluginId.hasMatch(id) || id == 'auto' || id == 'direct') {
    throw const FormatException('插件 ID 无效');
  }
  return id;
}

void _copyBlocks(zip.InputStream input, void Function(List<int>) write) {
  while (!input.isEOS) {
    final length = min(1 << 20, input.length);
    final data = input.readBytes(length).toUint8List();
    if (data.length != length) throw const FormatException('文件被截断');
    write(data);
  }
}

class _Output implements Sink<List<int>> {
  _Output(this.out, this.header, this.progress);
  final RandomAccessFile out;
  final zip.ZipFileHeader header;
  final void Function(int) progress;
  int written = 0, crc = 0;
  @override
  void add(List<int> data) {
    written += data.length;
    if (written > header.uncompressedSize)
      throw const FormatException('解压数据超过声明大小');
    out.writeFromSync(data);
    crc = zip.getCrc32(data, crc);
    progress(data.length);
  }

  @override
  void close() {
    if (written != header.uncompressedSize || crc != header.crc32) {
      throw FormatException('文件完整性校验失败  ${header.filename}');
    }
  }
}

abstract class _GameInput {
  int get size;
  int get count;
  String filename(int i);
  int entrySize(int i);
  List<int> prefixAt(int i);
  void extractEntry(int index, File file, void Function(int) report);

  void extract(String dir, {SendPort? port}) {
    final watch = Stopwatch()..start();
    int done = 0, nextReport = 0;
    late String name;
    void report(int bytes) {
      if (port == null) return;
      done += bytes;
      final now = watch.elapsedMilliseconds;
      if (now < nextReport && done != size) return;
      port.send((done, size, name));
      nextReport = now + 100;
    }

    for (var i = 0; i < count; i++) {
      name = filename(i);
      final file = File('$dir/$name');
      file.parent.createSync(recursive: true);
      extractEntry(i, file, report);
    }
  }

  String get index {
    final text = StringBuffer();
    for (int i = 0; i < count; ++i) {
      text.writeln('${entrySize(i)}\t${filename(i)}');
    }
    return text.toString();
  }

  Map<String, String> preview(List<dynamic> rules) {
    if (rules.isEmpty) return const {};
    // Index only requested names and suffixes. Keep the rule order independent
    // of archive order, including compound extensions such as .p8.png.
    final matches = {for (final rule in rules) rule[2] as String: <int>[]};
    for (var i = 0; i < count; i++) {
      final name = filename(i);
      final leaf = name.substring(name.lastIndexOf('/') + 1).toLowerCase();
      matches[leaf]?.add(i);
      for (
        var dot = leaf.indexOf('.', 1);
        dot >= 0;
        dot = leaf.indexOf('.', dot + 1)
      ) {
        matches[leaf.substring(dot)]?.add(i);
      }
    }

    final cache = <int, List<int>>{};
    for (final rule in rules) {
      final String pattern = rule[2];
      final List<dynamic> prefix = rule[3];
      for (final i in matches[pattern]!) {
        if (prefix.isNotEmpty) {
          if (entrySize(i) < prefix.length) continue;
          if (cache.length >= 64 && !cache.containsKey(i)) continue;
          final bytes = cache.putIfAbsent(i, () => prefixAt(i));
          if (bytes.length < prefix.length ||
              !prefix.asMap().entries.every((p) => p.value == bytes[p.key]))
            continue;
        }
        return {'engine_id': rule[0], 'engine': rule[1]};
      }
    }
    return const {};
  }
}

// Copy a standalone original directly, preserving the contents and extension.
// A .love file must reach Lutro as a single file.
class _SingleFile extends _GameInput {
  _SingleFile(this.input, this.name) : size = input.length {
    if (name.length > 255 ||
        name.contains('/') ||
        !_validPath(name) ||
        size <= 0 ||
        size > (32 << 30)) {
      throw const FormatException('文件名或文件大小无效');
    }
  }

  final zip.InputFileStream input;
  final String name;
  @override
  final int size;
  @override
  int get count => 1;
  @override
  String filename(int i) => name;
  @override
  int entrySize(int i) => size;
  @override
  List<int> prefixAt(int i) => input.readBytes(min(size, 64)).toUint8List();

  @override
  void extractEntry(int index, File file, void Function(int) report) {
    final out = file.openSync(mode: FileMode.write);
    try {
      _copyBlocks(input, (data) {
        out.writeFromSync(data);
        report(data.length);
      });
    } finally {
      out.closeSync();
    }
  }
}

// archive 4.0.7 falls back to one character per byte for non-UTF-8 names.
// Older Chinese Windows ZIPs use GBK. Check the local filename byte count
// first so that valid UTF-8 (including unflagged Latin text) stays intact.
String _gameZipName(zip.InputFileStream input, zip.ZipFileHeader entry) {
  final name = entry.filename;
  if (entry.generalPurposeBitFlag & 0x800 != 0 ||
      entry.file!.flags & 0x800 != 0 ||
      name.length > 2048 ||
      !name.codeUnits.any((c) => c >= 0x80) ||
      name.codeUnits.any((c) => c > 0xff)) {
    return name;
  }
  final local = input.subset(position: entry.localHeaderOffset + 26, length: 2);
  if (local.readUint16() != name.length) return name;
  try {
    final decoded = gbk.decode(name.codeUnits);
    return decoded.codeUnits.any((c) => c >= 0x3400 && c <= 0x9fff)
        ? decoded
        : name;
  } on FormatException {
    return name;
  }
}

class _Archive extends _GameInput {
  final List<zip.ZipFileHeader> files = [];
  @override
  int size = 0;
  final PickedArchive? document;
  _Archive(zip.InputFileStream input, bool plugin, this.document) {
    final dir = zip.ZipDirectory()..read(input);
    final seen = <String>{};
    if (dir.fileHeaders.length != dir.totalCentralDirectoryEntries ||
        dir.fileHeaders.length > (plugin ? 512 : 100000)) {
      throw const FormatException('ZIP 目录不完整或文件过多');
    }
    for (final e in dir.fileHeaders) {
      if (e.filename.endsWith('/')) continue;
      if (e.file?.filename != e.filename) {
        throw FormatException('ZIP 路径不一致  ${e.filename}');
      }
      final name = plugin ? e.filename : _gameZipName(input, e);
      if (!_validPath(name) ||
          !seen.add(name.toLowerCase()) ||
          (e.externalFileAttributes >> 16) & 0xf000 == 0xa000) {
        throw FormatException('ZIP 路径无效或重复  $name');
      }
      if (e.generalPurposeBitFlag & 1 != 0 ||
          (e.file!.flags & 1) != 0 ||
          !const [0, 8].contains(e.compressionMethod))
        throw const FormatException('只支持未加密的存储或 Deflate 压缩包');
      if (plugin &&
          name != 'ocha.ini' &&
          !name.endsWith('.so') &&
          !name.endsWith('.dll') &&
          !name.startsWith('assets/'))
        throw FormatException('插件目录中存在无效文件  $name');
      size += e.uncompressedSize;
      if (e.uncompressedSize < 0 || size > (plugin ? 32 << 20 : 32 << 30))
        throw const FormatException('ZIP 展开过大');
      e.filename = name;
      files.add(e);
    }
    if (files.isEmpty) throw const FormatException('ZIP 没有可导入的文件');
  }

  // Preview reads at most one small compressed block per candidate. The
  // ordered matching runs against all files after extraction and CRC checks.
  @override
  List<int> prefixAt(int i) {
    final e = files[i];
    final input = e.file!.getStream(decompress: false);
    final data = input
        .readBytes(min(input.length, e.compressionMethod == 8 ? 4096 : 64))
        .toUint8List();
    if (e.compressionMethod == 0 || data.isEmpty) return data;
    try {
      final inflater = RawZLibFilter.inflateFilter(raw: true);
      inflater.process(data, 0, data.length);
      return inflater.processed()?.take(64).toList() ?? const [];
    } on FormatException {
      return const [];
    }
  }

  @override
  int get count => files.length;
  @override
  String filename(int i) => files[i].filename;
  @override
  int entrySize(int i) => files[i].uncompressedSize;

  @override
  void extractEntry(int index, File file, void Function(int) report) {
    final e = files[index];
    if (document case final source?) {
      return source.extract(e, file.path, report);
    }
    final out = file.openSync(mode: FileMode.write);
    try {
      final sink = _Output(out, e, report);
      final target = e.compressionMethod == 8
          ? ZLibDecoder(raw: true).startChunkedConversion(sink)
          : sink;
      _copyBlocks(e.file!.getStream(decompress: false), target.add);
      target.close();
    } finally {
      out.closeSync();
    }
  }
}

typedef _GameSource = ({
  PickedArchive? document,
  String title,
  String? singleFile,
  int stamp,
});

T _withInput<T>(String path, T Function(_GameInput) fn, {_GameSource? game}) {
  final doc = game?.document;
  final handle = doc == null ? null : DocumentHandle(doc);
  zip.InputFileStream? input;
  try {
    input = handle == null
        ? zip.InputFileStream(path, bufferSize: 32768)
        : zip.InputFileStream.withFileBuffer(
            zip.FileBuffer(handle, bufferSize: DocumentHandle.capacity),
          );
    if (game?.singleFile case final name?) return fn(_SingleFile(input, name));
    return fn(_Archive(input, game == null, doc));
  } finally {
    input?.closeSync();
    handle?.closeSync();
  }
}

class Storage {
  static const gameExtensions = [
    'zip',
    'p8.png',
    'p8',
    'tic',
    'lutro',
    'love',
    'pck',
    'gb',
    'bitsy',
    'swf',
    'bik',
    'smk',
    'adx',
    'hca',
    'usm',
  ];

  static final _builtInFormats = {
    for (final ext in gameExtensions) ext: ext != 'zip',
  };

  static String? standaloneSuffix(String name) {
    final ext = _suffix(name, _builtInFormats);
    return ext != null && _builtInFormats[ext] == true ? '.$ext' : null;
  }

  // true keeps the original file, false reads a ZIP container. The first
  // declaration of each suffix wins, in the same order as engine selection.
  Map<String, bool> _formats(Iterable<String> ids) {
    final formats = {..._builtInFormats};
    for (final id in ids) {
      final manifest = File('$plugins/$id/ocha.ini');
      if (!manifest.existsSync()) continue;
      final lines = manifest.readAsLinesSync();
      if (!lines.contains('abi=$currentAbi')) continue;
      for (final line in lines) {
        final single = line.startsWith('singleFiles=');
        if (!single && !line.startsWith('zipFiles=')) continue;
        for (final raw in line.substring(line.indexOf('=') + 1).split(',')) {
          final ext = raw.trim().toLowerCase();
          if (_extension.hasMatch(ext)) {
            formats.putIfAbsent(ext, () => single);
          }
        }
      }
    }
    return formats;
  }

  List<String> get importExtensions => _formats(_ids()).keys.toList();

  _GameSource _source(String path, List<String> ids) {
    final doc = PickedArchive.parse(path);
    final file = File(path);
    final name = doc?.name ?? file.uri.pathSegments.last;
    var formats = _builtInFormats;
    var ext = _suffix(name, formats);
    if (ext == null && ids.isNotEmpty) {
      formats = _formats(ids);
      ext = _suffix(name, formats);
    }
    return (
      document: doc,
      title: ext != null && name.length > ext.length + 1
          ? name.substring(0, name.length - ext.length - 1)
          : name,
      singleFile: formats[ext] == true ? name : null,
      stamp: doc?.length ?? file.lastModifiedSync().microsecondsSinceEpoch,
    );
  }

  static String? _suffix(String name, Map<String, bool> formats) {
    final lower = name.toLowerCase();
    for (final ext in formats.keys) {
      if (lower.endsWith('.$ext')) return ext;
    }
    return null;
  }

  static const int currentAbi = 8;
  Storage(this.base, {this.developerMode = false});
  bool developerMode;
  Channel? channel;
  final _trusted = <String>{};

  Future<void> audit([Iterable<String>? selected]) async {
    _trusted.clear();
    for (final id in selected ?? _ids()) {
      if (developerMode && !_pluginId.hasMatch(id)) continue;
      _validId(id);
      final directory = Directory('$plugins/$id');
      final receipt = File('${directory.path}/${PackageProof.receipt}');
      try {
        if (!receipt.existsSync()) {
          if (developerMode) _trusted.add(id);
          continue;
        }
        requireTrust(receipt.lengthSync() <= PackageProof.maxHeader, '插件签名过大');
        final proof = await PackageProof.verify(
          receipt.readAsBytesSync(),
          channel,
        );
        requireTrust(proof.id == id, '插件目录不符');
        proof.verifyDirectory(directory);
        _trusted.add(id);
      } catch (_) {
        // A revoked, expired or changed module must not reach dlopen.
        continue;
      }
    }
  }

  bool _allowed(String id) =>
      _trusted.contains(id) ||
      (developerMode &&
          !File('$plugins/$id/${PackageProof.receipt}').existsSync());

  Future<String> sessionPlugins(List<String> ids) async {
    await audit(ids);
    for (final id in ids) {
      if (!_allowed(id)) throw FormatException('插件签名无效或证书已吊销  $id');
    }
    return ids.join(',');
  }

  final String base;
  String get code => '$base/code';
  String get plugins => '$code/plugins';
  File get active => File('$plugins/active.txt');

  String game(String id) {
    if (!_gameId.hasMatch(id)) throw const FormatException('容器 ID 无效');
    return '$base/library/$id';
  }

  Map<String, dynamic> inspect(String path, {List<String>? engines}) {
    final ids = (engines?.map(_validId) ?? _ids()).where(_compatible).toList();
    final source = _source(path, ids);
    return _withInput(
      path,
      (z) => {
        'name': source.title,
        'fileCount': z.count,
        'totalBytes': z.size,
        'path': path,
        'engineIds': ids,
        if (ids.isNotEmpty)
          ...z.preview(
            Native.call(
              'formats',
              code: code,
              enabled: ids.join(','),
            )['formats'],
          ),
        'stamp': source.stamp,
      },
      game: source,
    );
  }

  Map<String, String> importGame(Map<String, dynamic> info, SendPort port) {
    final ids = info['engineIds'];
    if (ids is! List<String>) throw const FormatException('缺少有效的引擎列表');
    final selected = ids.map(_validId).toList();
    requireTrust(selected.every(_compatible), '引擎签名已失效');
    final String path = info['path'];
    final source = _source(path, selected);
    if (source.stamp != info['stamp'])
      throw const FormatException('文件已变更，请重新选择');
    return _withInput(path, (z) {
      if (z.size != info['totalBytes'] || z.count != info['fileCount'])
        throw const FormatException('文件已变更，请重新选择');
      final library = Directory('$base/library')..createSync(recursive: true);
      final stage = library.createTempSync('.import-');
      try {
        z.extract('${stage.path}/data', port: port);
        File('${stage.path}/index.tsv').writeAsStringSync(z.index);
        File('${stage.path}/title.txt').writeAsStringSync(info['name']);
        final String raw = Native.call(
          'index_selected',
          enabled: selected.join(','),
          code: code,
          game: stage.path,
        )['data'];
        final summary = <String, String>{};
        for (final row in const LineSplitter().convert(raw)) {
          final i = row.indexOf('\t');
          if (i > 0) summary[row.substring(0, i)] = row.substring(i + 1);
        }
        File('${stage.path}/summary.tsv').writeAsStringSync(raw);
        final id =
            'g-${DateTime.now().microsecondsSinceEpoch}-${Random.secure().nextInt(1 << 31)}';
        stage.renameSync(game(id));
        return summary..['id'] = id;
      } finally {
        if (stage.existsSync()) stage.deleteSync(recursive: true);
      }
    }, game: source);
  }

  List<String> _ids() => active.existsSync()
      ? active
            .readAsLinesSync()
            .where((s) => s.isNotEmpty)
            .map(_validId)
            .toList()
      : [];
  void _save(List<String> ids) {
    final tmp = File('$plugins/active.next')
      ..writeAsStringSync(ids.join('\n'), flush: true);
    tmp.renameSync(active.path);
  }

  // Keep other ABI versions on disk and in their original order. A host
  // upgrade must not try to load their libraries when opening the catalog.
  bool _compatible(String id) {
    if (!_allowed(id)) return false;
    final manifest = File('$plugins/$id/ocha.ini');
    if (!manifest.existsSync()) return false;
    return manifest.readAsLinesSync().contains('abi=$currentAbi');
  }

  List<List<String>> catalog() {
    final ids = _ids();
    final selected = ids.where(_compatible).toList();
    if (selected.isEmpty) return [];
    final String data = Native.call(
      'catalog_selected',
      code: code,
      enabled: selected.join(','),
    )['data'];
    return const LineSplitter()
        .convert(data)
        .where((s) => s.isNotEmpty)
        .map((s) => s.split('\t'))
        .toList();
  }

  static final _binaryExt = Platform.isWindows ? '.dll' : '.so';

  String _stageBinary(String path, Directory stage, bool direct) {
    final file = File(direct ? path.trim() : path);
    if (!file.existsSync()) throw FormatException('找不到插件文件: ${file.path}');
    final binary = direct
        ? file.resolveSymbolicLinksSync()
        : file.copySync('${stage.path}/module$_binaryExt').path;
    if (direct && !binary.toLowerCase().endsWith(_binaryExt)) {
      throw FormatException('插件文件必须是 $_binaryExt 动态库');
    }
    // inspect registers the module and verifies its exports.
    final String metadata = Native.call('inspect', game: binary)['data'];
    final [group, id, name, description, version, filename] = metadata.split(
      '\t',
    );
    if (direct && filename != binary) {
      throw const FormatException('插件路径包含无效字符');
    }
    final kind = group == 'engines' ? 'engine' : 'plugin';
    final location = direct ? 'path=$filename' : 'entry=module$_binaryExt';
    File('${stage.path}/ocha.ini').writeAsStringSync(
      'id=$id\nkind=$kind\nname=$name\nversion=$version\n'
      'description=$description\nabi=$currentAbi\n$location\n',
    );
    return id;
  }

  String _stagePackage(String path, Directory stage) {
    _withInput(path, (z) => z.extract(stage.path));
    final manifest = File('${stage.path}/ocha.ini');
    if (!manifest.existsSync())
      throw const FormatException('插件包根目录需要 ocha.ini');
    final fields = <String, String>{};
    for (final line in manifest.readAsLinesSync()) {
      final sep = line.indexOf('=');
      if (sep > 0) fields[line.substring(0, sep)] = line.substring(sep + 1);
    }
    final id = _validId(fields['id'] ?? '');
    if (fields['abi'] != '$currentAbi')
      throw const FormatException('插件需要 ABI $currentAbi');
    final external = fields['path'] ?? '';
    final entry = external.isEmpty ? fields['entry'] ?? '' : external;
    if (!entry.toLowerCase().endsWith(_binaryExt) ||
        (external.isEmpty && !_validPath(entry))) {
      throw const FormatException('缺少当前平台的插件入口');
    }
    return id;
  }

  Future<String> installFile(String path, {Listing? download}) async {
    final source = File(path);
    requireTrust(source.lengthSync() <= 41 << 20, '插件包过大');
    if (download == null &&
        developerMode &&
        !path.toLowerCase().endsWith('.ocha')) {
      return install(path);
    }
    final bytes = source.readAsBytesSync();
    download?.check(bytes);
    final (header, payload) = PackageProof.split(bytes);
    final proof = await PackageProof.verify(header, channel, listing: download);
    proof.verifyPayload(payload);
    final work = Directory(plugins)..createSync(recursive: true);
    final tmp = work.createTempSync('.verify-');
    try {
      final zip = File('${tmp.path}/payload.zip')..writeAsBytesSync(payload);
      return _install(zip.path, proof: proof, replace: download != null);
    } finally {
      tmp.deleteSync(recursive: true);
    }
  }

  String install(String path, {bool direct = false}) {
    requireTrust(developerMode, '普通模式仅允许安装签名 .ocha 包');
    return _install(path, direct: direct);
  }

  String _install(
    String path, {
    bool direct = false,
    PackageProof? proof,
    bool replace = false,
  }) {
    final parent = Directory(plugins)..createSync(recursive: true);
    final stage = parent.createTempSync('.plugin-');
    try {
      final binary = direct || path.toLowerCase().endsWith(_binaryExt);
      final id = binary
          ? _stageBinary(path, stage, direct)
          : _stagePackage(path, stage);
      if (proof != null) {
        requireTrust(proof.id == id, '插件标识与签名不一致');
        proof.verifyDirectory(stage);
        File('${stage.path}/${PackageProof.receipt}')
            .writeAsBytesSync(proof.header, flush: true);
      }
      final ids = _ids();
      final listed = ids.contains(id);
      if (!replace && listed && _compatible(id)) {
        throw const FormatException('插件已安装，请先卸载旧版本');
      }
      final dest = Directory('$plugins/$id');
      final previous = dest.existsSync()
          ? dest.renameSync('${stage.path}.previous')
          : null;
      try {
        stage.renameSync(dest.path);
        if (!listed) _save([...ids, id]);
        // The native manifest reader checks package paths before loading.
        if (!binary) Native.call('catalog_selected', code: code, enabled: id);
      } catch (_) {
        if (!stage.existsSync()) dest.renameSync(stage.path);
        previous?.renameSync(dest.path);
        if (!listed) _save(ids);
        rethrow;
      }
      previous?.deleteSync(recursive: true);
      return id;
    } finally {
      if (stage.existsSync()) stage.deleteSync(recursive: true);
    }
  }

  void moveEngine(String id, int delta) {
    final engines = catalog()
        .where((row) => row[0] == 'engines')
        .map((row) => row[1])
        .toList();
    final index = engines.indexOf(id);
    if (index < 0 ||
        delta.abs() != 1 ||
        index + delta < 0 ||
        index + delta >= engines.length) {
      throw const FormatException('无法调整引擎顺序');
    }
    final ids = _ids();
    final a = ids.indexOf(id), b = ids.indexOf(engines[index + delta]);
    ids[a] = ids[b];
    ids[b] = id;
    _save(ids);
  }

  void remove(String id) {
    final ids = _ids();
    if (!ids.remove(_validId(id))) throw const FormatException('插件未安装');
    _save(ids);
    Directory('$plugins/$id').deleteSync(recursive: true);
  }
}
