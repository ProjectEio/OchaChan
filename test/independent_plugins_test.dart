import 'dart:io';
import 'dart:isolate';

import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/storage.dart';

void main() {
  const fixtures = 'build/engine-fixtures';
  test('Each engine works as the only installed plugin', () async {
    final modules = File('$fixtures/plugins.txt').readAsLinesSync();
    expect(modules.toSet().length, greaterThanOrEqualTo(40));
    final ids = ['majiro', 'unity', ...modules];
    expect(ids.toSet(), hasLength(ids.length));
    final temp = Directory.systemTemp.createTempSync('ocha-single-');
    final port = ReceivePort();
    addTearDown(() {
      port.close();
      temp.deleteSync(recursive: true);
    });
    for (final id in ids) {
      final store = Storage('${temp.path}/$id', developerMode: true);
      expect(store.install('build/plugins/$id-win.zip'), id);
      final row = (await store.catalog()).single;
      expect(row[0], 'engines', reason: id);
      expect(row[1], id);
      final folder = Directory('${store.plugins}/$id');
      final libraries = folder
          .listSync(recursive: true)
          .whereType<File>()
          .where((f) => f.path.endsWith('.dll') || f.path.endsWith('.so'));
      // The local video decoder is a private library. Only the manifest's
      // entry may register an engine, and removal must delete both files.
      expect(
        libraries.map((file) => file.uri.pathSegments.last),
        unorderedEquals(['$id.dll', if (id == 'majiro') 'majiro_media.dll']),
        reason: id,
      );
      expect(
        File('${folder.path}/ocha.ini').readAsLinesSync(),
        contains('entry=$id.dll'),
      );
      if (modules.contains(id)) {
        for (final kind in ['valid', 'negative']) {
          final info = await store.inspect('$fixtures/$id-$kind.zip');
          expect(info.engineIds, [id], reason: id);
          final result = await store.importGame(info, port.sendPort);
          expect(
            result['engine_id'],
            kind == 'valid' ? id : '',
            reason: '$id $kind',
          );
        }
      }
      store.remove(id);
      expect(await store.catalog(), isEmpty);
      expect(folder.existsSync(), isFalse);
    }
  }, timeout: const Timeout(Duration(minutes: 3)));

  test('Removing a script engine leaves the other interpreter installed', () async {
    final temp = Directory.systemTemp.createTempSync('ocha-two-');
    final port = ReceivePort();
    addTearDown(() {
      port.close();
      temp.deleteSync(recursive: true);
    });
    final store = Storage(temp.path, developerMode: true);
    Future<String?> importSample(String id) async => (await store.importGame(
      await store.inspect('$fixtures/$id-valid.zip'),
      port.sendPort,
    ))['engine_id'];

    // These projects use the same first.ks path but different project markers.
    store.install('build/plugins/tyrano-win.zip');
    expect(await importSample('kirikiri'), '');
    expect(await importSample('tyrano'), 'tyrano');
    store.install('build/plugins/kirikiri-win.zip');
    expect(await importSample('kirikiri'), 'kirikiri');
    store.remove('tyrano');
    expect(await importSample('tyrano'), '');
    expect(await importSample('kirikiri'), 'kirikiri');
    expect((await store.catalog()).single[1], 'kirikiri');
    store.remove('kirikiri');
    for (final (a, b) in [
      ('electron', 'nwjs'),
      ('source', 'goldsrc'),
      ('bink', 'smacker'),
      ('nscripter', 'onscripter'),
      ('ai5win', 'ai6win'),
    ]) {
      store.install('build/plugins/$a-win.zip');
      expect(await importSample(b), '', reason: '$a claimed $b');
      store.remove(a);
      store.install('build/plugins/$b-win.zip');
      expect(await importSample(a), '', reason: '$b claimed $a');
      store.remove(b);
    }
  });
}
