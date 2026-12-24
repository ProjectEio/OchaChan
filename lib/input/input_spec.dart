part of '../core/models.dart';

enum InputMode {
  direct('无屏幕按键'),
  strip('快捷键栏'),
  layout('自定义布局'),
  keyboard('完整键盘'),
  preset('预设按键');

  const InputMode(this.label);
  final String label;

  bool get usesKeyboard => this == keyboard || this == strip;
}

enum TouchPreset {
  gamepad('标准手柄', Icons.gamepad_outlined, [
    OverlayKey._round('up', ['ArrowUp'], '上', .18, .63),
    OverlayKey._round('left', ['ArrowLeft'], '左', .01, .72),
    OverlayKey._round('right', ['ArrowRight'], '右', .35, .72),
    OverlayKey._round('down', ['ArrowDown'], '下', .18, .81),
    OverlayKey._round('y', ['GamepadY'], 'Y', .82, .63),
    OverlayKey._round('x', ['GamepadX'], 'X', .65, .72),
    OverlayKey._round('b', ['GamepadB'], 'B', .99, .72),
    OverlayKey._round('a', ['GamepadA'], 'A', .82, .81, 54),
  ]),
  desktop('桌面键盘', Icons.keyboard_alt_outlined, [
    OverlayKey._bar('key_Escape', ['Escape'], 'Esc', .05, .69),
    OverlayKey._bar('key_Tab', ['Tab'], 'Tab', .35, .69),
    OverlayKey._bar('key_ControlLeft', ['ControlLeft'], 'Ctrl', .65, .69),
    OverlayKey._bar('key_AltLeft', ['AltLeft'], 'Alt', .95, .69),
    OverlayKey._bar('key_ShiftLeft', ['ShiftLeft'], 'Shift', .05, .91),
    OverlayKey._bar('key_Space', ['Space'], 'Space', .35, .91),
    OverlayKey._bar('key_Enter', ['Enter'], 'Enter', .65, .91),
    OverlayKey._bar('key_Delete', ['Delete'], 'Del', .95, .91),
  ]),
  novel('阅读翻页', Icons.auto_stories_outlined, [
    OverlayKey._bar('auto', ['KeyA'], '自动', .04, .8, 58),
    OverlayKey._bar('skip', ['ControlLeft'], '快进', .29, .8, 58),
    OverlayKey._bar('log', ['PageUp'], '回看', .7, .8, 58),
    OverlayKey._bar('menu', ['Escape'], '返回', .96, .8, 58),
  ]),
  minimal('极简', Icons.adjust_rounded, [
    OverlayKey._round('a', ['GamepadA'], 'A', .97, .76, 60),
    OverlayKey._round('b', ['GamepadB'], 'B', .75, .86, 52),
  ]);

  const TouchPreset(this.label, this.icon, this.buttons);
  final String label;
  final IconData icon;
  final List<OverlayKey> buttons;
}

enum SurfaceMode {
  touch('原生触摸', Icons.touch_app_outlined, '保留多点触摸，位置与画面一一对应。'),
  mouse('点击定位', Icons.ads_click_rounded, '点按左键，长按右键，按住移动可拖拽。'),
  trackpad('触控板', Icons.mouse_outlined, '单指移动，轻点左键，长按拖拽。双指轻点右键，滑动滚动。');

  const SurfaceMode(this.label, this.icon, this.hint);
  final String label;
  final IconData icon;
  final String hint;
}

abstract final class InputSpec {
  static const defaultShortcuts = [
    'Escape',
    'Tab',
    'ControlLeft',
    'AltLeft',
    'ShiftLeft',
    'Enter',
  ];
  static const maxChord = 8;
  static const maxLabel = 24;
  static const maxButtons = 48;
  static const maxBindings = 128;
  static final _key = RegExp(r'^(?:[A-Za-z0-9_.-]{1,64}|HID:[0-9]{1,10})$');
  static bool validKey(Object? value) =>
      value is String && _key.hasMatch(value);

  static bool validTarget(Object? value) {
    return validKey(value) || (value is String && ButtonId.isTarget(value));
  }

  static String buttonLabel(Object? value) {
    if (value is! String ||
        value.trim().isEmpty ||
        value.characters.length > maxLabel) {
      throw const FormatException('按键名称需为 1 至 $maxLabel 个字符');
    }
    return value;
  }

  static List<String>? tryChord(Object? value) {
    if (value is! List || value.isEmpty || value.length > maxChord) return null;
    final keys = <String>{};
    for (final key in value) {
      if (!validTarget(key) || !keys.add(key)) return null;
    }
    return List.unmodifiable(keys);
  }

  static List<String> chord(Object? value) =>
      tryChord(value) ??
      (throw const FormatException('组合键需包含 1 至 $maxChord 个不同的键名'));

  static List<OverlayKey> parseButtons(Object? raw) {
    if (raw is! List || raw.length > maxButtons) {
      throw const FormatException('布局最多支持 $maxButtons 个按键');
    }
    final buttons = <OverlayKey>[];
    final ids = <String>{};
    for (final data in raw) {
      final key = OverlayKey.parse(data);
      if (!ids.add(key.id)) throw const FormatException('布局中的按键标识重复');
      buttons.add(key);
    }
    return buttons;
  }
}

/// Presentation and mapping overrides never replace the plugin's own action.
class ButtonEdit {
  const ButtonEdit({this.label, this.keys, this.hidden = false});
  final String? label;
  final List<String>? keys;
  final bool hidden;
  bool get isDefault => label == null && keys == null && !hidden;

