part of 'models.dart';

enum ProfilePlan {
  desktop('桌面键盘', Icons.keyboard_alt_outlined),
  gamepad('横屏手柄', Icons.sports_esports_outlined),
  touch('竖屏触控', Icons.touch_app_outlined),
  still('静态展示', Icons.panorama_outlined);

  const ProfilePlan(this.label, this.icon);
  final String label;
  final IconData icon;

  String get summary => switch (this) {
    desktop => '触控板 · 快捷键',
    gamepad => '八向方向盘 · ABXY',
    touch => '隐藏虚拟按键',
    still => '静止 · 无按键',
  };

  ContainerProfile create() {
    final profile = ContainerProfile();
    switch (this) {
      case desktop:
        profile.direction = ScreenDirection.landscape;
        profile.inputMode = InputMode.strip;
        profile.preset = TouchPreset.desktop;
        profile.pointer = SurfaceMode.trackpad;
        profile.confirmExit = true;
      case gamepad:
        profile.direction = ScreenDirection.landscape;
        profile.ratio = ViewRatio.wide;
        profile.inputMode = InputMode.layout;
        profile.customKeys = const [
          OverlayKey(
            id: 'directions',
            label: '方向盘',
            x: .06,
            y: .83,
            width: 144,
            circle: true,
            pad: 'arrows',
          ),
          OverlayKey(
            id: 'a',
            label: 'A',
            x: .89,
            y: .94,
            width: 52,
            circle: true,
            keys: ['GamepadA'],
          ),
          OverlayKey(
            id: 'b',
            label: 'B',
            x: .975,
            y: .76,
            width: 50,
            circle: true,
            keys: ['GamepadB'],
          ),
          OverlayKey(
            id: 'x',
            label: 'X',
            x: .805,
            y: .76,
            width: 50,
            circle: true,
            keys: ['GamepadX'],
          ),
          OverlayKey(
            id: 'y',
            label: 'Y',
            x: .89,
            y: .58,
            width: 50,
            circle: true,
            keys: ['GamepadY'],
          ),
        ];
      case touch:
        profile.direction = ScreenDirection.portrait;
      case still:
        profile.speed = 0;
        profile.showTitle = false;
        profile.haptics = false;
    }
    return profile;
  }
}

enum ViewRatio {
  screen('铺满屏幕', null),
  wide('16:9', 16 / 9),
  classic('4:3', 4 / 3),
  portrait('9:16', 9 / 16);

  const ViewRatio(this.label, this.value);
  final String label;
  final double? value;
}

enum ScreenDirection {
  auto('跟随系统'),
  landscape('横屏'),
  portrait('竖屏');

  const ScreenDirection(this.label);
  final String label;
}

typedef ButtonPositions = Map<String, Map<String, List<double>>>;

ButtonPositions readPositions(Object? raw) {
  if (raw is! Map) return {};
  return {
    for (final preset in TouchPreset.values)
      if (raw[preset.name] case final Map layout)
        preset.name: {
          for (final entry in layout.entries)
            if (entry.value case [final num x, final num y] when x.isFinite && y.isFinite)
              entry.key: [x.toDouble().clamp(0, 1), y.toDouble().clamp(0, 1)],
        },
  };
}

/// Per-container overrides. A null preset keeps the entire global layout live.
class ContainerProfile {
  InputMode inputMode = InputMode.direct;
  SurfaceMode pointer = SurfaceMode.touch;
  double pointerSpeed = 1.0;
  int fadeDelay = 5;
  List<String> shortcuts = InputSpec.defaultShortcuts;
  List<OverlayKey> customKeys = const [];
  final Map<String, List<String>> bindings = {};
  final Map<String, ButtonEdit> buttonEdits = {};

  void setButtonEdit(String id, ButtonEdit edit) {
    if (!ButtonId.isButton(id)) throw const FormatException('按键 ID 无效');
    if (edit.isDefault) {
      buttonEdits.remove(id);
    } else {
      buttonEdits[id] = edit;
    }
  }

