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
      final opening = await session.open('', temp.path, plugin);
      final original = opening.panel!;
      addTearDown(() => session.send(const SessionEvent(NativeEvent.stop)));

      Future<NativeFrame> set(int action, int value, int revision) =>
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
      FrameText line(double x) => (
        centered: true,
        x: x,
        y: 18,
        size: 24,
        width: 500,
        color: 0xfe123456,
        text: 'Pipeline / 测试',
      );
      expect(changed.texts, [line(32)]);
      final panel = changed.panel!;
      expect(panel.revision, 2);
      expect(panel.actions, same(original.actions));
      expect(panel.pointerCodes, same(original.pointerCodes));
      expect(panel.items.first, same(original.items.first));
      expect(panel.items[2], isNot(same(original.items[2])));
      expect(panel.items.last.options, ['slow', 'fast']);
      final tick = await session.send(const SessionEvent(NativeEvent.frame));
      expect(tick.animating, isTrue);
      expect(tick.modal, isFalse);
      expect(tick.texts, isNull);
      expect(tick.fontChanged, isFalse);
      expect(tick.panel, isNull);
      expect(tick.notifications, isEmpty);
      final font = await set(104, 1, 2);
      expect(font.texts, isNull);
      expect(font.fontChanged, isTrue);
      expect(font.font, (
        file: 'fixture.font',
        offset: 0x100000001,
        length: 1024,
      ));
      final clear = await set(104, 0, 3);
      expect(clear.fontChanged, isTrue);
      expect(clear.font, isNull);
      await set(103, 8, 4);
      final moved = await session.send(
        const SessionEvent(NativeEvent.frame, x: .016),
      );
      expect(moved.texts, [line(16)]);
      expect(changed.texts!.single.x, 32.0);
      expect(panel.items[2].value, 4);
      expect((await set(103, 0, 5)).texts, isEmpty);
      Future<NativeFrame> button(int phase) => session.send(
        SessionEvent(
          NativeEvent.input,
          device: 1,
          action: 100,
          phase: phase,
          revision: 6,
        ),
      );
      expect((await button(3)).stale, isTrue);
      await button(1);
      final release = await button(3);
      expect(release.notifications, [
        (kind: 'message', value: 'released', engine: null),
      ]);
      expect((await button(2)).stale, isTrue);
      // Data from the first packet must outlive reuse of the native buffer.
      expect(changed.texts!.single.text, 'Pipeline / 测试');
    },
    skip: !Platform.isWindows,
  );
}
