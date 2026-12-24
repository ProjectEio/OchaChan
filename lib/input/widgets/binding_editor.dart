import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/models.dart';
import '../../core/theme.dart';
import '../../widgets/components.dart';
import '../button_ids.dart';
import '../plugin_panel.dart';
import '../runtime_input.dart';

List<String> _tokens(String value) =>
    value.split('+').map((e) => e.trim()).toList();
String? _validate(String? value) {
  try {
    InputSpec.chord(_tokens(value ?? ''));
    return null;
  } on FormatException catch (e) {
    return e.message;
  }
}

Future<String?> readInputKey(
  BuildContext context, {
  bool presets = false,
}) => showDialog<String>(
  context: context,
  builder: (ctx) => AlertDialog(
    title: const Text('识别按键'),
    content: Focus(
      autofocus: true,
      onKeyEvent: (node, event) {
        if (reservedKey(event.logicalKey)) return KeyEventResult.ignored;
        if (event is KeyDownEvent && ModalRoute.of(ctx)?.isCurrent == true) {
          Navigator.pop(ctx, eventCode(event));
        }
        return KeyEventResult.handled;
      },
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text('按下键盘或手柄上的一个键'),
            if (presets) ...[
              const SizedBox(height: 12),
              Wrap(
                spacing: 6,
                children: [
                  for (final key in const [
                    'GamepadA',
                    'GamepadB',
                    'GamepadX',
                    'GamepadY',
                    'Enter',
                    'Space',
                    'MouseLeft',
                    'MouseRight',
                    'MouseMiddle',
                    'WheelUp',
                    'WheelDown',
                  ])
                    ActionChip(
                      label: Text(key),
                      onPressed: () => Navigator.pop(ctx, key),
                    ),
                ],
              ),
            ],
          ],
        ),
      ),
    ),
    actions: [
      TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('取消')),
    ],
  ),
);

class _ChordField extends StatefulWidget {
  const _ChordField(this.controller, this.item, {this.panel});
  final OchaContainer? item;
  final PluginPanel? panel;
  final TextEditingController controller;
  @override
  State<_ChordField> createState() => _ChordFieldState();
}

class _ChordFieldState extends State<_ChordField> {
  @override
  void dispose() {
    widget.controller.dispose();
    super.dispose();
  }

  void _toggle(String code) {
    final values = _tokens(widget.controller.text)
        .where((s) => s.isNotEmpty)
        .toList();
    if (!values.remove(code) && values.length < InputSpec.maxChord)
      values.add(code);
    widget.controller.text = values.join(' + ');
  }

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      TextFormField(
        controller: widget.controller,
        autocorrect: false,
        enableSuggestions: false,
        validator: _validate,
        decoration: InputDecoration(
          suffixIcon: IconButton(
            tooltip: '识别目标键',
            icon: const Icon(Icons.keyboard_alt_outlined),
            onPressed: () async {
              final code = await readInputKey(context);
              if (mounted && code != null) _toggle(code);
            },
          ),
          labelText: '按键或组合键',
          hintText: 'ControlLeft + KeyS',
        ),
      ),
      const SizedBox(height: 8),
      Row(
        children: [
          Expanded(
            child: ValueListenableBuilder<TextEditingValue>(
              valueListenable: widget.controller,
              builder: (ctx, value, _) {
                final keys = _tokens(value.text);
                return Row(
                  children: [
                    for (final code in ['ControlLeft', 'AltLeft', 'ShiftLeft'])
                      Expanded(
                        child: Padding(
                          padding: const EdgeInsets.only(right: 5),
                          child: TextButton(
                            style: TextButton.styleFrom(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 4,
                              ),
                              foregroundColor: keys.contains(code)
                                  ? Colors.white
                                  : OchaPalette.secondary,
                              backgroundColor: keys.contains(code)
                                  ? Theme.of(context).colorScheme.primary
                                  : OchaPalette.inset,
                            ),
                            onPressed:
                                !keys.contains(code) &&
                                    keys.length >= InputSpec.maxChord
                                ? null
                                : () => _toggle(code),
                            child: FittedBox(
                              fit: BoxFit.scaleDown,
                              child: Text(keyLabel(code)),
                            ),
                          ),
                        ),
                      ),
                  ],
                );
              },
            ),
          ),
          TextButton.icon(
            icon: const Icon(Icons.grid_view_rounded, size: 16),
            label: const Text('选键'),
            onPressed: () async {
              FocusScope.of(context).unfocus();
              final keys = await _pickKeys(
                context,
                widget.item,
                _Picker.target,
                panel: widget.panel,
                initial: _tokens(widget.controller.text),
              );
              if (mounted && keys != null) {
                widget.controller.text = keys.join(' + ');
              }
            },
          ),
        ],
      ),
    ],
  );
}

