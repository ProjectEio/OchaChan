import 'dart:convert';
import 'dart:io';
import 'dart:isolate';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/storage.dart';

void main() {
  test('Install the complete Windows pack and select engines after extraction', () async {
    final temp = Directory.systemTemp.createTempSync('ocha-catalog-');
    final port = ReceivePort();
    addTearDown(() {
      port.close();
      temp.deleteSync(recursive: true);
    });
    final store = Storage(temp.path, developerMode: true);
    const samples = 'build/engine-fixtures';
    final modules = File('$samples/plugins.txt').readAsLinesSync()..sort();
    expect(modules.toSet().length, greaterThanOrEqualTo(40));
    final expected = ['unity', 'majiro', ...modules];
    final ids = [
      for (final id in expected) store.install('build/plugins/$id-win.zip'),
    ];
    expect(ids, orderedEquals(expected));
    expect((await store.catalog()).map((row) => row[1]), orderedEquals(ids));
    const stories = {
      'webgal',
      'renpy',
      'kirikiri',
      'tyrano',
      'onscripter',
      'nscripter',
      'vnds',
      'suika2',
      'lightvn',
      'twine',
      'ink',
      'naninovel',
      'narrat',
      'tuesdayjs',
      'monogatari',
      'vnmaker',
    };
    for (final id in modules) {
      final valid = await store.importGame(
        await store.inspect('$samples/$id-valid.zip'),
        port.sendPort,
      );
      expect(valid['engine_id'], id, reason: '$id positive');
      expect(
        valid['playable'],
        stories.contains(id) ? 'yes' : 'no',
        reason: id,
      );
      final negative = await store.importGame(
        await store.inspect('$samples/$id-negative.zip'),
        port.sendPort,
      );
      expect(negative['engine_id'], '', reason: '$id false positive');
    }
    print(
      'Verified ${modules.length} positive and ${modules.length} negative ZIP imports',
    );
    final playable = File('$samples/playable.tsv').readAsLinesSync();
    expect(playable, isNotEmpty);
    for (final row in playable) {
      final [id, name] = row.split('\t');
      final result = await store.importGame(
        await store.inspect('$samples/$name'),
        port.sendPort,
      );
      expect(result['engine_id'], id, reason: name);
      expect(result['playable'], 'yes', reason: name);
    }
    print('Verified ${playable.length} playable ZIP imports');
    final source = File('${temp.path}/book.zip');
    Future<Map<String, String>> check(Map<String, List<int>> files) async {
      final archive = zip.Archive();
      files.forEach((name, data) {
        archive.addFile(zip.ArchiveFile(name, data.length, data));
      });
      source.writeAsBytesSync(zip.ZipEncoder().encode(archive));
      return store.importGame(await store.inspect(source.path), port.sendPort);
    }

    final mixed = await check({
      'Book/Game_Data/globalgamemanagers': [0, 1, 2, 3],
      'Book/sample.arc': [
        ...ascii.encode('BURIKO ARC20'),
        ...List.filled(32, 0),
      ],
      'Book/game/script.rpy': utf8.encode(
        'label start:\n    "hello"\n    return\n',
      ),
    });
    // An accepted Unity project owns the result even without a runnable scene.
    expect(mixed['engine_id'], 'unity');
    expect(mixed['playable'], 'no');
    expect(mixed['reason'], isNotEmpty);
    final story = await store.importGame(
      await store.inspect(source.path, engines: ['renpy']),
      port.sendPort,
    );
    expect(story['engine_id'], 'renpy');
    expect(story['playable'], 'yes');
    final packaged = await check({
      'Book/data.xp3': [
        88,
        80,
        51,
        13,
        10,
        32,
        10,
        26,
        139,
        103,
        1,
        ...List.filled(24, 0),
      ],
    });
    expect(packaged['engine_id'], 'kirikiri');
    expect(packaged['playable'], 'no');
    final unsupported = await check({
      'Book/config.json': utf8.encode('{"name":"demo"}'),
      'Book/data.arc': List.filled(48, 0),
      'Book/script.rpy': utf8.encode('readme'),
    });
    expect(unsupported['engine_id'], '');
    if (Platform.environment['OCHA_TEST_PROJECTS'] case final String folder) {
      final cases = File('$folder/cases.tsv').readAsLinesSync();
      for (final row in cases) {
        final [name, id] = row.split('\t');
        final preview = await store.inspect('$folder/$name.zip');
        final report = await store.importGame(preview, port.sendPort);
        final engine = switch (name.split('-').first) {
          'gm' => 'gamemaker',
          'cocos' => 'cocos2d',
          'defold' => 'defold',
          _ => throw StateError(name),
        };
        expect(report['engine_id'], engine, reason: name);
        expect(report['playable'], id == '-' ? 'no' : 'yes', reason: name);
        if (id == '-') {
          expect(report['reason'], isNotEmpty, reason: name);
        } else {
          expect(report['runtime'], isNot('Android WebView'), reason: name);
        }
      }
      print('Verified ${cases.length} original project and malformed ZIP imports');
    }
    if (Platform.environment['OCHA_TEST_BITSY_DIR'] case final String folder) {
      for (final name in [
        'DialogExperimentBitsy',
        'HikingTripBitsy',
        'the-king-is-back',
      ]) {
        final path = '$folder/$name.zip';
        final report = await store.importGame(await store.inspect(path), port.sendPort);
        expect(report['engine_id'], 'bitsy', reason: name);
        expect(report['playable'], 'yes', reason: name);
        expect(report['runtime'], 'Bitsy', reason: name);
        final world = zip.ZipDecoder()
            .decodeBytes(File(path).readAsBytesSync())
            .findFile('world.bitsy')!;
        final text = await check({'game/$name.txt': world.content as List<int>});
        expect(text['engine_id'], 'bitsy', reason: name);
        expect(text['playable'], 'yes', reason: name);
      }
      print('Verified 3 native Bitsy ZIPs and 3 text exports');
    }
    if (Platform.environment['OCHA_TEST_MAJIRO_ZIP'] case final String path) {
      final preview = await store.inspect(path);
      final report = await store.importGame(preview, port.sendPort);
      expect(report['engine_id'], 'majiro');
      expect(report['playable'], 'yes');
    }
  }, timeout: const Timeout(Duration(minutes: 5)));
}
