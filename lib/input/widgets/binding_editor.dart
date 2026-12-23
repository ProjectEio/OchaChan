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
          Navigator.pop(ctx, physicalCode(event.physicalKey));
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
    if (!values.remove(code) && values.length < InputSpec.maxChord) values.add(code);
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
                            onPressed: !keys.contains(code) && keys.length >= InputSpec.maxChord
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
  int action,
  ButtonEdit current,
) {
  final form = GlobalKey<FormState>();
  final target = panel.target(action);
  final original = panel.actions[action]!;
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
            ButtonIdentity(panel.buttonIds[action]!),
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

Widget _newButtonId(
  OverlayKey initial,
  Set<String> usedIds,
  ValueChanged<String> onChanged,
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
  onChanged: (v) => onChanged(v.trim().isEmpty ? initial.id : v.trim()),
);

Future<OverlayKey?> _editPad(
  BuildContext context,
  OchaContainer item,
  OverlayKey key,
  bool adding,
  Set<String> usedIds,
  PluginPanel? panel,
) {
  final form = GlobalKey<FormState>();
  var id = key.id;
  var label = key.label;
  var size = key.width;
  var mapping = key.pad!;
  final directions = {...key.directions};
  return showOchaSheet<OverlayKey>(
    context,
    StatefulBuilder(
      builder: (ctx, update) {
        return Form(
          key: form,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('八向方向盘', style: Theme.of(ctx).textTheme.titleLarge),
              if (adding)
                _newButtonId(key, usedIds, (v) => id = v)
              else
                ButtonIdentity(key.buttonId),
              TextFormField(
                initialValue: label,
                maxLength: InputSpec.maxLabel,
                decoration: const InputDecoration(labelText: '管理列表名称'),
                validator: (v) =>
                    v == null || v.trim().isEmpty ? '请输入名称' : null,
                onChanged: (v) => label = v.trim(),
              ),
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
                  directions.isEmpty
                      ? '未设置的方向跟随上方预设'
                      : '已自定义 ${directions.length} 个方向',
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
                              onPressed: () =>
                                  update(() => directions.remove(d.name)),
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
                          update(
                            () =>
                                directions[d.name] = InputSpec.chord(selected),
                          );
                        }
                      },
                    ),
                ],
              ),
              const SizedBox(height: 12),
              Row(
                children: [
                  const Text('直径', style: noteStyle),
                  Expanded(
                    child: Slider(
                      value: size,
                      min: 92,
                      max: 200,
                      onChanged: (v) => update(() => size = v.roundToDouble()),
                    ),
                  ),
                  Text('${size.round()}', style: noteStyle),
                ],
              ),
              const SizedBox(height: 12),
              FilledButton(
                onPressed: () {
                  if (!form.currentState!.validate()) return;
                  Navigator.pop(
                    ctx,
                    OverlayKey(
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
                },
                child: const Text('确定'),
              ),
              if (!adding)
                TextButton(
                  onPressed: () => Navigator.pop(
                    ctx,
                    const OverlayKey(id: '', label: '', x: 0, y: 0),
                  ),
                  child: const Text(
                    '删除方向盘',
                    style: TextStyle(color: OchaPalette.danger),
                  ),
                ),
            ],
          ),
        );
      },
    ),
  );
}