class ButtonIdentity extends StatelessWidget {
  const ButtonIdentity(this.id, {super.key});
  final String id;
  @override
  Widget build(BuildContext context) => Row(
    children: [
      Expanded(
        child: Text(
          'ID  $id',
          style: noteStyle,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
        ),
      ),
      IconButton(
        tooltip: '复制按键 ID',
        icon: const Icon(Icons.copy_rounded, size: 17),
        onPressed: () async {
          await Clipboard.setData(ClipboardData(text: id));
          if (context.mounted) {
            ScaffoldMessenger.maybeOf(context)
                ?.showSnackBar(const SnackBar(content: Text('按键 ID 已复制')));
          }
        },
      ),
    ],
  );
}

Future<ButtonEdit?> editPluginButton(
  BuildContext context,
  PluginPanel panel,
  PluginAction action,
  ButtonEdit current,
) {
  final form = GlobalKey<FormState>();
  final target = action.target;
  final original = action.label;
  var name = current.label ?? '';
  var hidden = current.hidden;
  final codes = TextEditingController(
    text: current.keys?.join(' + ') ?? target,
  );
  return showOchaSheet<ButtonEdit>(
    context,
    StatefulBuilder(
      builder: (ctx, update) => Form(
        key: form,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('编辑游戏按键', style: Theme.of(ctx).textTheme.titleLarge),
            ButtonIdentity(action.buttonId!),
            TextFormField(
              initialValue: name,
              maxLength: InputSpec.maxLabel,
              decoration: InputDecoration(
                labelText: '显示名称',
                hintText: original,
              ),
              onChanged: (v) => name = v.trim(),
            ),
            Text('默认动作  $original', style: noteStyle),
            _ChordField(codes, null, panel: panel),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('在侧栏隐藏', style: titleStyle),
              value: hidden,
              onChanged: (v) => update(() => hidden = v),
            ),
            FilledButton(
              onPressed: () {
                if (!form.currentState!.validate()) return;
                final keys = InputSpec.chord(_tokens(codes.text));
                Navigator.pop(
                  ctx,
                  ButtonEdit(
                    label: name.isEmpty || name == original ? null : name,
                    keys: keys.length == 1 && keys.single == target
                        ? null
                        : keys,
                    hidden: hidden,
                  ),
                );
              },
              child: const Text('保存按键'),
            ),
            TextButton(
              onPressed: () => Navigator.pop(ctx, const ButtonEdit()),
              child: const Text('还原插件默认值'),
            ),
          ],
        ),
      ),
    ),
  );
}

/// Closing the sheet cancels. A confirmed change with no button deletes it.
typedef OverlayChange = ({OverlayKey? button});

Widget _newButtonId(
  OverlayKey initial,
  Iterable<String> usedIds,
  ValueChanged<String> onSaved,
) => TextFormField(
  key: const ValueKey('new-button-id'),
  autocorrect: false,
  enableSuggestions: false,
  decoration: InputDecoration(
    labelText: '按键 ID（留空自动生成）',
    prefixText: 'layout:',
    hintText: initial.id,
  ),
  validator: (text) {
    final id = text?.trim() ?? '';
    if (id.isEmpty) return null;
    if (!ButtonId.validLocal(id)) return '请使用 1–64 位英文字母、数字或 _ . : -';
    if (usedIds.contains(id)) return '此布局已使用该 ID';
    return null;
  },
  onSaved: (text) {
    final id = text?.trim() ?? '';
    onSaved(id.isEmpty ? initial.id : id);
  },
);

