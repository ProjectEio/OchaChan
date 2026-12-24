import 'dart:async';
import 'dart:ffi';
import 'dart:io';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart' show listEquals;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/core/native.dart';
import 'package:ocha_engine/widgets/game_canvas.dart';

void main() {
  final root = Directory(
    Platform.environment['OCHA_SCENE_SESSION'] ?? 'local/hoshizora/session',
  );
  final idFile = File('${root.path}/id');
  testWidgets('Render real scene and navigate its Unity controls', (
    tester,
  ) async {
    await tester.runAsync(() async {
      final session = Directory('build').createTempSync('scene-');
      addTearDown(() => session.deleteSync(recursive: true));
      const gpu = 'build/scene-gpu';
      final result = await Process.run('python', [
        '-B',
        'tests/scene_gpu.py',
        gpu,
        session.absolute.path,
      ]);
      expect(result.exitCode, 0, reason: '${result.stdout}\n${result.stderr}');
      final swift = File('$gpu/swiftshader.txt').readAsStringSync();
      DynamicLibrary.open('$swift/libEGL.dll');
      DynamicLibrary.open('$swift/libGLESv2.dll');
      final plugin = File('$gpu/unity.dll').absolute.path;
      final readFrame = DynamicLibrary.open(plugin)
          .lookupFunction<Pointer<Uint8> Function(), Pointer<Uint8> Function()>(
            'ocha_scene_rgba',
          );
      final engine = Engine(session, developerMode: true);
      final id = idFile.readAsStringSync().trim();
      await engine.installPath(plugin);
      final folder = Directory('local/hoshizora/render')
        ..createSync(recursive: true);
      final messages = <String>[];
      final game = await GameCanvas.open(engine, id, ['unity'], messages.add);
      // Drive time explicitly so the save and reload snapshots have identical
      // transition and wait-icon phases regardless of the build host's speed.
      game.setPaused(true);
      final output = <String, Uint8List>{};
      const panels = {
        'settings',
        'save',
        'load',
        'log',
        'gallery',
        'continue',
        'page2',
      };
      // Pin both the controls and the rendered content. A valid navigation event
      // alone cannot detect an empty text area or a prefab with zero size.
      void checkText(ByteData rgba, int left, int top, int width, int height) {
        var lit = 0;
        for (var y = top; y < top + height; y++) {
          for (var x = left; x < left + width; x++) {
            final p = (y * 1280 + x) * 4;
            if (rgba.getUint8(p) > 239 &&
                rgba.getUint8(p + 1) > 239 &&
                rgba.getUint8(p + 2) > 239)
              lit++;
          }
        }
        expect(
          lit,
          greaterThan(24),
          reason: 'Missing text or icon in ($left, $top)',
        );
      }

      Future<void> frame(String name) async {
        if (const {'dialogue', 'quick-load', 'restored'}.contains(name)) {
          for (int i = 0; i < 25; ++i) {
            await game.send(const SessionEvent(NativeEvent.frame, x: .1));
          }
        }
        expect(game.modal, panels.contains(name), reason: name);
        final recorder = ui.PictureRecorder();
        final canvas = ui.Canvas(recorder);
        final ptr = readFrame();
        expect(ptr.address, isNot(0), reason: 'No GLES frame for $name');
        final decoded = Completer<ui.Image>();
        ui.decodeImageFromPixels(
          Uint8List.fromList(ptr.asTypedList(1280 * 720 * 4)),
          1280,
          720,
          ui.PixelFormat.rgba8888,
          decoded.complete,
        );
        final background = await decoded.future;
        canvas.save();
        canvas.translate(0, 720);
        canvas.scale(1, -1);
        canvas.drawImage(background, ui.Offset.zero, ui.Paint());
        canvas.restore();
        ScenePainter(game).paint(canvas, const ui.Size(1280, 720));
        final pic = recorder.endRecording();
        final img = await pic.toImage(1280, 720);
        try {
          final pixels = (await img.toByteData())!;
          if (name == 'dialogue') {
            checkText(pixels, 260, 570, 520, 40);
            for (final center in [
              890,
              948,
              1008,
              1072,
              1120,
              1150,
              1179,
              1207,
              1238,
            ]) {
              checkText(pixels, center - 13, 688, 26, 26);
            }
          }
          if (name == 'log') {
            for (final y in [159, 311, 463]) {
              checkText(pixels, 356, y, 420, 40);
            }
          }
          if (name == 'settings') checkText(pixels, 340, 512, 150, 16);
          if (name == 'load')
            expect(
              pixels.getUint8((265 * 1280 + 105) * 4),
              lessThan(90),
              reason: 'Missing save preview',
            );
          final png = (await img.toByteData(format: ui.ImageByteFormat.png))!;
          final bytes = Uint8List.sublistView(png);
          output[name] = bytes;
          File('${folder.path}/$name.png').writeAsBytesSync(bytes);
        } finally {
          img.dispose();
          background.dispose();
          pic.dispose();
        }
      }

      Future<void> tap(double x, double y) => game.send(
        SessionEvent(
          NativeEvent.touch,
          device: 1,
          phase: 2,
          x: x / 1280,
          y: y / 720,
        ),
      );
      Future<void> press(String label) async {
        final panel = game.panel.value!;
        final button = panel.items.singleWhere((item) => item.label == label);
        for (final phase in [1, 2]) {
          await game.send(
            SessionEvent(
              NativeEvent.input,
              device: 1,
              phase: phase,
              action: button.id,
              revision: panel.revision,
            ),
          );
        }
      }

      try {
        await frame('title');
        expect(
          game.panel.value!.actions.values.map((a) => a.label),
          contains('开始游戏'),
        );
        await game.send(
          const SessionEvent(
            NativeEvent.down,
            device: 1,
            phase: 1,
            x: 635 / 1280,
            y: 530 / 720,
          ),
        );
        await frame('pressed');
        expect(listEquals(output['title'], output['pressed']), isFalse);
        await tap(635, 530);
        await tap(320, 360);
        await tap(320, 360);
        await frame('dialogue');
        await tap(1008, 701);
        await tap(320, 360);
        await tap(1072, 701);
        await frame('quick-load');
        expect(listEquals(output['dialogue'], output['quick-load']), isTrue);
        final dialoguePanel = game.panel.value!;
        await press('自动');
        await press('快进');
        expect(game.panel.value, same(dialoguePanel));
        await tap(1238, 701);
        await frame('hidden');
        expect(game.panel.value!.items.single.label, '显示界面');
        expect(listEquals(output['dialogue'], output['hidden']), isFalse);
        await tap(320, 360);
        await game.send(const SessionEvent(NativeEvent.timer));
        await frame('manual');
        expect(listEquals(output['quick-load'], output['manual']), isTrue);
        await tap(890, 701);
        await frame('save');
        await tap(258, 266);
        await tap(948, 701);
        await frame('load');
        await tap(782, 160);
        await frame('page2');
        expect(listEquals(output['load'], output['page2']), isFalse);
        await game.send(
          const SessionEvent(NativeEvent.back, device: 4, phase: 2),
        );
        await tap(1150, 701);
        await frame('log');
        await game.send(
          const SessionEvent(NativeEvent.back, device: 4, phase: 2),
        );
        await tap(1120, 701);
        await frame('settings');
        expect(game.panel.value!.items.map((c) => c.label), contains('主音量'));
        await tap(1089, 684);
        await frame('returned');
        await tap(635, 650);
        await frame('gallery');
        await game.send(
          const SessionEvent(NativeEvent.back, device: 4, phase: 2),
        );
        await tap(635, 570);
        await frame('continue');
        await tap(258, 266);
        await frame('restored');
        expect(listEquals(output['title'], output['returned']), isTrue);
        expect(listEquals(output['dialogue'], output['restored']), isTrue);
        expect(messages.where((s) => s.contains('失败')), isEmpty);
        expect(messages, contains('已快速保存'));
      } finally {
        game.dispose();
      }
    });
  }, skip: !Platform.isWindows || !idFile.existsSync());
}
