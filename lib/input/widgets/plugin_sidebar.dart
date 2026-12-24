import 'package:material_ui/material_ui.dart';

import '../../core/models.dart';
import '../../core/store.dart';
import '../../widgets/components.dart';
import '../plugin_panel.dart';
import '../runtime_input.dart';
import 'binding_editor.dart';

class PluginSidebar extends StatefulWidget {
  const PluginSidebar({
    super.key,
    required this.profile,
    required this.store,
    required this.container,
    required this.router,
    required this.onBindingsChanged,
    required this.onConfig,
    this.onPlace,
    this.onEditLayout,
  });

  final ContainerProfile profile;
  final OchaStore store;
  final OchaContainer container;
  final InputRouter router;
  final VoidCallback onBindingsChanged;
  final void Function(int, int) onConfig;
  final void Function(String label, List<String> keys)? onPlace;
  final VoidCallback? onEditLayout;

  @override
  State<PluginSidebar> createState() => _PluginSidebarState();
}

class _PluginSidebarState extends State<PluginSidebar> {
  static final _theme = ThemeData.dark(useMaterial3: true);
  bool _open = false, _editing = false;
  String _filter = '';

  bool _matches(PluginAction action) {
    if (_filter.isEmpty) return true;
    final edit = _edit(action.buttonId);
    return [
      action.label,
      ?action.buttonId,
      action.target,
      ?edit.label,
      ...?edit.keys,
      ...action.defaults,
      for (final e in widget.profile.bindings.entries)
        if (e.value.contains(action.target)) e.key,
    ].any((v) => v.toLowerCase().contains(_filter));
  }

  ButtonEdit _edit(String? id) =>
      widget.profile.buttonEdits[id] ?? const ButtonEdit();

  Future<void> _customize(PluginPanel panel, PluginAction action) async {
    widget.router.reset();
    final buttonId = action.buttonId!;
    final result = await editPluginButton(
      context,
      panel,
      action,
      _edit(buttonId),
    );
    if (!mounted ||
        result == null ||
        widget.router.panel?.actions[action.target]?.buttonId != buttonId) {
      return;
    }
    setState(() => widget.profile.setButtonEdit(buttonId, result));
    widget.onBindingsChanged();
  }

  Future<void> _assign(String target) async {
    widget.router.reset();
    final key = await readInputKey(context, presets: true);
    if (!mounted ||
        key == null ||
        widget.router.panel?.actions.containsKey(target) != true) {
      return;
    }
    final bindings = widget.profile.bindings;
    if (!InputSpec.validKey(key) ||
        (!bindings.containsKey(key) &&
            bindings.length >= InputSpec.maxBindings)) {
      showNotice(context, '无法添加绑定，请检查键名或移除多余的按键');
      return;
    }
    setState(() => bindings[key] = [target]);
    widget.onBindingsChanged();
  }

  Widget _binding(PluginPanel panel, PluginAction action) {
    final target = action.target;
    final buttonId = action.buttonId;
    final rowId = buttonId ?? target;
    final edit = _edit(buttonId);
    final label = edit.label ?? action.label;
    final assigned = [
      for (final entry in widget.profile.bindings.entries)
        if (entry.value.length == 1 && entry.value.single == target) entry.key,
    ];
    final defaults = action.defaults;
    return Column(
      key: ValueKey('binding/$rowId'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        ListTile(
          contentPadding: EdgeInsets.zero,
          title: Text(label, maxLines: 2, overflow: TextOverflow.ellipsis),
          subtitle: Text(
            [
              rowId,
              if (edit.hidden) '侧栏已隐藏',
              if (edit.keys != null) '映射  ${edit.keys!.join(" + ")}',
              if (defaults.isNotEmpty) '默认  ${defaults.join(" · ")}',
            ].join('\n'),
            style: const TextStyle(fontSize: 12),
          ),
          trailing: const Icon(Icons.add_rounded),
          onTap: () => _assign(target),
        ),
        Wrap(
          children: [
            if (buttonId != null)
              TextButton.icon(
                key: ValueKey('edit/$buttonId'),
                icon: const Icon(Icons.tune_rounded, size: 17),
                label: const Text('编辑按键'),
                onPressed: () => _customize(panel, action),
              ),
            if (widget.onPlace != null)
              TextButton.icon(
                key: ValueKey('place/$rowId'),
                icon: const Icon(Icons.add_to_home_screen_rounded, size: 17),
                label: const Text('放到屏幕'),
                onPressed: () {
                  setState(() => _open = false);
                  widget.onPlace!(label, edit.keys ?? [target]);
                },
              ),
          ],
        ),
        if (assigned.isNotEmpty)
          Wrap(
            spacing: 6,
            children: [
              for (final code in assigned)
                InputChip(
                  label: Text(code),
                  onDeleted: () {
                    setState(() => widget.profile.bindings.remove(code));
                    widget.onBindingsChanged();
                  },
                ),
            ],
          ),
      ],
    );
  }