Future<OverlayKey?> editOverlayKey(
  BuildContext context,
  OchaContainer item,
  OverlayKey initial, {
  bool adding = false,
  Set<String> usedIds = const {},
  PluginPanel? panel,
}) async {
  if (initial.pad != null)
    return _editPad(context, item, initial, adding, usedIds, panel);
  final form = GlobalKey<FormState>();
  var id = initial.id;
  var label = initial.label;
  var width = initial.width, height = initial.height;
  var circle = initial.circle;
  final codes = TextEditingController(text: initial.keys.join(' + '));
  return showOchaSheet<OverlayKey>(
    context,
    StatefulBuilder(
      builder: (ctx, update) {
        Widget dimension(
          String name,
          double value,
          double max,
          ValueChanged<double> change,
        ) => Row(
          children: [
            Text(name, style: noteStyle),
            Expanded(
              child: Slider(
                value: value,
                min: 28,
                max: max,
                onChanged: (v) => update(() => change(v.roundToDouble())),
              ),
            ),
            Text('${value.round()}', style: noteStyle),
          ],
        );
        return Form(
          key: form,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                adding ? '添加按键' : '编辑按键',
                style: Theme.of(ctx).textTheme.titleLarge,
              ),
              if (adding)
                _newButtonId(initial, usedIds, (v) => id = v)
              else
                ButtonIdentity(initial.buttonId),
              TextFormField(
                initialValue: label,
                maxLength: InputSpec.maxLabel,
                decoration: const InputDecoration(
                  labelText: '显示名称',
                  hintText: '如「保存」',
                ),
                validator: (v) =>
                    v == null || v.trim().isEmpty ? '请输入名称' : null,
                onChanged: (v) => label = v.trim(),
              ),
              _ChordField(codes, item, panel: panel),
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: const Text('圆形按键', style: titleStyle),
                value: circle,
                onChanged: (v) => update(() => circle = v),
              ),
              dimension(circle ? '直径' : '宽度', width, 200, (v) => width = v),
              if (!circle) dimension('高度', height, 160, (v) => height = v),
              const SizedBox(height: 10),
              FilledButton(
                onPressed: () {
                  if (!form.currentState!.validate()) return;
                  final keys = InputSpec.chord(_tokens(codes.text));
                  Navigator.pop(
                    ctx,
                    OverlayKey(
                      id: id,
                      hidden: initial.hidden,
                      label: label,
                      x: initial.x,
                      y: initial.y,
                      landscape: initial.landscape,
                      width: width,
                      height: height,
                      circle: circle,
                      keys: keys,
                    ),
                  );
                },
                child: const Text('确定'),
              ),
              if (!adding)
                TextButton(
                  onPressed: () => Navigator.pop(
                    ctx,
                    const OverlayKey(id: '', label: '', x: 0, y: 0),
                  ),
                  child: const Text(
                    '删除按键',
                    style: TextStyle(color: OchaPalette.danger),
                  ),
                ),
            ],
          ),
        );
      },
    ),
  );
}

