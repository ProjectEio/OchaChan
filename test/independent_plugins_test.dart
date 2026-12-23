import 'dart:io';
import 'dart:isolate';

import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/storage.dart';

void main() {
  const fixtures = 'build/engine-fixtures';
  test('Each engine works as the only installed plugin', () {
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
      final row = store.catalog().single;
      expect(row[0], 'engines', reason: id);
      expect(row[1], id);
      final folder = Directory('${store.plugins}/$id');
      final libraries = folder
          .listSync(recursive: true)
          .whereType<File>()
          .where((f) => f.path.endsWith('.dll') || f.path.endsWith('.so'));
      expect(libraries.single.uri.pathSegments.last, '$id.dll');
      if (modules.contains(id)) {
        for (final kind in ['valid', 'negative']) {
          final info = store.inspect('$fixtures/$id-$kind.zip');
          expect(info['engineIds'], [id], reason: id);
          final result = store.importGame(info, port.sendPort);
          expect(
            result['engine_id'],
            kind == 'valid' ? id : '',
            reason: '$id $kind',
          );
        }
      }
      store.remove(id);
      expect(store.catalog(), isEmpty);
      expect(folder.existsSync(), isFalse);
    }
  }, timeout: const Timeout(Duration(minutes: 3)));

  test('Removing a script engine leaves the other interpreter installed', () {
    final temp = Directory.systemTemp.createTempSync('ocha-two-');
    final port = ReceivePort();
    addTearDown(() {
      port.close();
      temp.deleteSync(recursive: true);
    });
    final store = Storage(temp.path, developerMode: true);
    String? importSample(String id) => store.importGame(
      store.inspect('$fixtures/$id-valid.zip'),
      port.sendPort,
    )['engine_id'];

    // These projects use the same first.ks path but different project markers.
    store.install('build/plugins/tyrano-win.zip');
    expect(importSample('kirikiri'), '');
    expect(importSample('tyrano'), 'tyrano');
    store.install('build/plugins/kirikiri-win.zip');
    expect(importSample('kirikiri'), 'kirikiri');
    store.remove('tyrano');
    expect(importSample('tyrano'), '');
    expect(importSample('kirikiri'), 'kirikiri');
    expect(store.catalog().single[1], 'kirikiri');
    store.remove('kirikiri');
    for (final (a, b) in [
      ('electron', 'nwjs'),
      ('source', 'goldsrc'),
      ('bink', 'smacker'),
      ('nscripter', 'onscripter'),
      ('ai5win', 'ai6win'),
    ]) {
      store.install('build/plugins/$a-win.zip');
      expect(importSample(b), '', reason: '$a claimed $b');
      store.remove(a);
      store.install('build/plugins/$b-win.zip');
      expect(importSample(a), '', reason: '$b claimed $a');
      store.remove(b);
    }
  });
}
