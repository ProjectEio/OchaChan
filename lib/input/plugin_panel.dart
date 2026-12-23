import 'button_ids.dart';

/// An immutable snapshot is delivered only when the plugin changes its controls.
enum ControlKind { button, toggle, slider, select }

class PluginControl {
  PluginControl(String plugin, Map data)
    : id = data['id'] as int,
      buttonId = ButtonId.plugin(plugin, data['id'] as int),
      kind = ControlKind.values[(data['kind'] as int) - 1],
      label = data['label'] as String,
      value = data['value'] as int,
      min = data['min'] as int,
      max = data['max'] as int,
      step = data['step'] as int,
      options = (data['options'] as List).cast<String>();

  final int id, value, min, max, step;
  final ControlKind kind;
  final String label, buttonId;
  final List<String> options;
}

class PluginPanel {
  PluginPanel(Map data)
    : plugin = data['plugin'] as String,
      revision = data['revision'] as int,
      items = [
        for (final item in data['items'] as List)
          PluginControl(data['plugin'], item),
      ] {
    for (final item in items) {
      if (item.kind != ControlKind.button) continue;
      buttonIds[item.id] = item.buttonId;
      actions[item.id] = item.label;
    }
    for (final binding in data['bindings'] as List) {
      final id = binding['action'] as int;
      final device = binding['device'] as int;
      final code = binding['code'] as String;
      final label = binding['label'] as String;
      actions.putIfAbsent(id, () => label.isEmpty ? code : label);
      (defaults[id] ??= []).add(code);
      if (device == 1) pointerCodes.add(code);
    }
  }

  final String plugin;
  final int revision;
  final List<PluginControl> items;
  final buttonIds = <int, String>{};
  final actions = <int, String>{};
  final defaults = <int, List<String>>{};
  final pointerCodes = <String>{};

  String target(int id) => ButtonId.target(plugin, id);
  late final Map<String, String> targets = {
    for (final entry in actions.entries) target(entry.key): entry.value,
  };

  int? action(String code) {
    if (!code.startsWith('$plugin:')) return null;
    final id = int.tryParse(code.substring(plugin.length + 1));
    return id != null && code == '$plugin:$id' && actions.containsKey(id)
        ? id
        : null;
  }
}