Widget _dimension(
  String name,
  double value,
  ValueChanged<double> change, {
  double min = 28,
  double max = 200,
}) => Row(
  children: [
    Text(name, style: noteStyle),
    Expanded(
      child: Slider(
        value: value,
        min: min,
        max: max,
        onChanged: (v) => change(v.roundToDouble()),
      ),
    ),
    Text('${value.round()}', style: noteStyle),
  ],
);

Future<OverlayChange?> _overlayForm(
  BuildContext context,
  OverlayKey initial,
  Iterable<String>? usedIds, {
  required List<Widget> Function(BuildContext, StateSetter) fields,
  required OverlayKey Function(String id, String label) buildButton,
}) {
  final form = GlobalKey<FormState>();
  final pad = initial.pad != null;
  final name = pad ? '方向盘' : '按键';
  var id = initial.id;
  late String label;

  void submit(BuildContext ctx) {
    final state = form.currentState!;
    if (!state.validate()) return;
    state.save();
    Navigator.pop<OverlayChange>(ctx, (button: buildButton(id, label)));
  }

  return showOchaSheet<OverlayChange>(
    context,
    StatefulBuilder(
      builder: (ctx, update) => Form(
        key: form,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              usedIds == null ? '编辑$name' : '添加$name',
              style: Theme.of(ctx).textTheme.titleLarge,
            ),
            if (usedIds == null)
              ButtonIdentity(initial.buttonId)
            else
              _newButtonId(initial, usedIds, (value) => id = value),
            TextFormField(
              initialValue: initial.label,
              maxLength: InputSpec.maxLabel,
              decoration: InputDecoration(
                labelText: pad ? '管理列表名称' : '显示名称',
                hintText: pad ? null : '如「保存」',
              ),
              validator: (v) => v == null || v.trim().isEmpty ? '请输入名称' : null,
              onSaved: (v) => label = v!.trim(),
            ),
            ...fields(ctx, update),
            const SizedBox(height: 10),
            FilledButton(onPressed: () => submit(ctx), child: const Text('确定')),
            if (usedIds == null)
              TextButton(
                onPressed: () =>
                    Navigator.pop<OverlayChange>(ctx, (button: null)),
                child: Text(
                  '删除$name',
                  style: const TextStyle(color: OchaPalette.danger),
                ),
              ),
          ],
        ),
      ),
    ),
  );
}

Future<OverlayChange?> _editPad(
  BuildContext context,
  OchaContainer item,
  OverlayKey key,
  Iterable<String>? usedIds,
  PluginPanel? panel,
) {
  var size = key.width;
  var mapping = key.pad!;
  final directions = {...key.directions};
  return _overlayForm(
    context,
    key,
    usedIds,
    fields: (ctx, update) => [
      const SizedBox(height: 8),
      const Text('滑动切换方向，斜推同时按下两个键。', style: noteStyle),
      const SizedBox(height: 20),
      SegmentedButton<String>(
        showSelectedIcon: false,
        segments: const [
          ButtonSegment(value: 'arrows', label: Text('方向键')),
          ButtonSegment(value: 'wasd', label: Text('W A S D')),
        ],
        selected: {mapping},
        onSelectionChanged: (v) => update(() => mapping = v.single),
      ),
      ExpansionTile(
        tilePadding: EdgeInsets.zero,
        title: const Text('单独映射方向', style: titleStyle),
        subtitle: Text(
          directions.isEmpty ? '未设置的方向跟随上方预设' : '已自定义 ${directions.length} 个方向',
          style: noteStyle,
        ),
        children: [
          for (final d in PadDirection.values)
            ListTile(
              key: ValueKey('direction/${d.name}'),
              contentPadding: EdgeInsets.zero,
              leading: Text(d.label, style: titleStyle),
              title: Text(
                directions[d.name]?.join(' + ') ?? d.code(mapping),
                style: titleStyle,
              ),
              trailing: directions.containsKey(d.name)
                  ? IconButton(
                      tooltip: '还原${d.label}方向',
                      onPressed: () => update(() => directions.remove(d.name)),
                      icon: const Icon(Icons.restore_rounded),
                    )
                  : const Icon(Icons.edit_outlined, size: 18),
              onTap: () async {
                final selected = await _pickKeys(
                  ctx,
                  item,
                  _Picker.target,
                  panel: panel,
                  initial: directions[d.name] ?? const [],
                );
                if (ctx.mounted && selected != null) {
                  update(() => directions[d.name] = InputSpec.chord(selected));
                }
              },
            ),
        ],
      ),
      const SizedBox(height: 12),
      _dimension('直径', size, (value) => update(() => size = value), min: 92),
    ],
    buildButton: (id, label) => OverlayKey(
      id: id,
      hidden: key.hidden,
      label: label,
      x: key.x,
      y: key.y,
      landscape: key.landscape,
      width: size,
      circle: true,
      pad: mapping,
      directions: Map.unmodifiable(directions),
    ),
  );
}

