import 'package:flutter/foundation.dart' show ValueListenable;
import 'package:flutter/gestures.dart';
import 'package:flutter/services.dart';

import 'plugin_panel.dart';

typedef InputPacket = Map<String, Object>;

bool reservedKey(LogicalKeyboardKey key) => const [
  LogicalKeyboardKey.goBack,
  LogicalKeyboardKey.browserBack,
  LogicalKeyboardKey.audioVolumeUp,
  LogicalKeyboardKey.audioVolumeDown,
  LogicalKeyboardKey.audioVolumeMute,
  LogicalKeyboardKey.power,
].contains(key);

String physicalCode(PhysicalKeyboardKey key) {
  final usage = key.usbHidUsage;
  if (usage >= 0x70004 && usage <= 0x7001d) {
    return 'Key${String.fromCharCode(65 + usage - 0x70004)}';
  }
  if (usage >= 0x7001e && usage <= 0x70027) {
    return 'Digit${(usage - 0x7001e + 1) % 10}';
  }
  if (usage >= 0x7003a && usage <= 0x70045) return 'F${usage - 0x7003a + 1}';
  if (usage >= 0x70059 && usage <= 0x70062) {
    return 'Numpad${(usage - 0x70059 + 1) % 10}';
  }
  return const {
        0x70028: 'Enter',
        0x70029: 'Escape',
        0x7002a: 'Backspace',
        0x7002b: 'Tab',
        0x7002c: 'Space',
        0x7002d: 'Minus',
        0x7002e: 'Equal',
        0x7002f: 'BracketLeft',
        0x70030: 'BracketRight',
        0x70031: 'Backslash',
        0x70033: 'Semicolon',
        0x70034: 'Quote',
        0x70035: 'Backquote',
        0x70036: 'Comma',
        0x70037: 'Period',
        0x70038: 'Slash',
        0x70039: 'CapsLock',
        0x70046: 'PrintScreen',
        0x70047: 'ScrollLock',
        0x70048: 'Pause',
        0x70049: 'Insert',
        0x7004a: 'Home',
        0x7004b: 'PageUp',
        0x7004c: 'Delete',
        0x7004d: 'End',
        0x7004e: 'PageDown',
        0x7004f: 'ArrowRight',
        0x70050: 'ArrowLeft',
        0x70051: 'ArrowDown',
        0x70052: 'ArrowUp',
        0x70053: 'NumLock',
        0x70054: 'NumpadDivide',
        0x70055: 'NumpadMultiply',
        0x70056: 'NumpadSubtract',
        0x70057: 'NumpadAdd',
        0x70058: 'NumpadEnter',
        0x70063: 'NumpadDecimal',
        0x700e0: 'ControlLeft',
        0x700e1: 'ShiftLeft',
        0x700e2: 'AltLeft',
        0x700e3: 'MetaLeft',
        0x700e4: 'ControlRight',
        0x700e5: 'ShiftRight',
        0x700e6: 'AltRight',
        0x700e7: 'MetaRight',
        0x5ff11: 'GamepadA',
        0x5ff12: 'GamepadB',
        0x5ff13: 'GamepadC',
        0x5ff14: 'GamepadL1',
        0x5ff15: 'GamepadL2',
        0x5ff16: 'GamepadMode',
        0x5ff17: 'GamepadR1',
        0x5ff18: 'GamepadR2',
        0x5ff19: 'GamepadSelect',
        0x5ff1a: 'GamepadStart',
        0x5ff1b: 'GamepadL3',
        0x5ff1c: 'GamepadR3',
        0x5ff1f: 'GamepadZ',
        0x5ff1d: 'GamepadX',
        0x5ff1e: 'GamepadY',
      }[usage] ??
      'HID:$usage';
}

