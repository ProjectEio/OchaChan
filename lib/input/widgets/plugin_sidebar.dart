import 'package:flutter/foundation.dart' show ValueListenable;
import 'package:material_ui/material_ui.dart';

import '../../core/models.dart';
import '../plugin_panel.dart';
import '../runtime_input.dart';
import 'binding_editor.dart';

class PluginSidebar extends StatefulWidget {
  const PluginSidebar({
    super.key,
    required this.panel,
    required this.profile,
    required this.router,
    required this.onBindingsChanged,
    required this.onConfig,
    this.onPlace,
    this.onEditLayout,
  });

  final ValueListenable<PluginPanel?> panel;
  final ContainerProfile profile;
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

  bool _matches(PluginPanel panel, int id) {
    if (_filter.isEmpty) return true;
    final edit = _edit(panel, id);
    final target = panel.target(id);
    return [
      panel.actions[id]!,
      ?panel.buttonIds[id],
      target,
      if (edit.label != null) edit.label!,
      ...?edit.keys,
      ...?panel.defaults[id],
      for (final e in widget.profile.bindings.entries)
        if (e.value.contains(target)) e.key,
    ].any((v) => v.toLowerCase().contains(_filter));
  }

  ButtonEdit _edit(PluginPanel panel, int id) =>
      widget.profile.buttonEdits[panel.buttonIds[id]] ?? const ButtonEdit();

  Future<void> _customize(PluginPanel panel, int id) async {
    widget.router.reset();
    final result = await editPluginButton(context, panel, id, _edit(panel, id));
    final buttonId = panel.buttonIds[id]!;
    if (!mounted ||
        result == null ||
        widget.panel.value?.buttonIds[id] != buttonId)
      return;
    setState(() => widget.profile.setButtonEdit(buttonId, result));
    widget.onBindingsChanged();
  }

  Future<void> _assign(PluginPanel panel, int id) async {
    widget.router.reset();
    final key = await readInputKey(context, presets: true);
    final target = panel.target(id);
    if (!mounted ||
        key == null ||
        widget.panel.value?.targets.containsKey(target) != true)
      return;
    final bindings = widget.profile.bindings;
    if (!InputSpec.validKey(key) ||
        (!bindings.containsKey(key) &&
            bindings.length >= InputSpec.maxBindings)) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('无法添加绑定，请检查键名或移除多余的按键')));
      return;
    }
    setState(() => bindings[key] = [target]);
    widget.onBindingsChanged();
  }

  Widget _binding(PluginPanel panel, int id) {
    final target = panel.target(id);
    final buttonId = panel.buttonIds[id];
    final rowId = buttonId ?? target;
    final edit = _edit(panel, id);
    final label = edit.label ?? panel.actions[id]!;
    final assigned = [
      for (final entry in widget.profile.bindings.entries)
        if (entry.value.length == 1 && entry.value.single == target) entry.key,
    ];
    final defaults = panel.defaults[id] ?? const [];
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
          onTap: () => _assign(panel, id),
        ),
        Wrap(
          children: [
            if (buttonId != null)
              TextButton.icon(
                key: ValueKey('edit/$buttonId'),
                icon: const Icon(Icons.tune_rounded, size: 17),
                label: const Text('编辑按键'),
                onPressed: () => _customize(panel, id),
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
    final edit = _edit(panel, button.id);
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
      if (widget.panel.value == panel && value != item.value)
        widget.onConfig(item.id, value);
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

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
    valueListenable: widget.panel,
    builder: (context, panel, _) {
      if (panel == null || (panel.items.isEmpty && panel.actions.isEmpty)) {
        return const SizedBox.shrink();
      }
      final editing =
          panel.items.isEmpty || (_editing && panel.actions.isNotEmpty);
      final matches = editing && _open
          ? panel.actions.keys.where((id) => _matches(panel, id)).toList()
          : const <int>[];
      return Theme(
        data: _theme,
        child: Material(
          color: const Color(0xed171b21),
          borderRadius: const BorderRadius.horizontal(
            left: Radius.circular(20),
          ),
          clipBehavior: Clip.antiAlias,
          child: !_open
              ? IconButton(
                  tooltip: '游戏控制',
                  icon: const Icon(Icons.tune_rounded),
                  onPressed: () => setState(() => _open = true),
                )
              : SizedBox(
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
                              style: TextStyle(
                                fontSize: 17,
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ),
                          IconButton(
                            tooltip: '收起',
                            onPressed: () => setState(() => _open = false),
                            icon: const Icon(Icons.chevron_right_rounded),
                          ),
                        ],
                      ),
                      if (panel.items.isNotEmpty && panel.actions.isNotEmpty)
                        SegmentedButton<bool>(
                          showSelectedIcon: false,
                          segments: const [
                            ButtonSegment(value: false, label: Text('当前界面')),
                            ButtonSegment(value: true, label: Text('按键绑定')),
                          ],
                          selected: {editing},
                          onSelectionChanged: (v) =>
                              setState(() => _editing = v.single),
                        ),
                      Flexible(
                        child: ListView(
                          key: ValueKey(editing),
                          shrinkWrap: true,
                          padding: const EdgeInsets.symmetric(
                            horizontal: 16,
                            vertical: 10,
                          ),
                          children: [
                            if (editing && widget.onEditLayout != null)
                              OutlinedButton.icon(
                                onPressed: () {
                                  setState(() => _open = false);
                                  widget.onEditLayout!();
                                },
                                icon: const Icon(Icons.open_with_rounded),
                                label: const Text('编辑屏幕布局'),
                              ),
                            if (editing) ...[
                              if (panel.actions.length > 6 ||
                                  _filter.isNotEmpty)
                                TextFormField(
                                  initialValue: _filter,
                                  decoration: const InputDecoration(
                                    prefixIcon: Icon(Icons.search_rounded),
                                    hintText: '搜索名称、ID 或按键',
                                  ),
                                  onChanged: (s) => setState(
                                    () => _filter = s.trim().toLowerCase(),
                                  ),
                                ),
                              for (final id in matches) _binding(panel, id),
                              if (matches.isEmpty)
                                const Padding(
                                  padding: EdgeInsets.all(16),
                                  child: Text('没有匹配的按键'),
                                ),
                            ] else
                              for (final item in panel.items)
                                if (item.kind != ControlKind.button ||
                                    !_edit(panel, item.id).hidden)
                                  Padding(
                                    key: ValueKey('row/${item.buttonId}'),
                                    padding: const EdgeInsets.symmetric(
                                      vertical: 4,
                                    ),
                                    child: _control(panel, item),
                                  ),
                          ],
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
  bool held = false;
  void release(bool cancel) {
    if (!held) return;
    widget.router.releaseButton(widget.id, 0, cancel: cancel);
    setState(() => held = false);
  }

  @override
  void dispose() {
    if (held) widget.router.releaseButton(widget.id, 0, cancel: true);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Semantics(
    button: true,
    child: GestureDetector(
      onTapDown: (_) {
        if (widget.router.pressButton(widget.id, 0, widget.keys)) {
          setState(() => held = true);
        }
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