Future<OverlayChange?> editOverlayKey(
  BuildContext context,
  OchaContainer item,
  OverlayKey initial, {
  Iterable<String>? usedIds,
  PluginPanel? panel,
}) {
  if (initial.pad != null) {
    return _editPad(context, item, initial, usedIds, panel);
  }
  var width = initial.width, height = initial.height;
  var circle = initial.circle;
  final codes = TextEditingController(text: initial.keys.join(' + '));
  return _overlayForm(
    context,
    initial,
    usedIds,
    fields: (ctx, update) => [
      _ChordField(codes, item, panel: panel),
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        title: const Text('圆形按键', style: titleStyle),
        value: circle,
        onChanged: (v) => update(() => circle = v),
      ),
      _dimension(circle ? '直径' : '宽度', width, (v) => update(() => width = v)),
      if (!circle)
        _dimension('高度', height, (v) => update(() => height = v), max: 160),
    ],
    buildButton: (id, label) => OverlayKey(
      id: id,
      hidden: initial.hidden,
      label: label,
      x: initial.x,
      y: initial.y,
      landscape: initial.landscape,
      width: width,
      height: height,
      circle: circle,
      keys: InputSpec.chord(_tokens(codes.text)),
    ),
  );
}

typedef _BindingChange = ({String code, List<String>? keys});

Future<_BindingChange?> _editBinding(
  BuildContext context,
  OchaContainer item,
  PluginPanel? panel,
  String? source,
) {
  final form = GlobalKey<FormState>();
  final input = GlobalKey<FormFieldState<String>>();
  final bindings = item.profile.bindings;
  final target = TextEditingController(text: bindings[source]?.join(' + '));

  String? validate(String? value) {
    final code = value?.trim() ?? '';
    if (!InputSpec.validKey(code)) return '请输入有效键名';
    if (source == null && bindings.containsKey(code)) return '输入键已绑定';
    return null;
  }

  Future<void> select(BuildContext ctx, {bool record = false}) async {
    FocusScope.of(ctx).unfocus();
    final code = record
        ? await readInputKey(ctx)
        : (await _pickKeys(ctx, item, _Picker.source))?.single;
    if (ctx.mounted && code != null) input.currentState?.didChange(code);
  }

  void submit(BuildContext ctx) {
    if (!form.currentState!.validate()) return;
    final code = input.currentState!.value!.trim();
    final keys = InputSpec.chord(_tokens(target.text));
    Navigator.pop<_BindingChange>(ctx, (code: code, keys: keys));
  }

  return showOchaSheet<_BindingChange>(
    context,
    Builder(
      builder: (ctx) => Form(
        key: form,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              source == null ? '添加绑定' : '编辑绑定',
              style: Theme.of(ctx).textTheme.titleLarge,
            ),
            const SizedBox(height: 16),
            TextFormField(
              key: input,
              initialValue: source,
              readOnly: source != null,
              autocorrect: false,
              enableSuggestions: false,
              validator: validate,
              decoration: InputDecoration(
                prefixIcon: source != null
                    ? null
                    : IconButton(
                        tooltip: '选择输入键',
                        icon: const Icon(Icons.grid_view_rounded, size: 20),
                        onPressed: () => select(ctx),
                      ),
                suffixIcon: source != null
                    ? null
                    : IconButton(
                        tooltip: '识别输入键',
                        icon: const Icon(Icons.keyboard_alt_outlined),
                        onPressed: () => select(ctx, record: true),
                      ),
                labelText: '输入键',
                hintText: 'KeyW、GamepadA 或 ArrowUp',
              ),
            ),
            const SizedBox(height: 12),
            _ChordField(target, item, panel: panel),
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Text(
                panel == null || panel.actions.isEmpty
                    ? '插件动作使用 action:插件名:数字ID 格式。'
                    : '点「选键」添加插件动作，可与其他按键组合。',
                style: noteStyle,
              ),
            ),
            FilledButton(onPressed: () => submit(ctx), child: const Text('确定')),
            if (source != null)
              TextButton(
                onPressed: () => Navigator.pop<_BindingChange>(ctx, (
                  code: source,
                  keys: null,
                )),
                child: const Text('删除绑定'),
              ),
          ],
        ),
      ),
    ),
  );
}

