import 'dart:convert';
import 'dart:io';
import 'dart:math';
import 'dart:typed_data';

import 'package:archive/archive.dart' as zip;
import 'package:fast_gbk/fast_gbk.dart' show gbk;

import 'archive_path.dart';
import 'document.dart';
import 'manifest.dart';
import 'native.dart';
import 'plugin_index.dart';
import 'trust.dart';

part 'archive_input.dart';
part 'game_cover.dart';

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

/// A file or directory stored for one imported container.
///
/// Paths are always relative to the container root and use `/` as the
/// separator, so callers can safely display them on every platform.
class ContainerStorageEntry {
  const ContainerStorageEntry({
    required this.path,
    required this.isDirectory,
    required this.bytes,
    required this.modified,
  });

  final String path;
  final bool isDirectory;
  final int bytes;
  final DateTime modified;
}

/// A point-in-time view of a container's on-disk contents.
class ContainerStorageSnapshot {
  const ContainerStorageSnapshot({
    required this.id,
    required this.bytes,
    required this.files,
    required this.directories,
    required this.entries,
  });

  final String id;
  final int bytes;
  final int files;
  final int directories;
  final List<ContainerStorageEntry> entries;

  bool get exists => entries.isNotEmpty;
}

final _gameId = RegExp(r'^g-[0-9a-f-]{1,60}$');
final _extension = RegExp(r'^[a-z0-9]{1,16}(\.[a-z0-9]{1,12})?$');

class Storage {
  PluginManifest? _manifest(String id) {
    try {
      final manifest = PluginManifest.read(
        Directory('$plugins/$id'),
        allowPath: developerMode,
      );
      return manifest.id == id ? manifest : null;
    } on FormatException {
      return null;
    } on FileSystemException {
      return null;
    }
  }

  // Only the installer writes receipts in the application's private directory.
  // An installed plugin remains available offline, unless its serial was revoked.
  PluginManifest? _installed(String id) {
    final ini = _manifest(pluginId(id));
    if (ini == null) return null;
    final receipt = File('$plugins/$id/${PackageProof.receipt}');
    if (!receipt.existsSync()) return developerMode ? ini : null;
    try {
      final serial = PackageProof.installedSerial(receipt, ini);
      return (channel?.revoked ?? revoked).contains(serial) ? null : ini;
    } on FormatException {
      return null;
    } on FileSystemException {
      return null;
    }
  }

  Map<String, Map<String, String>> _selected(Iterable<String> ids) => {
    for (final id in ids)
      if (_installed(id) case final manifest?) id: manifest.fields,
  };

  // Extensions listed in a plugin's `archives=` are imported as raw single
  // files without unzipping. Everything else defaults to ZIP extraction.
  static Set<String> _rawExtensions(Iterable<Map<String, String>> manifests) {
    final extensions = <String>{};
    for (final fields in manifests) {
      final value = fields['archives'];
      if (value == null) continue;
      for (final raw in value.split(',')) {
        final ext = raw.trim().toLowerCase();
        if (_extension.hasMatch(ext)) extensions.add(ext);
      }
    }
    return extensions;
  }

  Future<List<String>> importExtensions() async => [
    'zip',
    ..._rawExtensions(_selected(_ids()).values),
  ];

  _GameSource _source(String path, Iterable<Map<String, String>> manifests) {
    final doc = PickedArchive.parse(path);
    final file = File(path);
    final name = doc?.name ?? file.uri.pathSegments.last;
    final raw = _rawExtensions(manifests);
    final lower = name.toLowerCase();
    String? ext;
    for (final candidate in raw) {
      if (lower.endsWith('.$candidate') &&
          (ext == null || candidate.length > ext.length)) {
        ext = candidate;
      }
    }
    final isZip = ext == null && lower.endsWith('.zip');
    final suffix = ext ?? (isZip ? 'zip' : null);
    return (
      document: doc,
      title: suffix != null && name.length > suffix.length + 1
          ? name.substring(0, name.length - suffix.length - 1)
          : name,
      singleFile: ext != null ? name : null,
      stamp: doc?.length ?? file.lastModifiedSync().microsecondsSinceEpoch,
    );
  }

