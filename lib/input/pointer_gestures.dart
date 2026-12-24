import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter/services.dart' show Size;

import '../core/models.dart';
import 'runtime_input.dart';

enum _Gesture { tap, pair, drag, hover, consumed }

/// Converts only fingers on the content viewport. Hardware mice, pens, native
/// multi-touch and the controls layered above it keep independent routes.
class PointerGestures {
  PointerGestures(this.router, this.mode, this.speed);
  final InputRouter router;
  SurfaceMode mode;
  final double speed;
  final cursor = ValueNotifier<Offset?>(null);
  final _contacts = <int, Offset>{};
  Timer? _hold, _idle;
  Offset _position = const Offset(.5, .5);
  late Offset _anchor;
  double _scrollMotion = 0;
  _Gesture _gesture = _Gesture.consumed;
  static const _slop = 5.0;
  static const _delay = Duration(milliseconds: 420);

  void _move(Offset position) {
    _position = Offset(position.dx.clamp(0, 1), position.dy.clamp(0, 1));
    cursor.value = _position;
  }

  void _send(String phase, {int buttons = 0, Offset? scroll}) {
    router.routePointer({
      'kind': 'pointer',
      'device': 'mouse',
      'pointer': -1,
      'phase': phase,
      'x': _position.dx,
      'y': _position.dy,
      'buttons': buttons,
      'pressure': buttons == 0 ? 0.0 : 1.0,
      if (scroll != null) ...{'scrollX': scroll.dx, 'scrollY': scroll.dy},
    });
  }

  void _click(int button) {
    _send('down', buttons: button);
    _send('up');
  }

  void _beginDrag() {
    _gesture = _Gesture.drag;
    _send('down', buttons: kPrimaryMouseButton);
  }

  Offset _fraction(Offset p, Size size) =>
      Offset(p.dx / size.width, p.dy / size.height);

  void _down(int id, Offset point, Size size) {
    _contacts[id] = point;
    if (_contacts.length > 1) {
      _hold?.cancel();
      if (_gesture == _Gesture.drag) _send('up');
      _gesture = _gesture == _Gesture.tap ? _Gesture.pair : _Gesture.consumed;
      _scrollMotion = 0;
      return;
    }

    _idle?.cancel();
    _anchor = point;
    _gesture = _Gesture.tap;
    _move(mode == SurfaceMode.mouse ? _fraction(point, size) : _position);
    _hold = Timer(_delay, () {
      if (mode == SurfaceMode.mouse) {
        _gesture = _Gesture.consumed;
        _click(kSecondaryMouseButton);
      } else {
        _beginDrag();
      }
    });
  }

  void _up(int id) {
    _hold?.cancel();
    _contacts.remove(id);
    if (_contacts.isNotEmpty) return;
    switch (_gesture) {
      case _Gesture.drag:
        _send('up');
      case _Gesture.tap:
        _click(kPrimaryMouseButton);
      case _Gesture.pair:
        if (_scrollMotion <= _slop) _click(kSecondaryMouseButton);
      case _Gesture.hover || _Gesture.consumed:
        break;
    }
    _gesture = _Gesture.consumed;
    _idle = Timer(const Duration(seconds: 3), () => cursor.value = null);
  }

  void _motion(int id, Offset point, Size size) {
    if (_gesture == _Gesture.consumed) return;
    final previous = _contacts[id]!;
    _contacts[id] = point;
    if (_gesture == _Gesture.pair) {
      if (_contacts.length != 2) return;
      final delta = point - previous;
      _scrollMotion += delta.distance;
      if (_scrollMotion > _slop) _send('scroll', scroll: -delta * .5);
      return;
    }
    final delta = point - _anchor;
    if (_gesture == _Gesture.tap) {
      if (delta.distance < _slop) return;
      _hold?.cancel();
      if (mode == SurfaceMode.mouse) {
        _beginDrag();
      } else {
        _gesture = _Gesture.hover;
      }
    }
    _anchor = point;
    _move(
      mode == SurfaceMode.mouse
          ? _fraction(point, size)
          : _position + _fraction(delta * speed, size),
    );
    final drag = _gesture == _Gesture.drag;
    _send(drag ? 'move' : 'hover', buttons: drag ? kPrimaryMouseButton : 0);
  }

  void handle(PointerEvent event, Size size) {
    if (size.isEmpty) return;
    if (mode == SurfaceMode.touch || event.kind != PointerDeviceKind.touch) {
      if (event.kind == PointerDeviceKind.mouse && _contacts.isEmpty) {
        cursor.value = null;
      }
      router.pointer(event, size);
      return;
    }
    final id = event.pointer;
    if (event is PointerDownEvent) return _down(id, event.localPosition, size);
    if (!_contacts.containsKey(id)) return;
    switch (event) {
      case PointerCancelEvent():
        reset();
      case PointerUpEvent():
        _up(id);
      case PointerMoveEvent():
        _motion(id, event.localPosition, size);
    }
  }

  void reset() {
    _hold?.cancel();
    _idle?.cancel();
    if (_gesture == _Gesture.drag) _send('cancel');
    _gesture = _Gesture.consumed;
    _contacts.clear();
    cursor.value = null;
  }

  void dispose() {
    reset();
    cursor.dispose();
  }
}
