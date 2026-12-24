import 'dart:async';
import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/native.dart';
import 'package:ocha_engine/widgets/game_canvas.dart';

void main() {
  if (!Platform.isWindows) return;
  late Directory temp;
  late Engine engine;
  late String plugin, game;
  setUpAll(() async {
    temp = Directory.systemTemp.createTempSync('ocha-clock-');
    plugin = '${temp.path}/clock.dll';
    final build = await Process.run('clang', [
      '-std=c11',
      '-Wall',
      '-Wextra',
      '-Werror',
      '-O2',
      '-shared',
      '-I',
      'sdk/include',
      'tests/session_clock.c',
      '-o',
      plugin,
    ]);
    expect(build.exitCode, 0, reason: build.stderr.toString());
    engine = Engine(temp, developerMode: true);
    game = engine.storage.game('g-1');
    Directory('$game/data').createSync(recursive: true);
    File('$game/data/a.arc').writeAsStringSync('data');
    File('$game/index.tsv').writeAsStringSync('4\ta.arc\n');
    File('$game/title.txt').writeAsStringSync('Clock');
  });
  tearDownAll(() => temp.deleteSync(recursive: true));

  test(
    'Launch-only sessions do not start a clock or publish empty UI',
    () async {
      final player = '${temp.path}/player.dll';
      final build = await Process.run('clang', [
        '-std=c11',
        '-O2',
        '-shared',
        '-I',
        'sdk/include',
        '-DOCHA_TEST_START_ONLY',
        'tests/player_request.c',
        '-o',
        player,
      ]);
      expect(build.exitCode, 0, reason: build.stderr.toString());
      final root = engine.storage.game('g-2');
      Directory('$root/data').createSync(recursive: true);
      File('$root/data/a.probe').writeAsStringSync('data');
      File('$root/index.tsv').writeAsStringSync('4\ta.probe\n');
      File('$root/title.txt').writeAsStringSync('Launcher');
      final session = NativeSession();
      final opening = await session.open('', root, player);
      try {
        expect(opening.panel, isNull);
        expect(opening.notifications, [
          (kind: 'open_player', value: 'a.probe', engine: 'test_player'),
        ]);
        expect(session.handles(NativeEvent.frame), isFalse);
        final errors = <String>[];
        session.drive((_) async => fail('unexpected update'), errors.add);
        session.post(const SessionEvent(NativeEvent.pause));
        session.post(const SessionEvent(NativeEvent.resume));
        session.post(const SessionEvent(NativeEvent.back, device: 4, phase: 2));
        expect(errors, isEmpty);
      } finally {
        await session.send(const SessionEvent(NativeEvent.stop));
      }
      await expectLater(
        NativeSession().open('', game, player),
        throwsStateError,
      );
    },
  );

  test(
    'A failed stop reports the reason and still closes the session',
    () async {
      final session = NativeSession();
      await session.open('', game, plugin);
      await session.send(
        const SessionEvent(
          NativeEvent.input,
          device: 2,
          phase: 1,
          code: 'FailStop',
        ),
      );
      const stop = SessionEvent(NativeEvent.stop);
      await expectLater(
        session.send(stop),
        throwsA(
          isA<StateError>().having(
            (e) => e.message,
            'reason',
            contains('stop failure'),
          ),
        ),
      );
      expect(() => session.send(stop), throwsStateError);
      final next = NativeSession();
      await next.open('', game, plugin);
      await next.send(stop);
    },
  );

  test('Unchanged ticks and posted inputs do not send UI updates', () async {
    final session = NativeSession();
    await session.open('', game, plugin);
    addTearDown(() => session.send(const SessionEvent(NativeEvent.stop)));
    final alarm = Completer<void>();
    final painted = Completer<void>();
    final updates = <NativeFrame>[];
    final errors = <String>[];
    session.drive((result) async {
      updates.add(result);
      if (result.notifications.isNotEmpty && !alarm.isCompleted) {
        alarm.complete();
        await painted.future;
      }
    }, errors.add);
    Future<List<int>> stats() async {
      final snapshot = await session.send(
        const SessionEvent(
          NativeEvent.input,
          device: 2,
          phase: 1,
          code: 'Stats',
        ),
      );
      final text = snapshot.notifications.single.value;
      return text.split(' ').map(int.parse).toList();
    }

    expect(session.handles(NativeEvent.down), isFalse);
    expect(session.handles(NativeEvent.input), isTrue);
    await alarm.future.timeout(const Duration(seconds: 4));
    expect(updates.single.notifications, [
      (kind: 'message', value: 'alarm', engine: null),
    ]);
    final atAlarm = await stats();
    expect(atAlarm[0], greaterThan(0));
    expect(atAlarm[1], 1);
    await Future<void>.delayed(const Duration(milliseconds: 80));
    expect(
      (await stats())[0],
      greaterThan(atAlarm[0]),
      reason:
          'native animation must not wait for Flutter to acknowledge a notice',
    );
    painted.complete();
    for (int i = 0; i < 100; ++i) {
      session.post(
        const SessionEvent(
          NativeEvent.input,
          code: 'KeyZ',
          device: 2,
          phase: 1,
        ),
      );
      session.post(const SessionEvent(NativeEvent.down, device: 1, phase: 1));
    }
    final after = await stats();
    expect(after[5], 100);
    expect(
      after[6] - after[0],
      atAlarm[6] - atAlarm[0] + 102,
      reason: 'unregistered down events must not request a draw',
    );
    session.post(const SessionEvent(NativeEvent.pause));
    final paused = await stats();
    await Future<void>.delayed(const Duration(milliseconds: 90));
    expect((await stats())[0], paused[0]);
    session.post(const SessionEvent(NativeEvent.resume));
    await Future<void>.delayed(const Duration(milliseconds: 160));
    final resumed = await stats();
    expect(resumed[0], greaterThan(paused[0]));
    expect(resumed[1], 1);
    expect(updates, hasLength(1));
    session.post(
      const SessionEvent(NativeEvent.input, device: 2, phase: 1, code: 'Idle'),
    );
    final idle = await stats();
    await Future<void>.delayed(const Duration(milliseconds: 80));
    expect((await stats())[0], idle[0]);
    expect(updates, hasLength(1), reason: 'stopping the native clock is local');
    expect(errors, isEmpty);
  });

  testWidgets(
    'Last drag sample arrives before release, notices do not repaint the canvas',
    (tester) async {
      await tester.runAsync(() async {
        final messages = <String>[];
        final canvas = await GameCanvas.open(engine, 'g-1', [
          plugin,
        ], messages.add);
        int paints = 0;
        canvas.addListener(() => paints++);
        try {
          for (int i = 1; i <= 96; ++i) {
            canvas.input({
              'kind': 'pointer',
              'phase': 'move',
              'x': i / 128,
              'y': 0.5,
              'buttons': 1,
            });
          }
          canvas.input({'kind': 'pointer', 'phase': 'up', 'x': 0.75, 'y': 0.5});
          await canvas.send(
            const SessionEvent(
              NativeEvent.input,
              code: 'Stats',
              device: 2,
              phase: 1,
            ),
          );
          final stats = messages.last.split(' ').map(int.parse).toList();
          expect(stats.sublist(2, 5), [1, 960, 960]);
          expect(paints, 0);
        } finally {
          canvas.dispose();
        }
      });
    },
  );

  testWidgets('Web input skips hover and flushes one final drag before up', (
    tester,
  ) async {
    const channel = MethodChannel('dev.ocha/local-web/42');
    final messenger = tester.binding.defaultBinaryMessenger;
    final calls = <MethodCall>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.runAsync(() async {
      final canvas = await GameCanvas.open(engine, 'g-1', [plugin], fail);
      try {
        canvas.connectWeb(42, () {});
        for (final phase in ['hover', 'down', 'move', 'move', 'up']) {
          canvas.input({'kind': 'pointer', 'phase': phase, 'x': .5, 'y': .25});
        }
        await messenger.platformMessagesFinished;
        expect(calls.map((c) => c.arguments['phase']), ['down', 'move', 'up']);
      } finally {
        canvas.dispose();
      }
    });
  });
}
