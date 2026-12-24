import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/storage.dart';

void main() {
  test('Direct game import preserves original files and compound extensions', () async {
    final tmp = Directory.systemTemp.createTempSync('ocha-files-');
    addTearDown(() => tmp.deleteSync(recursive: true));
    final storage = Storage(tmp.path, developerMode: true);
    const plugins = [
      'pico8',
      'tic80',
      'love2d',
      'godot',
      'gbstudio',
      'bitsy',
      'flash',
      'bink',
      'smacker',
      'criware',
    ];
    for (final id in plugins) {
      storage.install('build/plugins/$id-win.zip');
    }
    const extensions = [
      'p8.png',
      'p8',
      'tic',
      'lutro',
      'love',
      'pck',
      'gb',
      'bitsy',
      'swf',
      'bik',
      'smk',
      'adx',
      'hca',
      'usm',
    ];
    expect(await storage.importExtensions(), containsAll(extensions));
    for (final ext in extensions) {
      final name = '原版游戏.${ext.toUpperCase()}';
      final source = File(tmp.path + '/$name');
      final data = Uint8List(ext == 'pck' ? (2 << 20) + 33 : 123);
      data.last = 53;
      if (ext == 'p8') {
        final header =
            'pico-8 cartridge // example\nversion 33\n__lua__\nfunction _draw() cls() end\n';
        data.setAll(0, header.codeUnits);
      }
      source.writeAsBytesSync(data);
      final info = await storage.inspect(source.path);
      expect(info.name, '原版游戏');
      expect(info.totalBytes, data.length);
      expect(info.fileCount, 1);
      final report = await storage.importGame(info);
      if (ext == 'p8') expect(report['engine_id'], 'pico8');
      final game = storage.game(report['id']!);
      final stored = File('$game/data/$name').readAsBytesSync();
      expect(stored.length, data.length);
      expect(stored.last, 53);
      expect(
        File('$game/index.tsv').readAsStringSync(),
        data.length.toString() + '\t$name\n',
      );
    }
    final archive = zip.Archive()
      ..addFile(zip.ArchiveFile.string('info.txt', 'game'));
    final zipped = File('${tmp.path}/Game.ZIP')
      ..writeAsBytesSync(zip.ZipEncoder().encode(archive));
    final preview = await storage.inspect(zipped.path);
    expect(preview.name, 'Game');
    expect(preview.totalBytes, 4);
    final empty = File('${tmp.path}/empty.tic')..createSync();
    await expectLater(storage.inspect(empty.path), throwsFormatException);
  });
  test('Standalone story files use the enabled plugin declarations', () async {
    final tmp = Directory.systemTemp.createTempSync('ocha-scenarios-');
    addTearDown(() => tmp.deleteSync(recursive: true));
    final base = tmp.path;
    final storage = Storage(base, developerMode: true);
    const examples = {
      'ink': ('ink', '-> hall\n=== hall ===\nHello\n-> END\n'),
      'rpy': ('renpy', 'label start:\n    "Hello"\n    return\n'),
      'nani': ('naninovel', 'Kei: Hello\n@stop\n'),
      'narrat': ('narrat', 'main:\n  "Hello"\n  "Goodbye"\n'),
    };
    for (final ext in examples.keys) {
      final (id, script) = examples[ext]!;
      expect(await storage.importExtensions(), isNot(contains(ext)));
      storage.install('build/plugins/$id-win.zip');
      expect(await storage.importExtensions(), contains(ext));
      final name = 'First.$ext';
      final original = File('$base/$name')..writeAsStringSync(script);
      final info = await storage.inspect(original.path);
      expect(info.name, 'First');
      final result = await storage.importGame(info);
      expect(result['engine_id'], id);
      expect(result['playable'], 'yes', reason: result['reason']);
      final dir = storage.game(result['id']!);
      expect(File('$dir/data/$name').readAsStringSync(), script);
    }
  });

  test('Plugin-declared original files and ZIP project containers', () async {
    final tmp = Directory.systemTemp.createTempSync('ocha-extensions-');
    addTearDown(() => tmp.deleteSync(recursive: true));
    final storage = Storage(tmp.path, developerMode: true);
    expect(await storage.importExtensions(), isNot(contains('py')));
    for (final id in ['pygame', 'construct']) {
      storage.install('build/plugins/$id-win.zip');
    }
    expect(await storage.importExtensions(), contains('py'));
    final script = File(tmp.path + '/One.PY')
      ..writeAsStringSync('''
import pygame
pygame.init()
screen = pygame.display.set_mode((200,100))
x = 10
while True:
    keys = pygame.key.get_pressed()
    x += keys[pygame.K_RIGHT]
    screen.fill("black")
    pygame.draw.rect(screen, (255, 0, 0), (x, 10, 4, 4))
    pygame.display.flip()
''');
    final info = await storage.inspect(script.path);
    expect(info.name, 'One');
    final game = await storage.importGame(info);
    expect(game['engine_id'], 'pygame');
    expect(game['entry'], 'One.PY');
    expect(game['playable'], 'yes', reason: game['reason']);
    final project = zip.Archive();
    void add(String name, String text) {
      final bytes = utf8.encode(text);
      project.addFile(zip.ArchiveFile(name, bytes.length, bytes));
    }

    add(
      'project.c3proj',
      '{"projectFormatVersion":1,"runtime":"c3","firstLayout":"Play"}',
    );
    add('objectTypes/Value.json', '{"name":"Value","plugin-id":"Text"}');
    add('layouts/Play.json', '''{"width":160,"height":90,"eventSheet":"Keys",
      "layers":[{"instances":[{"type":"Value","properties":{"text":"0"},
      "world":{"width":100,"height":30}}]}]}''');
    add(
      'eventSheets/Keys.json',
      '''{"events":[{"eventType":"block",
      "conditions":[{"id":"on-key-pressed","objectClass":"Keyboard","parameters":{"key":32}}],
      "actions":[{"id":"set-text","objectClass":"Value","parameters":{"text":"1"}}]}]}''',
    );
    final file = File(tmp.path + '/Two.c3p')
      ..writeAsBytesSync(zip.ZipEncoder().encode(project));
    final preview = await storage.inspect(file.path);
    expect(preview.name, 'Two.c3p');
    expect(preview.fileCount, 4);
    final report = await storage.importGame(preview);
    expect(report['engine_id'], 'construct');
    expect(report['entry'], 'project.c3proj');
    expect(report['playable'], 'yes', reason: report['reason']);
  });
}
