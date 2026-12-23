import 'dart:io';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/manifest.dart';
import 'package:ocha_engine/core/storage.dart';

void main() {
  test('Reject ambiguous manifests before changing the active catalog', () async {
    final root = Directory.systemTemp.createTempSync('ocha-manifests-');
    addTearDown(() => root.deleteSync(recursive: true));
    final store = Storage(root.path, developerMode: true);
    store.install('build/plugins/ink-win.zip');
    final bad = File('${root.path}/bad.zip');
    for (final line in ['id=ink', 'abi=5', ' entry=file.dll', 'no separator']) {
      final archive = zip.Archive()
        ..addFile(zip.ArchiveFile.string(
          'ocha.ini',
          'id=demo\nabi=$pluginAbi\nentry=demo.dll\n$line\n',
        ));
      bad.writeAsBytesSync(zip.ZipEncoder().encode(archive));
      expect(() => store.install(bad.path), throwsFormatException, reason: line);
      expect(store.active.readAsStringSync(), 'ink');
    }
    final broken = File('${store.plugins}/demo/ocha.ini')
      ..createSync(recursive: true)
      ..writeAsStringSync('id=demo\nabi=5\nabi=$pluginAbi\nsingleFiles=demo\n');
    store.active.writeAsStringSync('demo\nink');
    expect((await store.catalog()).single[1], 'ink');
    expect(store.importExtensions, isNot(contains('demo')));
    expect(broken.existsSync(), isTrue);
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
      final row = (await Storage(store.base, developerMode: true).catalog()).single;
      expect(row[1], 'ink');
      expect(
        row[5],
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
      expect((await store.catalog()).single[1], 'system4');
      expect(() => store.install(plugin), throwsFormatException);
      expect(store.active.readAsStringSync(), order);
      expect(other.readAsStringSync(), contains('abi=5'));
      expect(save.readAsStringSync(), 'keep');
    },
  );
}
