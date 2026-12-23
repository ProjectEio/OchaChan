import 'dart:ui';

import '../core/models.dart';
import 'button_ids.dart';

/// Back-to-front order. Layout changes always address an ID, never a widget
/// position captured in a previous frame.
class ButtonLayout {
  ButtonLayout(Iterable<OverlayKey> buttons)
    : items = List<OverlayKey>.unmodifiable(buttons) {
    if (items.length > InputSpec.maxButtons) {
      throw const FormatException('布局最多支持 48 个按键');
    }
    final index = <String, OverlayKey>{};
    for (final key in items) {
      if (!ButtonId.validLocal(key.id) || index.containsKey(key.id)) {
        throw const FormatException('按键 ID 无效或重复');
      }
      if (key.pad == null && key.keys.isEmpty) {
        throw const FormatException('按键必须指定目标');
      }
      index[key.id] = key;
    }
    byId = Map.unmodifiable(index);
  }

  factory ButtonLayout.preset(
    TouchPreset preset,
    List<TouchButtonConfig> buttons,
    Map<String, List<String>> bindings,
  ) => ButtonLayout([
    for (final b in buttons)
      OverlayKey(
        id: ButtonId.preset(preset.name, b.id),
        label: b.label,
        keys: List.unmodifiable(bindings[b.code] ?? [b.code]),
        x: b.xFrac,
        y: b.yFrac,
        width: b.size,
        height: b.isCircle ? b.size : 40,
        circle: b.isCircle,
      ),
  ]);

  final List<OverlayKey> items;
  late final Map<String, OverlayKey> byId;
  bool get canAdd => items.length < InputSpec.maxButtons;
  bool get separate => items.any((b) => b.landscape != null);

  void saveTo(ContainerProfile profile, {double? opacity}) {
    profile.customKeys = items;
    profile.inputMode = InputMode.layout;
    if (opacity != null) profile.opacity = opacity;
  }

  ButtonLayout update(String id, OverlayKey Function(OverlayKey) edit) {
    final current = byId[id];
    if (current == null) return this;
    final next = edit(current);
    if (next.id != id) throw const FormatException('编辑时不能替换按键 ID');
    return ButtonLayout([for (final b in items) b.id == id ? next : b]);
  }

  ButtonLayout remove(String id) =>
      ButtonLayout(items.where((b) => b.id != id));

  ButtonLayout moveLayer(String id, {required bool front}) {
    final button = byId[id];
    if (button == null) return this;
    return ButtonLayout([
      if (!front) button,
      ...items.where((b) => b.id != id),
      if (front) button,
    ]);
  }

  Offset _vacancy(bool wide, bool pad) {
    final positions = [
      if (pad) ...const [Offset(.08, .8), Offset(.84, .8)],
      const Offset(.5, .5),
      for (final y in [.68, .34, .86, .5, .17])
        for (final x in [.75, .25, .5, .9, .1]) Offset(x, y),
    ];
    double nearest(Offset point) => items.fold(2.0, (best, button) {
      if (button.hidden) return best;
      final d = (button.position(wide) - point).distanceSquared;
      return d < best ? d : best;
    });
    return positions.firstWhere(
      (p) => nearest(p) > .0256,
      orElse: () =>
          positions.reduce((a, b) => nearest(a) >= nearest(b) ? a : b),
    );
  }

  OverlayKey create({
    bool pad = false,
    String label = '',
    List<String> keys = const [],
  }) {
    final p = _vacancy(false, pad);
    return OverlayKey(
      id: ButtonId.allocate(byId.keys),
      label: pad ? '方向盘' : label,
      x: p.dx,
      y: p.dy,
      landscape: separate ? _vacancy(true, pad) : null,
      pad: pad ? 'arrows' : null,
      width: pad ? 132 : 60,
      circle: pad,
      keys: keys,
    );
  }

  ButtonLayout add(OverlayKey button) => ButtonLayout([...items, button]);

  ButtonLayout duplicate(String id) {
    final key = byId[id];
    if (key == null || !canAdd) return this;
    final pad = key.pad != null;
    return add(
      key.withPositions(
        _vacancy(false, pad),
        separate ? _vacancy(true, pad) : null,
        newId: ButtonId.allocate(byId.keys),
        hidden: false,
      ),
    );
  }
}
