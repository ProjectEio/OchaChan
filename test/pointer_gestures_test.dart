import 'dart:ui' show Size;

import 'package:flutter/gestures.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/input/pointer_gestures.dart';
import 'package:ocha_engine/input/runtime_input.dart';

void main() {
  const area = Size(100, 100);
  final events = <InputPacket>[];
  late PointerGestures gestures;
  void send(PointerEvent event) => gestures.handle(event, area);
  void down(int id) =>
      send(PointerDownEvent(pointer: id, position: const Offset(10, 20)));
  void move(int id, double x, double y) =>
      send(PointerMoveEvent(pointer: id, position: Offset(x, y)));
  void up(int id) => send(PointerUpEvent(pointer: id));
  List<Object?> phases() => events.map((e) => e['phase']).toList();

  setUp(() {
    events.clear();
    gestures = PointerGestures(
      InputRouter({}, events.add),
      SurfaceMode.mouse,
      1,
    );
  });
  tearDown(() => gestures.dispose());

  testWidgets('Mouse tap and long press emit exactly one click', (
    tester,
  ) async {
    down(1);
    move(1, 12, 20);
    up(1);
    expect(events.first['buttons'], kPrimaryMouseButton);
    down(2);
    await tester.pump(const Duration(milliseconds: 450));
    move(2, 50, 40);
    up(2);
    expect(phases(), ['down', 'up', 'down', 'up']);
    expect(events[2]['buttons'], kSecondaryMouseButton);
    await tester.pump(const Duration(seconds: 3));
    expect(gestures.cursor.value, isNull);
  });

  testWidgets('Two-finger taps, scrolls and extra fingers stay distinct', (
    tester,
  ) async {
    gestures.mode = SurfaceMode.trackpad;
    down(1);
    down(2);
    up(1);
    up(2);
    expect(events.first['buttons'], kSecondaryMouseButton);
    down(3);
    down(4);
    move(3, 10, 32);
    up(4);
    move(3, 30, 60);
    up(3);
    expect(events.last['scrollY'], -6);
    down(5);
    down(6);
    down(7);
    up(7);
    up(6);
    up(5);
    expect(phases(), ['down', 'up', 'scroll']);
    gestures.reset();
  });

  testWidgets(
    'Trackpad hover accumulates small moves and a drag cancels once',
    (tester) async {
      gestures.mode = SurfaceMode.trackpad;
      down(1);
      move(1, 12, 20);
      move(1, 20, 20);
      up(1);
      expect(gestures.cursor.value, const Offset(.6, .5));
      down(2);
      await tester.pump(const Duration(milliseconds: 450));
      move(2, 30, 20);
      send(const PointerCancelEvent(pointer: 2));
      up(2);
      gestures.reset();
      expect(phases(), ['hover', 'down', 'move', 'cancel']);
      expect(gestures.cursor.value, isNull);
    },
  );

  testWidgets(
    'A new contact replaces the idle timeout and cancels stale holds',
    (tester) async {
      down(1);
      up(1);
      await tester.pump(const Duration(milliseconds: 2800));
      down(2);
      move(2, 12, 20);
      await tester.pump(const Duration(milliseconds: 210));
      expect(gestures.cursor.value, const Offset(.1, .2));
      down(3);
      await tester.pump(const Duration(milliseconds: 450));
      move(2, 16, 20);
      up(2);
      up(3);
      expect(phases(), ['down', 'up', 'down', 'up']);
      expect(events[2]['buttons'], kSecondaryMouseButton);
      await tester.pump(const Duration(seconds: 3));
      expect(gestures.cursor.value, isNull);
    },
  );

  testWidgets('A second finger ends a mouse drag without clicking again', (
    tester,
  ) async {
    down(1);
    move(1, 90, 80);
    down(2);
    up(1);
    up(2);
    expect(phases(), ['down', 'move', 'up']);
    down(3);
    gestures.reset();
    await tester.pump(const Duration(seconds: 1));
    expect(events, hasLength(3));
  });
}