// Android's virtual keyboards (including remote controls) can omit scan
// codes. Flutter then uses a platform-specific physical ID. Keep real USB
// positions layout-independent and translate only those synthetic events.
String eventCode(KeyEvent event) {
  final usage = event.physicalKey.usbHidUsage;
  if (usage & LogicalKeyboardKey.planeMask == LogicalKeyboardKey.androidPlane) {
    final key = event.logicalKey;
    final id = key.keyId;
    if (id >= LogicalKeyboardKey.keyA.keyId &&
        id <= LogicalKeyboardKey.keyZ.keyId) {
      return 'Key${String.fromCharCode(id).toUpperCase()}';
    }
    if (id >= LogicalKeyboardKey.digit0.keyId &&
        id <= LogicalKeyboardKey.digit9.keyId) {
      return 'Digit${String.fromCharCode(id)}';
    }
    if (key == LogicalKeyboardKey.space) return 'Space';
    final compact = key.keyLabel.replaceAll(' ', '');
    if (_keyCodes.contains(compact)) return compact;
  }
  return physicalCode(event.physicalKey);
}

final _keyCodes = <String>{
  for (final key in PhysicalKeyboardKey.knownPhysicalKeys) physicalCode(key),
};

String keyLabel(String code, {bool numpad = false}) {
  if (code.length == 4 && code.startsWith('Key')) {
    final key = code.codeUnitAt(3);
    if (key >= 65 && key <= 90) return code[3];
  }
  if ((code.length == 6 && code.startsWith('Digit')) ||
      (numpad && code.length == 7 && code.startsWith('Numpad'))) {
    final digit = code.codeUnitAt(code.length - 1);
    if (digit >= 48 && digit <= 57) return code[code.length - 1];
  }
  return switch (code) {
    'Escape' => 'Esc',
    'ControlLeft' => 'Ctrl',
    'ControlRight' => 'CtrlRight',
    'AltLeft' => 'Alt',
    'ShiftLeft' => 'Shift',
    'MetaLeft' => 'Meta',
    _ => code,
  };
}

int _device(String code) {
  if (code.startsWith('Gamepad')) return 3;
  if (code.startsWith('Mouse') ||
      code.startsWith('Wheel') ||
      code.startsWith('action:')) {
    return 1;
  }
  return 2;
}

class _Hold {
  _Hold(this.device);
  final int device;
  int count = 1;
}

/// A source owns a chord until its release. Shared keys stay pressed until
/// the last finger or hardware key holding them is released.
class InputRouter {
  InputRouter(this.bindings, this.emit);
  final Map<String, List<String>> bindings;
  final void Function(InputPacket packet) emit;
  final _sources = <Object, List<String>>{};
  final _held = <String, _Hold>{};
  final _pointers = <int>{};
  final _capturedMouse = <int>{};
  ValueListenable<PluginPanel?>? _panels;
  ValueListenable<PluginPanel?>? get panels => _panels;
  PluginPanel? get panel => _panels?.value;

  set panels(ValueListenable<PluginPanel?>? next) {
    _panels?.removeListener(_cancelUnavailable);
    _panels = next;
    next?.addListener(_cancelUnavailable);
    _cancelUnavailable();
  }

  void _cancelUnavailable() {
    if (_sources.isEmpty) return;
    final missing = _sources.entries.where((entry) => !available(entry.value));
    for (final source in missing.map((e) => e.key).toList()) {
      release(source, cancel: true);
    }
  }

  bool available(Iterable<String> keys) => keys.every(
    (key) =>
        !key.startsWith('action:') || panel?.actions.containsKey(key) == true,
  );

  bool buttonPressed(String id, int pointer) =>
      _sources.containsKey((id, pointer));

  bool pressButton(
    String id,
    int pointer,
    List<String> keys, {
    bool preview = false,
  }) => _press((id, pointer), keys, 1, preview: preview);

  void releaseButton(String id, int pointer, {bool cancel = false}) =>
      release((id, pointer), cancel: cancel);

  void press(Object source, String code) {
    _press(source, bindings[code] ?? [code], _device(code));
  }

