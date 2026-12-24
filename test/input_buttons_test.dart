import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/input/button_ids.dart';
import 'package:ocha_engine/input/button_layout.dart';
import 'package:ocha_engine/input/plugin_panel.dart';
import 'package:ocha_engine/input/runtime_input.dart';
import 'package:ocha_engine/input/widgets/direction_pad.dart';
import 'package:ocha_engine/input/widgets/plugin_sidebar.dart';
import 'package:ocha_engine/input/widgets/runtime_keyboard.dart';
import 'package:ocha_engine/screens/runtime.dart';

import 'support/test_engine.dart';

PluginPanel panel(String plugin, List<int> ids, {int revision = 1}) =>
    PluginPanel(
      plugin: plugin,
      revision: revision,
      bindings: const [(action: 11, device: 2, code: 'Enter', label: '原始名称')],
      items: [
        for (final id in ids)
          PluginControl(
            plugin,
            id,
            ControlKind.button,
            '同名$revision',
            max: 0,
            step: 0,
          ),
      ],
    );

OchaContainer sidebarContainer() => OchaContainer(
  id: 'g-sidebar',
  name: 'Sidebar',
  entry: 'entry',
  bootTheme: BootSceneTheme.matchaWave,
  accentColor: Colors.blue,
);

OchaStore sidebarStore() => OchaStore(TestEngine());

OchaContainer container({String id = 'g-test'}) => OchaContainer(
  id: id,
  name: 'Example',
  entry: 'demo',
  bootTheme: BootSceneTheme.matchaWave,
  accentColor: Colors.blue,
  profile: ContainerProfile()
    ..inputMode = InputMode.layout
    ..customKeys = InputSpec.parseButtons([
      {
        'id': 'first',
        'label': '确认',
        'keys': ['Enter'],
        'x': .3,
        'y': .6,
      },
      {
        'id': 'second',
        'label': '确认',
        'keys': ['Enter'],
        'x': .7,
        'y': .6,
      },
    ])
    ..bindings['first'] = ['KeyZ'],
);