  Widget _action(PluginPanel panel, PluginControl button) {
    final edit = _edit(button.buttonId);
    final label = edit.label ?? button.label;
    final keys = edit.keys ?? [panel.target(button.id)];
    if (!widget.router.available(keys)) {
      return OutlinedButton(onPressed: null, child: Text('$label（动作不可用）'));
    }
    return _ActionButton(
      key: ValueKey(button.buttonId),
      router: widget.router,
      id: button.buttonId,
      keys: keys,
      label: label,
    );
  }

  Widget _control(PluginPanel panel, PluginControl item) {
    void update(int value) {
      if (widget.router.panel == panel && value != item.value) {
        widget.onConfig(item.id, value);
        _persist(item, value);
      }
    }

    return switch (item.kind) {
      ControlKind.button => _action(panel, item),
      ControlKind.toggle => SwitchListTile(
        contentPadding: EdgeInsets.zero,
        title: Text(item.label),
        value: item.value != 0,
        onChanged: (checked) => update(checked ? 1 : 0),
      ),
      ControlKind.slider => _SettingSlider(
        key: ValueKey((panel.revision, item.id)),
        item: item,
        update: update,
      ),
      ControlKind.select => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(item.label),
          DropdownButton<int>(
            isExpanded: true,
            value: item.value,
            items: [
              for (final (index, name) in item.options.indexed)
                DropdownMenuItem(
                  value: index,
                  child: Text(name, overflow: TextOverflow.ellipsis),
                ),
            ],
            onChanged: (value) {
              if (value != null) update(value);
            },
          ),
        ],
      ),
    };
  }

  void _persist(PluginControl item, int value) {
    final store = widget.store;
    final container = widget.container;
    final parts = item.buttonId.split(':');
    if (parts.length != 3) return;
    final plugin = store.available
        .where((entry) => entry.id == parts[1])
        .firstOrNull;
    if (plugin == null) return;
    if (plugin.globalConfigIds.contains(item.id)) {
      store.setGlobalPluginConfig(plugin.id, item.id, value);
    } else if (plugin.containerConfigIds.contains(item.id)) {
      store.setContainerPluginConfig(container, plugin.id, item.id, value);
    }
  }

  List<Widget> _bindings(PluginPanel panel) {
    final matches = panel.actions.values.where(_matches).toList();
    return [
      if (widget.onEditLayout case final edit?)
        OutlinedButton.icon(
          onPressed: () {
            setState(() => _open = false);
            edit();
          },
          icon: const Icon(Icons.open_with_rounded),
          label: const Text('编辑屏幕布局'),
        ),
      if (panel.actions.length > 6 || _filter.isNotEmpty)
        TextFormField(
          initialValue: _filter,
          decoration: const InputDecoration(
            prefixIcon: Icon(Icons.search_rounded),
            hintText: '搜索名称、ID 或按键',
          ),
          onChanged: (s) => setState(() => _filter = s.trim().toLowerCase()),
        ),
      for (final action in matches) _binding(panel, action),
      if (matches.isEmpty)
        const Padding(padding: EdgeInsets.all(16), child: Text('没有匹配的按键')),
    ];
  }

  Widget _controlGroup(
    PluginPanel panel,
    String title,
    String? subtitle,
    List<PluginControl> items,
  ) => Padding(
    padding: const EdgeInsets.only(bottom: 12),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.only(bottom: 4),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  title,
                  style: const TextStyle(fontWeight: FontWeight.w700),
                ),
              ),
              if (subtitle != null)
                Text(
                  subtitle,
                  style: const TextStyle(fontSize: 12, color: Colors.white54),
                ),
            ],
          ),
        ),
        for (final item in items)
          if (item.kind != ControlKind.button || !_edit(item.buttonId).hidden)
            Padding(
              key: ValueKey('row/${item.buttonId}'),
              padding: const EdgeInsets.symmetric(vertical: 4),
              child: _control(panel, item),
            ),
      ],
    ),
  );

  List<Widget> _controls(PluginPanel panel) {
    final global = <PluginControl>[];
    final container = <PluginControl>[];
    final other = <PluginControl>[];
    for (final item in panel.items) {
      final parts = item.buttonId.split(':');
      final plugin = parts.length == 3
          ? widget.store.available.where((p) => p.id == parts[1]).firstOrNull
          : null;
      if (plugin != null && plugin.globalConfigIds.contains(item.id)) {
        global.add(item);
      } else if (plugin != null &&
          plugin.containerConfigIds.contains(item.id)) {
        container.add(item);
      } else {
        other.add(item);
      }
    }
    return [
      if (global.isNotEmpty) _controlGroup(panel, '全局设置', '所有容器共享', global),
      if (container.isNotEmpty) _controlGroup(panel, '本容器', '单独保存', container),
      if (other.isNotEmpty) _controlGroup(panel, '游戏控制', '', other),
    ];
  }

  Widget _content(PluginPanel panel) {
    if (!_open) {
      // Directional keys belong to the running game. Traversal must not
      // also focus this handle and let the next Enter cover the game.
      return ExcludeFocus(
        child: IconButton(
          tooltip: '游戏控制',
          icon: const Icon(Icons.tune_rounded),
          onPressed: () => setState(() => _open = true),
        ),
      );
    }
    final canSwitch = panel.items.isNotEmpty && panel.actions.isNotEmpty;
    final editing = canSwitch ? _editing : panel.items.isEmpty;
    return SizedBox(
      width: 304,
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              const SizedBox(width: 16),
              const Expanded(
                child: Text(
                  '游戏控制',
                  style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600),
                ),
              ),
              IconButton(
                tooltip: '收起',
                onPressed: () => setState(() => _open = false),
                icon: const Icon(Icons.chevron_right_rounded),
              ),
            ],
          ),
          if (canSwitch)
            SegmentedButton<bool>(
              showSelectedIcon: false,
              segments: const [
                ButtonSegment(value: false, label: Text('当前界面')),
                ButtonSegment(value: true, label: Text('按键绑定')),
              ],
              selected: {editing},
              onSelectionChanged: (v) => setState(() => _editing = v.single),
            ),
          Flexible(
            child: ListView(
              key: ValueKey(editing),
              shrinkWrap: true,
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
              children: editing ? _bindings(panel) : _controls(panel),
            ),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
    valueListenable: widget.router.panels!,
    builder: (context, panel, _) {
      if (panel == null || (panel.items.isEmpty && panel.actions.isEmpty)) {
        return const SizedBox.shrink();
      }
      return Theme(
        data: _theme,
        child: Material(
          color: const Color(0xed171b21),
          borderRadius: const BorderRadius.horizontal(
            left: Radius.circular(20),
          ),
          clipBehavior: Clip.antiAlias,
          child: _content(panel),
        ),
      );
    },
  );
}