Future<void> editBindings(
  BuildContext context,
  OchaContainer item, {
  PluginPanel? panel,
  VoidCallback? onChanged,
}) => showOchaSheet<void>(context, _BindingsSheet(item, panel, onChanged));

class _BindingsSheet extends StatefulWidget {
  const _BindingsSheet(this.item, this.panel, this.onChanged);
  final OchaContainer item;
  final PluginPanel? panel;
  final VoidCallback? onChanged;

  @override
  State<_BindingsSheet> createState() => _BindingsSheetState();
}

class _BindingsSheetState extends State<_BindingsSheet> {
  final _search = TextEditingController();
  Map<String, List<String>> get bindings => widget.item.profile.bindings;
  String? _label(String key) => widget.panel?.actions[key]?.label;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  Future<void> _change([String? source]) async {
    FocusScope.of(context).unfocus();
    final result = await _editBinding(
      context,
      widget.item,
      widget.panel,
      source,
    );
    if (!mounted || result == null) return;
    final (:code, :keys) = result;
    setState(() {
      if (keys == null) {
        bindings.remove(code);
      } else {
        bindings[code] = keys;
      }
    });
    widget.onChanged?.call();
  }

  Widget _binding(MapEntry<String, List<String>> entry) {
    final labels = entry.value.map(_label).nonNulls.join(' · ');
    return ListTile(
      contentPadding: EdgeInsets.zero,
      title: Text(
        '${entry.key}  →  ${entry.value.join(' + ')}',
        style: titleStyle,
      ),
      subtitle: labels.isEmpty ? null : Text(labels, style: noteStyle),
      trailing: const Icon(Icons.edit_outlined, size: 20),
      onTap: () => _change(entry.key),
    );
  }

  Widget _results() {
    final filter = _search.text.trim().toLowerCase();
    final visible = bindings.entries.where((entry) {
      if (filter.isEmpty) return true;
      return [
        entry.key,
        ...entry.value,
        ...entry.value.map(_label).nonNulls,
      ].join(' ').toLowerCase().contains(filter);
    }).toList();
    if (visible.isEmpty)
      return const Center(child: Text('没有匹配的绑定', style: noteStyle));
    return ListView.builder(
      key: ValueKey(filter),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      primary: false,
      itemCount: visible.length,
      itemBuilder: (_, i) => _binding(visible[i]),
    );
  }

