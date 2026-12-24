import 'dart:collection';

import 'button_ids.dart';

enum ControlKind { button, toggle, slider, select }

typedef PluginBinding = ({int action, int device, String code, String label});

class PluginControl {
  PluginControl(
    String plugin,
    this.id,
    this.kind,
    this.label, {
    this.value = 0,
    this.min = 0,
    this.max = 1,
    this.step = 1,
    List<String> options = const [],
  }) : buttonId = ButtonId.plugin(plugin, id),
       options = options.isEmpty ? const [] : List.unmodifiable(options);

  PluginControl._updated(PluginControl source, this.value)
    : id = source.id,
      buttonId = source.buttonId,
      kind = source.kind,
      label = source.label,
      min = source.min,
      max = source.max,
      step = source.step,
      options = source.options;

  final int id, value, min, max, step;
  final ControlKind kind;
  final String label, buttonId;
  final List<String> options;

  PluginControl _withValue(int next) =>
      value == next ? this : PluginControl._updated(this, next);
}

/// A hardware binding can declare an action without a visible button.
class PluginAction {
  PluginAction._(this.target, this.id, this.label, {this.buttonId});

  final String target;
  final int id;
  final String label;
  final String? buttonId;
  final _defaults = <String>[];
  Iterable<String> get defaults => UnmodifiableListView(_defaults);
}

/// One snapshot per panel revision, indexed by the same target used in layouts.
class PluginPanel {
  PluginPanel({
    required this.plugin,
    required this.revision,
    required List<PluginControl> items,
    required List<PluginBinding> bindings,
  }) : items = List.unmodifiable(items) {
    final index = <String, PluginAction>{};
    for (final item in items) {
      if (item.kind != ControlKind.button) continue;
      final key = target(item.id);
      index[key] = PluginAction._(
        key,
        item.id,
        item.label,
        buttonId: item.buttonId,
      );
    }
    final pointers = <String>{};
    for (final binding in bindings) {
      final key = target(binding.action);
      final action = index.putIfAbsent(
        key,
        () => PluginAction._(
          key,
          binding.action,
          binding.label.isEmpty ? binding.code : binding.label,
        ),
      );
      action._defaults.add(binding.code);
      if (binding.device == 1) pointers.add(binding.code);
    }
    actions = UnmodifiableMapView(index);
    pointerCodes = UnmodifiableSetView(pointers);
  }

  // A value-only packet keeps the control order, bindings and labels.
  PluginPanel.withValues(
    PluginPanel previous,
    this.revision,
    int Function() read,
  ) : plugin = previous.plugin,
      actions = previous.actions,
      pointerCodes = previous.pointerCodes,
      items = UnmodifiableListView([
        for (final item in previous.items) item._withValue(read()),
      ]);

  final String plugin;
  final int revision;
  final List<PluginControl> items;
  late final Map<String, PluginAction> actions;
  late final Set<String> pointerCodes;

  String target(int id) => ButtonId.target(plugin, id);
  int? action(String code) => actions['action:$code']?.id;
}
