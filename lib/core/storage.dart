import 'dart:convert';
import 'dart:io';
import 'dart:math';

import 'package:archive/archive.dart' as zip;
import 'package:fast_gbk/fast_gbk.dart' show gbk;

import 'archive_path.dart';
import 'document.dart';
import 'manifest.dart';
import 'native.dart';
import 'trust.dart';

typedef ImportProgress = ({int bytes, int total, String file});

typedef EngineHint = ({String id, String name});
typedef GamePreview = ({
  String name,
  String path,
  int fileCount,
  int totalBytes,
  int stamp,
  List<String> engineIds,
  EngineHint? engine,
});

final _gameId = RegExp(r'^g-[0-9a-f-]{1,60}$');
final _extension = RegExp(r'^[a-z0-9]{1,16}(\.[a-z0-9]{1,12})?$');

String _validId(String id) {
  if (!validPluginId(id)) throw const FormatException('插件 ID 无效');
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

  void extract(String dir, {void Function(ImportProgress)? onProgress}) {
    late final watch = Stopwatch()..start();
    int done = 0, nextReport = 0;
    late String name;
    void report(int bytes) {
      if (onProgress == null) return;
      done += bytes;
      final now = watch.elapsedMilliseconds;
      if (now < nextReport && done != size) return;
      onProgress((bytes: done, total: size, file: name));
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

  EngineHint? preview(List<dynamic> rules) {
    if (rules.isEmpty) return null;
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
              !prefix.indexed.every((p) => p.$2 == bytes[p.$1]))
            continue;
        }
        return (id: rule[0] as String, name: rule[1] as String);
      }
    }
    return null;
  }
}