  factory ButtonEdit.parse(Object? value) {
    if (value is! Map) throw const FormatException('按键设置无效');
    final label = value['label'];
    return ButtonEdit(
      label: label == null ? null : InputSpec.buttonLabel(label),
      keys: value['keys'] == null ? null : InputSpec.chord(value['keys']),
      hidden: value['hidden'] == true,
    );
  }

  Map<String, dynamic> toJson() => {
    if (label != null) 'label': label,
    if (keys != null) 'keys': keys,
    if (hidden) 'hidden': true,
  };
}

enum PadDirection {
  up('上', 'ArrowUp', 'KeyW'),
  right('右', 'ArrowRight', 'KeyD'),
  down('下', 'ArrowDown', 'KeyS'),
  left('左', 'ArrowLeft', 'KeyA');

  const PadDirection(this.label, this.arrow, this.wasd);
  final String label, arrow, wasd;
  String code(String mapping) => mapping == 'wasd' ? wasd : arrow;
}

/// Coordinates are fractions of the available travel after reserving key size.
class OverlayKey {
  const OverlayKey._round(
    String id,
    List<String> keys,
    String label,
    double x,
    double y, [
    double diameter = 48,
  ]) : this(
         id: id,
         label: label,
         keys: keys,
         x: x,
         y: y,
         width: diameter,
         height: diameter,
         circle: true,
       );

  const OverlayKey._bar(
    String id,
    List<String> keys,
    String label,
    double x,
    double y, [
    double width = 68,
  ]) : this(
         id: id,
         label: label,
         keys: keys,
         x: x,
         y: y,
         width: width,
         height: 40,
       );

  const OverlayKey({
    required this.id,
    required this.label,
    required this.x,
    required this.y,
    this.keys = const [],
    this.hidden = false,
    this.landscape,
    this.width = 60,
    this.height = 48,
    this.circle = false,
    this.pad,
    this.directions = const {},
  });
  final String id;
  String get buttonId => ButtonId.layout(id);
  final bool hidden;
  final String label;
  final List<String> keys;
  final double x, y, width, height;
  final Offset? landscape;
  Offset position(bool wide) =>
      wide && landscape != null ? landscape! : Offset(x, y);
  final bool circle;
  final String? pad;
  final Map<String, List<String>> directions;
  String directionId(PadDirection direction) => '$buttonId/${direction.name}';

  factory OverlayKey.parse(Object? data) {
    if (data is! Map || !ButtonId.validLocal(data['id'])) {
      throw const FormatException('缺少有效的按键标识');
    }
    final label = InputSpec.buttonLabel(data['label']);
    double field(String name, double min, double max, [double? initial]) {
      final n = data[name] ?? initial;
      if (n is! num || !n.isFinite || n < min || n > max) {
        throw FormatException('按键 $label 的 $name 超出范围');
      }
      return n.toDouble();
    }

    Offset? landscape;
    if (data.containsKey('landscape')) {
      if (data['landscape'] case [final num x, final num y]
          when x >= 0 && x <= 1 && y >= 0 && y <= 1) {
        landscape = Offset(x.toDouble(), y.toDouble());
      } else {
        throw FormatException('按键 $label 的横屏坐标需为两个 0 到 1 之间的数字');
      }
    }
    final shape = data['shape'] ?? 'rect';
    if (shape != 'rect' && shape != 'circle') {
      throw const FormatException('未知按键形状');
    }
    final pad = data['pad'];
    final directions = data['directions'] ?? {};
    if (directions is! Map ||
        (directions.isNotEmpty && pad == null) ||
        !directions.keys.every(
          (k) => PadDirection.values.any((d) => d.name == k),
        )) {
      throw const FormatException('方向盘按键无效');
    }
    if (pad != null &&
        (!['wasd', 'arrows'].contains(pad) || data['keys'] != null)) {
      throw const FormatException('方向盘需指定 wasd 或 arrows，不能同时设置组合键');
    }
    return OverlayKey(
      id: data['id'],
      hidden: data['hidden'] == true,
      pad: pad,
      directions: Map.unmodifiable({
        for (final e in directions.entries)
          e.key as String: InputSpec.chord(e.value),
      }),
      label: label,
      x: field('x', 0, 1),
      y: field('y', 0, 1),
      landscape: landscape,
      width: field('width', pad == null ? 28 : 92, 200, pad == null ? 60 : 132),
      height: field('height', 28, 160, 48),
      circle: pad != null || shape == 'circle',
      keys: pad == null ? InputSpec.chord(data['keys']) : const [],
    );
  }

  OverlayKey move(double dx, double dy, {bool wide = false}) {
    final target = position(wide) + Offset(dx, dy);
    final next = Offset(target.dx.clamp(0.0, 1.0), target.dy.clamp(0.0, 1.0));
    return wide && landscape != null
        ? withPositions(position(false), next)
        : withPositions(next, landscape);
  }

  OverlayKey withPositions(
    Offset normal,
    Offset? horizontal, {
    String? newId,
    bool? hidden,
  }) => OverlayKey(
    id: newId ?? id,
    label: label,
    keys: keys,
    hidden: hidden ?? this.hidden,
    pad: pad,
    directions: directions,
    x: normal.dx,
    y: normal.dy,
    landscape: horizontal,
    width: width,
    height: height,
    circle: circle,
  );
  Map<String, dynamic> toJson() => {
    'id': id,
    if (hidden) 'hidden': true,
    'label': label,
    'x': x,
    'y': y,
    if (landscape != null) 'landscape': [landscape!.dx, landscape!.dy],
    'width': width,
    'height': height,
    'shape': circle ? 'circle' : 'rect',
    if (pad != null) 'pad': pad,
    if (directions.isNotEmpty) 'directions': directions,
    if (pad == null) 'keys': keys,
  };
}
