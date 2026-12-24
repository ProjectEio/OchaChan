import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/cover_api.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/screens/container_settings.dart';
import 'package:ocha_engine/widgets/cover.dart';
import 'package:shared_preferences/shared_preferences.dart';

OchaContainer game({String? hint, String id = 'g-1', String? manual}) =>
    OchaContainer.fromImport(
      {
        'id': id,
        'title': 'Never send this name',
        'entry': 'game/script.rpy',
        'engine_id': 'renpy',
        'cover': ?hint,
      },
      Colors.blue,
      cover: manual,
    );

void main() {
  final png = File('assets/app_icon.png').readAsBytesSync();
  final api = Uri.https('test.example', '/portrait', {'width': '600'});
  late Directory temp;
  late Engine host;
  setUp(() {
    temp = Directory.systemTemp.createTempSync('ocha-cover-');
    host = Engine(temp, developerMode: true);
    addTearDown(() => temp.deleteSync(recursive: true));
  });

  File local(String name) =>
      File('${host.storage.game("g-1")}/data/$name')
        ..createSync(recursive: true);

  test(
    'ZIP selection follows final engine and exact package resource names',
    () async {
      final storage = host.storage;
      Future<String?> importZip(
        String engine,
        Map<String, List<int>> entries,
      ) async {
        final z = zip.Archive();
        if (engine.isNotEmpty) {
          storage.install('build/plugins/$engine-win.zip');
          final fixture = File('build/engine-fixtures/$engine-valid.zip');
          for (final file in zip.ZipDecoder().decodeBytes(
            fixture.readAsBytesSync(),
          )) {
            if (!entries.containsKey(file.name)) z.addFile(file);
          }
        }
        entries.forEach(
          (name, bytes) =>
              z.addFile(zip.ArchiveFile(name, bytes.length, bytes)),
        );
        final file = File('${temp.path}/game.zip')
          ..writeAsBytesSync(zip.ZipEncoder().encode(z));
        final found = await storage.importGame(
          await storage.inspect(file.path),
        );
        expect(found['engine_id'], engine);
        return found['cover'];
      }

      expect(await importZip('', {'Cover.PNG': png}), 'Cover.PNG');
      expect(
        await importZip('ink', {
          'nested/Book/cover.jpg': png,
          'wrong/cover.png': png,
        }),
        'nested/Book/cover.jpg',
      );
      expect(
        await importZip('renpy', {'nested/Book/game/gui/main_menu.png': png}),
        'nested/Book/game/gui/main_menu.png',
      );
      expect(
        await importZip('webgal', {
          'nested/Book/config.txt': utf8.encode(
            'Game_name:Demo;\nTitle_img: Sea.webp;',
          ),
          'nested/Book/game/background/SEA.webp': png,
          'cover.jpg': png,
        }),
        'nested/Book/game/background/SEA.webp',
      );
      expect(
        await importZip('rpgmaker', {
          'nested/Book/data/System.json': utf8.encode(
            '{"title1Name":"Castle"}',
          ),
          'nested/Book/img/titles1/Castle.png': png,
        }),
        'nested/Book/img/titles1/Castle.png',
      );
    },
  );

  test(
    'Bad game config, unrelated textures and external URLs provide no art',
    () async {
      final storage = host.storage;
      storage.install('build/plugins/webgal-win.zip');
      final z = zip.Archive()
        ..addFile(
          zip.ArchiveFile.string('game/scene/start.txt', 'intro:hello;'),
        )
        ..addFile(
          zip.ArchiveFile.string(
            'game/config.txt',
            'Title_img:https://test.example/sea.png;',
          ),
        )
        ..addFile(zip.ArchiveFile('art/sea.png', png.length, png));
      final file = File('${temp.path}/game.zip')
        ..writeAsBytesSync(zip.ZipEncoder().encode(z));
      final found = await storage.importGame(await storage.inspect(file.path));
      expect(found['engine_id'], 'webgal');
      expect(found['cover'], isNull);
    },
  );

  test(
    'Manual, game, online and local illustration are applied in order',
    () async {
      local('art/bg.png').writeAsBytesSync(png);
      var calls = 0;
      Future<Uint8List> download(Uri uri) async {
        calls++;
        expect(uri, api);
        return png;
      }

      final item = game(hint: 'art/bg.png', manual: 'chosen.png');
      expect(
        await host.covers.automatic(item, api, download: download),
        isNull,
      );
      expect(item.cover.origin, CoverOrigin.manual);
      expect(calls, 0);
      item.chosenCover = null;
      final found = await host.covers.automatic(item, api, download: download);
      expect(found?.origin, CoverOrigin.game);
      expect(calls, 0);
      final thumb = File(found!.path!);
      expect(thumb.readAsBytesSync().take(8), orderedEquals(png.take(8)));
      await host.covers.discard(thumb.path);
      expect(thumb.existsSync(), isFalse);
      expect(local('art/bg.png').lengthSync(), png.length);

      local('art/bg.png').writeAsBytesSync([1, 2, 3]);
      final fetched = await host.covers.automatic(
        item,
        api,
        download: download,
      );
      expect(fetched?.origin, CoverOrigin.online);
      expect(calls, 1);
      expect(
        await host.covers.automatic(item, null, download: download),
        isNull,
      );
      expect(calls, 1);
      expect(
        await host.covers.automatic(
          item,
          api,
          download: (_) async => Uint8List(3),
        ),
        isNull,
      );
      expect(
        await host.covers.automatic(
          item,
          api,
          download: (_) async => throw const SocketException('offline'),
        ),
        isNull,
      );
      expect(item.cover.origin, CoverOrigin.illustration);
    },
  );

  test(
    'Untrusted paths are rejected and cleanup only removes owned thumbnails',
    () async {
      final other = File('${temp.path}/secret.png')..writeAsBytesSync(png);
      for (final name in [
        '../secret.png',
        '/outside.jpg',
        'a/../b.png',
        'a\\b.webp',
        'https://host/1.png',
        'app.apk',
      ]) {
        expect(await host.storage.gameCover('g-1', name), isNull, reason: name);
      }
      await host.covers.discard(other.path);
      await host.covers.discard('${temp.path}/covers/../secret.png');
      expect(other.existsSync(), isTrue);
      expect(await host.storage.gameCover('g-1', 'missing.png'), isNull);
      final foreign = File('${temp.path}/covers/-1.png')
        ..createSync(recursive: true);
      await host.covers.discard(foreign.path);
      expect(foreign.existsSync(), isTrue);
      expect(
        await host.covers.automatic(game(hint: 'does-not-exist.png'), null),
        isNull,
      );
    },
  );

  test('An in-flight request cannot overwrite manual art, removed items or a disabled source', () async {
    for (final action in [
      'manual',
      'default',
      'delete',
      'disable',
      'dispose',
    ]) {
      final pending = Completer<CoverArt?>();
      var calls = 0;
      final store = OchaStore(
        host,
        loadCover: (item, url) {
          calls++;
          return pending.future;
        },
      );
      final item = game();
      store.addContainer(item);
      final future = store.fillCover(item);
      await store.fillCover(item);
      expect(calls, 1);
      final file = File('${temp.path}/covers/100.png')
        ..createSync(recursive: true);
      switch (action) {
        case 'manual':
          store.changeCover(item, 'manual.png');
        case 'default':
          final draft = OchaContainer.fromJson(item.toJson())
            ..chosenCover = defaultCover;
          store.saveContainerSettings(draft, {});
        case 'delete':
          store.removeItems({item.id});
        case 'disable':
          store.setCoverApi(CoverApi.disabled);
        case 'dispose':
          store.dispose();
      }
      pending.complete((path: file.path, origin: CoverOrigin.online));
      await future;
      expect(item.coverPath, action == 'manual' ? 'manual.png' : null);
      expect(file.existsSync(), isFalse);
      if (action != 'dispose') store.dispose();
    }
  });

  test('Cover preferences, cached artwork and legacy manual choices survive restart', () async {
    SharedPreferences.setMockInitialValues({});
    final prefs = await SharedPreferences.getInstance();
    final first = OchaStore(host, preferences: prefs);
    addTearDown(first.dispose);
    expect(first.coverApi, CoverApi.portrait);
    first.setCoverApi(CoverApi.custom, url: api.toString());
    final item = game()
      ..automaticCover = (path: 'stored.png', origin: CoverOrigin.game);
    first.addContainer(item);
    first.changeCover(item, 'manual.png');
    final restored = OchaStore(host, preferences: prefs);
    addTearDown(restored.dispose);
    final saved = restored.allContainers.single;
    expect(saved.cover.origin, CoverOrigin.manual);
    expect(saved.coverPath, 'manual.png');
    expect(restored.coverApi.endpoint(restored.customCoverUrl), api);
    final draft = OchaContainer.fromJson(saved.toJson())..chosenCover = null;
    restored.saveContainerSettings(draft, {});
    expect(saved.cover.origin, CoverOrigin.game);
    expect(saved.coverPath, 'stored.png');
    final legacy = game().toJson()..['coverPath'] = 'previous.png';
    expect(OchaContainer.fromJson(legacy).cover.origin, CoverOrigin.manual);
    expect(
      () => restored.setCoverApi(
        CoverApi.custom,
        url: 'http://test.example/image',
      ),
      throwsFormatException,
    );
    expect(restored.customCoverUrl, api.toString());
    restored.setCoverApi(CoverApi.disabled);
    expect(restored.coverApi.endpoint(restored.customCoverUrl), isNull);
  });

  testWidgets(
    'Late artwork is reflected without dirtying the draft. Only saving changes the preference',
    (t) async {
      SharedPreferences.setMockInitialValues({});
      final prefs = await SharedPreferences.getInstance();
      final pending = Completer<CoverArt?>();
      final store = OchaStore(
        host,
        preferences: prefs,
        loadCover: (_, _) => pending.future,
      );
      addTearDown(store.dispose);
      final item = game();
      store.addContainer(item);
      final loading = store.fillCover(item);
      await t.pumpWidget(
        MaterialApp(
          home: Builder(
            builder: (context) => Scaffold(
              body: TextButton(
                onPressed: () => Navigator.push(
                  context,
                  MaterialPageRoute(
                    builder: (_) =>
                        ContainerSettingsScreen(store: store, item: item),
                  ),
                ),
                child: const Text('进入设置'),
              ),
            ),
          ),
        ),
      );
      Future<void> tap(String label) async {
        await t.tap(find.text(label));
        await t.pumpAndSettle();
      }

      await tap('进入设置');
      expect(find.text('默认封面'), findsOneWidget);
      pending.complete((path: 'assets/app_icon.png', origin: CoverOrigin.game));
      await loading;
      await t.pumpAndSettle();
      expect(find.text('游戏封面'), findsOneWidget);
      await t.binding.handlePopRoute();
      await t.pumpAndSettle();
      expect(find.text('保存更改？'), findsNothing);

      await tap('进入设置');
      await tap('封面来源');
      await tap('使用默认封面');
      await t.binding.handlePopRoute();
      await t.pumpAndSettle();
      await tap('放弃更改');
      expect(item.cover.origin, CoverOrigin.game);
      await tap('进入设置');
      await tap('封面来源');
      await tap('使用默认封面');
      await tap('保存');
      expect(item.cover, defaultCover);
      final restored = OchaStore(host, preferences: prefs);
      addTearDown(restored.dispose);
      expect(restored.allContainers.single.chosenCover, defaultCover);
      await tap('进入设置');
      await tap('封面来源');
      await tap('恢复自动封面');
      await tap('保存');
      expect(item.cover.origin, CoverOrigin.game);
    },
  );

  testWidgets('Missing thumbnails use the stable built-in illustration', (
    tester,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        home: ContainerCover(
          BootSceneTheme.matchaWave,
          id: 'g-1',
          coverPath: '${temp.path}/missing.png',
        ),
      ),
    );
    final finder = find.byType(Image);
    final image = tester.widget<Image>(finder);
    final fallback = image.errorBuilder!(
      tester.element(finder),
      const FileSystemException('Missing thumbnail'),
      null,
    );
    expect(fallback, isA<CustomPaint>());
    expect((fallback as CustomPaint).painter, isNotNull);
    expect(tester.takeException(), isNull);
  });
}
