import 'dart:convert';
import 'dart:io';
import 'dart:isolate';
import 'dart:math';

import 'package:archive/archive.dart' as zip;
import 'package:fast_gbk/fast_gbk.dart' show gbk;

import 'document.dart';
import 'native.dart';
import 'plugin_index.dart';
import 'plugin_manifest.dart';
import 'trust.dart';

part 'archive_input.dart';
part 'game_cover.dart';

typedef Progress = void Function(int bytes, int total, String file);

final _gameId = RegExp(r'^g-[0-9a-f-]+$');
final _extension = RegExp(r'^[a-z0-9]{1,16}(\.[a-z0-9]{1,12})?$');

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

  static const currentAbi = pluginAbi;
  Storage(this.base, {this.developerMode = false});
  bool developerMode;
  Channel? channel;
  final _trusted = <String>{};

  Future<PluginManifest?> _verifiedInstall(String id) async {
    final directory = Directory('$plugins/${pluginId(id)}');
    final receipt = File('${directory.path}/${PackageProof.receipt}');
    try {
      if (!receipt.existsSync()) return null;
      requireTrust(receipt.lengthSync() <= PackageProof.maxHeader, '插件签名过大');
      final proof = await PackageProof.verify(
        receipt.readAsBytesSync(),
        channel,
      );
      requireTrust(proof.id == id, '插件目录不符');
      return proof.verifyDirectory(directory);
    } on FormatException {
      return null;
    } on FileSystemException {
      return null;
    } on TypeError {
      return null;
    }
  }

  Future<void> audit([Iterable<String>? selected]) async {
    _trusted.clear();
    for (final id in selected ?? _ids()) {
      if (await _verifiedInstall(id) != null) _trusted.add(id);
    }
  }

  bool _allowed(String id) =>
      _trusted.contains(id) ||
      (developerMode &&
          !File('$plugins/$id/${PackageProof.receipt}').existsSync());

  Future<String> sessionPlugins(List<String> ids) async {
    final installed = ids.where((id) => !_developmentLibrary(id)).toList();
    await audit(installed);
    for (final id in installed) {
      if (!_allowed(id)) throw FormatException('插件签名无效或证书已吊销  $id');
    }
    return ids.join(',');
  }

  bool _developmentLibrary(String path) {
    if (!developerMode ||
        path.contains(',') ||
        !path.toLowerCase().endsWith(_binaryExt)) {
      return false;
    }
    final library = File(path);
    return library.isAbsolute && library.existsSync();
  }

  final String base;
  String get code => '$base/code';
  String get plugins => '$code/plugins';
  File get active => File('$plugins/active.txt');

  String game(String id) {
    if (!_gameId.hasMatch(id)) throw const FormatException('容器 ID 无效');
    return '$base/library/$id';
  }

  Future<File?> gameCover(String id, String path) async {
    if (!_validPath(path) || !_GameCover._image(path.toLowerCase()))
      return null;
    final file = File('${game(id)}/data/$path');
    if (!await file.exists()) return null;
    // Reject links introduced after extraction, including a replaced data directory.
    final root = await Directory(base).resolveSymbolicLinks();
    final expected = [
      root,
      'library',
      id,
      'data',
      ...path.split('/'),
    ].join(Platform.pathSeparator);
    return await file.resolveSymbolicLinks() == expected
        ? File(expected)
        : null;
  }

  Map<String, dynamic> inspect(String path, {List<String>? engines}) {
    final ids = (engines?.map(pluginId) ?? _ids()).where(_compatible).toList();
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
    final selected = ids.map(pluginId).toList();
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
        final cover = _GameCover('${stage.path}/data', z).find(summary);
        if (cover == null) {
          summary.remove('cover');
        } else {
          summary['cover'] = cover;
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
            .map(pluginId)
            .toList()
      : [];
  void _save(List<String> ids) {
    final tmp = File('$plugins/active.next')
      ..writeAsStringSync(ids.join('\n'), flush: true);
    tmp.renameSync(active.path);
  }

  // Keep other ABI versions on disk and in their original order. A host
  // upgrade must not try to load their libraries when opening the catalog.
  bool _compatible(String id) => _allowed(id) && _currentAbi(id);

  bool _currentAbi(String id) {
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

  String _stagePackage(
    _GameInput archive,
    Directory stage, [
    PackageProof? proof,
  ]) {
    archive.extract(stage.path);
    final ini = proof?.verifyDirectory(stage) ?? PluginManifest.read(stage);
    if (!ini.entry.toLowerCase().endsWith(_binaryExt) ||
        !_validPath(ini.entry)) {
      throw const FormatException('插件不支持当前平台');
    }
    if (proof != null) {
      File('${stage.path}/${PackageProof.receipt}')
          .writeAsBytesSync(proof.header, flush: true);
    }
    return ini.id;
  }

  Future<String> installFile(String path, {StorePlugin? download}) async {
    final source = File(path);
    requireTrust(source.lengthSync() <= 41 << 20, '插件包过大');
    if (download == null &&
        developerMode &&
        !path.toLowerCase().endsWith('.ocha')) {
      return install(path);
    }
    final bytes = source.readAsBytesSync();
    final (proof, payload) = await verifyPlugin(
      bytes,
      channel,
      listing: download,
    );
    if (download != null) {
      final current = await _verifiedInstall(download.id);
      requireTrust(
        current == null || download.newerThan(current.version),
        '已安装相同或更新的版本',
      );
    }
    final input = zip.InputMemoryStream(payload);
    try {
      final archive = _Archive(input, true, null);
      return _install(
        (stage) => _stagePackage(archive, stage, proof),
        replace: download != null,
      );
    } finally {
      input.closeSync();
    }
  }

  String install(String path, {bool direct = false}) {
    requireTrust(developerMode, '普通模式仅允许安装已签名的 .ocha 插件');
    if (direct || path.toLowerCase().endsWith(_binaryExt)) {
      return _install(
        (stage) => _stageBinary(path, stage, direct),
        binary: true,
      );
    }
    return _withInput(
      path,
      (archive) => _install((stage) => _stagePackage(archive, stage)),
    );
  }

  String _install(
    String Function(Directory) prepare, {
    bool binary = false,
    bool replace = false,
  }) {
    final parent = Directory(plugins)..createSync(recursive: true);
    final stage = parent.createTempSync('.plugin-');
    try {
      final id = pluginId(prepare(stage));
      final ids = _ids();
      final listed = ids.contains(id);
      if (!replace && listed && _currentAbi(id)) {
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
    if (!ids.remove(pluginId(id))) throw const FormatException('插件未安装');
    _save(ids);
    Directory('$plugins/$id').deleteSync(recursive: true);
  }
}
