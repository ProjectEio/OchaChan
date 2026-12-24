import 'dart:io';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/manifest.dart';
import 'package:ocha_engine/core/storage.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/core/trust.dart';

import 'support/test_engine.dart';

void main() {
  test(
    'Engines keep separate plugin catalogs, picker results and covers',
    () async {
      final first = TestEngine(
        developerMode: true,
        select: (_) async => 'build/plugins/ink-win.zip',
      );
      final second = TestEngine(select: (_) async => null);
      final store = OchaStore(first);
      addTearDown(store.dispose);
      expect(await second.install(), isNull);
      expect(await first.install(), 'ink');
      await store.reloadPlugins(installed: 'ink');
      expect(store.available.single.id, 'ink');
      expect(await second.plugins(), isEmpty);
      await store.setDeveloperMode(false);
      expect(store.available, isEmpty);
      await store.setDeveloperMode(true);
      expect(store.available.single.id, 'ink');
      expect(second.storage.developerMode, isFalse);

      final cover = File('${first.storage.base}/covers/1.png')
        ..createSync(recursive: true);
      await second.covers.discard(cover.path);
      expect(cover.existsSync(), isTrue);
      await first.covers.discard(cover.path);
      expect(cover.existsSync(), isFalse);
    },
  );

  test('Only first installation enables a plugin automatically', () async {
    final root = Directory.systemTemp.createTempSync('ocha-enabled-');
    addTearDown(() => root.deleteSync(recursive: true));
    final engine = Engine(root, developerMode: true);
    final store = OchaStore(engine);
    addTearDown(store.dispose);
    final id = engine.storage.install('build/plugins/ink-win.zip');
    await store.reloadPlugins(installed: id);
    final plugin = store.available.single;
    expect(store.enabled(plugin), isTrue);
    store.setPlugin(plugin, false);
    await store.reloadPlugins(installed: id);
    expect(store.enabled(store.available.single), isFalse);
    await store.uninstallPlugin(id);
    expect(store.available, isEmpty);
    engine.storage.install('build/plugins/ink-win.zip');
    await store.reloadPlugins(installed: id);
    expect(store.enabled(store.available.single), isTrue);
  });

  test('Reject ambiguous manifests before changing the active catalog', () async {
    final root = Directory.systemTemp.createTempSync('ocha-manifests-');
    addTearDown(() => root.deleteSync(recursive: true));
    final store = Storage(root.path, developerMode: true);
    store.install('build/plugins/ink-win.zip');
    final bad = File('${root.path}/bad.zip');
    for (final line in [
      'id=ink',
      'abi=5',
      ' entry=file.dll',
      'path=C:/demo.dll',
      'path=',
      'no separator',
    ]) {
      final archive = zip.Archive()
        ..addFile(
          zip.ArchiveFile.string(
            'ocha.ini',
            'id=demo\nabi=$pluginAbi\nname=Demo\nversion=1\nkind=engine\nentry=demo.dll\n$line\n',
          ),
        );
      bad.writeAsBytesSync(zip.ZipEncoder().encode(archive));
      expect(
        () => store.install(bad.path),
        throwsFormatException,
        reason: line,
      );
      expect(store.active.readAsStringSync(), 'ink');
    }
    final broken = File('${store.plugins}/demo/ocha.ini')
      ..createSync(recursive: true)
      ..writeAsStringSync('id=demo\nabi=5\nabi=$pluginAbi\nsingleFiles=demo\n');
    store.active.writeAsStringSync('demo\n../demo\nink\nink');
    expect((await store.catalog()).single.id, 'ink');
    expect(await store.importExtensions(), isNot(contains('demo')));
    expect(broken.existsSync(), isTrue);
  });

  test('Recheck installed files between preview, import and launch', () async {
    final root = Directory.systemTemp.createTempSync('ocha-check-');
    addTearDown(() => root.deleteSync(recursive: true));
    final store = Storage(root.path, developerMode: true);
    store.install('build/plugins/ink-win.zip');
    final story = File('${root.path}/story.ink')
      ..writeAsStringSync('Hello\n-> END\n');
    final preview = await store.inspect(story.path);
    expect(preview.engineIds, ['ink']);
    expect(await store.sessionPlugins(['ink']), 'ink');
    final receipt = File('${store.plugins}/ink/${PackageProof.receipt}')
      ..writeAsStringSync('invalid');
    expect(await store.catalog(), isEmpty);
    expect(await store.importExtensions(), isNot(contains('ink')));
    await expectLater(store.sessionPlugins(['ink']), throwsFormatException);
    await expectLater(store.importGame(preview), throwsFormatException);
    expect(Directory('${root.path}/library').existsSync(), isFalse);
    receipt.deleteSync();
    expect(await store.sessionPlugins(['ink']), 'ink');
    expect(await Storage(root.path).catalog(), isEmpty);
  });

  test('Copied and linked libraries both survive a catalog reload', () async {
    final root = Directory.systemTemp.createTempSync('ocha-binary-');
    addTearDown(() => root.deleteSync(recursive: true));
    final archive = zip.ZipDecoder().decodeBytes(
      File('build/plugins/ink-win.zip').readAsBytesSync(),
    );
    final library = File('${root.path}/ink.dll')
      ..writeAsBytesSync(archive.findFile('ink.dll')!.content);
    for (final direct in [true, false]) {
      final store = Storage('${root.path}/$direct', developerMode: true);
      expect(store.install(library.path, direct: direct), 'ink');
      if (!direct) library.deleteSync();
      final row = (await Storage(
        store.base,
        developerMode: true,
      ).catalog()).single;
      expect(row.id, 'ink');
      expect(
        row.path,
        direct ? library.resolveSymbolicLinksSync() : endsWith('/module.dll'),
      );
    }
  });

  test(
    'Upgrade an incompatible plugin without losing the catalog or saves',
    () async {
      final root = Directory.systemTemp.createTempSync('ocha-upgrade-');
      addTearDown(() => root.deleteSync(recursive: true));
      final store = Storage(root.path, developerMode: true);
      const plugin = 'build/plugins/system4-win.zip';
      final save = File('${store.game('g-10')}/system4/920.asd')
        ..createSync(recursive: true)
        ..writeAsStringSync('keep');
      File oldPlugin(String id) {
        final file = File('${store.plugins}/$id/ocha.ini')
          ..createSync(recursive: true)
          ..writeAsStringSync('id=$id\nabi=5\nentry=$id.dll\n');
        return file;
      }

      final old = oldPlugin('system4');
      final other = oldPlugin('other');
      const order = 'other\nsystem4';
      store.active.writeAsStringSync(order);
      expect(await store.catalog(), isEmpty);

      // Force a native load failure after the old directory has been moved.
      final broken = zip.Archive()
        ..addFile(
          zip.ArchiveFile.string(
            'ocha.ini',
            'id=system4\nabi=$pluginAbi\nkind=engine\nname=test\n'
                'version=1\nentry=system4.dll\n',
          ),
        )
        ..addFile(zip.ArchiveFile.string('system4.dll', 'invalid'));
      final bad = File('${root.path}/bad.zip')
        ..writeAsBytesSync(zip.ZipEncoder().encode(broken));
      expect(() => store.install(bad.path), throwsStateError);
      expect(old.readAsStringSync(), contains('abi=5'));
      expect(store.active.readAsStringSync(), order);

      expect(store.install(plugin), 'system4');
      expect((await store.catalog()).single.id, 'system4');
      expect(() => store.install(plugin), throwsFormatException);
      expect(store.active.readAsStringSync(), order);
      expect(other.readAsStringSync(), contains('abi=5'));
      expect(save.readAsStringSync(), 'keep');
    },
  );
}
