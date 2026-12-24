import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../button_ids.dart';
import '../runtime_input.dart';

/// Listeners track each finger separately, including simultaneous modifiers.
class HeldKey extends StatefulWidget {
  const HeldKey({
    super.key,
    required this.onDown,
    required this.onUp,
    required this.builder,
  });
  final void Function(int) onDown;
  final void Function(int, bool) onUp;
  final Widget Function(bool) builder;
  @override
  State<HeldKey> createState() => _HeldKeyState();
}

class _HeldKeyState extends State<HeldKey> {
  final _held = <int>{};
  @override
  void dispose() {
    for (final id in _held) {
      widget.onUp(id, true);
    }
    super.dispose();
  }

  void _release(int id, bool cancel) {
    if (!mounted || !_held.remove(id)) return;
    widget.onUp(id, cancel);
    if (_held.isEmpty) setState(() {});
  }

  @override
  Widget build(BuildContext context) => Listener(
    behavior: HitTestBehavior.opaque,
    onPointerDown: (e) {
      _held.add(e.pointer);
      widget.onDown(e.pointer);
      if (_held.length == 1) setState(() {});
    },
    onPointerUp: (e) => _release(e.pointer, false),
    onPointerCancel: (e) => _release(e.pointer, true),
    child: widget.builder(_held.isNotEmpty),
  );
}

class RuntimeKeyboard extends StatefulWidget {
  const RuntimeKeyboard({
    super.key,
    required this.router,
    required this.shortcuts,
    required this.compact,
    required this.onCompact,
    required this.top,
    required this.onMove,
    required this.onHide,
    required this.feedback,
  });
  final InputRouter router;
  final List<String> shortcuts;
  final bool compact;
  final bool top;
  final VoidCallback onMove;
  final ValueChanged<bool> onCompact;
  final VoidCallback onHide;
  final VoidCallback feedback;
  @override
  State<RuntimeKeyboard> createState() => _RuntimeKeyboardState();
}

enum _Press { regular, modifier, chordModifier }

class _RuntimeKeyboardState extends State<RuntimeKeyboard> {
  int _page = 0;
  bool _large = false;
  static const _modifiers = {'ControlLeft', 'ShiftLeft', 'AltLeft', 'MetaLeft'};
  static const _symbols = {
    'Minus': '-',
    'Equal': '=',
    'Backquote': '`',
    'BracketLeft': '[',
    'BracketRight': ']',
    'Backslash': r'\',
    'Semicolon': ';',
    'Quote': "'",
    'Comma': ',',
    'Period': '.',
    'Slash': '/',

    'Delete': 'Del',
    'ArrowLeft': '←',
    'ArrowRight': '→',
    'ArrowUp': '↑',
    'ArrowDown': '↓',
    'NumpadAdd': '+',
    'NumpadSubtract': '−',
    'NumpadMultiply': '×',
    'NumpadDivide': '÷',
    'NumpadDecimal': '.',
    'NumpadEnter': 'Enter',
  };
  final _sticky = <String>{};
  final _held = <int, _Press>{};

  void _clearSticky({bool cancel = false}) {
    for (final code in _sticky) {
      widget.router.release('sticky:$code', cancel: cancel);
    }
    _sticky.clear();
  }

  @override
  void dispose() {
    _clearSticky(cancel: true);
    super.dispose();
  }

  void _down(int id, String code) {
    widget.feedback();
    if (_modifiers.contains(code)) {
      _held[id] = _Press.modifier;
    } else {
      _held.updateAll(
        (_, press) => press == _Press.modifier ? _Press.chordModifier : press,
      );
      _held[id] = _Press.regular;
    }
    widget.router.press(id, code);
  }

