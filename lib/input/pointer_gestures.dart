import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter/services.dart' show Size;

import '../core/models.dart';
import 'runtime_input.dart';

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
  Offset _origin = Offset.zero, _last = Offset.zero;
  double _scrollMotion = 0;
  bool _pair = false, _consumed = false, _drag = false, _moving = false;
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
    _drag = true;
    _send('down', buttons: kPrimaryMouseButton);
  }

  void _finishDrag({bool cancel = false}) {
    if (!_drag) return;
    _send(cancel ? 'cancel' : 'up');
    _drag = false;
  }

  Offset _fraction(Offset p, Size size) =>
      Offset(p.dx / size.width, p.dy / size.height);

  void handle(PointerEvent e, Size size) {
    if (size.isEmpty) return;
    if (mode == SurfaceMode.touch || e.kind != PointerDeviceKind.touch) {
      if (e.kind == PointerDeviceKind.mouse && _contacts.isEmpty) {
        cursor.value = null;
      }
      router.pointer(e, size);
      return;
    }
    final id = e.pointer, point = e.localPosition;
    if (e is PointerDownEvent) {
      _idle?.cancel();
      _contacts[id] = point;
      if (_contacts.length == 1) {
        _origin = _last = point;
        _moving = _consumed = _pair = false;
        _scrollMotion = 0;
        _move(mode == SurfaceMode.mouse ? _fraction(point, size) : _position);
        _hold = Timer(_delay, () {
          if (_moving || _consumed || _pair || _contacts.length != 1) return;
          if (mode == SurfaceMode.mouse) {
            _click(kSecondaryMouseButton);
            _consumed = true;
          } else {
            _beginDrag();
          }
        });
      } else {
        _hold?.cancel();
        if (_pair || _moving || _drag || _contacts.length > 2) _consumed = true;
        _finishDrag();
        _pair = true;
      }
      return;
    }
    if (!_contacts.containsKey(id)) return;
    if (e is PointerCancelEvent) {
      reset();
      return;
    }
    if (e is PointerUpEvent) {
      _hold?.cancel();
      _contacts.remove(id);
      if (_contacts.isNotEmpty) return;
      if (_drag) {
        _finishDrag();
      } else if (!_consumed && !_moving) {
        _click(_pair ? kSecondaryMouseButton : kPrimaryMouseButton);
      }
      _idle = Timer(const Duration(seconds: 3), () => cursor.value = null);
      return;
    }
    if (e is! PointerMoveEvent || _consumed) return;
    final delta = point - _contacts[id]!;
    _contacts[id] = point;
    if (_pair) {
      if (_contacts.length != 2) return;
      _scrollMotion += delta.distance;
      if (_scrollMotion > _slop) {
        _moving = true;
        _send('scroll', scroll: -delta * .5);
      }
      return;
    }
    if (!_drag && !_moving && (point - _origin).distance < _slop) return;
    _hold?.cancel();
    _moving = true;
    if (mode == SurfaceMode.mouse) {
      if (!_drag) _beginDrag();
      _move(_fraction(point, size));
    } else {
      _move(_position + _fraction((point - _last) * speed, size));
    }
    _last = point;
    _send(_drag ? 'move' : 'hover', buttons: _drag ? kPrimaryMouseButton : 0);
  }

  void reset() {
    _hold?.cancel();
    _idle?.cancel();
    _finishDrag(cancel: true);
    _contacts.clear();
    cursor.value = null;
  }

  void dispose() {
    reset();
    cursor.dispose();
  }
}
