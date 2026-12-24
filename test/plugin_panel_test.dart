import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/native.dart';
import 'package:ocha_engine/core/storage.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/input/plugin_panel.dart';
import 'package:ocha_engine/input/runtime_input.dart';
import 'package:ocha_engine/input/widgets/plugin_sidebar.dart';

import 'support/test_engine.dart';

OchaContainer sidebarContainer() => OchaContainer(
  id: 'g-sidebar',
  name: 'Sidebar',
  entry: 'entry',
  bootTheme: BootSceneTheme.matchaWave,
  accentColor: Colors.blue,
);

PluginPanel snapshot(int revision) => PluginPanel(
  plugin: 'test',
  revision: revision,
  bindings: const [
    (device: 2, code: 'Enter', action: 1, label: '确认'),
    (device: 1, code: 'MouseRight', action: 1, label: '确认'),
  ],
  items: revision == 1
      ? [
          PluginControl('test', 10, ControlKind.button, '继续对话'),
          PluginControl('test', 11, ControlKind.toggle, '音效'),
          PluginControl('test', 12, ControlKind.slider, '音量', max: 10),
          PluginControl(
            'test',
            13,
            ControlKind.select,
            '速度',
            options: ['慢', '快'],
          ),
        ]
      : [PluginControl('test', 20, ControlKind.button, '返回标题')],
);