  bool recordHistory = true;
  bool confirmExit = false;
  bool showTitle = true;
  ScreenDirection direction = ScreenDirection.auto;
  ViewRatio ratio = ViewRatio.screen;
  BootSceneTheme? scene;
  double speed = 1;
  double intensity = 1.25;
  double dim = 0;
  bool? haptics;
  TouchPreset? preset;
  double opacity = .72;
  double buttonScale = 1;
  ButtonPositions positions = {};

  ContainerProfile();

  Map<String, dynamic> toJson() => {
    'inputMode': inputMode.name,
    'pointer': pointer.name,
    'pointerSpeed': pointerSpeed,
    'fadeDelay': fadeDelay,
    'shortcuts': shortcuts,
    if (customKeys.isNotEmpty)
      'customKeys': [for (final key in customKeys) key.toJson()],
    'bindings': bindings,
    if (buttonEdits.isNotEmpty)
      'buttonEdits': buttonEdits.map((id, edit) => MapEntry(id, edit.toJson())),
    'recordHistory': recordHistory,
    'confirmExit': confirmExit,
    'showTitle': showTitle,
    'direction': direction.name,
    'ratio': ratio.name,
    'scene': scene?.id,
    'speed': speed,
    'intensity': intensity,
    'dim': dim,
    'haptics': haptics,
    'preset': preset?.name,
    'opacity': opacity,
    'buttonScale': buttonScale,
    'positions': positions,
  };

  factory ContainerProfile.fromJson(Object? value) {
    final profile = ContainerProfile();
    if (value is! Map) return profile;
    double number(String key, double initial, double min, double max) {
      final n = value[key];
      return n is num && n.isFinite ? n.toDouble().clamp(min, max) : initial;
    }

    if (value['recordHistory'] case final bool v) profile.recordHistory = v;
    if (value['confirmExit'] case final bool v) profile.confirmExit = v;
    if (value['showTitle'] case final bool v) profile.showTitle = v;
    if (value['haptics'] case final bool v) profile.haptics = v;
    profile.scene = BootSceneTheme.fromId(value['scene']);
    profile.direction = ScreenDirection.values.named(value['direction']) ?? profile.direction;
    profile.ratio = ViewRatio.values.named(value['ratio']) ?? profile.ratio;
    profile.preset = TouchPreset.values.named(value['preset']);
    profile.pointer = SurfaceMode.values.named(value['pointer']) ?? profile.pointer;
    profile.inputMode = InputMode.values.named(value['inputMode']) ?? profile.inputMode;
    profile.speed = number('speed', profile.speed, 0, 2);
    profile.intensity = number('intensity', profile.intensity, .5, 2);
    profile.dim = number('dim', profile.dim, 0, .7);
    profile.opacity = number('opacity', profile.opacity, .25, 1);
    profile.buttonScale = number('buttonScale', profile.buttonScale, .65, 1.4);
    profile.pointerSpeed = number('pointerSpeed', profile.pointerSpeed, .5, 2.5);
    final delay = value['fadeDelay'];
    if (delay is num && const [0, 3, 5, 10].contains(delay)) {
      profile.fadeDelay = delay.toInt();
    }
    // Restore independent sections separately so a damaged layout cannot
    // discard keyboard mappings or shortcuts.
    if (value['customKeys'] != null) {
      try {
        profile.customKeys = InputSpec.parseButtons(value['customKeys']);
      } on FormatException {
        // Never activate a different layout when the selected one is invalid.
        profile.customKeys = const [];
      }
    }
    if (value['shortcuts'] case final shortcuts?) {
      profile.shortcuts = InputSpec.tryChord(shortcuts) ?? const [];
    }
    if (value['bindings'] case final Map bindings) {
      for (final entry in bindings.entries) {
        if (profile.bindings.length >= InputSpec.maxBindings) break;
        if (!InputSpec.validKey(entry.key)) continue;
        if (InputSpec.tryChord(entry.value) case final keys?) {
          profile.bindings[entry.key] = keys;
        }
      }
    }
    if (value['buttonEdits'] case final Map edits) {
      for (final entry in edits.entries) {
        if (entry.key is! String) continue;
        try {
          profile.setButtonEdit(entry.key, ButtonEdit.parse(entry.value));
        } on FormatException {
          // An invalid override must not discard the other buttons.
        }
      }
    }
    profile.positions = readPositions(value['positions']);
    return profile;
  }
}
