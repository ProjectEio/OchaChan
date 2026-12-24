import 'dart:io';
import 'dart:isolate';

import 'package:file_selector/file_selector.dart';
import 'package:path_provider/path_provider.dart';

import 'cover_files.dart';
import 'document.dart';
import 'manifest.dart';
import 'native.dart';
import 'plugin_index.dart';
import 'storage.dart';
import 'updates.dart';

typedef GameSelection = ({
  GamePreview preview,
  Future<void> Function()? release,
});

class Engine {
  Engine(Directory home, {this.developerMode = false})
    : updates = Updates(home.absolute.path);

  static Future<Engine> open({bool developerMode = false}) async {
    final engine = Engine(
      await getApplicationSupportDirectory(),
      developerMode: developerMode,
    );
    final s = engine.storage;
    try {
      await Isolate.run(s.cleanupTempDirs);
    } on FileSystemException {
      // Never block app startup if a leftover temp entry cannot be removed.
    }
    return engine;
  }

  final Updates updates;
  bool developerMode;

  CoverFiles get covers => CoverFiles(updates.base);

  Storage get storage => Storage(
    updates.base,
    developerMode: developerMode,
    channel: updates.channel,
    revoked: updates.revoked,
  );

  Future<String?> pick(bool plugin) async {
    final result = await openFile(
      acceptedTypeGroups: [
        if (plugin)
          XTypeGroup(
            label: '插件',
            extensions: [
              'ocha',
              if (developerMode) ...['so', 'zip'],
            ],
            mimeTypes: const ['*/*'],
          )
        else
          XTypeGroup(
            label: '游戏',
            // Android uses */* and the ZIP marker to request a seekable document.
            extensions: await Isolate.run(storage.importExtensions),
            mimeTypes: const ['*/*'],
          ),
      ],
    );
    return result?.path;
  }

  Future<List<OchaPlugin>> plugins() => Isolate.run(storage.catalog);

  Future<String?> install({bool replaceExisting = true}) async {
    final path = await pick(true);
    if (path == null) return null;
    final s = storage;
    try {
      return await Isolate.run(
        () => s.installFile(path, replaceExisting: replaceExisting),
      );
    } finally {
      await releasePickedFile(path);
    }
  }

  Future<String> download(
    StorePlugin listing,
    void Function(double) progress,
  ) async {
    final file = await updates.downloadPlugin(listing, progress);
    try {
      final s = storage;
      updates.requireListed(listing);
      return await Isolate.run(
        () => s.installFile(file.path, download: listing),
      );
    } finally {
      if (await file.exists()) await file.delete();
    }
  }

  Future<String> installPath(String path, {bool replaceExisting = true}) {
    final s = storage;
    return Isolate.run(
      () => s.install(path, direct: true, replaceExisting: replaceExisting),
    );
  }

  Future<void> remove(String id) {
    final s = storage;
    return Isolate.run(() => s.remove(id));
  }

  Future<void> discard(String id) async {
    final dir = Directory(storage.game(id));
    if (await dir.exists()) await dir.delete(recursive: true);
  }

  Future<ContainerStorageSnapshot> inspectContainerStorage(String id) {
    final s = storage;
    return Isolate.run(() => s.inspectContainer(id));
  }

  Future<void> deleteContainerStorageEntry(String id, String path) {
    final s = storage;
    return Isolate.run(() => s.deleteContainerEntry(id, path));
  }

  Future<List<OchaPlugin>> moveEngine(String id, int delta) {
    final s = storage;
    return Isolate.run(() => s.moveEngine(id, delta));
  }

  Future<GamePreview> inspect(String path, {List<String>? engines}) {
    final s = storage;
    return Isolate.run(() => s.inspect(path, engines: engines));
  }

  Future<GameSelection?> selectGame(
    String? path, {
    required List<String> engines,
  }) async {
    if (path != null) {
      if (PickedArchive.matches(path))
        throw const FormatException('请使用系统文件选择器');
      return (preview: await inspect(path, engines: engines), release: null);
    }
    final picked = await pick(false);
    if (picked == null) return null;
    try {
      final preview = await inspect(picked, engines: engines);
      return (preview: preview, release: () => releasePickedFile(picked));
    } catch (_) {
      await releasePickedFile(picked);
      rethrow;
    }
  }

  Future<Map<String, String>> importGame(
    GamePreview info, {
    void Function(ImportProgress)? onProgress,
  }) async {
    if (onProgress == null) return _extract(storage, info);
    final messages = ReceivePort();
    messages.cast<ImportProgress>().listen(onProgress);
    try {
      return await _extract(storage, info, messages.sendPort);
    } finally {
      messages.close();
    }
  }

  static Future<Map<String, String>> _extract(
    Storage s,
    GamePreview info, [
    SendPort? port,
  ]) => Isolate.run(() => s.importGame(info, onProgress: port?.send));

  Future<(NativeSession, NativeFrame)> start(
    String id,
    Iterable<String> enabled,
  ) async {
    final s = storage, ids = enabled.toList();
    final selected = await Isolate.run(() => s.sessionPlugins(ids));
    final session = NativeSession();
    final result = await session.open(s.code, s.game(id), selected);
    return (session, result);
  }
}
