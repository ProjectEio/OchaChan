import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/storage.dart';

void main() {
  late Directory temp;
  late Storage storage;

  setUp(() {
    temp = Directory.systemTemp.createTempSync('ocha-storage-');
    storage = Storage(temp.path, developerMode: true);
  });

  tearDown(() => temp.deleteSync(recursive: true));

  test('scans container files and removes selected entries safely', () async {
    final root = Directory(storage.game('g-abcd'))..createSync(recursive: true);
    Directory('${root.path}/data/save').createSync(recursive: true);
    File('${root.path}/data/save/state.bin').writeAsBytesSync([1, 2, 3, 4]);
    File('${root.path}/title.txt').writeAsStringSync('Example');

    final snapshot = await storage.inspectContainer('g-abcd');
    expect(snapshot.files, 2);
    expect(snapshot.directories, 2);
    expect(snapshot.bytes, 11);
    expect(
      snapshot.entries.map((entry) => entry.path),
      contains('data/save/state.bin'),
    );

    await storage.deleteContainerEntry('g-abcd', 'data/save/state.bin');
    expect(File('${root.path}/data/save/state.bin').existsSync(), isFalse);
    await storage.deleteContainerEntry('g-abcd', 'data/save');
    expect(Directory('${root.path}/data/save').existsSync(), isFalse);
  });

  test('rejects traversal and skips links', () async {
    final root = Directory(storage.game('g-abcd'))..createSync(recursive: true);
    File('${root.path}/inside.txt').writeAsStringSync('inside');
    final outside = File('${temp.path}/outside.txt')
      ..writeAsStringSync('outside');
    try {
      Link('${root.path}/escape').createSync(outside.path);
    } on FileSystemException {
      // Windows may disable symlink creation for an unprivileged test user.
    }

    final snapshot = await storage.inspectContainer('g-abcd');
    expect(
      snapshot.entries.map((entry) => entry.path),
      isNot(contains('escape')),
    );
    expect(
      () => storage.deleteContainerEntry('g-abcd', '../outside.txt'),
      throwsFormatException,
    );
    expect(outside.readAsStringSync(), 'outside');
  });

  test('engine scans storage in its worker isolate', () async {
    final root = Directory(storage.game('g-abcd'))..createSync(recursive: true);
    File('${root.path}/data.bin').writeAsBytesSync([1, 2]);

    final snapshot = await Engine(
      temp,
      developerMode: true,
    ).inspectContainerStorage('g-abcd');
    expect(snapshot.bytes, 2);
    expect(snapshot.entries.single.path, 'data.bin');
  });
}
