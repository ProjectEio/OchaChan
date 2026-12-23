import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/native.dart';

void main() {
  test(
    'Native callbacks deliver C11 frame deltas without a Dart worker',
    () async {
      final temp = Directory.systemTemp.createTempSync('ocha-frames-');
      addTearDown(() => temp.deleteSync(recursive: true));
      final plugin = '${temp.path}/pipeline.dll';
      final build = await Process.run('clang', [
        '-std=c11',
        '-O2',
        '-shared',
        '-I',
        'sdk/include',
        'tests/pipeline.c',
        '-o',
        plugin,
      ]);
      expect(build.exitCode, 0, reason: build.stderr.toString());
      Directory('${temp.path}/data').createSync();
      File('${temp.path}/data/a.arc').writeAsStringSync('data');
      File('${temp.path}/index.tsv').writeAsStringSync('4\ta.arc\n');
      File('${temp.path}/title.txt').writeAsStringSync('Example');
      final session = NativeSession();
      await session.open('', temp.path, plugin);
      addTearDown(() => session.send(const SessionEvent(NativeEvent.stop)));

      Future<Map<String, dynamic>> set(int action, int value, int revision) =>
          session.send(
            SessionEvent(
              NativeEvent.config,
              device: 1,
              action: action,
              value: value,
              revision: revision,
            ),
          );

      final changed = await set(103, 4, 1);
      expect(changed['texts'], [
        [1, 32.0, 18.0, 24.0, 500.0, 0xfe123456, 'Pipeline / 测试'],
      ]);
      expect(changed['panel']['items'].last['options'], ['slow', 'fast']);
      expect(await session.send(const SessionEvent(NativeEvent.frame)), {
        'animating': true,
        'modal': false,
      });
      final font = await set(104, 1, 2);
      expect(font.containsKey('texts'), isFalse);
      expect(font['font'], {
        'file': 'fixture.font',
        'offset': 0x100000001,
        'length': 1024,
      });
      final clear = await set(104, 0, 3);
      expect(clear.containsKey('font'), isTrue);
      expect(clear['font'], isNull);
      await set(103, 8, 4);
      final moved = await session.send(
        const SessionEvent(NativeEvent.frame, x: .016),
      );
      expect(moved['texts'], [
        [1, 16.0, 18.0, 24.0, 500.0, 0xfe123456, 'Pipeline / 测试'],
      ]);
      expect(changed['texts'].single[1], 32.0);
      expect(changed['panel']['items'][2]['value'], 4);
      expect((await set(103, 0, 5))['texts'], isEmpty);
      Future<Map<String, dynamic>> button(int phase) => session.send(
        SessionEvent(
          NativeEvent.input,
          device: 1,
          action: 100,
          phase: phase,
          revision: 6,
        ),
      );
      expect((await button(3))['stale'], isTrue);
      await button(1);
      final release = await button(3);
      expect(release['notifications'], [
        ['message', 'released'],
      ]);
      expect((await button(2))['stale'], isTrue);
      // Data from the first packet must outlive reuse of the native buffer.
      expect(changed['texts'].single.last, 'Pipeline / 测试');
    },
    skip: !Platform.isWindows,
  );
}
