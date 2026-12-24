part of 'models.dart';

enum GlobalPreset {
  desktop('桌面键盘', Icons.keyboard_alt_outlined),
  gamepad('横屏手柄', Icons.sports_esports_outlined),
  touch('竖屏触控', Icons.touch_app_outlined),
  still('静态展示', Icons.panorama_outlined);

  const GlobalPreset(this.label, this.icon);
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
        profile.layout = const PresetLayout(TouchPreset.desktop);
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
          OverlayKey._round('a', ['GamepadA'], 'A', .89, .94, 52),
          OverlayKey._round('b', ['GamepadB'], 'B', .975, .76, 50),
          OverlayKey._round('x', ['GamepadX'], 'X', .805, .76, 50),
          OverlayKey._round('y', ['GamepadY'], 'Y', .89, .58, 50),
        ];
      case touch:
        profile.direction = ScreenDirection.portrait;
      case still:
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

/// Presets share all unchanged buttons and positions. Editing a preset only
/// replaces its own overrides, so a container can safely keep a snapshot.
final class PresetLayout {
  const PresetLayout([this.preset = TouchPreset.gamepad])
    : _positions = const {};
  const PresetLayout._(this.preset, this._positions);

  final TouchPreset preset;
  final Map<TouchPreset, Map<String, Offset>> _positions;

  factory PresetLayout.fromJson(TouchPreset preset, Object? raw) {
    if (raw is! Map) return PresetLayout(preset);
    final positions = <TouchPreset, Map<String, Offset>>{};
    for (final type in TouchPreset.values) {
      final saved = raw[type.name];
      if (saved is! Map) continue;
      for (final button in type.buttons) {
        if (saved[button.id] case [final num x, final num y]
            when x.isFinite && y.isFinite) {
          final point = Offset(
            x.toDouble().clamp(0.0, 1.0),
            y.toDouble().clamp(0.0, 1.0),
          );
          if (point != button.position(false)) {
            (positions[type] ??= {})[button.id] = point;
          }
        }
      }
    }
    return PresetLayout._(preset, positions);
  }

  Map<String, Object> toJson() => {
    'preset': preset.name,
    if (_positions.isNotEmpty)
      'positions': {
        for (final entry in _positions.entries)
          entry.key.name: {
            for (final MapEntry(key: id, value: point) in entry.value.entries)
              id: [point.dx, point.dy],
          },
      },
  };

  Iterable<OverlayKey> get buttons {
    final points = _positions[preset];
    if (points == null) return preset.buttons;
    return preset.buttons.map((button) {
      final point = points[button.id];
      return point == null ? button : button.withPositions(point, null);
    });
  }

  PresetLayout select(TouchPreset type) =>
      type == preset ? this : PresetLayout._(type, _positions);

  PresetLayout reset() {
    if (!_positions.containsKey(preset)) return this;
    return PresetLayout._(preset, {..._positions}..remove(preset));
  }

  PresetLayout move(String id, double dx, double dy) {
    final base = preset.buttons
        .firstWhere((button) => button.id == id)
        .position(false);
    final current = _positions[preset]?[id] ?? base;
    final next = Offset(
      (current.dx + dx).clamp(0.0, 1.0),
      (current.dy + dy).clamp(0.0, 1.0),
    );
    if (current == next) return this;
    final points = {...?_positions[preset]};
    if (next == base) {
      points.remove(id);
      if (points.isEmpty) return reset();
    } else {
      points[id] = next;
    }
    return PresetLayout._(preset, {..._positions, preset: points});
  }
}

class ContainerProfile {
  InputMode inputMode = InputMode.direct;
  SurfaceMode pointer = SurfaceMode.touch;
  double pointerSpeed = 1.0;
  static const fadeDelays = [0, 3, 5, 10];
  int fadeDelay = 5;
  List<String> shortcuts = InputSpec.defaultShortcuts;
  List<OverlayKey> customKeys = const [];
  final Map<String, List<String>> bindings = {};
  final Map<String, ButtonEdit> buttonEdits = {};

  /// Values for controls that a plugin declares as container-scoped.
  final Map<String, Map<String, int>> pluginConfig = {};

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
  double dim = 0;
  bool? haptics;
  PresetLayout? layout;
  double opacity = .72;
  double buttonScale = 1;

  ContainerProfile();

  Map<String, dynamic> toJson() => {
    'inputMode': inputMode.name,
    'pointer': pointer.name,
    'pointerSpeed': pointerSpeed,
    'fadeDelay': fadeDelay,
    'shortcuts': shortcuts,
    if (customKeys.isNotEmpty)
      'customKeys': [for (final key in customKeys) key.toJson()],
    if (bindings.isNotEmpty) 'bindings': bindings,
    if (buttonEdits.isNotEmpty)
      'buttonEdits': buttonEdits.map((id, edit) => MapEntry(id, edit.toJson())),
    if (pluginConfig.isNotEmpty) 'pluginConfig': pluginConfig,
    'recordHistory': recordHistory,
    'confirmExit': confirmExit,
    'showTitle': showTitle,
    'direction': direction.name,
    'ratio': ratio.name,
    'dim': dim,
    'haptics': ?haptics,
    ...?layout?.toJson(),
    'opacity': opacity,
    'buttonScale': buttonScale,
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
    profile.direction =
        ScreenDirection.values.named(value['direction']) ?? profile.direction;
    profile.ratio = ViewRatio.values.named(value['ratio']) ?? profile.ratio;
    if (TouchPreset.values.named(value['preset']) case final preset?) {
      profile.layout = PresetLayout.fromJson(preset, value['positions']);
    }
    profile.pointer =
        SurfaceMode.values.named(value['pointer']) ?? profile.pointer;
    profile.inputMode =
        InputMode.values.named(value['inputMode']) ?? profile.inputMode;
    profile.dim = number('dim', profile.dim, 0, .7);
    profile.opacity = number('opacity', profile.opacity, .25, 1);
    profile.buttonScale = number('buttonScale', profile.buttonScale, .65, 1.4);
    profile.pointerSpeed = number(
      'pointerSpeed',
      profile.pointerSpeed,
      .5,
      2.5,
    );
    final delay = value['fadeDelay'];
    if (delay is num && fadeDelays.contains(delay)) {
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
    if (value['pluginConfig'] case final Map config) {
      for (final entry in config.entries) {
        if (entry.key is! String || entry.value is! Map) continue;
        final values = <String, int>{};
        for (final item in (entry.value as Map).entries) {
          final id = item.key.toString();
          final value = item.value;
          if (int.tryParse(id) case final _? when value is int) {
            values[id] = value;
          }
        }
        if (values.isNotEmpty)
          profile.pluginConfig[entry.key as String] = values;
      }
    }
    return profile;
  }
}