class _SettingSlider extends StatefulWidget {
  const _SettingSlider({super.key, required this.item, required this.update});
  final PluginControl item;
  final ValueChanged<int> update;
  @override
  State<_SettingSlider> createState() => _SettingSliderState();
}

class _SettingSliderState extends State<_SettingSlider> {
  int? _drag;
  @override
  Widget build(BuildContext context) {
    final item = widget.item;
    final value = _drag ?? item.value;
    final steps = (item.max - item.min) ~/ item.step;
    int snap(double v) => item.min + v.round() * item.step;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(item.label + '  $value'),
        Slider(
          value: (value - item.min) / item.step,
          max: steps.toDouble(),
          divisions: steps <= 1000 ? steps : null,
          onChanged: (v) => setState(() => _drag = snap(v)),
          onChangeEnd: (v) {
            setState(() => _drag = null);
            widget.update(snap(v));
          },
        ),
      ],
    );
  }
}

/// A held button follows its command even when its label changes. Losing the
/// gesture to scrolling, hiding the panel or removing the button cancels it.
class _ActionButton extends StatefulWidget {
  const _ActionButton({
    super.key,
    required this.router,
    required this.id,
    required this.keys,
    required this.label,
  });
  final InputRouter router;
  final String id, label;
  final List<String> keys;
  @override
  State<_ActionButton> createState() => _ActionButtonState();
}

class _ActionButtonState extends State<_ActionButton> {
  bool get held => widget.router.buttonPressed(widget.id, 0);

  void release(bool cancel) {
    setState(() => widget.router.releaseButton(widget.id, 0, cancel: cancel));
  }

  @override
  void dispose() {
    widget.router.releaseButton(widget.id, 0, cancel: true);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Semantics(
    button: true,
    child: GestureDetector(
      onTapDown: (_) {
        setState(() => widget.router.pressButton(widget.id, 0, widget.keys));
      },
      onTapUp: (_) => release(false),
      onTapCancel: () => release(true),
      child: Container(
        alignment: Alignment.center,
        constraints: const BoxConstraints(minHeight: 44),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
        decoration: BoxDecoration(
          color: held ? const Color(0xff376354) : const Color(0xff303640),
          borderRadius: BorderRadius.circular(14),
        ),
        child: Text(widget.label, textAlign: TextAlign.center),
      ),
    ),
  );
}