Future<void> editBindings(
  BuildContext context,
  OchaContainer item, {
  PluginPanel? panel,
  VoidCallback? onChanged,
}) async {
  var filter = '';
  var clearCount = 0;
  final names = panel?.targets ?? const <String, String>{};
  await showOchaSheet<void>(
    context,
    StatefulBuilder(
      builder: (ctx, update) {
        final all = item.profile.bindings;
        final searchable = all.length > 6 || filter.isNotEmpty;
        final visible = all.entries.where((entry) {
          final text = [
            entry.key,
            ...entry.value,
            for (final code in entry.value)
              if (names.containsKey(code)) names[code]!,
          ];
          return text
              .join(' ')
              .toLowerCase()
              .contains(filter.trim().toLowerCase());
        }).toList();
        Future<void> change([String? source]) async {
          FocusScope.of(ctx).unfocus();
          final form = GlobalKey<FormState>();
          final sourceField = GlobalKey<FormFieldState<String>>();
          var code = source ?? '';
          List<String> chosen = [];
          final target = TextEditingController(
            text: all[source]?.join(' + ') ?? '',
          );
          final result = await showOchaSheet<bool>(
            ctx,
            Builder(
              builder: (inner) => Form(
                key: form,
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Text(
                      source == null ? '添加绑定' : '编辑绑定',
                      style: Theme.of(inner).textTheme.titleLarge,
                    ),
                    const SizedBox(height: 16),
                    TextFormField(
                      key: sourceField,
                      initialValue: code,
                      readOnly: source != null,
                      autocorrect: false,
                      enableSuggestions: false,
                      decoration: InputDecoration(
                        prefixIcon: source != null
                            ? null
                            : IconButton(
                                tooltip: '选择输入键',
                                icon: const Icon(
                                  Icons.grid_view_rounded,
                                  size: 20,
                                ),
                                onPressed: () async {
                                  FocusScope.of(inner).unfocus();
                                  final keys = await _pickKeys(
                                    inner,
                                    item,
                                    _Picker.source,
                                  );
                                  if (inner.mounted && keys != null) {
                                    sourceField.currentState?.didChange(
                                      keys.single,
                                    );
                                    code = keys.single;
                                  }
                                },
                              ),
                        suffixIcon: source != null
                            ? null
                            : IconButton(
                                tooltip: '识别输入键',
                                icon: const Icon(Icons.keyboard_alt_outlined),
                                onPressed: () async {
                                  FocusScope.of(inner).unfocus();
                                  final key = await readInputKey(inner);
                                  if (inner.mounted && key != null) {
                                    sourceField.currentState?.didChange(key);
                                    code = key;
                                  }
                                },
                              ),
                        labelText: '输入键',
                        hintText: 'KeyW、GamepadA 或 ArrowUp',
                      ),
                      onChanged: (v) => code = v.trim(),
                      validator: (_) => !InputSpec.validKey(code)
                          ? '请输入有效键名'
                          : source == null && all.containsKey(code)
                          ? '输入键已绑定'
                          : null,
                    ),
                    const SizedBox(height: 12),
                    _ChordField(target, item, panel: panel),
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 12),
                      child: Text(
                        names.isEmpty
                            ? '插件动作格式为 action:插件名:数字ID'
                            : '在「选键」中可选择当前插件动作，可与其他键组合。',
                        style: noteStyle,
                      ),
                    ),
                    FilledButton(
                      onPressed: () {
                        if (form.currentState!.validate()) {
                          chosen = _tokens(target.text);
                          Navigator.pop(inner, true);
                        }
                      },
                      child: const Text('确定'),
                    ),
                    if (source != null)
                      TextButton(
                        onPressed: () => Navigator.pop(inner, false),
                        child: const Text('删除绑定'),
                      ),
                  ],
                ),
              ),
            ),
          );
          if (result == null || !ctx.mounted) return;
          update(() {
            if (result) {
              item.profile.bindings[code] = InputSpec.chord(chosen);
            } else {
              item.profile.bindings.remove(code);
            }
          });
          onChanged?.call();
        }

        Widget binding(MapEntry<String, List<String>> entry) => ListTile(
          contentPadding: EdgeInsets.zero,
          title: Text(
            '${entry.key}  →  ${entry.value.join(' + ')}',
            style: titleStyle,
          ),
          subtitle: entry.value.any(names.containsKey)
              ? Text(
                  [
                    for (final code in entry.value)
                      if (names.containsKey(code)) names[code]!,
                  ].join(' · '),
                  style: noteStyle,
                )
              : null,
          trailing: const Icon(Icons.edit_outlined, size: 20),
          onTap: () => change(entry.key),
        );
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text('输入绑定', style: Theme.of(ctx).textTheme.titleLarge),
            const SizedBox(height: 6),
            const Text('未绑定的按键原样传递。', style: noteStyle),
            if (searchable) ...[
              const SizedBox(height: 12),
              TextFormField(
                key: ValueKey(clearCount),
                initialValue: filter,
                autocorrect: false,
                enableSuggestions: false,
                textInputAction: TextInputAction.search,
                decoration: InputDecoration(
                  hintText: '搜索按键或动作',
                  prefixIcon: const Icon(Icons.search_rounded),
                  suffixIcon: filter.isEmpty
                      ? null
                      : IconButton(
                          tooltip: '清空搜索',
                          icon: const Icon(Icons.close_rounded),
                          onPressed: () => update(() {
                            filter = '';
                            clearCount++;
                          }),
                        ),
                ),
                onChanged: (value) => update(() => filter = value),
              ),
            ],
            if (all.length < InputSpec.maxBindings)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(Icons.add_rounded),
                title: const Text('添加绑定', style: titleStyle),
                onTap: () => change(),
              ),
            if (!searchable)
              for (final entry in visible) binding(entry)
            else
              SizedBox(
                height:
                    (MediaQuery.sizeOf(ctx).height -
                        MediaQuery.viewInsetsOf(ctx).bottom) *
                    .42,
                child: visible.isEmpty
                    ? const Center(child: Text('没有匹配的绑定', style: noteStyle))
                    : ListView.builder(
                        key: ValueKey(filter),
                        keyboardDismissBehavior:
                            ScrollViewKeyboardDismissBehavior.onDrag,
                        primary: false,
                        itemCount: visible.length,
                        itemBuilder: (_, i) => binding(visible[i]),
                      ),
              ),
            const SizedBox(height: 8),
            FilledButton(
              onPressed: () => Navigator.pop(ctx),
              child: const Text('完成'),
            ),
          ],
        );
      },
    ),
  );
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