  @override
  Widget build(BuildContext context) {
    final searchable = bindings.length > 6 || _search.text.isNotEmpty;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text('输入绑定', style: Theme.of(context).textTheme.titleLarge),
        const SizedBox(height: 6),
        const Text('未绑定的按键原样传递。', style: noteStyle),
        if (searchable) ...[
          const SizedBox(height: 12),
          SearchBox(
            controller: _search,
            autofocus: false,
            hint: '搜索按键或动作',
            onChanged: (_) => setState(() {}),
          ),
        ],
        if (bindings.length < InputSpec.maxBindings)
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: const Icon(Icons.add_rounded),
            title: const Text('添加绑定', style: titleStyle),
            onTap: _change,
          ),
        if (searchable)
          SizedBox(
            height:
                (MediaQuery.sizeOf(context).height -
                    MediaQuery.viewInsetsOf(context).bottom) *
                .42,
            child: _results(),
          )
        else
          for (final entry in bindings.entries) _binding(entry),
        const SizedBox(height: 8),
        FilledButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('完成'),
        ),
      ],
    );
  }
}

Future<List<String>?> editShortcutStrip(
  BuildContext context,
  OchaContainer item,
) {
  return _pickKeys(
    context,
    item,
    _Picker.strip,
    initial: item.profile.shortcuts,
  );
}

enum _Picker {
  strip('快捷键栏'),
  source('选择输入键'),
  target('选择组合键');

  const _Picker(this.title);
  final String title;
}

Iterable<String> _boundActions(ContainerProfile? profile) sync* {
  if (profile == null) return;
  for (final keys in profile.bindings.values) {
    yield* keys.where((code) => code.startsWith('action:'));
  }
  for (final button in profile.customKeys) {
    if (button.pad != null) continue;
    yield* button.keys.where((code) => code.startsWith('action:'));
  }
}

