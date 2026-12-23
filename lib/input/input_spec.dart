part of '../core/models.dart';

enum InputMode {
  direct('无屏幕按键'),
  strip('快捷键栏'),
  layout('自定义布局'),
  keyboard('完整键盘'),
  preset('预设按键');

  const InputMode(this.label);
  final String label;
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
        value.characters.length > 24) {
      throw const FormatException('按键名称需为 1 至 24 个字符');
    }
    return value;
  }

  static List<String> chord(Object? value) {
    if (value is! List ||
        value.isEmpty ||
        value.length > 8 ||
        !value.every(validTarget) ||
        value.toSet().length != value.length) {
      throw const FormatException('组合键需包含 1 至 8 个不同的键名');
    }
    return List<String>.unmodifiable(value);
  }

  static List<OverlayKey> parseButtons(Object? raw) {
    if (raw is! List || raw.length > maxButtons) {
      throw const FormatException('布局最多支持 48 个按键');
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

  static Offset _landscape(Object? value, String label) {
    if (value case [final num x, final num y]
        when x >= 0 && x <= 1 && y >= 0 && y <= 1) {
      return Offset(x.toDouble(), y.toDouble());
    }
    throw FormatException('按键 $label 的横屏坐标需为两个 0 到 1 之间的数字');
  }

  static Map<String, List<String>> _directions(Object? value, bool hasPad) {
    if (value == null) return const {};
    if (value is! Map || !hasPad && value.isNotEmpty) {
      throw const FormatException('请为方向盘设置按键');
    }
    final result = <String, List<String>>{};
    for (final entry in value.entries) {
      final direction = PadDirection.values.named(entry.key);
      if (direction == null) throw const FormatException('方向盘按键无效');
      result[direction.name] = InputSpec.chord(entry.value);
    }
    return Map.unmodifiable(result);
  }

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

    final shape = data['shape'] ?? 'rect';
    if (shape != 'rect' && shape != 'circle') {
      throw const FormatException('未知按键形状');
    }
    final pad = data['pad'];
    if (pad != null &&
        (!['wasd', 'arrows'].contains(pad) || data['keys'] != null)) {
      throw const FormatException('方向盘需指定 wasd 或 arrows，不能同时设置组合键');
    }
    return OverlayKey(
      id: data['id'],
      hidden: data['hidden'] == true,
      pad: pad,
      directions: _directions(data['directions'], pad != null),
      label: label,
      x: field('x', 0, 1),
      y: field('y', 0, 1),
      landscape: data.containsKey('landscape')
          ? _landscape(data['landscape'], label)
          : null,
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
