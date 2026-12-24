import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/input/runtime_input.dart';
import 'package:ocha_engine/input/widgets/binding_editor.dart';
import 'package:ocha_engine/input/widgets/runtime_keyboard.dart';
import 'package:ocha_engine/screens/container_settings.dart';
import 'package:ocha_engine/screens/runtime.dart';
import 'package:ocha_engine/widgets/game_canvas.dart';
import 'package:ocha_engine/widgets/session_controls.dart';

import 'support/test_engine.dart';

OchaContainer _book(String id) => OchaContainer(
  id: id,
  name: 'Book',
  entry: 'story.ink',
  bootTheme: BootSceneTheme.matchaWave,
  accentColor: Colors.blue,
  profile: ContainerProfile()
    ..speed = 0
    ..inputMode = InputMode.preset,
);

Future<void> _tap(WidgetTester tester, Finder target) async {
  await tester.ensureVisible(target);
  await tester.tap(target);
  await tester.pumpAndSettle();
}

Future<void> _back(WidgetTester tester) async {
  await tester.binding.handlePopRoute();
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('Pad edits can be cancelled and deletion is undoable', (
    tester,
  ) async {
    final book = _book('g-1');
    book.profile.inputMode = InputMode.layout;
    final store = OchaStore(TestEngine())..haptics = false;
    addTearDown(store.dispose);
    await tester.pumpWidget(
      MaterialApp(
        home: RuntimeStageScreen(
          container: book,
          store: store,
          mode: StageMode.design,
        ),
      ),
    );
    await _tap(tester, find.byTooltip('添加方向盘'));
    await tester.enterText(find.byKey(const ValueKey('new-button-id')), 'pad');
    await _tap(tester, find.text('W A S D'));
    await _tap(tester, find.text('确定'));
    final pad = book.profile.customKeys.single;
    expect(pad.id, 'pad');
    expect(pad.pad, 'wasd');
    final control = find.byKey(const ValueKey('layout:pad'));
    await _tap(tester, control);
    await _tap(tester, find.text('方向键'));
    await _back(tester);
    expect(book.profile.customKeys.single, same(pad));
    await _tap(tester, control);
    await _tap(tester, find.text('删除方向盘'));
    expect(book.profile.customKeys, isEmpty);
    expect(control, findsNothing);
    await _tap(tester, find.byTooltip('撤销'));
    expect(book.profile.customKeys.single, same(pad));
    expect(control, findsOneWidget);
  });

  testWidgets(
    'Preset edits stay on the draft unless the global editor is open',
    (tester) async {
      final store = OchaStore(TestEngine())..haptics = false;
      addTearDown(store.dispose);
      var writes = 0;
      store.addListener(() => writes++);
      final book = _book('g-1');
      book.profile.layout = store.touchLayout;
      Future<void> open(StageMode mode, OchaContainer item) =>
          tester.pumpWidget(
            MaterialApp(
              home: RuntimeStageScreen(
                key: ValueKey(mode),
                container: item,
                store: store,
                mode: mode,
              ),
            ),
          );
      await open(StageMode.design, book);
      await _tap(tester, find.text('极简'));
      expect(book.profile.layout!.preset, TouchPreset.minimal);
      expect(store.touchLayout.preset, TouchPreset.gamepad);
      expect(writes, 0);
      await open(StageMode.defaults, _book('defaults'));
      await _tap(tester, find.text('阅读翻页'));
      expect(store.touchLayout.preset, TouchPreset.novel);
      expect(book.profile.layout!.preset, TouchPreset.minimal);
      expect(writes, 1);
      await _tap(tester, find.text('阅读翻页'));
      await _tap(tester, find.byTooltip('重置位置'));
      expect(writes, 1);
    },
  );

  testWidgets('Fade waits for all pointers and respects a changed delay', (
    tester,
  ) async {
    Future<void> show(int delay) => tester.pumpWidget(
      IdleControls(
        delay: delay,
        child: const ColoredBox(color: Colors.black),
      ),
    );
    double opacity() =>
        tester.widget<AnimatedOpacity>(find.byType(AnimatedOpacity)).opacity;
    const idle = Duration(seconds: 2);
    await show(2);
    await tester.pump(idle);
    expect(opacity(), lessThan(1));
    final first = await tester.startGesture(const Offset(20, 20));
    final second = await tester.startGesture(const Offset(40, 40));
    await first.up();
    await tester.pump(idle);
    expect(opacity(), 1);
    await second.cancel();
    await tester.pump(const Duration(seconds: 1));
    expect(opacity(), 1);
    await tester.pump(const Duration(seconds: 1));
    expect(opacity(), lessThan(1));
    await show(0);
    await tester.pump(idle);
    expect(opacity(), 1);
    await show(2);
    await show(0);
    await tester.pump(idle);
    expect(opacity(), 1);
  });

  testWidgets('Only a tapped modifier sticks until the last key is released', (
    tester,
  ) async {
    final events = <String>[];
    final router = InputRouter(
      {},
      (e) => events.add('${e['code']} ${e['phase']}'),
    );
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: RuntimeKeyboard(
            router: router,
            shortcuts: InputSpec.defaultShortcuts,
            compact: false,
            onCompact: (_) {},
            top: false,
            onMove: () {},
            onHide: () {},
            feedback: () {},
          ),
        ),
      ),
    );
    Finder key(String code) => find.byKey(ValueKey('keyboard:$code'));
    Future<TestGesture> hold(String code) =>
        tester.startGesture(tester.getCenter(key(code)));

    await tester.tap(key('ShiftLeft'));
    final a = await hold('KeyA');
    final b = await hold('KeyB');
    await a.up();
    expect(events, ['ShiftLeft down', 'KeyA down', 'KeyB down', 'KeyA up']);
    await b.up();
    expect(events.skip(4), ['KeyB up', 'ShiftLeft up']);

    events.clear();
    final ctrl = await hold('ControlLeft');
    await _tap(tester, find.text('数字'));
    await tester.tap(key('KeyS'));
    await ctrl.up();
    expect(events, [
      'ControlLeft down',
      'KeyS down',
      'KeyS up',
      'ControlLeft up',
    ]);

    events.clear();
    await (await hold('AltLeft')).cancel();
    await tester.tap(key('ShiftLeft'));
    await tester.tap(key('ShiftLeft'));
    expect(events, [
      'AltLeft down',
      'AltLeft cancel',
      'ShiftLeft down',
      'ShiftLeft up',
    ]);
    events.clear();
    await tester.tap(key('ControlLeft'));
    final held = await hold('KeyS');
    await tester.pumpWidget(const SizedBox());
    await held.cancel();
    expect(events, [
      'ControlLeft down',
      'KeyS down',
      'KeyS cancel',
      'ControlLeft cancel',
    ]);
  });

  testWidgets('Filter, remove, validate and record a binding', (tester) async {
    final book = _book('g-1');
    final bindings = book.profile.bindings;
    for (final letter in 'ABCDEFG'.split('')) {
      bindings['Key$letter'] = ['Enter'];
    }
    var changes = 0;
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () =>
                  editBindings(context, book, onChanged: () => changes++),
              child: const Text('Open'),
            ),
          ),
        ),
      ),
    );
    await _tap(tester, find.text('Open'));
    await tester.enterText(find.byType(TextField), '  keyG ');
    await tester.pumpAndSettle();
    expect(find.textContaining('KeyA'), findsNothing);
    await _tap(tester, find.textContaining('KeyG'));
    await _tap(tester, find.text('删除绑定'));
    expect(bindings.containsKey('KeyG'), isFalse);
    expect(find.text('没有匹配的绑定'), findsOneWidget);
    await _tap(tester, find.byTooltip('清空搜索'));
    expect(find.textContaining('KeyA'), findsOneWidget);
    await _tap(tester, find.text('添加绑定'));
    await tester.enterText(find.byType(TextFormField).first, ' KeyA ');
    await tester.enterText(
      find.byType(TextFormField).last,
      'ControlLeft + KeyS',
    );
    await _tap(tester, find.text('确定'));
    expect(find.text('输入键已绑定'), findsOneWidget);
    expect(changes, 1);
    await _tap(tester, find.byTooltip('识别输入键'));
    await tester.sendKeyEvent(LogicalKeyboardKey.keyH);
    await tester.pumpAndSettle();
    await _tap(tester, find.text('确定'));
    expect(bindings['KeyH'], ['ControlLeft', 'KeyS']);
    expect(changes, 2);
    await _tap(tester, find.text('完成'));
  });

  testWidgets('Settings back, discard and save use the active route', (
    tester,
  ) async {
    final book = _book('g-1');
    final store = OchaStore(TestEngine())..addContainer(book);
    addTearDown(store.dispose);
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () => Navigator.push(
                context,
                MaterialPageRoute<bool>(
                  builder: (_) =>
                      ContainerSettingsScreen(item: book, store: store),
                ),
              ),
              child: const Text('Open'),
            ),
          ),
        ),
      ),
    );
    final open = find.text('Open');
    await _tap(tester, open);
    await _back(tester);
    expect(open, findsOneWidget);
    await _tap(tester, open);
    await _tap(tester, find.text('收藏'));
    await _back(tester);
    await _tap(tester, find.text('放弃更改'));
    expect(book.favorite, isFalse);
    await _tap(tester, open);
    await _tap(tester, find.text('收藏'));
    await _back(tester);
    await _tap(tester, find.text('继续编辑'));
    await _tap(tester, find.text('保存'));
    expect(book.favorite, isTrue);
    expect(open, findsOneWidget);
  });

  testWidgets(
    'Temporary keyboards preserve hidden controls and pause during binding edits',
    (tester) async {
      final temp = Directory.systemTemp.createTempSync('ocha-modes-');
      addTearDown(() => temp.deleteSync(recursive: true));
      final engine = Engine(temp, developerMode: true);
      final storage = engine.storage;
      storage.install('build/plugins/ink-win.zip');
      final imported = await storage.importGame(
        await storage.inspect('build/engine-fixtures/ink-valid.zip'),
      );
      final book = _book(imported['id']!);
      final store = OchaStore(
        engine,
        available: const [
          OchaPlugin('ink', 'Ink', '', '', PluginKind.engines, path: ''),
        ],
      )..haptics = false;
      addTearDown(store.dispose);
      await tester.pumpWidget(
        MaterialApp(
          home: RuntimeStageScreen(container: book, store: store),
        ),
      );
      final canvas = find.byWidgetPredicate(
        (w) => w is CustomPaint && w.painter is ScenePainter,
      );
      for (var i = 0; i < 100 && canvas.evaluate().isEmpty; i++) {
        await tester.runAsync(
          () => Future<void>.delayed(const Duration(milliseconds: 10)),
        );
        await tester.pump(const Duration(milliseconds: 16));
      }
      final game =
          (tester.widget<CustomPaint>(canvas).painter! as ScenePainter).game;
      final button = find.byKey(const ValueKey('preset:gamepad:a'));
      expect(button, findsOneWidget);
      await _back(tester);
      await _tap(tester, find.text('显示键盘'));
      await _tap(tester, find.byTooltip('切换快捷键栏'));
      expect(
        tester.widget<RuntimeKeyboard>(find.byType(RuntimeKeyboard)).compact,
        isTrue,
      );
      await _tap(tester, find.byTooltip('收起键盘'));
      expect(button, findsOneWidget);
      await _back(tester);
      await _tap(tester, find.text('隐藏按键'));
      await _back(tester);
      await _tap(tester, find.text('显示键盘'));
      await _tap(tester, find.byTooltip('收起键盘'));
      expect(button, findsNothing);
      await _back(tester);
      await _tap(tester, find.text('恢复按键布局'));
      expect(button, findsOneWidget);
      expect(book.profile.inputMode, InputMode.preset);

      void cycle({required bool stillPaused}) {
        tester.binding.handleAppLifecycleStateChanged(
          AppLifecycleState.inactive,
        );
        expect(game.paused, isTrue);
        tester.binding.handleAppLifecycleStateChanged(
          AppLifecycleState.resumed,
        );
        expect(game.paused, stillPaused);
      }

      cycle(stillPaused: false);
      await _back(tester);
      await _tap(tester, find.text('输入绑定'));
      cycle(stillPaused: true);
      await _tap(tester, find.text('完成'));
      expect(game.paused, isFalse);
      await tester.pumpWidget(const SizedBox());
    },
  );
}
