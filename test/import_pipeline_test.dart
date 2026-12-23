import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:isolate';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/storage.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/screens/plugins.dart';

List<int> _script({bool supported = true}) {
  final code = supported ? [0x40, 8, 3, 0, 72, 105, 0, 0x2b, 8] : [255, 255];
  return [
    ...ascii.encode('MjPlainBytecode\x00'),
    ...List.filled(12, 0),
    code.length,
    0,
    0,
    0,
    ...code,
  ];
}

void main() {
  test('ZIP paths match native component and UTF-8 byte limits', () async {
    final temp = Directory.systemTemp.createTempSync('ocha-paths-');
    addTearDown(() => temp.deleteSync(recursive: true));
    final storage = Storage(temp.path, developerMode: true);
    final file = File('${temp.path}/paths.zip');
    Future<GamePreview> inspect(String name) {
      final archive = zip.Archive()..addFile(zip.ArchiveFile(name, 1, [1]));
      file.writeAsBytesSync(zip.ZipEncoder().encode(archive));
      return storage.inspect(file.path, engines: []);
    }

    final prefix = '${'界' * 100}/' * 3;
    final limit = '$prefix${'a' * 121}';
    expect((await inspect(limit)).fileCount, 1);
    expect((await inspect('目录/chapter..1.txt')).fileCount, 1);
    for (final path in [
      '${limit}a',
      '/root',
      'sub/../file',
      'sub/./file',
      'sub//file',
      'sub/name:stream',
      'sub/tab\tfile',
    ]) {
      await expectLater(inspect(path), throwsFormatException, reason: path);
    }
  });

  test(
    'Import reports the last file and total across blocks and entries',
    () async {
      final temp = Directory.systemTemp.createTempSync('ocha-progress-');
      addTearDown(() => temp.deleteSync(recursive: true));
      final storage = Storage(temp.path, developerMode: true);
      final archive = zip.Archive()
        ..addFile(zip.ArchiveFile('abc', 3, [1, 2, 3]))
        ..addFile(zip.ArchiveFile('dir/xyz', 2, [4, 5]));
      File('${temp.path}/sample.zip')
          .writeAsBytesSync(zip.ZipEncoder().encode(archive));
      const size = (2 << 20) + 17;
      File('${temp.path}/game.pck').writeAsBytesSync(List.filled(size, 7));

      for (final (name, total, last) in [
        ('sample.zip', 5, 'dir/xyz'),
        ('game.pck', size, 'game.pck'),
      ]) {
        final port = ReceivePort();
        addTearDown(port.close);
        final info = await storage.inspect('${temp.path}/$name', engines: []);
        await storage.importGame(info, port.sendPort);
        port.sendPort.send(null);
        final messages = await port
            .takeWhile((event) => event != null)
            .toList();
        expect(messages.last, (total, total, last));
      }
    },
  );

  testWidgets(
    'Moving an engine updates its detail sheet and persists the order',
    (tester) async {
      final temp = Directory.systemTemp.createTempSync('ocha-order-');
      addTearDown(() => temp.deleteSync(recursive: true));
      await Engine.initialize(temp, true);
      final storage = Engine.storage;
      for (final id in ['unity', 'majiro']) {
        storage.install('build/plugins/$id-win.zip');
      }
      final plugins = await tester.runAsync(Engine.plugins);
      final store = OchaStore(null, plugins!);
      addTearDown(store.dispose);
      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: PluginsScreen(store: store, onHideDock: (_) {}),
          ),
        ),
      );
      await tester.tap(find.byTooltip('搜索插件'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField), '  mAJiRo ');
      await tester.pumpAndSettle();
      expect(find.text('Majiro'), findsOneWidget);
      expect(find.text('Unity'), findsNothing);
      await tester.tap(find.text('Majiro'));
      await tester.pumpAndSettle();
      expect(find.text('识别顺序  2 / 2'), findsOneWidget);
      final up = tester.widget<IconButton>(
        find.byWidgetPredicate((w) => w is IconButton && w.tooltip == '上移'),
      );
      await tester.runAsync(() async {
        final done = Completer<void>();
        store.addListener(done.complete);
        up.onPressed!();
        await done.future.timeout(const Duration(seconds: 5));
      });
      await tester.pumpAndSettle();
      expect(find.text('识别顺序  1 / 2'), findsOneWidget);
      expect(
        (await Storage(temp.path, developerMode: true).catalog()).first[1],
        'majiro',
      );
      expect(store.enabled(plugins.last), isTrue);
    },
  );

  test('ZIP hints, engine order, filtering and post-extraction validation', () async {
    final temp = Directory.systemTemp.createTempSync('ocha-import-');
    final port = ReceivePort();
    addTearDown(() {
      port.close();
      temp.deleteSync(recursive: true);
    });
    final store = Storage(temp.path, developerMode: true);
    for (final id in ['unity', 'majiro']) {
      expect(store.install('build/plugins/$id-win.zip'), id);
    }
    final module = '${store.plugins}/majiro';
    expect(File('$module/majiro_media.dll').lengthSync(), greaterThan(0));
    expect(
      File('$module/assets/licenses/ffmpeg.txt').readAsStringSync(),
      contains('FFmpeg'),
    );
    String sample(Map<String, List<int>> entries, {bool compress = true}) {
      final z = zip.Archive();
      entries.forEach((key, value) {
        z.addFile(
          zip.ArchiveFile(key, value.length, value)
            ..compression = compress
                ? zip.CompressionType.deflate
                : zip.CompressionType.none,
        );
      });
      final file = File('${temp.path}/sample.zip');
      file.writeAsBytesSync(zip.ZipEncoder().encode(z));
      return file.path;
    }

    final mixed = sample({
      'book/MAIN.MJO': _script(),
      // Two player roots make Unity explicitly decline after extraction.
      'other/Game_Data/globalgamemanagers': [4, 5, 6],
      'sub/Game_Data/globalgamemanagers': [1, 2, 3],
      'sub/Game_Data/app.info': utf8.encode('Studio\nUnrelated'),
    });
    var info = await store.inspect(mixed);
    expect(info.engine?.id, 'unity');
    final result = await store.importGame(info, port.sendPort);
    expect(result['engine_id'], 'majiro');
    expect(result['playable'], 'yes');
    expect(result['format'], 'MjPlainBytecode');
    expect(result['title'], 'sample');
    expect(result['entry'], 'book/MAIN.MJO');
    await store.moveEngine('majiro', -1);
    expect(
      (await Storage(temp.path, developerMode: true).catalog()).first[1],
      'majiro',
    );
    expect((await store.inspect(mixed)).engine?.id, 'majiro');
    info = await store.inspect(mixed, engines: ['unity']);
    expect(info.engine?.id, 'unity');
    final declined = await store.importGame(info, port.sendPort);
    expect(declined['engine_id'], '');
    expect(declined['playable'], 'no');
    info = await store.inspect(mixed, engines: []);
    expect(info.engine?.id, isNull);
    expect((await store.importGame(info, port.sendPort))['engine_id'], '');
    final blocked = sample({
      'main.mjo': _script(supported: false),
      'sub/Game_Data/globalgamemanagers': [1],
    }, compress: false);
    info = await store.inspect(blocked);
    expect(info.engine?.id, 'majiro');
    final indexed = await store.importGame(info, port.sendPort);
    expect(indexed['playable'], 'no');
    expect(indexed['reason'], isNotEmpty);
    expect(indexed['engine_id'], 'majiro');
    await store.moveEngine('majiro', 1);
    expect(
      (await store.importGame(await store.inspect(blocked), port.sendPort))['engine_id'],
      'unity',
    );
    final fake = sample({'data.arc': List.filled(128, 0)});
    expect((await store.inspect(fake)).engine?.id, isNull);
    final candidates = sample({
      'data.arc': List.filled(128, 0),
      'folder/SECOND.ARC': ascii.encode('MajiroArcV3.000\x00'),
    });
    expect(
      (await store.inspect(candidates, engines: ['majiro'])).engine?.id,
      'majiro',
    );
    final truncated = sample({'data.arc': ascii.encode('MajiroArcV3.000\x00')});
    info = await store.inspect(truncated);
    expect(info.engine?.id, 'majiro');
    expect((await store.importGame(info, port.sendPort))['engine_id'], '');
    if (Platform.environment['OCHA_TEST_MAJIRO_ZIP'] case final String file) {
      final real = await store.inspect(file);
      expect(real.engine?.id, 'majiro');
      final game = await store.importGame(real, port.sendPort);
      expect(game['engine_id'], 'majiro');
      expect(game['playable'], 'yes');
      expect(game['metadata'], 'start.mjo');
      final root = store.game(game['id']!);
      final entries = File('$root/index.tsv').readAsLinesSync();
      final movies = entries.where(
        (entry) =>
            RegExp(r'\.(avi|mpg|wmv)$', caseSensitive: false).hasMatch(entry),
      );
      expect(movies, hasLength(6));
      for (final entry in movies) {
        final [size, name] = entry.split('\t');
        expect(File('$root/data/$name').lengthSync(), int.parse(size));
      }
    }
  }, timeout: const Timeout(Duration(minutes: 4)));
}
