import 'dart:ui' show Size;

import 'package:flutter/gestures.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/input/pointer_gestures.dart';
import 'package:ocha_engine/input/runtime_input.dart';

void main() {
  late PointerGestures gestures;
  final packets = <InputPacket>[];
  setUp(() {
    packets.clear();
    gestures = PointerGestures(
      InputRouter({}, packets.add),
      SurfaceMode.trackpad,
      1,
    );
    addTearDown(gestures.dispose);
  });

  void send(PointerEvent event) => gestures.handle(event, const Size(100, 100));
  void down(int id) =>
      send(PointerDownEvent(pointer: id, position: const Offset(25, 25)));
  void up(int id) =>
      send(PointerUpEvent(pointer: id, position: const Offset(25, 25)));
  void move(int id) =>
      send(PointerMoveEvent(pointer: id, position: const Offset(35, 35)));
  Iterable<Object?> phases() => packets.map((packet) => packet['phase']);

  testWidgets('Two fingers click or scroll, never both', (tester) async {
    down(1);
    down(2);
    up(1);
    up(2);
    expect(phases(), ['down', 'up']);
    expect(packets.first['buttons'], kSecondaryMouseButton);
    packets.clear();
    down(1);
    down(2);
    move(1);
    up(2);
    move(1);
    up(1);
    expect(phases(), ['scroll']);
    expect(packets.single['scrollY'], -5);
    gestures.reset();
  });

  testWidgets(
    'Long press drags on a trackpad and sends one right click in mouse mode',
    (tester) async {
      down(1);
      await tester.pump(const Duration(milliseconds: 450));
      move(1);
      send(const PointerCancelEvent(pointer: 1));
      up(1);
      expect(phases(), ['down', 'move', 'cancel']);
      packets.clear();
      gestures.mode = SurfaceMode.mouse;
      down(1);
      await tester.pump(const Duration(milliseconds: 450));
      up(1);
      expect(phases(), ['down', 'up']);
      expect(packets.first['buttons'], kSecondaryMouseButton);
      expect(packets.first['x'], .25);
      gestures.reset();
    },
  );

  testWidgets(
    'A third finger cancels a pending tap and native touch retains pointer IDs',
    (tester) async {
      down(1);
      down(2);
      down(3);
      up(3);
      up(2);
      up(1);
      await tester.pump(const Duration(milliseconds: 450));
      expect(packets, isEmpty);
      gestures.mode = SurfaceMode.touch;
      down(7);
      move(7);
      up(7);
      expect(phases(), ['down', 'move', 'up']);
      expect(packets.every((p) => p['pointer'] == 7), isTrue);
      gestures.reset();
    },
  );
}