// Copy a standalone original directly, preserving the contents and extension.
// A .love file must reach Lutro as a single file.
class _SingleFile extends _GameInput {
  _SingleFile(this.input, this.name) : size = input.length {
    if (name.length > 255 ||
        name.contains('/') ||
        !validArchivePath(name) ||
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
      if (!validArchivePath(name) ||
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

  // Ignore other ABIs without changing the saved order or removing user data.
  Map<String, String>? _manifest(String id) {
    final file = File('$plugins/$id/ocha.ini');
    if (!file.existsSync()) return null;
    try {
      final fields = readPluginManifest(file);
      return fields['id'] == id && fields['abi'] == '$pluginAbi'
          ? fields
          : null;
    } on FormatException {
      // Isolate a damaged installation from the rest of the catalog.
      return null;
    }
  }

  Future<Map<String, Map<String, String>>> _selected(
    Iterable<String> ids,
  ) async {
    final selected = <String, Map<String, String>>{};
    for (final id in ids) {
      final fields = await _installed(id);
      if (fields != null) selected[id] = fields;
    }
    return selected;
  }

  // true keeps the original file, false reads a ZIP container. The first
  // declaration of each suffix wins, in the same order as engine selection.
  static Map<String, bool> _formats(Iterable<Map<String, String>> manifests) {
    final formats = {..._builtInFormats};
    for (final fields in manifests) {
      for (final MapEntry(:key, :value) in fields.entries) {
        if (key != 'singleFiles' && key != 'zipFiles') continue;
        for (final raw in value.split(',')) {
          final ext = raw.trim().toLowerCase();
          if (_extension.hasMatch(ext)) {
            formats.putIfAbsent(ext, () => key == 'singleFiles');
          }
        }
      }
    }
    return formats;
  }

  Future<List<String>> importExtensions() async =>
      _formats((await _selected(_ids())).values).keys.toList();

  _GameSource _source(String path, Iterable<Map<String, String>> manifests) {
    final doc = PickedArchive.parse(path);
    final file = File(path);
    final name = doc?.name ?? file.uri.pathSegments.last;
    final formats = _formats(manifests);
    final lower = name.toLowerCase();
    final ext = formats.keys
        .where((ext) => lower.endsWith('.$ext'))
        .firstOrNull;
    return (
      document: doc,
      title: ext != null && name.length > ext.length + 1
          ? name.substring(0, name.length - ext.length - 1)
          : name,
      singleFile: formats[ext] == true ? name : null,
      stamp: doc?.length ?? file.lastModifiedSync().microsecondsSinceEpoch,
    );
  }

  const Storage(this.base, {this.developerMode = false, this.channel});
  final bool developerMode;
  final Channel? channel;

  // Verify the current files for this operation. Never retain trust across loads.
  Future<Map<String, String>?> _installed(String id) async {
    _validId(id);
    final directory = Directory('$plugins/$id');
    final receipt = File('${directory.path}/${PackageProof.receipt}');
    if (!receipt.existsSync()) return developerMode ? _manifest(id) : null;
    try {
      requireTrust(receipt.lengthSync() <= PackageProof.maxHeader, '插件签名过大');
      final proof = await PackageProof.verify(
        receipt.readAsBytesSync(),
        channel,
      );
      requireTrust(proof.id == id, '插件目录不符');
      return proof.verifyDirectory(directory);
    } catch (_) {
      // An invalid receipt cannot be treated as an unsigned developer plugin.
      return null;
    }
  }

  Future<String> sessionPlugins(List<String> ids) async {
    for (final id in ids) {
      if (developerMode &&
          !id.contains(',') &&
          id.toLowerCase().endsWith(_binaryExt))
        continue;
      if (await _installed(id) == null) {
        throw FormatException('插件签名无效或证书已吊销「$id」');
      }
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

  Future<GamePreview> inspect(String path, {List<String>? engines}) async {
    final plugins = await _selected(engines ?? _ids());
    final ids = List<String>.unmodifiable(plugins.keys);
    final source = _source(path, plugins.values);
    return _withInput(
      path,
      (z) => (
        name: source.title,
        fileCount: z.count,
        totalBytes: z.size,
        path: path,
        engineIds: ids,
        engine: ids.isEmpty
            ? null
            : z.preview(
                Native.call(
                  'formats',
                  code: code,
                  enabled: ids.join(','),
                )['formats'],
              ),
        stamp: source.stamp,
      ),
      game: source,
    );
  }

  Future<Map<String, String>> importGame(
    GamePreview info, {
    void Function(ImportProgress)? onProgress,
  }) async {
    final selected = await _selected(info.engineIds);
    requireTrust(selected.length == info.engineIds.length, '引擎已变更，请重新选择文件');
    final source = _source(info.path, selected.values);
    if (source.stamp != info.stamp) throw const FormatException('文件已变更，请重新选择');
    return _withInput(info.path, (z) {
      if (z.size != info.totalBytes || z.count != info.fileCount) {
        throw const FormatException('文件已变更，请重新选择');
      }
      final library = Directory('$base/library')..createSync(recursive: true);
      final stage = library.createTempSync('.import-');
      try {
        z.extract('${stage.path}/data', onProgress: onProgress);
        File('${stage.path}/index.tsv').writeAsStringSync(z.index);
        File('${stage.path}/title.txt').writeAsStringSync(info.name);
        final String raw = Native.call(
          'index_selected',
          enabled: selected.keys.join(','),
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
      ? active.readAsLinesSync().where(validPluginId).toSet().toList()
      : [];
  void _save(List<String> ids) {
    final tmp = File('$plugins/active.next')
      ..writeAsStringSync(ids.join('\n'), flush: true);
    tmp.renameSync(active.path);
  }

  Future<List<OchaPlugin>> catalog() async =>
      _catalog((await _selected(_ids())).keys);

  List<OchaPlugin> _catalog(Iterable<String> selected) {
    if (selected.isEmpty) return [];
    final String data = Native.call(
      'catalog_selected',
      code: code,
      enabled: selected.join(','),
    )['data'];
    return const LineSplitter()
        .convert(data)
        .map(OchaPlugin.fromCatalogRow)
        .toList(growable: false);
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
    final plugin = OchaPlugin.fromCatalogRow(metadata);
    if (direct && plugin.path != binary) {
      throw const FormatException('插件路径包含无效字符');
    }
    final location = direct ? 'path=$binary' : 'entry=module$_binaryExt';
    File('${stage.path}/ocha.ini').writeAsStringSync(
      'id=${plugin.id}\nkind=${plugin.kind.id}\nname=${plugin.label}\n'
      'version=${plugin.version}\ndescription=${plugin.description}\nabi=$pluginAbi\n$location\n',
    );
    return plugin.id;
  }

  String _stagePackage(String path, Directory stage) {
    _withInput(path, (z) => z.extract(stage.path));
    final manifest = File('${stage.path}/ocha.ini');
    if (!manifest.existsSync())
      throw const FormatException('插件包根目录需要 ocha.ini');
    final fields = readPluginManifest(manifest);
    final id = _validId(fields['id'] ?? '');
    if (fields['abi'] != '$pluginAbi')
      throw const FormatException('插件需要 ABI $pluginAbi');
    final entry = fields['entry'] ?? fields['path']!;
    if (!entry.toLowerCase().endsWith(_binaryExt) ||
        (fields.containsKey('entry') && !validArchivePath(entry))) {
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
      return _install(zip.path, proof: proof);
    } finally {
      tmp.deleteSync(recursive: true);
    }
  }

  String install(String path, {bool direct = false}) {
    requireTrust(developerMode, '普通模式仅允许安装签名 .ocha 包');
    return _install(path, direct: direct);
  }

  String _install(String path, {bool direct = false, PackageProof? proof}) {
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
      if (proof == null && listed && _manifest(id) != null) {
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

  Future<List<OchaPlugin>> moveEngine(String id, int delta) async {
    const invalid = FormatException('无法调整引擎顺序');
    if (delta.abs() != 1) throw invalid;
    final ids = _ids();
    final selected = await _selected(ids);
    final engines = [
      for (final entry in selected.entries)
        if (entry.value['kind'] == PluginKind.engines.id) entry.key,
    ];
    final index = engines.indexOf(id);
    final target = index + delta;
    if (index < 0 || target < 0 || target >= engines.length) throw invalid;
    final a = ids.indexOf(id), b = ids.indexOf(engines[target]);
    ids[a] = ids[b];
    ids[b] = id;
    _save(ids);
    return _catalog(selected.keys);
  }

  void remove(String id) {
    final ids = _ids();
    if (!ids.remove(_validId(id))) throw const FormatException('插件未安装');
    _save(ids);
    Directory('$plugins/$id').deleteSync(recursive: true);
  }

  /// Removes orphaned staging directories/files left behind by an interrupted
  /// import or plugin install (`.import-*`, `.verify-*`, `.plugin-*`, `active.next`).
  int cleanupTempDirs({Duration maxAge = Duration.zero}) {
    final cutoff = maxAge == Duration.zero ? null : DateTime.now().subtract(maxAge);
    var removed = 0;

    void sweep(String dirPath, bool Function(String name, bool isDir) match) {
      final dir = Directory(dirPath);
      if (!dir.existsSync()) return;
      for (final entity in dir.listSync(followLinks: false)) {
        final name = entity.uri.pathSegments.where((s) => s.isNotEmpty).last;
        final isDir = entity is Directory;
        if (!match(name, isDir)) continue;
        if (!isDir && entity is! File) continue;
        try {
          if (cutoff != null &&
              entity.statSync().modified.isAfter(cutoff)) {
            continue;
          }
          entity.deleteSync(recursive: true);
          removed++;
        } on FileSystemException {
          // Best-effort cleanup; ignore entries locked by an active operation.
        }
      }
    }

    sweep('$base/library', (name, isDir) => isDir && name.startsWith('.import-'));
    sweep(
      plugins,
      (name, isDir) => isDir
          ? name.startsWith('.verify-') || name.startsWith('.plugin-')
          : name == 'active.next',
    );
    return removed;
  }
}