void main() {
  test('The saved profile is the only source of input settings', () {
    final game = container();
    game.profile
      ..pointer = SurfaceMode.trackpad
      ..shortcuts = ['Tab', 'MouseLeft'];
    final raw = jsonDecode(jsonEncode(game)) as Map<String, dynamic>;
    expect(raw.containsKey('manifestInput'), isFalse);
    raw['manifestInput'] = {
      'mode': 'keyboard',
      'bindings': {
        'KeyX': ['KeyY'],
      },
    };
    final saved = OchaContainer.fromJson(raw);
    expect(saved.profile.inputMode, InputMode.layout);
    expect(saved.profile.pointer, SurfaceMode.trackpad);
    expect(saved.profile.shortcuts, ['Tab', 'MouseLeft']);
    expect(saved.profile.bindings, game.profile.bindings);
    expect(saved.profile.customKeys.map((b) => b.id), ['first', 'second']);
    expect(saved.toJson().containsKey('manifestInput'), isFalse);
    expect(InputSpec.validKey('HID:65535'), isTrue);
    for (final id in [
      'action:one:11',
      'button:one:11',
      'layout:ok',
      'other:123',
    ]) {
      expect(InputSpec.validKey(id), isFalse);
    }
  });

  test('A shared hold keeps its initiating device until final release', () {
    final events = <InputPacket>[];
    final current = panel('one', [11]);
    final keys = [current.target(11)];
    final router = InputRouter({'GamepadA': keys}, events.add)
      ..panels = ValueNotifier(current);
    router.press('pad', 'GamepadA');
    router.pressButton('layout:a', 2, keys);
    router.release('pad');
    router.releaseButton('layout:a', 2);
    router.pressButton('layout:a', 3, ['KeyZ', 'MouseLeft', 'GamepadY']);
    router.reset();
    expect(events.where((e) => e['kind'] != 'reset').map((e) => e['device']), [
      3,
      3,
      2,
      1,
      3,
      3,
      1,
      2,
    ]);
  });

  testWidgets('Binding-only actions do not create sidebar buttons', (
    tester,
  ) async {
    final snapshot = panel('demo', []);
    final notifier = ValueNotifier<PluginPanel?>(snapshot);
    addTearDown(notifier.dispose);
    final profile = ContainerProfile();
    final router = InputRouter(profile.bindings, (_) {})..panels = notifier;
    List<String>? placed;
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: PluginSidebar(
            profile: profile,
            store: sidebarStore(),
            container: sidebarContainer(),
            router: router,
            onBindingsChanged: () {},
            onConfig: (_, _) {},
            onPlace: (_, keys) => placed = keys,
          ),
        ),
      ),
    );
    await tester.tap(find.byTooltip('游戏控制'));
    await tester.pumpAndSettle();
    expect(snapshot.actions.values.single.buttonId, isNull);
    expect(find.byKey(const ValueKey('button:demo:11')), findsNothing);
    expect(find.text('编辑按键'), findsNothing);
    await tester.tap(find.byKey(const ValueKey('place/action:demo:11')));
    await tester.pumpAndSettle();
    expect(placed, ['action:demo:11']);
  });

  test('Button IDs are not bindings or implicit actions', () {
    final raw = {'id': 'first', 'label': '确认', 'x': .2, 'y': .2};
    expect(() => InputSpec.parseButtons([raw]), throwsFormatException);
    for (final code in [
      'action:first',
      'action:demo:jump',
      'action:demo:0',
      'action:demo:01',
      'button:demo:1',
      'layout:abc',
    ]) {
      expect(() => InputSpec.chord([code]), throwsFormatException);
    }
    expect(InputSpec.chord(['action:demo:1']), ['action:demo:1']);
    final key = OverlayKey.parse({
      ...raw,
      'keys': ['Enter'],
    });
    expect(ButtonLayout([key]).duplicate(key.id).items.last.keys, ['Enter']);
  });

  testWidgets(
    'Pad directions have separate IDs and share chord holds across diagonals',
    (tester) async {
      final key = OverlayKey.parse({
        'id': 'move',
        'label': '方向盘',
        'x': 0,
        'y': 0,
        'pad': 'arrows',
        'directions': {
          'up': ['ControlLeft', 'KeyZ'],
          'right': ['ControlLeft', 'action:demo:11'],
        },
      });
      final copy = OverlayKey.parse(
        ButtonLayout([key]).duplicate('move').items.last.toJson(),
      );
      expect(copy.directions, key.directions);
      expect(key.directionId(PadDirection.up), 'layout:move/up');
      expect(
        copy.directionId(PadDirection.up),
        isNot(key.directionId(PadDirection.up)),
      );
      expect(
        () => OverlayKey.parse({
          ...key.toJson(),
          'directions': {
            'bad': ['KeyA'],
          },
        }),
        throwsFormatException,
      );
      final packets = <InputPacket>[];
      final router = InputRouter({}, packets.add)
        ..panels = ValueNotifier(panel('demo', [11]));
      await tester.pumpWidget(
        MaterialApp(
          home: Center(
            child: SizedBox.square(
              dimension: 140,
              child: DirectionPad(
                button: copy,
                router: router,
                opacity: 1,
                accent: Colors.blue,
                feedback: () {},
              ),
            ),
          ),
        ),
      );
      final center = tester.getCenter(find.byType(DirectionPad));
      final finger = await tester.startGesture(center + const Offset(0, -50));
      await finger.moveTo(center + const Offset(40, -40));
      await finger.moveTo(center + const Offset(50, 0));
      await finger.up();
      expect(packets.map((e) => (e['code'], e['phase'])), [
        ('ControlLeft', 'down'),
        ('KeyZ', 'down'),
        ('demo:11', 'down'),
        ('KeyZ', 'up'),
        ('demo:11', 'up'),
        ('ControlLeft', 'up'),
      ]);
    },
  );

  test(
    'Overlay validation checks coordinates, names and direction mappings',
    () {
      final pad = <String, dynamic>{
        'id': 'pad',
        'x': 0,
        'y': .5,
        'label': '方向',
        'pad': 'arrows',
      };
      final parsed = OverlayKey.parse({
        ...pad,
        'landscape': [.2, .3],
        'directions': {
          'up': ['KeyW'],
        },
      });
      expect(parsed.landscape, const Offset(.2, .3));
      expect(parsed.directions['up'], ['KeyW']);
      for (final changed in <Map<String, dynamic>>[
        {
          'landscape': [1.1, .2],
        },
        {
          'landscape': [double.nan, 0],
        },
        {'landscape': null},
        {
          'directions': {
            'bad': ['KeyW'],
          },
        },
        {
          'directions': ['KeyW'],
        },
        {'label': '  '},
      ]) {
        expect(
          () => OverlayKey.parse({...pad, ...changed}),
          throwsFormatException,
        );
      }
    },
  );

  test('Invalid saved fields do not erase other controls and mappings', () {
    final profile = ContainerProfile.fromJson({
      'bindings': {
        'KeyZ': ['Space'],
        'bad key': ['Enter'],
        'KeyY': [],
      },
      'shortcuts': ['KeyZ'],
      'customKeys': [
        {'id': 'broken', 'x': 1.4},
      ],
      'buttonEdits': {
        'button:ink:1': {'label': '🎮' * 24},
      },
    });
    expect(profile.bindings, {
      'KeyZ': ['Space'],
    });
    expect(profile.shortcuts, ['KeyZ']);
    expect(profile.customKeys, isEmpty);
    expect(profile.buttonEdits['button:ink:1']!.label, '🎮' * 24);
  });

  testWidgets(
    'New button validates its ID and keeps it after a rename on a phone',
    (tester) async {
      tester.view.physicalSize = const Size(320, 568);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      final game = container();
      final store = OchaStore(TestEngine())..haptics = false;
      addTearDown(store.dispose);
      await tester.pumpWidget(
        MaterialApp(
          home: RuntimeStageScreen(
            container: game,
            store: store,
            mode: StageMode.design,
          ),
        ),
      );
      Future<void> tap(Finder f) async {
        await tester.ensureVisible(f);
        await tester.tap(f);
        await tester.pumpAndSettle();
      }

      await tap(find.byTooltip('添加按键'));
      final id = find.byKey(const ValueKey('new-button-id'));
      await tester.enterText(id, 'first');
      await tester.enterText(find.byType(TextFormField).at(1), '确认');
      await tester.enterText(
        find.byType(TextFormField).last,
        'AltLeft + Enter',
      );
      await tap(find.text('确定'));
      expect(find.text('此布局已使用该 ID'), findsOneWidget);
      await tester.enterText(id, 'custom.ok');
      await tap(find.text('确定'));
      expect(game.profile.customKeys.last.buttonId, 'layout:custom.ok');
      await tap(find.byKey(const ValueKey('layout:custom.ok')));
      expect(id, findsNothing);
      await tester.enterText(find.byType(TextFormField).first, '全屏');
      await tap(find.text('确定'));
      expect(game.profile.customKeys.last.buttonId, 'layout:custom.ok');
      expect(game.profile.customKeys.last.label, '全屏');
      expect(game.profile.customKeys.last.keys, ['AltLeft', 'Enter']);
    },
  );

  testWidgets(
    'Live Ink panel placement can be discarded, tested and committed',
    (tester) async {
      final temp = Directory.systemTemp.createTempSync('ocha-input-');
      addTearDown(() {
        temp.deleteSync(recursive: true);
      });
      final engine = Engine(temp, developerMode: true);
      final storage = engine.storage;
      storage.install('build/plugins/ink-win.zip');
      final info = await storage.importGame(
        await storage.inspect('build/engine-fixtures/ink-valid.zip'),
      );
      final game = container(id: info['id']!);
      final store = OchaStore(
        engine,
        available: const [
          OchaPlugin('ink', 'Ink', '', '', PluginKind.engines, path: ''),
        ],
      )..haptics = false;
      addTearDown(store.dispose);
      var saves = 0;
      store.addListener(() => saves++);
      await tester.pumpWidget(
        MaterialApp(
          home: RuntimeStageScreen(container: game, store: store),
        ),
      );
      Future<void> waitFor(bool Function() ready) async {
        for (var i = 0; i < 100 && !ready(); i++) {
          await tester.runAsync(
            () => Future<void>.delayed(const Duration(milliseconds: 10)),
          );
          await tester.pump(const Duration(milliseconds: 16));
        }
        expect(ready(), isTrue);
      }

      Future<void> tap(Finder f) async {
        await tester.ensureVisible(f);
        await tester.tap(f);
        await tester.pumpAndSettle();
      }

      await waitFor(() => find.byTooltip('游戏控制').evaluate().isNotEmpty);
      final sidebar = tester.widget<PluginSidebar>(find.byType(PluginSidebar));
      final live = sidebar.router.panel!;
      final setting = live.actions.values.firstWhere((a) => a.label == '设置');
      Future<void> place() async {
        await tap(find.byTooltip('游戏控制'));
        await tap(find.text('按键绑定'));
        await tap(find.byKey(ValueKey('place/${setting.buttonId!}')));
      }

      await place();
      expect(game.profile.customKeys, hasLength(2));
      await tap(find.byTooltip('放弃修改'));
      expect(saves, 0);
      expect(game.profile.customKeys, hasLength(2));
      await place();
      await tap(find.text('试按'));
      await tap(find.text('设置'));
      expect(find.textContaining('已松开'), findsOneWidget);
      await tap(find.text('返回编辑'));
      await tap(find.text('完成'));
      expect(saves, 1);
      final added = game.profile.customKeys.last;
      expect(added.keys, [setting.target]);
      expect(game.profile.customKeys, hasLength(3));
      await tester.binding.handlePopRoute();
      await tester.pumpAndSettle();
      await tap(find.text('输入绑定'));
      await tap(find.text('添加绑定'));
      await tester.enterText(find.byType(TextFormField).first, 'GamepadY');
      await tap(find.text('选键'));
      await tap(find.byTooltip(setting.target));
      await tap(find.text('确定').last);
      await tap(find.text('确定'));
      await tap(find.text('完成'));
      expect(game.profile.bindings['GamepadY'], [setting.target]);
      expect(sidebar.router.bindings['GamepadY'], [setting.target]);
      expect(saves, 2);
      await tap(find.byKey(ValueKey(added.buttonId)));
      await waitFor(() => sidebar.router.panel!.revision != live.revision);
      expect(
        sidebar.router.panel!.items.any((e) => e.kind == ControlKind.slider),
        isTrue,
      );
      await tester.pumpWidget(const SizedBox());
      await tester.runAsync(
        () => Future<void>.delayed(const Duration(milliseconds: 50)),
      );
    },
  );
  test('IDs are independent of label, order, revision, plugin and action', () {
    final a = panel('one', [11, 22]);
    final b = panel('one', [22, 11], revision: 2);
    final c = panel('two', [11]);
    expect(a.items.first.buttonId, 'button:one:11');
    expect(a.items.first.buttonId, b.items.last.buttonId);
    expect(a.items.last.buttonId, isNot(a.items.first.buttonId));
    expect(a.items.first.buttonId, isNot(c.items.first.buttonId));
    expect(a.items.first.buttonId, isNot(a.target(11)));
    expect(a.actions.length, 2);
    final first = a.actions['action:one:11']!;
    final refreshed = b.actions['action:one:11']!.buttonId!;
    expect(first.buttonId, refreshed);
    expect(first.label, '同名1');
    expect(first.defaults, ['Enter']);
    final profile = ContainerProfile();
    profile.setButtonEdit(
      first.buttonId!,
      ButtonEdit(label: '跳跃', keys: [a.target(22)], hidden: true),
    );
    final map = jsonDecode(jsonEncode(profile)) as Map;
    map['buttonEdits']['button:one:22'] = {'keys': []};
    final saved = ContainerProfile.fromJson(map);
    expect(saved.buttonEdits.keys, [refreshed]);
    expect(saved.buttonEdits[refreshed]!.keys, [a.target(22)]);
    expect(saved.buttonEdits[refreshed]!.hidden, isTrue);
    saved.setButtonEdit(refreshed, const ButtonEdit());
    expect(saved.buttonEdits, isEmpty);
    final long = ButtonId.target('a' * 60, 2147483647);
    expect(InputSpec.chord([long]), [long]);
    expect(
      () => InputSpec.chord(['action:one:2147483648']),
      throwsFormatException,
    );
  });

  test(
    'Explicit layout, independent duplicate, layer moves and preset conversion',
    () {
      final source = container();
      final layout = ButtonLayout(source.profile.customKeys);
      final copied = layout.duplicate('first');
      final copy = copied.items.last;
      expect(copied.byId.length, 3);
      expect(copy.id, isNot('first'));
      expect(copy.keys, ['Enter']);
      expect(() => copied.add(copy), throwsFormatException);
      final moved = copied
          .moveLayer(copy.id, front: false)
          .update(
            copy.id,
            (b) => b.withPositions(
              const Offset(.25, .25),
              const Offset(.75, .75),
              hidden: true,
            ),
          );
      source.profile.customKeys = moved.items;
      final reloaded = OchaContainer.fromJson(jsonDecode(jsonEncode(source)));
      final first = reloaded.profile.customKeys.first;
      expect(first.id, copy.id);
      expect(first.hidden, isTrue);
      expect(first.position(true), const Offset(.75, .75));
      expect(reloaded.profile.customKeys, hasLength(3));
      expect(moved.remove('first').byId.containsKey(copy.id), isTrue);
      expect(moved.byId['first']!.x, .3);
      final preset = ButtonLayout.preset(const PresetLayout(), {
        'GamepadA': ['KeyZ'],
      });
      final button = OverlayKey.parse(
        preset.byId['preset:gamepad:a']!.toJson(),
      );
      expect(button.keys, ['KeyZ']);
      for (final type in TouchPreset.values) {
        final layout = ButtonLayout.preset(PresetLayout(type), {});
        for (final b in layout.items) {
          expect(OverlayKey.parse(b.toJson()).keys, b.keys);
        }
      }
    },
  );

  test('Reader preset uses the same codes as hardware and plugin bindings', () {
    const reader = TouchPreset.novel;
    final keys = reader.buttons;
    expect(
      {for (final b in keys) b.id: b.keys.single},
      {
        'auto': 'KeyA',
        'skip': 'ControlLeft',
        'log': 'PageUp',
        'menu': 'Escape',
      },
    );
    final layout = ButtonLayout.preset(const PresetLayout(reader), {
      'ControlLeft': ['KeyX'],
      'Escape': ['GamepadB'],
    });
    expect(layout.byId['preset:novel:skip']!.keys, ['KeyX']);
    expect(layout.byId['preset:novel:menu']!.keys, ['GamepadB']);
  });

  test('Remapped buttons share holds, cancel missing targets and skip stale chords', () {
    final current = panel('one', [11, 22]);
    final events = <InputPacket>[];
    final chord = ['ControlLeft', current.target(22)];
    final router = InputRouter({'KeyY': chord}, events.add)
      ..panels = ValueNotifier(current);
    router.pressButton('layout:first', 2, chord);
    router.pressButton('layout:second', 3, chord);
    router.releaseButton('layout:first', 2);
    expect(events.map((e) => e['phase']), ['down', 'down']);
    expect(events.last['device'], 1);
    router.panels = ValueNotifier(panel('one', [11], revision: 2));
    expect(events.map((e) => e['phase']), ['down', 'down', 'cancel', 'cancel']);
    expect(events.last['code'], 'ControlLeft');
    router.releaseButton('layout:second', 3);
    router.pressButton('layout:stale', 4, chord);
    expect(events.length, 4);
    router.press('keyboard', 'KeyY');
    router.release('keyboard');
    router.bindings['MouseLeft'] = chord;
    for (final phase in ['down', 'move', 'up']) {
      router.routePointer({
        'kind': 'pointer',
        'device': 'mouse',
        'pointer': 5,
        'phase': phase,
        'buttons': 1,
      });
    }
    expect(events, hasLength(4));
    router.panels = ValueNotifier(current);
    router.pressButton('layout:second', 3, chord);
    router.releaseButton('layout:second', 3);
    expect(events.last['phase'], 'up');
  });

  test(
    'A cancelled mouse binding stays captured until the physical release',
    () {
      final current = panel('one', [11]);
      final events = <InputPacket>[];
      final router = InputRouter({
        'MouseLeft': [current.target(11)],
      }, events.add)..panels = ValueNotifier(current);
      void pointer(String phase) => router.routePointer({
        'device': 'mouse',
        'pointer': 4,
        'phase': phase,
        'buttons': 1,
      });
      pointer('down');
      router.panels = null;
      pointer('move');
      pointer('up');
      expect(events.map((e) => e['phase']), ['down', 'cancel']);
      router.bindings.clear();
      pointer('down');
      pointer('up');
      expect(events.map((e) => e['phase']), ['down', 'cancel', 'down', 'up']);
    },
  );

  testWidgets(
    'Sidebar edits survive a panel refresh and can be placed on screen',
    (tester) async {
      final notifier = ValueNotifier<PluginPanel?>(panel('demo', [11, 22]));
      final profile = ContainerProfile();
      final events = <InputPacket>[];
      final router = InputRouter({}, events.add)..panels = notifier;
      List<String>? placed;
      var saves = 0;
      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: Align(
              alignment: Alignment.centerRight,
              child: PluginSidebar(
                profile: profile,
                store: sidebarStore(),
                container: sidebarContainer(),
                router: router,
                onConfig: (_, _) {},
                onBindingsChanged: () => saves++,
                onPlace: (label, keys) => placed = [label, ...keys],
              ),
            ),
          ),
        ),
      );
      Future<void> tap(Finder f) async {
        await tester.ensureVisible(f);
        await tester.tap(f);
        await tester.pumpAndSettle();
      }

      await tap(find.byTooltip('游戏控制'));
      await tap(find.text('按键绑定'));
      await tap(find.byKey(const ValueKey('edit/button:demo:11')));
      expect(find.text('ID  button:demo:11'), findsOneWidget);
      await tester.enterText(find.byType(TextFormField).first, '重映射');
      await tester.enterText(
        find.byType(TextFormField).last,
        'ControlLeft + KeyS',
      );
      notifier.value = panel('demo', [22, 11], revision: 2);
      await tap(find.text('保存按键'));
      expect(saves, 1);
      expect(profile.buttonEdits['button:demo:11']!.keys, [
        'ControlLeft',
        'KeyS',
      ]);
      await tap(find.text('当前界面'));
      events.clear();
      await tap(find.text('重映射'));
      expect(events.map((e) => e['code']), [
        'ControlLeft',
        'KeyS',
        'KeyS',
        'ControlLeft',
      ]);
      await tap(find.text('按键绑定'));
      await tap(find.byKey(const ValueKey('place/button:demo:11')));
      expect(placed, ['重映射', 'ControlLeft', 'KeyS']);
    },
  );

  testWidgets('Layout manager finds identical labels by ID and supports undo', (
    tester,
  ) async {
    final game = container();
    final store = OchaStore(TestEngine())..haptics = false;
    await tester.pumpWidget(
      MaterialApp(
        home: RuntimeStageScreen(
          container: game,
          store: store,
          mode: StageMode.design,
        ),
      ),
    );
    Future<void> tap(Finder f) async {
      await tester.ensureVisible(f);
      await tester.tap(f);
      await tester.pumpAndSettle();
    }

    await tap(find.byTooltip('管理按键'));
    await tester.enterText(find.byType(TextField), 'layout:second');
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('manage/layout:first')), findsNothing);
    await tap(find.byTooltip('按键操作'));
    await tap(find.text('复制按键'));
    expect(game.profile.customKeys.length, 3);
    final clone = game.profile.customKeys.last.id;
    await tap(find.byTooltip('撤销'));
    expect(game.profile.customKeys.length, 2);
    await tap(find.byTooltip('重做'));
    expect(game.profile.customKeys.last.id, clone);
    await tap(find.byTooltip('管理按键'));
    await tap(find.byTooltip('隐藏按键').first);
    expect(game.profile.customKeys.last.hidden, isTrue);
    expect(find.byKey(ValueKey('layout:$clone')), findsNothing);
    await tap(find.text('试按'));
    await tap(find.byKey(const ValueKey('layout:first')));
    expect(find.textContaining('已松开'), findsOneWidget);
    await tap(find.text('返回编辑'));
    expect(game.profile.customKeys.where((b) => !b.hidden), hasLength(2));
    await tester.pumpWidget(const SizedBox());
    store.dispose();
  });

  testWidgets('Removing an active touch control releases the hold', (
    tester,
  ) async {
    final events = <InputPacket>[];
    final router = InputRouter({}, events.add);
    await tester.pumpWidget(
      HeldKey(
        onDown: (p) => router.pressButton('layout:x', p, ['Enter']),
        onUp: (p, cancel) =>
            router.releaseButton('layout:x', p, cancel: cancel),
        builder: (_) => const SizedBox.expand(),
      ),
    );
    final finger = await tester.startGesture(const Offset(50, 50));
    await tester.pumpWidget(const SizedBox());
    await finger.up();
    expect(events.map((e) => e['phase']), ['down', 'cancel']);
  });
}