Future<List<String>?> _pickKeys(
  BuildContext context,
  OchaContainer? item,
  _Picker mode, {
  PluginPanel? panel,
  List<String> initial = const [],
}) {
  final selected = initial
      .where(InputSpec.validTarget)
      .toSet()
      .take(InputSpec.maxChord)
      .toList();
  final source = mode == _Picker.source;
  final strip = mode == _Picker.strip;
  final targets = panel?.actions ?? const <String, PluginAction>{};
  final containerKeys = <String>{
    if (mode == _Picker.target)
      ..._boundActions(item?.profile)
    else
      ...?item?.profile.bindings.keys,
    if (strip) ...selected,
  };
  String display(String code) {
    if (targets[code] case final action?) {
      return '${action.label} · ${action.id}';
    }
    if (code.startsWith('action:')) return code.substring(7);
    return keyLabel(code);
  }

  final groups = <String, Set<String>>{
    if (targets.isNotEmpty) '插件': targets.keys.toSet(),
    '常用': {
      ...InputSpec.defaultShortcuts,
      'Space',
      'Backspace',
      'Delete',
      'MetaLeft',
      'MouseLeft',
      'MouseRight',
      'MouseMiddle',
      'WheelUp',
      'WheelDown',
    },
    '字母': {
      for (final letter in 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('')) 'Key$letter',
      for (var digit = 0; digit < 10; digit++) 'Digit$digit',
    },
    '导航': {
      'ArrowLeft',
      'ArrowUp',
      'ArrowDown',
      'ArrowRight',
      'Home',
      'End',
      'PageUp',
      'PageDown',
    },
    '功能键': {for (int i = 1; i <= 12; i++) 'F$i'},
    '手柄': {
      for (final code in [
        'A',
        'B',
        'C',
        'X',
        'Y',
        'Z',
        'L1',
        'R1',
        'L2',
        'R2',
        'L3',
        'R3',
        'Start',
        'Select',
        'Mode',
      ])
        'Gamepad$code',
    },
    '容器': containerKeys,
  };
  var active = groups.keys.first;
  return showOchaSheet<List<String>>(
    context,
    StatefulBuilder(
      builder: (ctx, update) {
        final keys = groups[active]!;
        final full = selected.length >= InputSpec.maxChord;
        void toggle(String key) {
          if (source) return Navigator.pop(ctx, [key]);
          update(() {
            if (!selected.remove(key) && selected.length < InputSpec.maxChord) {
              selected.add(key);
            }
          });
        }

        Future<void> record() async {
          final key = await readInputKey(ctx);
          if (!ctx.mounted || key == null) return;
          if (source) return Navigator.pop(ctx, [key]);
          update(() {
            containerKeys.add(key);
            if (!selected.contains(key)) selected.add(key);
          });
        }

        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    mode.title,
                    style: Theme.of(ctx).textTheme.titleLarge,
                  ),
                ),
                if (!source)
                  TextButton(
                    onPressed: () => update(() {
                      selected.clear();
                      if (!strip) return;
                      selected.addAll(InputSpec.defaultShortcuts);
                      containerKeys.addAll(selected);
                    }),
                    child: Text(strip ? '还原' : '清空'),
                  ),
              ],
            ),
            if (!source) ...[
              Text(
                selected.isEmpty
                    ? '依次点选，最多 ${InputSpec.maxChord} 个键'
                    : '长按拖动排序 · ${selected.length} / ${InputSpec.maxChord}',
                style: noteStyle,
              ),
              const SizedBox(height: 8),
              SizedBox(
                height: 52,
                child: selected.isEmpty
                    ? DecoratedBox(
                        decoration: BoxDecoration(
                          color: OchaPalette.inset,
                          borderRadius: BorderRadius.circular(16),
                        ),
                        child: const Center(
                          child: Text('从下方选择按键', style: noteStyle),
                        ),
                      )
                    : ReorderableListView.builder(
                        scrollDirection: Axis.horizontal,
                        buildDefaultDragHandles: false,
                        itemCount: selected.length,
                        onReorderItem: (oldIndex, newIndex) => update(() {
                          final value = selected.removeAt(oldIndex);
                          selected.insert(newIndex, value);
                        }),
                        itemBuilder: (ctx, i) =>
                            ReorderableDelayedDragStartListener(
                              key: ValueKey(selected[i]),
                              index: i,
                              child: Padding(
                                padding: const EdgeInsets.only(right: 6),
                                child: InputChip(
                                  backgroundColor: Theme.of(ctx)
                                      .colorScheme
                                      .primary
                                      .withValues(alpha: .1),
                                  label: Text(display(selected[i])),
                                  onDeleted: () => toggle(selected[i]),
                                ),
                              ),
                            ),
                      ),
              ),
            ],
            const SizedBox(height: 12),
            Row(
              children: [
                for (final name in groups.keys)
                  Expanded(
                    child: InkWell(
                      borderRadius: BorderRadius.circular(18),
                      onTap: () => update(() => active = name),
                      child: Container(
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.circular(18),
                          color: active == name
                              ? Theme.of(ctx).colorScheme.primary
                                    .withValues(alpha: .10)
                              : null,
                        ),
                        padding: const EdgeInsets.symmetric(
                          vertical: 10,
                          horizontal: 3,
                        ),
                        child: Center(
                          child: FittedBox(
                            fit: BoxFit.scaleDown,
                            child: Text(
                              name,
                              style: titleStyle.copyWith(
                                color: active == name
                                    ? Theme.of(ctx).colorScheme.primary
                                    : OchaPalette.secondary,
                                fontSize: 14,
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 12),
            SizedBox(
              height: (MediaQuery.sizeOf(ctx).height * .26).clamp(108.0, 238.0),
              child: SingleChildScrollView(
                key: ValueKey(active),
                primary: false,
                child: Wrap(
                  spacing: 7,
                  runSpacing: 4,
                  children: [
                    if (keys.isEmpty) const Text('容器未声明可用按键', style: noteStyle),
                    for (final key in keys)
                      FilterChip(
                        tooltip: key,
                        label: Text(
                          display(key),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                        selected: selected.contains(key),
                        showCheckmark: false,
                        onSelected: full && !selected.contains(key)
                            ? null
                            : (_) => toggle(key),
                      ),
                    ActionChip(
                      avatar: const Icon(Icons.keyboard_alt_outlined),
                      label: const Text('识别按键'),
                      onPressed: full ? null : record,
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 14),
            if (!source)
              FilledButton(
                onPressed: selected.isEmpty
                    ? null
                    : () => Navigator.pop(ctx, selected),
                child: const Text('确定'),
              ),
          ],
        );
      },
    ),
  );
}
