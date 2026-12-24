import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/storage.dart';

// Header fixtures only. The Android smoke test runs a compiled Win32 program.
Uint8List pe({int machine = 0x14c, int flags = 0x102}) {
  final data = ByteData(512);
  void word(int offset, int value) =>
      data.setUint16(offset, value, Endian.little);
  word(0, 0x5a4d);
  word(60, 64);
  word(64, 0x4550);
  word(68, machine);
  word(70, 1);
  word(84, 224);
  word(86, flags);
  word(88, 0x10b);
  return data.buffer.asUint8List();
}

// Simulate the legacy Windows ZIP spelling of 非常屑 in both headers.
Uint8List legacyNames(Uint8List bytes) {
  final data = ByteData.sublistView(bytes);
  for (var i = 0; i + 46 <= bytes.length; i++) {
    if (bytes[i] != 0x50) continue;
    final signature = data.getUint32(i, Endian.little);
    final local = signature == 0x04034b50;
    if (!local && signature != 0x02014b50) continue;
    final flags = i + (local ? 6 : 8);
    bytes[flags + 1] &= ~8;
    final start = i + (local ? 30 : 46);
    final length = data.getUint16(i + (local ? 26 : 28), Endian.little);
    final name = utf8.decode(bytes.sublist(start, start + length));
    final pos = name.indexOf('XXXXXX');
    if (pos >= 0) {
      bytes.setAll(start + pos, [0xb7, 0xc7, 0xb3, 0xa3, 0xd0, 0xbc]);
    }
  }
  return bytes;
}

void main() {
  test('PvZ PC ZIP import, edition selection and missing runtime', () async {
    final root = Directory.systemTemp.createTempSync('ocha-pvz-');
    addTearDown(() {
      root.deleteSync(recursive: true);
    });
    final store = Storage(root.path, developerMode: true);
    expect(store.install('build/plugins/pvz-win.zip'), 'pvz');
    Future<Map<String, String>> check(
      Map<String, List<int>> files, {
      bool preview = true,
      bool legacy = false,
    }) async {
      final archive = zip.Archive();
      files.forEach((name, bytes) {
        archive.addFile(zip.ArchiveFile(name, bytes.length, bytes));
      });
      final encoded = Uint8List.fromList(zip.ZipEncoder().encode(archive));
      final file = File('${root.path}/pc.zip')
        ..writeAsBytesSync(legacy ? legacyNames(encoded) : encoded);
      final info = await store.inspect(file.path);
      if (preview) expect(info.engine?.id, 'pvz');
      final result = await store.importGame(info);
      expect(result['playable'], 'no');
      return result;
    }

    final pak = Uint8List(8192)
      ..setAll(0, [0x37, 0xbd, 0x37, 0x4d, 0xf7, 0xf7, 0xf7, 0xf7]);
    final original = await check({
      'Outer/Book/MAIN.PAK': pak,
      'Outer/Book/PlantsVsZombies.EXE': pe(),
      'Outer/Book/修改器.exe': pe(),
    });
    expect(original['engine_id'], 'pvz');
    expect(original['format'], '植物大战僵尸');
    expect(original['entry'], 'Outer/Book/PlantsVsZombies.EXE');
    expect(original['metadata'], 'Outer/Book/MAIN.PAK');
    expect(original['reason'], contains('FEX'));
    final oldZip = await check({
      'Outer/XXXXXX1.36.exe': pe(),
      'Outer/main.pak': pak,
    }, legacy: true);
    expect(oldZip['entry'], 'Outer/非常屑1.36.exe');
    expect(oldZip['format'], '植物大战僵尸屑版');
    final unflagged = await check({
      'éé/PlantsVsZombies.exe': pe(),
      'éé/main.pak': pak,
    }, legacy: true);
    expect(unflagged['entry'], 'éé/PlantsVsZombies.exe');

    final mod = await check({
      '游戏/PlantsVsZombies.exe': pe(),
      '游戏/植物大战僵尸屑版.exe': pe(),
      '游戏/Properties/Resources.xml': utf8.encode('<ResourceManifest/>'),
      '游戏/Properties/LawnStrings.txt': utf8.encode('[HELLO]'),
    });
    expect(mod['entry'], '游戏/植物大战僵尸屑版.exe');
    expect(mod['format'], '植物大战僵尸屑版');
    expect(mod['metadata'], '游戏/Properties/Resources.xml');
    expect(mod['reason'], contains('FEX'));
    expect(
      (await check({
        '屑版/PlantsVsZombies.exe': pe(),
        '屑版/main.pak': pak,
      }))['format'],
      '植物大战僵尸屑版',
    );
    for (final file in ['植物大战僵尸（屑版）.exe', 'PvZ-屑版重置v1.01.exe']) {
      final named = await check({'main.pak': pak, file: pe()});
      expect(named['format'], '植物大战僵尸屑版');
      expect(named['entry'], file);
    }
    for (final names in [
      ['非常屑1.3.exe', '非常屑1.36.exe'],
      ['非常屑1.36.exe', '非常屑1.3.exe'],
    ]) {
      final multi = await check({
        '屑版/main.pak': pak,
        '屑版/非常屑1.37.exe': pe(machine: 0x8664),
        '屑版/非常屑修改器2.0.exe': pe(),
        '屑版/PlantsVsZombies.exe': pe(),
        for (final name in names) '屑版/$name': pe(),
      });
      expect(multi['entry'], '屑版/非常屑1.36.exe');
      expect(multi['format'], '植物大战僵尸屑版');
    }

    for (final invalid in [
      pe(machine: 0x8664),
      pe(flags: 0x2002),
      pe().sublist(0, 200),
    ]) {
      expect(
        (await check({
          'PlantsVsZombies.exe': invalid,
          'main.pak': pak,
        }))['reason'],
        contains('32 位'),
      );
    }
    expect(
      (await check({
        'a/PlantsVsZombies.exe': pe(),
        'b/main.pak': pak,
      }))['reason'],
      contains('main.pak'),
    );
    expect(
      (await check({
        'PlantsVsZombies.exe': pe(),
        'main.pak': pak.sublist(0, 20),
      }))['reason'],
      contains('main.pak'),
    );
    expect(
      (await check({'Arcade.exe': pe()}, preview: false))['engine_id'],
      '',
    );
    expect(
      (await check({'main.pak': pak, 'setup.exe': pe()}))['engine_id'],
      '',
    );
    expect(
      (await check({'main.pak': Uint8List(4096)}, preview: false))['engine_id'],
      '',
    );
  });
}