  bool _press(
    Object source,
    List<String> keys,
    int device, {
    bool preview = false,
  }) {
    if (_sources.containsKey(source) ||
        keys.isEmpty ||
        (!preview && !available(keys)))
      return false;
    _sources[source] = List<String>.unmodifiable(keys);
    for (final key in keys) {
      final hold = _held[key];
      if (hold != null) {
        hold.count++;
        continue;
      }
      _held[key] = _Hold(key.startsWith('action:') ? device : _device(key));
      _key(key, 'down');
    }
    return true;
  }

  void release(Object source, {bool cancel = false}) {
    final keys = _sources.remove(source);
    if (keys == null) return;
    for (final key in keys.reversed) {
      if (--_held[key]!.count != 0) continue;
      _key(key, cancel ? 'cancel' : 'up');
      _held.remove(key);
    }
  }

  void _key(String key, String phase) {
    final action = key.startsWith('action:');
    emit({
      'kind': action ? 'action' : 'key',
      'phase': phase,
      'code': action ? key.substring(7) : key,
      'device': _held[key]!.device,
    });
  }

  bool hardware(KeyEvent event) {
    if (reservedKey(event.logicalKey)) return false;
    final source = event.physicalKey;
    if (event is KeyDownEvent) {
      final raw = physicalCode(source);
      press(source, bindings.containsKey(raw) ? raw : eventCode(event));
    } else if (event is KeyUpEvent) {
      release(source);
    } else if (event is KeyRepeatEvent && _sources.containsKey(source)) {
      _key(_sources[source]!.last, 'repeat');
    }
    return true;
  }

  void pointer(PointerEvent event, Size size) {
    if (size.isEmpty) return;
    final id = event.pointer;
    final phase = switch (event) {
      PointerDownEvent() => 'down',
      PointerMoveEvent() => 'move',
      PointerUpEvent() => 'up',
      PointerCancelEvent() => 'cancel',
      PointerHoverEvent() => 'hover',
      PointerScrollEvent() => 'scroll',
      _ => null,
    };
    if (phase == null) return;
    switch (phase) {
      case 'down':
        _pointers.add(id);
      case 'move':
        if (!_pointers.contains(id)) return;
      case 'up' || 'cancel':
        if (!_pointers.remove(id)) return;
    }
    routePointer({
      'kind': 'pointer',
      'phase': phase,
      'pointer': id,
      'device': event.kind.name,
      'x': (event.localPosition.dx / size.width).clamp(0.0, 1.0),
      'y': (event.localPosition.dy / size.height).clamp(0.0, 1.0),
      'buttons': event.buttons,
      'pressure': event.pressure,
      if (event is PointerScrollEvent) ...{
        'scrollX': event.scrollDelta.dx,
        'scrollY': event.scrollDelta.dy,
      },
    });
  }

  void routePointer(InputPacket packet) {
    if (packet['device'] != 'mouse') return emit(packet);
    final pointer = packet['pointer'] as int;
    final source = ('mouse', pointer);
    final phase = packet['phase'];
    if (_capturedMouse.contains(pointer)) {
      if (phase == 'up' || phase == 'cancel') {
        _capturedMouse.remove(pointer);
        release(source, cancel: phase == 'cancel');
      }
      return;
    }
    final code = switch (phase) {
      'scroll' => switch (packet['scrollY'] as num) {
        < 0 => 'WheelUp',
        > 0 => 'WheelDown',
        _ => null,
      },
      'down' => switch (packet['buttons']) {
        kPrimaryMouseButton => 'MouseLeft',
        kSecondaryMouseButton => 'MouseRight',
        kMiddleMouseButton => 'MouseMiddle',
        _ => null,
      },
      _ => null,
    };
    if (code == null) return emit(packet);
    if (!bindings.containsKey(code) &&
        panel?.pointerCodes.contains(code) != true) {
      return emit(packet);
    }
    if (phase == 'down') _capturedMouse.add(pointer);
    press(source, code);
    if (phase == 'scroll') release(source);
  }

  void reset() {
    for (final source in _sources.keys.toList().reversed) {
      release(source, cancel: true);
    }
    _pointers.clear();
    _capturedMouse.clear();
    emit({'kind': 'reset'});
  }
}
