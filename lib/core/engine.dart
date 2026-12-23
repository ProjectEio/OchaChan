import 'dart:io';
import 'dart:isolate';

import 'package:file_selector/file_selector.dart';
import 'package:path_provider/path_provider.dart';

import 'document.dart';
import 'models.dart';
import 'native.dart';
import 'storage.dart';

abstract final class Engine {
  static late Storage storage;
  static Future<String?> Function(bool plugin) pick = _select;
  static Future<void> initialize([Directory? directory]) async {
    storage = Storage(
      (directory ?? await getApplicationSupportDirectory()).absolute.path,
    );
  }

  static Future<String?> _select(bool plugin) async {
    final result = await openFile(
      acceptedTypeGroups: [
        if (plugin)
          const XTypeGroup(
            label: '插件',
            extensions: ['so', 'zip'],
            mimeTypes: [
              'application/octet-stream',
              'application/x-sharedlib',
              'application/zip',
              'application/x-zip-compressed',
            ],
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
    final rows = await Isolate.run(storage.catalog);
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
      return await Isolate.run(() => s.install(path));
    } finally {
      await releaseSelection(path);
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

  static Future<Map<String, dynamic>?> inspect(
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
    Map<String, dynamic> info,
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
    Map<String, dynamic> info,
    SendPort port,
  ) => Isolate.run(() => s.importGame(info, port));
  static Future<(NativeSession, Map<String, dynamic>)> start(
    String id,
    Iterable<String> enabled,
  ) async {
    final session = NativeSession();
    final result = await session.open(
      storage.code,
      storage.game(id),
      enabled.join(','),
    );
    return (session, result);
  }
}
