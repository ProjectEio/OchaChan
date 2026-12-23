import 'dart:io';
import 'dart:isolate';

import 'package:file_selector/file_selector.dart';
import 'package:path_provider/path_provider.dart';

import 'document.dart';
import 'models.dart';
import 'native.dart';
import 'storage.dart';
import 'trust.dart';
import 'updates.dart';

abstract final class Engine {
  static Future<String?> Function(bool plugin) pick = _select;
  static Updates? updates;
  static bool developerMode = false;

  static Storage get storage {
    final service = updates!;
    return Storage(service.base, developerMode: developerMode, channel: service.channel);
  }

  static Future<void> initialize([
    Directory? directory,
    bool developer = false,
  ]) async {
    final home = directory ?? await getApplicationSupportDirectory();
    updates = Updates(home.absolute.path);
    developerMode = developer;
  }

  static Future<String?> _select(bool plugin) async {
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
            extensions: storage.importExtensions,
            mimeTypes: const ['*/*'],
          ),
      ],
    );
    final path = result?.path;
    if (Platform.isAndroid &&
        path != null &&
        (PickedArchive.matches(path) ||
            File(path).parent.path.split('/').last.startsWith('ocha-picked-')))
      _picked.add(path);
    return path;
  }

  static final Set<String> _picked = {};
  static Future<void> releaseSelection(String? path) async {
    if (path == null || !_picked.remove(path)) return;
    final doc = PickedArchive.parse(path);
    if (doc != null) {
      doc.release();
      return;
    }
    final file = File(path);
    try {
      await file.delete();
      await file.parent.delete();
    } on FileSystemException {
      // Android may already have evicted this cache file.
    }
  }

  static Future<List<OchaPlugin>> plugins() async {
    final s = storage;
    final rows = await Isolate.run(s.catalog);
    return [
      for (final f in rows)
        OchaPlugin(
          f[1],
          f[2],
          f[3],
          f[4],
          PluginKind.values.byName(f[0]),
          path: f[5],
        ),
    ];
  }

  static Future<String?> install() async {
    final path = await pick(true);
    if (path == null) return null;
    final s = storage;
    try {
      return await Isolate.run(() => s.installFile(path));
    } finally {
      await releaseSelection(path);
    }
  }

  static Future<String> download(
    Listing listing,
    void Function(double) progress,
  ) async {
    final file = await updates!.downloadPlugin(listing, progress);
    try {
      final s = storage;
      requireTrust(s.channel?.available.contains(listing) == true, '商店已更新，请刷新');
      return await Isolate.run(
        () => s.installFile(file.path, download: listing),
      );
    } finally {
      if (await file.exists()) await file.delete();
    }
  }

  static Future<String> installPath(String path) {
    final s = storage;
    return Isolate.run(() => s.install(path, direct: true));
  }

  static Future<void> remove(String id) {
    final s = storage;
    return Isolate.run(() => s.remove(id));
  }

  static Future<void> discard(String id) async {
    final dir = Directory(storage.game(id));
    if (await dir.exists()) await dir.delete(recursive: true);
  }

  static Future<void> moveEngine(String id, int delta) {
    final s = storage;
    return Isolate.run(() => s.moveEngine(id, delta));
  }

  static Future<GamePreview?> inspect(
    String? path, {
    List<String>? engines,
  }) async {
    if (path != null && PickedArchive.matches(path))
      throw const FormatException('请使用系统文件选择器');
    path ??= await pick(false);
    if (path == null) return null;
    final s = storage, source = path;
    try {
      return await Isolate.run(() => s.inspect(source, engines: engines));
    } catch (_) {
      await releaseSelection(source);
      rethrow;
    }
  }

  static Future<Map<String, String>> importGame(
    GamePreview info,
    Progress progress,
  ) async {
    final messages = ReceivePort();
    messages.listen((event) {
      final e = event as (int, int, String);
      progress(e.$1, e.$2, e.$3);
    });
    try {
      return await _extract(storage, info, messages.sendPort);
    } finally {
      messages.close();
    }
  }

  static Future<Map<String, String>> _extract(
    Storage s,
    GamePreview info,
    SendPort port,
  ) => Isolate.run(() => s.importGame(info, port));

  static Future<(NativeSession, Map<String, dynamic>)> start(
    String id,
    Iterable<String> enabled,
  ) async {
    final s = storage, ids = enabled.toList();
    final verified = await Isolate.run(() => s.sessionPlugins(ids));
    final session = NativeSession();
    final result = await session.open(s.code, s.game(id), verified);
    return (session, result);
  }
}
