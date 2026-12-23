import 'dart:convert';
import 'dart:io';
import 'dart:isolate';
import 'dart:typed_data';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/storage.dart';

List<int> _le(int n) =>
    (ByteData(4)..setUint32(0, n, Endian.little)).buffer.asUint8List();

// Only enough sections for the importer's header check. Never run this as a VM program.
List<int> _ain({bool damage = false}) {
  final raw = [
    ...ascii.encode('VERS'),
    ..._le(6),
    ...ascii.encode('KEYC'),
    ..._le(0),
    ...ascii.encode('CODE'),
    ..._le(2),
    0,
    0,
    ...ascii.encode('FUNC'),
    ..._le(0),
  ];
  final deflated = zlib.encode(raw);
  if (damage) deflated.last ^= 1;
  return [
    ...ascii.encode('AI2'),
    0,
    ..._le(0),
    ..._le(raw.length),
    ..._le(deflated.length),
    ...deflated,
  ];
}

void main() {
  test('System 4 selects the configured script, validates AI2 and needs Android libraries', () async {
    final root = Directory.systemTemp.createTempSync('ocha-sys4-');
    final port = ReceivePort();
    addTearDown(() {
      port.close();
      root.deleteSync(recursive: true);
    });
    final store = Storage(root.path, developerMode: true);
    expect(store.install('build/plugins/system4-win.zip'), 'system4');
    Future<Map<String, String>> check(Map<String, List<int>> files) async {
      final z = zip.Archive();
      files.forEach((path, bytes) {
        z.addFile(zip.ArchiveFile(path, bytes.length, bytes));
      });
      final file = File('${root.path}/game.zip')
        ..writeAsBytesSync(zip.ZipEncoder().encode(z));
      final info = await store.inspect(file.path);
      expect(info.engine?.id, 'system4');
      final result = await store.importGame(info, port.sendPort);
      expect(result['engine_id'], 'system4');
      expect(result['playable'], 'no');
      return result;
    }

    List<int> ini(List<int> name) => [
      ...ascii.encode('; CodeName = "backup.ain"\r\nCodeName\t= "'),
      ...name,
      ...ascii.encode('.ain"\r\n'),
    ];
    final archive = [...ascii.encode('AFAH'), ...List.filled(40, 0)];
    for (final (name, bytes) in [
      ('兰斯', [0xc0, 0xbc, 0xcb, 0xb9]),
      ('ランス', [0x83, 0x89, 0x83, 0x93, 0x83, 0x58]),
      ('标题', utf8.encode('标题')),
    ]) {
      final result = await check({
        '目录/test/1.afa': archive,
        '目录/backup.ain': _ain(),
        '目录/AliceStart.ini': ini(bytes),
        '目录/$name.ain': _ain(),
      });
      expect(result['entry'], '目录/$name.ain');
      expect(result['metadata'], '目录/AliceStart.ini');
      expect(result['version'], '6');
      expect(result['reason'], contains('Android'));
    }
    expect((await check({'x.afa': archive}))['reason'], contains('AFA'));
    expect((await check({'x.ain': _ain(damage: true)}))['reason'], contains('损坏'));
    expect(
      (await check({
        'nested/AliceStart.ini': ini(ascii.encode('../game')),
        'game.ain': _ain(),
      }))['reason'],
      contains('CodeName'),
    );
    if (Platform.environment['OCHA_TEST_SYSTEM4_ZIP'] case final String path) {
      final result = await store.importGame(await store.inspect(path), port.sendPort);
      expect(result['metadata'], endsWith('AliceStart.ini'));
      expect(result['entry'], endsWith('.ain'));
      expect(result['entry'], isNot(endsWith('back.ain')));
      expect(result['version'], '6');
      expect(result['reason'], contains('Android'));
    }
  }, timeout: const Timeout(Duration(minutes: 4)));
}