  void _up(int id, String code, bool cancel) {
    final press = _held.remove(id);
    if (!cancel && press == _Press.modifier) {
      // Transfer the hold before releasing the finger to avoid a spurious key-up.
      if (_sticky.add(code)) {
        widget.router.press('sticky:$code', code);
      } else {
        _sticky.remove(code);
        widget.router.release('sticky:$code');
      }
      setState(() {});
    }
    widget.router.release(id, cancel: cancel);
    if (press != _Press.regular ||
        _sticky.isEmpty ||
        _held.containsValue(_Press.regular)) {
      return;
    }
    _clearSticky(cancel: cancel);
    if (!cancel) return setState(() {});
    // Disposal of a held key can occur during a widget rebuild.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) setState(() {});
    });
  }

  List<List<String>> get _rows => switch (_page) {
    0 => [
      [
        'Escape',
        for (final n in '1234567890'.split('')) 'Digit$n',
        'Backspace',
      ],
      ['Tab', for (final c in 'QWERTYUIOP'.split('')) 'Key$c'],
      ['CapsLock', for (final c in 'ASDFGHJKL'.split('')) 'Key$c', 'Enter'],
      [
        'ShiftLeft',
        for (final c in 'ZXCVBNM'.split('')) 'Key$c',
        'Comma',
        'Period',
        'ArrowUp',
      ],
      [
        'ControlLeft',
        'MetaLeft',
        'AltLeft',
        'Space',
        'ArrowLeft',
        'ArrowDown',
        'ArrowRight',
      ],
    ],
    1 => [
      [for (int i = 1; i <= 12; i++) 'F$i'],
      ['Escape', 'Insert', 'Delete', 'Home', 'End', 'PageUp', 'PageDown'],
      [
        'Backquote',
        'Minus',
        'Equal',
        'BracketLeft',
        'BracketRight',
        'Backslash',
        'Semicolon',
        'Quote',
        'Slash',
      ],
      ['PrintScreen', 'ScrollLock', 'Pause', 'Backspace', 'Enter', 'ArrowUp'],
      [
        'ControlLeft',
        'ShiftLeft',
        'AltLeft',
        'MetaLeft',
        'ArrowLeft',
        'ArrowDown',
        'ArrowRight',
      ],
    ],
    _ => [
      ['NumLock', 'NumpadDivide', 'NumpadMultiply', 'NumpadSubtract'],
      ['Numpad7', 'Numpad8', 'Numpad9', 'NumpadAdd'],
      ['Numpad4', 'Numpad5', 'Numpad6', 'Backspace'],
      ['Numpad1', 'Numpad2', 'Numpad3', 'NumpadEnter'],
      ['ControlLeft', 'Numpad0', 'NumpadDecimal', 'ShiftLeft'],
    ],
  };

  String _label(String code) => _symbols[code] ?? keyLabel(code, numpad: true);

  int _flex(String code) {
    if (widget.compact) return 1;
    return switch (code) {
      'Space' => 42,
      'CapsLock' || 'Tab' || 'ShiftLeft' || 'Enter' || 'Backspace' => 15,
      _ => 10,
    };
  }

  Widget _cap(String code) {
    final label =
        (widget.compact ? widget.router.panel?.actions[code]?.label : null) ??
        _label(code);
    return Expanded(
      flex: _flex(code),
      child: Padding(
        padding: const EdgeInsets.all(1.5),
        child: HeldKey(
          key: ValueKey(ButtonId.keyboard(code, compact: widget.compact)),
          onDown: (id) => _down(id, code),
          onUp: (id, cancel) => _up(id, code, cancel),
          builder: (held) => DecoratedBox(
            decoration: BoxDecoration(
              color: held || _sticky.contains(code)
                  ? const Color(0xff127bfa)
                  : const Color(0xb04b4f58),
              borderRadius: BorderRadius.circular(7),
            ),
            child: Center(
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 4),
                  child: code == 'Backspace'
                      ? const Icon(
                          Icons.backspace_outlined,
                          size: 17,
                          color: Colors.white,
                          semanticLabel: '退格',
                        )
                      : Text(
                          label,
                          style: TextStyle(
                            color: Colors.white,
                            fontWeight: FontWeight.w600,
                            fontSize: label.length > 2 ? 13 : 16,
                          ),
                        ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _collapse() => IconButton(
    tooltip: widget.compact ? '展开键盘' : '切换快捷键栏',
    onPressed: () {
      if (_held.isEmpty) widget.onCompact(!widget.compact);
    },
    padding: EdgeInsets.zero,
    icon: Icon(
      widget.compact ? Icons.keyboard_outlined : Icons.view_week_outlined,
      color: Colors.white,
      size: 20,
    ),
  );

  Widget _move() => IconButton(
    padding: EdgeInsets.zero,
    tooltip: widget.top ? '下移键盘' : '上移键盘',
    onPressed: widget.onMove,
    icon: Icon(
      widget.top
          ? Icons.vertical_align_bottom_rounded
          : Icons.vertical_align_top_rounded,
      size: 20,
      color: Colors.white70,
    ),
  );

  Widget _strip() => Align(
    alignment: widget.top ? Alignment.topCenter : Alignment.bottomCenter,
    child: ConstrainedBox(
      constraints: const BoxConstraints(maxWidth: 600),
      child: LayoutBuilder(
        builder: (context, box) {
          final keys = widget.shortcuts;
          final wrap = (box.maxWidth - 20 - 126) / keys.length < 35;
          final split = wrap ? (keys.length / 2).ceil() : keys.length;
          Widget keyRow(Iterable<String> group) => Expanded(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: group.map(_cap).toList(),
            ),
          );
          return Container(
            height: wrap ? 94 : 51,
            margin: const EdgeInsets.all(6),
            padding: const EdgeInsets.all(4),
            decoration: BoxDecoration(
              color: const Color(0xe61c2028),
              borderRadius: BorderRadius.circular(17),
            ),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    children: [
                      keyRow(keys.take(split)),
                      if (wrap) keyRow(keys.skip(split)),
                    ],
                  ),
                ),
                for (final action in [
                  _collapse(),
                  _move(),
                  IconButton(
                    tooltip: '收起键盘',
                    padding: EdgeInsets.zero,
                    onPressed: widget.onHide,
                    icon: const Icon(
                      Icons.keyboard_hide_outlined,
                      size: 20,
                      color: Colors.white,
                    ),
                  ),
                ])
                  SizedBox(width: 42, child: action),
              ],
            ),
          );
        },
      ),
    ),
  );

  @override
  Widget build(BuildContext context) {
    if (widget.compact) return _strip();
    const pages = ['字母', '功能', '数字'];
    return LayoutBuilder(
      builder: (context, box) {
        final h = math.min(
          _large ? 336.0 : 275.0,
          box.maxHeight *
              (box.maxHeight < 480
                  ? (_large ? .66 : .50)
                  : (_large ? .49 : .36)),
        );
        return Align(
          alignment: widget.top ? Alignment.topCenter : Alignment.bottomCenter,
          child: ConstrainedBox(
            constraints: BoxConstraints(maxWidth: _page == 2 ? 400 : 870),
            child: Container(
              height: h,
              padding: const EdgeInsets.fromLTRB(4, 2, 4, 5),
              decoration: BoxDecoration(
                color: const Color(0xe51c2028),
                borderRadius: BorderRadius.circular(16),
              ),
              child: Column(
                children: [
                  SizedBox(
                    height: math.min(40.0, h * .18),
                    child: Row(
                      children: [
                        for (final (i, title) in pages.indexed)
                          Expanded(
                            child: InkWell(
                              onTap: () {
                                if (_held.isEmpty && _page != i) {
                                  setState(() => _page = i);
                                }
                              },
                              child: Center(
                                child: FittedBox(
                                  fit: BoxFit.scaleDown,
                                  child: Text(
                                    title,
                                    style: TextStyle(
                                      fontSize: 13,
                                      fontWeight: FontWeight.w600,
                                      color: i == _page
                                          ? const Color(0xff82c1ff)
                                          : Colors.white70,
                                    ),
                                  ),
                                ),
                              ),
                            ),
                          ),
                        _collapse(),
                        IconButton(
                          padding: EdgeInsets.zero,
                          tooltip: _large ? '紧凑键盘' : '放大键盘',
                          onPressed: () => setState(() => _large = !_large),
                          icon: Icon(
                            _large
                                ? Icons.unfold_less_rounded
                                : Icons.unfold_more_rounded,
                            size: 20,
                            color: Colors.white70,
                          ),
                        ),
                        _move(),
                        IconButton(
                          padding: EdgeInsets.zero,
                          tooltip: '收起键盘',
                          onPressed: widget.onHide,
                          icon: const Icon(
                            Icons.keyboard_hide_outlined,
                            color: Colors.white,
                            size: 20,
                          ),
                        ),
                      ],
                    ),
                  ),
                  for (final row in _rows)
                    Expanded(
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: row.map(_cap).toList(),
                      ),
                    ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}