enum _Picker { strip, source, target }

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
  final bindings = item?.profile.bindings ?? const <String, List<String>>{};
  final buttons = (item?.profile.customKeys ?? const <OverlayKey>[]).where(
    (key) => key.pad == null,
  );
  final targets = panel?.targets ?? const <String, String>{};
  final actions = <String>{
    for (final list in bindings.values)
      for (final code in list)
        if (code.startsWith('action:')) code,
    for (final k in buttons)
      for (final code in k.keys)
        if (code.startsWith('action:')) code,
  };
  String display(String code) {
    if (targets[code] case final label?)
      return '$label · ${code.split(':').last}';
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
    '容器': {
      if (mode == _Picker.target) ...actions else ...bindings.keys,
      if (strip) ...selected,
    },
  };
  var active = groups.keys.first;
  return showOchaSheet<List<String>>(
    context,
    StatefulBuilder(
      builder: (ctx, update) {
        void toggle(String key) => update(() {
          if (!selected.remove(key) && selected.length < InputSpec.maxChord) selected.add(key);
        });
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    strip
                        ? '快捷键栏'
                        : source
                        ? '选择输入键'
                        : '选择组合键',
                    style: Theme.of(ctx).textTheme.titleLarge,
                  ),
                ),
                if (!source)
                  TextButton(
                    onPressed: () => update(() {
                      if (!strip) {
                        selected.clear();
                        return;
                      }
                      selected
                        ..clear()
                        ..addAll(InputSpec.defaultShortcuts);
                      groups['容器']!.addAll(selected);
                    }),
                    child: Text(strip ? '还原' : '清空'),
                  ),
              ],
            ),
            if (!source) ...[
              Text(
                selected.isEmpty
                    ? '依次点选，最多 8 个键'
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
                    if (groups[active]!.isEmpty)
                      const Text('容器未声明可用按键', style: noteStyle),
                    for (final key in groups[active]!)
                      FilterChip(
                        tooltip: key,
                        label: Text(
                          display(key),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                        selected: selected.contains(key),
                        showCheckmark: false,
                        onSelected:
                            selected.length == InputSpec.maxChord && !selected.contains(key)
                            ? null
                            : (_) => source
                                  ? Navigator.pop(ctx, [key])
                                  : toggle(key),
                      ),
                    ActionChip(
                      avatar: const Icon(Icons.keyboard_alt_outlined),
                      label: const Text('识别按键'),
                      onPressed: selected.length >= InputSpec.maxChord
                          ? null
                          : () async {
                              final key = await readInputKey(ctx);
                              if (ctx.mounted && key != null) {
                                if (source) return Navigator.pop(ctx, [key]);
                                update(() {
                                  groups['容器']!.add(key);
                                  if (!selected.contains(key)) {
                                    selected.add(key);
                                  }
                                });
                              }
                            },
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