void main() {
  test('Android keys without scan codes reach the same bindings as USB', () {
    KeyDownEvent virtual(LogicalKeyboardKey key, int androidCode) =>
        KeyDownEvent(
          physicalKey: PhysicalKeyboardKey(
            LogicalKeyboardKey.androidPlane | androidCode,
          ),
          logicalKey: key,
          timeStamp: Duration.zero,
        );
    final events = <InputPacket>[];
    final router = InputRouter({}, events.add);
    for (final (logical, id, expected) in [
      (LogicalKeyboardKey.f1, 131, 'F1'),
      (LogicalKeyboardKey.f9, 139, 'F9'),
      (LogicalKeyboardKey.f11, 141, 'F11'),
      (LogicalKeyboardKey.keyZ, 54, 'KeyZ'),
      (LogicalKeyboardKey.space, 62, 'Space'),
      (LogicalKeyboardKey.digit1, 8, 'Digit1'),
      (LogicalKeyboardKey.enter, 66, 'Enter'),
      (LogicalKeyboardKey.arrowUp, 19, 'ArrowUp'),
      (LogicalKeyboardKey.controlLeft, 113, 'ControlLeft'),
    ]) {
      final down = virtual(logical, id);
      expect(eventCode(down), expected);
      expect(router.hardware(down), isTrue);
      expect(events.last['code'], expected);
      expect(
        router.hardware(
          KeyUpEvent(
            physicalKey: down.physicalKey,
            logicalKey: logical,
            timeStamp: const Duration(milliseconds: 20),
          ),
        ),
        isTrue,
      );
      expect(events.last['phase'], 'up');
    }
    const real = KeyDownEvent(
      physicalKey: PhysicalKeyboardKey.keyZ,
      logicalKey: LogicalKeyboardKey.keyY,
      timeStamp: Duration.zero,
    );
    expect(eventCode(real), 'KeyZ');
    expect(router.hardware(virtual(LogicalKeyboardKey.goBack, 4)), isFalse);
  });

  test(
    'Physical and virtual keys share the plugin code, separate from labels',
    () {
      expect(physicalCode(PhysicalKeyboardKey.escape), 'Escape');
      expect(physicalCode(PhysicalKeyboardKey.controlLeft), 'ControlLeft');
      expect(physicalCode(PhysicalKeyboardKey.controlRight), 'ControlRight');
      expect(
        InputSpec.defaultShortcuts,
        containsAll(['ControlLeft', 'Escape']),
      );
      expect(keyLabel('Escape'), 'Esc');
      expect(keyLabel('ControlLeft'), 'Ctrl');
      final events = <InputPacket>[];
      final router = InputRouter({
        'ControlRight': ['ControlLeft'],
      }, events.add);
      router.press('keyboard', physicalCode(PhysicalKeyboardKey.controlRight));
      router.press('screen', 'ControlLeft');
      router.release('screen');
      router.release('keyboard', cancel: true);
      expect(events.map((e) => e['code']), ['ControlLeft', 'ControlLeft']);
      expect(events.map((e) => e['phase']), ['down', 'cancel']);
    },
  );

  test('Key labels only shorten complete key and digit codes', () {
    expect(keyLabel('KeyA'), 'A');
    expect(keyLabel('Digit0'), '0');
    expect(keyLabel('Numpad9'), 'Numpad9');
    expect(keyLabel('Numpad9', numpad: true), '9');
    for (final code in [
      'Keyboard',
      'Keya',
      'DigitX',
      'NumpadAdd',
      'Key',
      'Digit10',
    ]) {
      expect(keyLabel(code, numpad: true), code);
    }
  });

  test('A new panel replaces all cached action targets', () {
    final router = InputRouter({}, (_) {})..panels = ValueNotifier(snapshot(1));
    expect(router.available(['ControlLeft', 'action:test:10']), isTrue);
    router.panels = ValueNotifier(snapshot(2));
    expect(router.available(['ControlLeft', 'action:test:10']), isFalse);
    expect(router.available(['ControlLeft', 'action:test:20']), isTrue);
  });

  test(
    'A detached panel cannot cancel buttons routed through its replacement',
    () {
      final old = ValueNotifier<PluginPanel?>(snapshot(1));
      final current = ValueNotifier<PluginPanel?>(snapshot(1));
      addTearDown(old.dispose);
      addTearDown(current.dispose);
      final packets = <InputPacket>[];
      final router = InputRouter({}, packets.add)
        ..panels = old
        ..panels = current;
      expect(router.pressButton('go', 0, ['action:test:10']), isTrue);
      old.value = null;
      expect(router.buttonPressed('go', 0), isTrue);
      current.value = snapshot(2);
      expect(router.buttonPressed('go', 0), isFalse);
      router.releaseButton('go', 0);
      expect(packets.map((p) => p['phase']), ['down', 'cancel']);
      router.panels = null;
      expect(router.panel, isNull);
    },
  );

  test('Dynamic commands, mixed sources and pointer cancellation', () {
    final panel = snapshot(1);
    final events = <InputPacket>[];
    final router = InputRouter({
      'KeyZ': [panel.target(10)],
    }, events.add)..panels = ValueNotifier(panel);
    router.press(1, 'KeyZ');
    router.press(2, 'KeyZ');
    router.release(1);
    expect(events.length, 1);
    router.reset();
    expect(events[1], {
      'kind': 'action',
      'code': 'test:10',
      'device': 2,
      'phase': 'cancel',
    });
    router.panels = ValueNotifier(snapshot(2));
    final before = events.length;
    router.press(3, 'KeyZ');
    router.release(3);
    expect(events, hasLength(before));
    router.press(4, 'KeyX');
    expect(events.last['code'], 'KeyX');
    router.release(4);
    void pointer(String phase, int buttons) => router.routePointer({
      'kind': 'pointer',
      'phase': phase,
      'device': 'mouse',
      'pointer': 4,
      'buttons': buttons,
    });
    pointer('down', 2);
    pointer('move', 2);
    pointer('up', 0);
    expect(events.last, {
      'kind': 'key',
      'code': 'MouseRight',
      'device': 1,
      'phase': 'up',
    });
    pointer('down', 1);
    expect(events.last['kind'], 'pointer');
    expect(panel.actions['action:test:1']!.defaults, ['Enter', 'MouseRight']);
    expect(panel.action('test:1'), 1);
    expect(panel.action('test:10'), 10);
    expect(panel.action('test:010'), isNull);
    expect(panel.action('test:+10'), isNull);
    expect(panel.action('other:10'), isNull);
    expect(panel.action('test:11'), isNull);
  });

  testWidgets('Panel updates, user remap, config controls and release', (
    tester,
  ) async {
    final panel = ValueNotifier<PluginPanel?>(snapshot(1));
    final profile = ContainerProfile();
    final events = <InputPacket>[];
    final router = InputRouter(profile.bindings, events.add)..panels = panel;
    addTearDown(panel.dispose);
    final values = <int, int>{};
    var saves = 0;
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: Align(
            alignment: Alignment.centerRight,
            child: PluginSidebar(
              profile: profile,
              store: OchaStore(TestEngine()),
              container: sidebarContainer(),
              router: router,
              onBindingsChanged: () => saves++,
              onConfig: (id, value) => values[id] = value,
            ),
          ),
        ),
      ),
    );
    await tester.sendKeyEvent(LogicalKeyboardKey.arrowRight);
    await tester.sendKeyEvent(LogicalKeyboardKey.enter);
    await tester.pumpAndSettle();
    expect(find.text('继续对话'), findsNothing);
    await tester.tap(find.byTooltip('游戏控制'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('继续对话'));
    expect(events.map((e) => e['phase']), ['down', 'up']);
    expect(events.first['code'], 'test:10');
    await tester.tap(find.text('音效'));
    expect(values[11], 1);
    await tester.tap(find.byType(Slider));
    await tester.pumpAndSettle();
    expect(values[12], 5);
    await tester.tap(find.text('慢'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('快').last);
    await tester.pumpAndSettle();
    expect(values[13], 1);
    await tester.tap(find.text('按键绑定'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('继续对话'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('GamepadA'));
    await tester.pumpAndSettle();
    expect(saves, 1);
    expect(ContainerProfile.fromJson(profile.toJson()).bindings['GamepadA'], [
      'action:test:10',
    ]);
    router.press('pad', 'GamepadA');
    expect(events.last['code'], 'test:10');
    expect(events.last['device'], 3);
    router.release('pad');
    final chip = tester.widget<InputChip>(find.byType(InputChip));
    chip.onDeleted!();
    await tester.pumpAndSettle();
    expect(saves, 2);
    expect(profile.bindings, isEmpty);
    await tester.tap(find.text('当前界面'));
    await tester.pumpAndSettle();
    final finger = await tester.startGesture(
      tester.getCenter(find.text('继续对话')),
    );
    await tester.pump(const Duration(milliseconds: 180));
    expect(events.last['phase'], 'down');
    panel.value = snapshot(2);
    await tester.pumpAndSettle();
    await finger.up();
    expect(events.last['phase'], 'cancel');
    expect(find.text('返回标题'), findsOneWidget);
    expect(find.text('继续对话'), findsNothing);
    await tester.tap(find.text('返回标题'));
    expect(events.last['code'], 'test:20');
    expect(events.last['phase'], 'up');
    panel.value = null;
    await tester.pumpAndSettle();
    expect(find.byTooltip('游戏控制'), findsNothing);
  });
  test('Typed session dispatch updates Ink settings, rejects stale commands and reloads values', () async {
    final temp = Directory.systemTemp.createTempSync('ocha-session-');
    addTearDown(() => temp.deleteSync(recursive: true));
    final store = Storage(temp.path, developerMode: true);
    store.install('build/plugins/ink-win.zip');
    final info = await store.importGame(
      await store.inspect('build/engine-fixtures/ink-valid.zip'),
    );
    final root = store.game(info['id']!);
    final session = NativeSession();
    final opening = await session.open(store.code, root, 'ink');
    try {
      final panel = opening.panel!;
      expect(panel.plugin, 'ink');
      final settings = panel.items.firstWhere((item) => item.label == '设置');
      final tick = await session.send(
        const SessionEvent(NativeEvent.frame, x: 0.016),
      );
      expect(tick.panel, isNull);
      expect(tick.texts, isNull);
      expect(tick.fontChanged, isFalse);
      expect(tick.modal, isFalse);
      Future<NativeFrame> pressSettings(int phase) => session.send(
        SessionEvent(
          NativeEvent.input,
          device: 1,
          phase: phase,
          action: settings.id,
          revision: panel.revision,
        ),
      );
      expect((await pressSettings(2)).stale, isTrue);
      await pressSettings(1);
      final result = await pressSettings(2);
      expect(result.modal, isTrue);
      final config = result.panel!;
      final volume = config.items.firstWhere(
        (item) => item.kind == ControlKind.slider,
      );
      final stale = await session.send(
        SessionEvent(
          NativeEvent.config,
          device: 1,
          action: volume.id,
          value: 80,
          revision: panel.revision,
        ),
      );
      expect(stale.stale, isTrue);
      final changed = await session.send(
        SessionEvent(
          NativeEvent.config,
          device: 1,
          action: volume.id,
          value: 80,
          revision: config.revision,
        ),
      );
      expect(
        changed.panel!.items.firstWhere((item) => item.id == volume.id).value,
        80,
      );
    } finally {
      await session.send(const SessionEvent(NativeEvent.stop));
    }
    final reopened = NativeSession();
    await reopened.open(store.code, root, 'ink');
    try {
      final result = await reopened.send(
        const SessionEvent(NativeEvent.input, device: 2, phase: 2, code: 'F10'),
      );
      final controls = result.panel!.items;
      expect(
        controls.firstWhere((item) => item.kind == ControlKind.slider).value,
        80,
      );
    } finally {
      await reopened.send(const SessionEvent(NativeEvent.stop));
    }
  }, skip: !Platform.isWindows);
}