  const Storage(
    this.base, {
    this.developerMode = false,
    this.channel,
    this.revoked = const {},
  });
  final bool developerMode;
  final Channel? channel;
  final Set<String> revoked;

  Future<String> sessionPlugins(List<String> ids) async {
    for (final id in ids) {
      if (_developmentLibrary(id)) continue;
      if (_installed(id) == null) {
        throw FormatException('插件未安装或已停用「$id」');
      }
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

  /// Scans a container without following links. Missing containers are
  /// represented by an empty snapshot, which keeps the storage screen useful
  /// when a previous cleanup removed the game directory.
  Future<ContainerStorageSnapshot> inspectContainer(String id) =>
      Future.value(_scanContainer(id));

  ContainerStorageSnapshot _scanContainer(String id) {
    final root = Directory(game(id));
    if (!_ownedContainerRoot(root, id)) {
      return ContainerStorageSnapshot(
        id: id,
        bytes: 0,
        files: 0,
        directories: 0,
        entries: const [],
      );
    }
    final entries = <ContainerStorageEntry>[];
    var bytes = 0;
    var files = 0;
    var directories = 0;
    for (final entity in root.listSync(recursive: true, followLinks: false)) {
      // A link can point outside the private container directory. It is not
      // useful to the viewer and must never be traversed or deleted through it.
      if (entity is Link) continue;
      final relative = entity.path
          .substring(root.path.length + 1)
          .replaceAll(Platform.pathSeparator, '/');
      try {
        final stat = entity.statSync();
        final directory = entity is Directory;
        if (directory) {
          directories++;
        } else {
          files++;
          bytes += stat.size;
        }
        entries.add(
          ContainerStorageEntry(
            path: relative,
            isDirectory: directory,
            bytes: directory ? 0 : stat.size,
            modified: stat.modified,
          ),
        );
      } on FileSystemException {
        // A file can disappear while the game or another cleanup task is
        // running. Keep the rest of the snapshot available.
      }
    }
    entries.sort((a, b) {
      final byPath = a.path.compareTo(b.path);
      if (byPath != 0) return byPath;
      return a.isDirectory == b.isDirectory ? 0 : (a.isDirectory ? -1 : 1);
    });
    return ContainerStorageSnapshot(
      id: id,
      bytes: bytes,
      files: files,
      directories: directories,
      entries: List.unmodifiable(entries),
    );
  }

  bool _ownedContainerRoot(Directory root, String id) {
    if (FileSystemEntity.typeSync(root.path, followLinks: false) !=
        FileSystemEntityType.directory) {
      return false;
    }
    try {
      final baseRoot = Directory(base).resolveSymbolicLinksSync();
      final expected = Directory(
        '$baseRoot${Platform.pathSeparator}library${Platform.pathSeparator}$id',
      ).absolute.path;
      final actual = root.resolveSymbolicLinksSync();
      return Platform.isWindows
          ? actual.toLowerCase() == expected.toLowerCase()
          : actual == expected;
    } on FileSystemException {
      return false;
    }
  }

  /// Removes one file or directory below a container while rejecting links
  /// and traversal segments. An already missing entry is treated as success.
  Future<void> deleteContainerEntry(String id, String relativePath) =>
      Future.sync(() => _deleteContainerEntry(id, relativePath));

  void _deleteContainerEntry(String id, String relativePath) {
    if (!validArchivePath(relativePath)) {
      throw const FormatException('存储路径无效');
    }
    final root = Directory(game(id));
    if (!_ownedContainerRoot(root, id)) {
      if (!root.existsSync()) return;
      throw const FormatException('容器存储路径无效');
    }
    var current = root.path;
    final parts = relativePath.split('/');
    for (final part in parts) {
      current = '$current${Platform.pathSeparator}$part';
      final type = FileSystemEntity.typeSync(current, followLinks: false);
      if (type == FileSystemEntityType.notFound) return;
      if (type == FileSystemEntityType.link) {
        throw const FormatException('无法操作链接文件');
      }
    }
    final type = FileSystemEntity.typeSync(current, followLinks: false);
    if (type == FileSystemEntityType.directory) {
      Directory(current).deleteSync(recursive: true);
    } else if (type == FileSystemEntityType.file) {
      File(current).deleteSync();
    }
  }

  Future<File?> gameCover(String id, String path) async {
    if (!validArchivePath(path) || !_GameCover._image(path.toLowerCase()))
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

  Future<GamePreview> inspect(String path, {List<String>? engines}) async {
    final plugins = _selected(engines ?? _ids());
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
            : z.preview(Native.formats(code: code, enabled: ids.join(','))),
        stamp: source.stamp,
      ),
      game: source,
    );
  }

  Future<Map<String, String>> importGame(
    GamePreview info, {
    void Function(ImportProgress)? onProgress,
  }) async {
    final selected = _selected(info.engineIds);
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
        final raw = Native.callText(
          'index_selected',
          enabled: selected.keys.join(','),
          code: code,
          game: stage.path,
        );
        final summary = <String, String>{};
        for (final row in const LineSplitter().convert(raw)) {
          final i = row.indexOf('\t');
          if (i > 0) summary[row.substring(0, i)] = row.substring(i + 1);
        }
        final cover = _GameCover(z).find(summary);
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
      ? active.readAsLinesSync().where(validPluginId).toSet().toList()
      : [];
  void _save(List<String> ids) {
    final tmp = File('$plugins/active.next')
      ..writeAsStringSync(ids.join('\n'), flush: true);
    tmp.renameSync(active.path);
  }

  Future<List<OchaPlugin>> catalog() async => _catalog(_selected(_ids()).keys);

  List<OchaPlugin> _catalog(Iterable<String> selected) {
    if (selected.isEmpty) return [];
    final data = Native.callText(
      'catalog_selected',
      code: code,
      enabled: selected.join(','),
    );
    return const LineSplitter()
        .convert(data)
        .map((row) {
          final plugin = OchaPlugin.fromCatalogRow(row);
          if (plugin.path.isEmpty) return plugin;
          try {
            final manifest = PluginManifest.read(
              Directory(File(plugin.path).parent.path),
              allowPath: developerMode,
            );
            return plugin.withConfig(
              globalConfigIds: manifest.globalConfigIds,
              containerConfigIds: manifest.containerConfigIds,
            );
          } on FormatException catch (_) {
            return plugin;
          } on FileSystemException catch (_) {
            return plugin;
          }
        })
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
    final metadata = Native.callText('inspect', game: binary);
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

  String _stagePackage(
    _GameInput archive,
    Directory stage, [
    PackageProof? proof,
  ]) {
    archive.extract(stage.path);
    final ini = proof?.verifyDirectory(stage) ?? PluginManifest.read(stage);
    if (!ini.entry.toLowerCase().endsWith(_binaryExt)) {
      throw const FormatException('插件不支持当前平台');
    }
    if (proof != null) {
      proof.writeReceipt(stage);
    }
    return ini.id;
  }

  Future<String> installFile(
    String path, {
    StorePlugin? download,
    bool requireChannel = true,
    bool replaceExisting = false,
    bool refreshCatalog = true,
  }) async {
    final source = File(path);
    if (download == null &&
        developerMode &&
        !path.toLowerCase().endsWith('.ocha')) {
      return install(path, replaceExisting: replaceExisting);
    }
    final (proof, payloadOffset) = await verifyPluginFile(
      source,
      channel,
      listing: download,
      requireChannel: requireChannel && download != null,
    );
    if (download != null) {
      final current = _installed(download.id);
      requireTrust(
        current == null ||
            replaceExisting ||
            download.newerThan(current.version),
        '已安装相同或更新的版本',
      );
    }
    return _withPluginStream(
      source.path,
      payloadOffset,
      (archive) => _install(
        (stage) => _stagePackage(archive, stage, proof),
        replace: download != null || replaceExisting,
        refreshCatalog: refreshCatalog,
      ),
    );
  }

  String install(
    String path, {
    bool direct = false,
    bool replaceExisting = false,
  }) {
    requireTrust(developerMode, '仅支持已签名的 .ocha 插件');
    if (direct || path.toLowerCase().endsWith(_binaryExt)) {
      return _install(
        (stage) => _stageBinary(path, stage, direct),
        binary: true,
        replace: replaceExisting,
      );
    }
    return _withInput(
      path,
      (archive) => _install(
        (stage) => _stagePackage(archive, stage),
        replace: replaceExisting,
      ),
    );
  }

  String _install(
    String Function(Directory) prepare, {
    bool binary = false,
    bool replace = false,
    bool refreshCatalog = true,
  }) {
    final parent = Directory(plugins)..createSync(recursive: true);
    final stage = parent.createTempSync('.plugin-');
    try {
      final id = pluginId(prepare(stage));
      final ids = _ids();
      final listed = ids.contains(id);
      if (!replace && listed && _manifest(id) != null) {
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
        if (!binary && refreshCatalog) {
          Native.callText('catalog_selected', code: code, enabled: id);
        }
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
    final selected = _selected(ids);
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
    if (!ids.remove(pluginId(id))) throw const FormatException('插件未安装');
    _save(ids);
    Directory('$plugins/$id').deleteSync(recursive: true);
  }

  Future<int> installBuiltinBundle(
    String zipPath, {
    void Function(String id, Object error)? onError,
  }) async {
    final bundleFile = File(zipPath);
    if (!bundleFile.existsSync()) return 0;
    final entryPattern = RegExp(r'^[a-z][a-z0-9_-]{0,59}\.ocha$');
    final stage = Directory(base).createTempSync('.builtin-');
    final input = zip.InputFileStream(zipPath);
    var installed = 0;
    try {
      final archive = zip.ZipDecoder().decodeStream(input);
      final entries =
          archive.files
              .where(
                (entry) => entry.isFile && entryPattern.hasMatch(entry.name),
              )
              .toList()
            ..sort((a, b) => a.name.compareTo(b.name));
      for (final entry in entries) {
        final id = entry.name.substring(0, entry.name.length - 5);
        if (_manifest(id) != null) continue;
        final target = File('${stage.path}/${entry.name}');
        final output = zip.OutputFileStream(target.path);
        try {
          entry.writeContent(output);
        } finally {
          output.closeSync();
        }
        try {
          await installFile(
            target.path,
            requireChannel: false,
            refreshCatalog: false,
          );
          installed++;
        } on Object catch (error) {
          onError?.call(id, error);
        } finally {
          if (target.existsSync()) target.deleteSync();
        }
      }
      if (installed > 0) {
        // Catalog registration is the expensive native step. Register the
        // complete bundle once instead of once per plugin during first boot.
        Native.callText(
          'catalog_selected',
          code: code,
          enabled: _ids().join(','),
        );
      }
      return installed;
    } finally {
      input.closeSync();
      if (stage.existsSync()) stage.deleteSync(recursive: true);
    }
  }

  /// Removes orphaned staging directories/files left behind by an interrupted
  /// import or plugin install (`.import-*`, `.verify-*`, `.plugin-*`, `active.next`).
  int cleanupTempDirs({Duration maxAge = Duration.zero}) {
    final cutoff = maxAge == Duration.zero
        ? null
        : DateTime.now().subtract(maxAge);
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
          if (cutoff != null && entity.statSync().modified.isAfter(cutoff)) {
            continue;
          }
          entity.deleteSync(recursive: true);
          removed++;
        } on FileSystemException {
          // Best-effort cleanup; ignore entries locked by an active operation.
        }
      }
    }

    sweep(
      '$base/library',
      (name, isDir) => isDir && name.startsWith('.import-'),
    );
    sweep(
      plugins,
      (name, isDir) => isDir
          ? name.startsWith('.verify-') || name.startsWith('.plugin-')
          : name == 'active.next',
    );
    return removed;
  }
}
