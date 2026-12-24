import 'dart:async';

import 'package:flutter/foundation.dart' show setEquals;
import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../input/button_layout.dart';
import '../input/widgets/binding_editor.dart';
import '../input/widgets/layout_summary.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import '../widgets/groups.dart';
import '../widgets/session_controls.dart';
import 'runtime.dart';

enum _CoverAction { choose, automatic, illustration }

class ContainerSettingsScreen extends StatefulWidget {
  const ContainerSettingsScreen({
    super.key,
    required this.store,
    required this.item,
    this.initialPlan,
  });
  final OchaContainer item;
  final ProfilePlan? initialPlan;
  final OchaStore store;

  @override
  State<ContainerSettingsScreen> createState() =>
      _ContainerSettingsScreenState();
}

class _ContainerSettingsScreenState extends State<ContainerSettingsScreen> {
  OchaStore get store => widget.store;
  late final draft = OchaContainer.fromJson(widget.item.toJson());
  late final Map<String, dynamic> _original;
  late Set<OchaPlugin> scope = store.scopeOf(draft.id);
  ContainerProfile get profile => draft.profile;
  static bool _sameValue(Object? a, Object? b) {
    if (identical(a, b) || a == b) return true;
    if (a is List && b is List) {
      if (a.length != b.length) return false;
      for (var i = 0; i < a.length; i++) {
        if (!_sameValue(a[i], b[i])) return false;
      }
      return true;
    }
    if (a is Map && b is Map) {
      if (a.length != b.length) return false;
      for (final entry in a.entries) {
        if (!b.containsKey(entry.key) ||
            !_sameValue(entry.value, b[entry.key])) {
          return false;
        }
      }
      return true;
    }
    return false;
  }

  bool get _dirty =>
      !setEquals(scope, store.scopeOf(draft.id)) ||
      !_sameValue(_original, draft.toJson());

  @override
  void initState() {
    super.initState();
    _original = widget.item.toJson();
    if (widget.initialPlan case final plan?) {
      draft.profile = plan.create()..recordHistory = profile.recordHistory;
      scope = store.available.toSet();
    }
  }

  @override
  void dispose() {
    if (draft.chosenCover != widget.item.chosenCover) {
      unawaited(store.engine.covers.discard(draft.chosenCover?.path));
    }
    super.dispose();
  }

  Future<void> _finish({bool save = false}) async {
    if (ModalRoute.isCurrentOf(context) != true) return;
    if (!_dirty) {
      Navigator.pop(context, save ? true : null);
      return;
    }
    if (!save) {
      final decision = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('保存更改？'),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx, false),
              child: const Text(
                '放弃更改',
                style: TextStyle(color: OchaPalette.danger),
              ),
            ),
            TextButton(
              onPressed: () => Navigator.pop(ctx),
              child: const Text('继续编辑'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(ctx, true),
              child: const Text('保存'),
            ),
          ],
        ),
      );
      if (!mounted || decision == null) return;
      if (!decision) {
        Navigator.pop(context);
        return;
      }
    }
    store.saveContainerSettings(draft, scope);
    Navigator.pop(context, true);
  }

  Future<void> _rename() async {
    var name = draft.name;
    final key = GlobalKey<FormState>();
    final result = await showOchaSheet<String>(
      context,
      Builder(
        builder: (ctx) {
          void submit() {
            if (key.currentState!.validate()) Navigator.pop(ctx, name.trim());
          }

          return Form(
            key: key,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text('容器名称', style: Theme.of(ctx).textTheme.titleLarge),
                const SizedBox(height: 16),
                TextFormField(
                  initialValue: name,
                  autofocus: true,
                  maxLength: 80,
                  textInputAction: TextInputAction.done,
                  onChanged: (v) => name = v,
                  validator: (v) =>
                      v == null || v.trim().isEmpty ? '请输入容器名称' : null,
                  onFieldSubmitted: (_) => submit(),
                ),
                const SizedBox(height: 8),
                FilledButton(onPressed: submit, child: const Text('确定')),
              ],
            ),
          );
        },
      ),
    );
    if (mounted && result != null) setState(() => draft.name = result);
  }

  Future<void> _cover() async {
    final action = await showOchaSheet<_CoverAction>(
      context,
      Builder(
        builder: (ctx) => Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(Icons.image_outlined),
              title: const Text('更换封面'),
              onTap: () => Navigator.pop(ctx, _CoverAction.choose),
            ),
            if (draft.chosenCover != null)
              ListTile(
                leading: const Icon(Icons.restore_rounded),
                title: const Text('恢复自动封面'),
                onTap: () => Navigator.pop(ctx, _CoverAction.automatic),
              ),
            if (draft.chosenCover != defaultCover)
              ListTile(
                leading: const Icon(Icons.landscape_outlined),
                title: const Text('使用默认封面'),
                onTap: () => Navigator.pop(ctx, _CoverAction.illustration),
              ),
          ],
        ),
      ),
    );
    if (!mounted || action == null) return;
    try {
      CoverArt? choice;
      if (action == _CoverAction.choose) {
        final path = await store.engine.covers.pick();
        if (path == null) return;
        if (!mounted) {
          await store.engine.covers.discard(path);
          return;
        }
        choice = manualCover(path);
      } else if (action == _CoverAction.illustration) {
        choice = defaultCover;
      }
      final old = draft.chosenCover;
      setState(() => draft.chosenCover = choice);
      if (old != widget.item.chosenCover)
        await store.engine.covers.discard(old?.path);
    } catch (e) {
      if (mounted) showNotice(context, operationError(e, '读取封面'));
    }
  }

  Future<void> _choose(
    String title,
    List<String> labels,
    int selected,
    ValueChanged<int> apply,
  ) async {
    final result = await showOchaSheet<int>(
      context,
      Builder(
        builder: (ctx) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(title, style: Theme.of(ctx).textTheme.titleLarge),
            const SizedBox(height: 12),
            for (final (i, label) in labels.indexed)
              ListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(label, style: titleStyle),
                trailing: i == selected
                    ? Icon(Icons.check_rounded, color: store.accent.primary)
                    : null,
                onTap: () => Navigator.pop(ctx, i),
              ),
          ],
        ),
      ),
    );
    if (result != null && mounted) setState(() => apply(result));
  }

  Future<void> _group() async {
    final names = [OchaStore.ungrouped, ...store.groups];
    if (draft.group != null && !names.contains(draft.group)) {
      names.add(draft.group!);
    }
    final name = await showOchaSheet<String>(
      context,
      Builder(
        builder: (ctx) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('分组', style: Theme.of(ctx).textTheme.titleLarge),
            const SizedBox(height: 10),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.create_new_folder_outlined),
              title: const Text('新建分组', style: titleStyle),
              onTap: () async {
                final created = await editGroup(ctx, store, null, false);
                if (ctx.mounted && created != null) Navigator.pop(ctx, created);
              },
            ),
            for (final group in names)
              ListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(group, style: titleStyle),
                trailing: group == (draft.group ?? OchaStore.ungrouped)
                    ? Icon(Icons.check_rounded, color: store.accent.primary)
                    : null,
                onTap: () => Navigator.pop(ctx, group),
              ),
          ],
        ),
      ),
    );
    if (mounted && name != null) {
      setState(() => draft.group = name == OchaStore.ungrouped ? null : name);
    }
  }

  Future<void> _layout() async {
    await openContainerStage(context, store, draft, mode: StageMode.design);
    if (mounted) setState(() {});
  }

  Future<void> _customizePreset() async {
    if (profile.customKeys.isEmpty) {
      ButtonLayout.preset(
        profile.layout ?? store.touchLayout,
        profile.bindings,
      ).saveTo(profile, opacity: store.presetOpacity(profile));
    }
    setState(() => profile.inputMode = InputMode.layout);
    await _layout();
  }

  Future<void> _plans() async {
    final others = store.allContainers.where((v) => v.id != draft.id).toList();
    final result = await showOchaSheet<Object>(
      context,
      Builder(
        builder: (ctx) {
          Widget option(Object value, IconData icon, String title) => ListTile(
            contentPadding: EdgeInsets.zero,
            leading: Icon(icon),
            title: Text(title, style: titleStyle),
            onTap: () => Navigator.pop(ctx, value),
          );
          return Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('配置方案', style: Theme.of(ctx).textTheme.titleLarge),
              const SizedBox(height: 6),
              const Text('只替换配置，保存后生效。', style: noteStyle),
              const SizedBox(height: 8),
              for (final plan in ProfilePlan.values)
                option(plan, plan.icon, plan.label),
              option('default', Icons.restore_rounded, '恢复默认配置'),
              if (others.isNotEmpty) ...[
                const Divider(),
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 12),
                  child: Text('从其他容器复制', style: sectionStyle),
                ),
                for (final item in others)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: SizedBox(
                      width: 32,
                      child: ContainerCover(
                        item.bootTheme,
                        id: item.id,
                        coverPath: item.coverPath,
                        radius: 6,
                      ),
                    ),
                    title: Text(item.name, style: titleStyle),
                    trailing: const Icon(Icons.content_copy_rounded, size: 19),
                    onTap: () => Navigator.pop(ctx, item),
                  ),
              ],
            ],
          );
        },
      ),
    );
    if (!mounted || result == null) return;
    setState(() {
      if (result is OchaContainer) {
        draft.profile = ContainerProfile.fromJson(result.profile.toJson())
          ..recordHistory = profile.recordHistory;
        scope = store.scopeOf(result.id);
      } else if (result is ProfilePlan) {
        draft.profile = result.create()..recordHistory = profile.recordHistory;
        scope = store.available.toSet();
      } else {
        draft.profile = ContainerProfile();
        scope = store.available.toSet();
      }
    });
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(
        const SnackBar(
          content: Text('已载入方案，保存后生效'),
          duration: Duration(milliseconds: 1400),
        ),
      );
  }

  @override
  Widget build(BuildContext context) => PopScope(
    canPop: false,
    onPopInvokedWithResult: (popped, _) {
      if (!popped) _finish();
    },
    child: DefaultTabController(
      length: 4,
      child: Scaffold(
        appBar: AppBar(
          backgroundColor: OchaPalette.canvas,
          scrolledUnderElevation: 0,
          leading: IconButton(
            tooltip: '返回',
            icon: const Icon(Icons.arrow_back_rounded),
            onPressed: _finish,
          ),
          title: const Text(
            '容器设置',
            style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800),
          ),
          centerTitle: true,
          actions: [
            TextButton(
              onPressed: () => _finish(save: true),
              child: const Text('保存'),
            ),
            const SizedBox(width: 6),
          ],
        ),
        body: SafeArea(
          top: false,
          child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 680),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 14),
                    child: TabBar(
                      labelPadding: const EdgeInsets.symmetric(horizontal: 3),
                      dividerHeight: 0,
                      labelColor: store.accent.deep,
                      unselectedLabelColor: OchaPalette.secondary,
                      indicatorColor: store.accent.primary,
                      indicatorWeight: 3,
                      labelStyle: titleStyle.copyWith(fontSize: 15),
                      tabs: [
                        for (final label in ['通用', '画面', '操控', '插件'])
                          Tab(
                            child: FittedBox(
                              fit: BoxFit.scaleDown,
                              child: Text(label),
                            ),
                          ),
                      ],
                    ),
                  ),
                  Expanded(
                    child: TabBarView(
                      children: [
                        ListenableBuilder(
                          listenable: store,
                          builder: (_, _) => _general(
                            draft.chosenCover ??
                                widget.item.automaticCover ??
                                defaultCover,
                          ),
                        ),
                        _display(),
                        _controls(),
                        _plugins(),
                      ],
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(18, 10, 18, 14),
                    child: Row(
                      children: [
                        Expanded(
                          child: TextButton.icon(
                            style: TextButton.styleFrom(
                              backgroundColor: OchaPalette.card,
                              minimumSize: const Size(0, 48),
                              foregroundColor: OchaPalette.ink,
                            ),
                            onPressed: _plans,
                            icon: const Icon(Icons.layers_outlined, size: 19),
                            label: const FittedBox(
                              fit: BoxFit.scaleDown,
                              child: Text('配置方案'),
                            ),
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: FilledButton.icon(
                            style: FilledButton.styleFrom(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 10,
                              ),
                            ),
                            onPressed: () => openContainerStage(
                              context,
                              store,
                              draft,
                              mode: StageMode.preview,
                              scope: scope,
                            ),
                            icon: const Icon(
                              Icons.play_arrow_rounded,
                              size: 21,
                            ),
                            label: const FittedBox(
                              fit: BoxFit.scaleDown,
                              child: Text('预览效果'),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    ),
  );

  Widget _page(String name, List<Widget> children) => ListView(
    key: PageStorageKey('settings-$name'),
    padding: const EdgeInsets.fromLTRB(16, 16, 16, 10),
    children: [
      for (final section in children) ...[section, const SizedBox(height: 10)],
    ],
  );

  Widget _card(List<Widget> children) => SurfaceCard(
    padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 9),
    radius: 27,
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: children,
    ),
  );

  Widget _option(
    String title,
    String value,
    VoidCallback tap, {
    IconData? icon,
  }) => InkWell(
    onTap: tap,
    borderRadius: BorderRadius.circular(15),
    child: Padding(
      padding: const EdgeInsets.symmetric(vertical: 16),
      child: Row(
        children: [
          if (icon != null) ...[
            Icon(icon, size: 21),
            const SizedBox(width: 12),
          ],
          Flexible(
            flex: 5,
            child: Align(
              alignment: Alignment.centerLeft,
              child: Text(title, style: titleStyle),
            ),
          ),
          const SizedBox(width: 8),
          Flexible(
            flex: 4,
            child: Align(
              alignment: Alignment.centerRight,
              child: Text(
                value,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: noteStyle,
              ),
            ),
          ),
          const SizedBox(width: 4),
          const Icon(Icons.chevron_right_rounded, size: 19),
        ],
      ),
    ),
  );

  Widget _toggle(
    String title,
    bool value,
    ValueChanged<bool> change, {
    String? hint,
  }) => SwitchListTile(
    contentPadding: EdgeInsets.zero,
    title: Text(title, style: titleStyle),
    subtitle: hint == null ? null : Text(hint, style: noteStyle),
    value: value,
    onChanged: (v) => setState(() => change(v)),
  );

  Widget _slider(
    String label,
    String summary,
    double value,
    double min,
    double max,
    int steps,
    ValueChanged<double> change,
  ) => Padding(
    padding: const EdgeInsets.only(top: 10),
    child: Column(
      children: [
        Row(
          children: [
            Expanded(child: Text(label, style: titleStyle)),
            Text(summary, style: noteStyle),
          ],
        ),
        Slider(
          semanticFormatterCallback: (_) => summary,
          value: value,
          min: min,
          max: max,
          divisions: steps,
          onChanged: (v) => setState(() => change(v)),
        ),
      ],
    ),
  );

  Widget _general(CoverArt cover) => _page('general', [
    _card([
      Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Row(
          children: [
            Pressable(
              onTap: _cover,
              label: '封面设置',
              child: SizedBox(
                width: 64,
                child: Stack(
                  children: [
                    ContainerCover(
                      draft.bootTheme,
                      id: draft.id,
                      coverPath: cover.path,
                      radius: 11,
                    ),
                    const Positioned(
                      bottom: 4,
                      right: 4,
                      child: CircleAvatar(
                        radius: 12,
                        backgroundColor: Colors.black54,
                        child: Icon(
                          Icons.photo_camera_outlined,
                          size: 15,
                          color: Colors.white,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  InkWell(
                    onTap: _rename,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(vertical: 8),
                      child: Row(
                        children: [
                          Flexible(
                            child: Text(
                              draft.name,
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              style: titleStyle.copyWith(fontSize: 17),
                            ),
                          ),
                          const SizedBox(width: 6),
                          const Icon(Icons.edit_outlined, size: 17),
                        ],
                      ),
                    ),
                  ),
                  Text(
                    '${profile.direction.label} · ${profile.ratio.label}',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: noteStyle.copyWith(color: OchaPalette.muted),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
      const Divider(height: 1),
      _option('封面来源', cover.origin.label, _cover, icon: Icons.image_outlined),
      _option(
        '分组',
        draft.group ?? OchaStore.ungrouped,
        _group,
        icon: Icons.folder_outlined,
      ),
      _toggle('收藏', draft.favorite, (v) => draft.favorite = v),
    ]),
    _card([
      _toggle(
        '记录打开时间',
        profile.recordHistory,
        (v) => profile.recordHistory = v,
      ),
      _toggle('菜单显示标题', profile.showTitle, (v) => profile.showTitle = v),
      _toggle('退出前确认', profile.confirmExit, (v) => profile.confirmExit = v),
    ]),
    _card([_option('容器信息', '', _info, icon: Icons.info_outline_rounded)]),
  ]);

  void _info() {
    final r = draft.recognition;
    showOchaSheet<void>(
      context,
      Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text('容器信息', style: Theme.of(context).textTheme.titleLarge),
          for (final (label, value) in [
            ('标识', draft.id),
            ('入口文件', draft.entry),
            if (r.isNotEmpty) ...[
              ('导入引擎', r['engine'] ?? '未识别'),
              if (r['format'] case final String format) ('格式', format),
              if (r['metadata'] case final String entry) ('入口信息', entry),
              ('导入检查', draft.entryVerified ? '入口已验证' : r['reason'] ?? '仅索引'),
            ],
            ('原始场景', draft.bootTheme.label),
          ]) ...[
            const SizedBox(height: 16),
            Text(label, style: noteStyle),
            const SizedBox(height: 4),
            SelectableText(value, style: titleStyle),
          ],
        ],
      ),
    );
  }

  Widget _display() => _page('display', [
    _card([
      _option(
        '屏幕方向',
        profile.direction.label,
        () => _choose(
          '屏幕方向',
          ScreenDirection.values.map((e) => e.label).toList(),
          profile.direction.index,
          (i) => profile.direction = ScreenDirection.values[i],
        ),
        icon: Icons.screen_rotation_outlined,
      ),
      _option(
        '画面比例',
        profile.ratio.label,
        () => _choose(
          '画面比例',
          ViewRatio.values.map((e) => e.label).toList(),
          profile.ratio.index,
          (i) => profile.ratio = ViewRatio.values[i],
        ),
        icon: Icons.aspect_ratio_rounded,
      ),
      _option(
        '预览场景',
        profile.scene?.label ?? '跟随容器',
        () => _choose(
          '预览场景',
          ['跟随容器', for (final v in BootSceneTheme.values) v.label],
          (profile.scene?.index ?? -1) + 1,
          (i) => profile.scene = i == 0 ? null : BootSceneTheme.values[i - 1],
        ),
        icon: Icons.landscape_outlined,
      ),
    ]),
    _card([
      _slider(
        '动画速度',
        profile.speed == 0 ? '静止' : '${profile.speed.toStringAsFixed(2)} ×',
        profile.speed,
        0,
        2,
        8,
        (v) => profile.speed = v,
      ),
      _slider(
        '效果强度',
        '${(profile.intensity * 100).round()}%',
        profile.intensity,
        .5,
        2,
        15,
        (v) => profile.intensity = v,
      ),
      _slider(
        '画面调暗',
        '${(profile.dim * 100).round()}%',
        profile.dim,
        0,
        .7,
        14,
        (v) => profile.dim = v,
      ),
    ]),
  ]);

  Widget _controls() {
    final layout = profile.layout;
    final linked = layout == null;
    final presets = [for (final p in TouchPreset.values) p.label];
    const haptics = [null, true, false];
    const labels = ['跟随全局', '开启', '关闭'];
    final mode = profile.inputMode;
    final custom = mode == InputMode.layout;
    final hasButtons = custom || mode == InputMode.preset;
    final modeLabels = [for (final m in InputMode.values) m.label];
    const delays = ContainerProfile.fadeDelays;
    String delayText(int value) => value == 0 ? '始终显示' : '$value 秒后';
    return _page('controls', [
      _card([
        const Padding(
          padding: EdgeInsets.only(bottom: 12),
          child: Text('指针方式', style: titleStyle),
        ),
        SurfaceSelector(
          mode: profile.pointer,
          onSelect: (v) => setState(() => profile.pointer = v),
        ),
        Padding(
          padding: const EdgeInsets.only(top: 10, bottom: 6),
          child: Text(profile.pointer.hint, style: noteStyle),
        ),
        if (profile.pointer == SurfaceMode.trackpad)
          _slider(
            '指针速度',
            '${(profile.pointerSpeed * 100).round()}%',
            profile.pointerSpeed,
            .5,
            2.5,
            20,
            (v) => profile.pointerSpeed = v,
          ),
      ]),
      _card([
        _option(
          '屏幕按键',
          mode.label,
          () => _choose(
            '屏幕按键',
            modeLabels,
            profile.inputMode.index,
            (i) => profile.inputMode = InputMode.values[i],
          ),
          icon: Icons.tune_rounded,
        ),
        Row(
          children: [
            Expanded(
              child: _option(
                '输入绑定',
                profile.bindings.isEmpty
                    ? '原样传递'
                    : '${profile.bindings.length} 项',
                () async {
                  await editBindings(context, draft);
                  if (mounted) setState(() {});
                },
                icon: Icons.swap_horiz_rounded,
              ),
            ),
            const SizedBox(width: 10),
            TextButton.icon(
              onPressed: () => openContainerStage(
                context,
                store,
                draft,
                mode: StageMode.test,
              ),
              style: TextButton.styleFrom(
                foregroundColor: store.accent.deep,
                backgroundColor: alphaOf(store.accent.primary, .09),
                padding: const EdgeInsets.symmetric(horizontal: 12),
              ),
              icon: const Icon(Icons.touch_app_outlined, size: 17),
              label: const Text('试按'),
            ),
          ],
        ),
      ]),
      if (hasButtons)
        _card([
          if (custom)
            LayoutSummary(container: draft, onEdit: _layout)
          else ...[
            _option(
              profile.customKeys.isEmpty ? '复制为自定义布局' : '编辑已有自定义布局',
              '',
              _customizePreset,
              icon: Icons.dashboard_customize_outlined,
            ),
            _toggle(
              '使用全局布局',
              linked,
              (v) {
                if (v) {
                  profile.layout = null;
                  profile.opacity = .72;
                } else {
                  profile.layout = store.touchLayout;
                  profile.opacity = store.touchOpacity;
                }
              },
              hint: linked
                  ? '当前为${store.touchLayout.preset.label}'
                  : '此容器单独保存位置和透明度',
            ),
            if (!linked) ...[
              _option(
                '按键预设',
                layout.preset.label,
                () => _choose(
                  '按键预设',
                  presets,
                  layout.preset.index,
                  (i) => profile.layout = layout.select(TouchPreset.values[i]),
                ),
              ),
              _option('调整按键位置', '', _layout, icon: Icons.open_with_rounded),
            ],
          ],
          if (custom || !linked)
            _slider(
              '按键透明度',
              '${(profile.opacity * 100).round()}%',
              profile.opacity,
              .25,
              1,
              15,
              (v) => profile.opacity = v,
            ),
        ]),
      _card([
        if (hasButtons) ...[
          _option(
            '闲置淡化',
            delayText(profile.fadeDelay),
            () => _choose(
              '闲置淡化',
              delays.map(delayText).toList(),
              delays.indexOf(profile.fadeDelay),
              (i) => profile.fadeDelay = delays[i],
            ),
          ),
          _slider(
            '按键大小',
            '${(profile.buttonScale * 100).round()}%',
            profile.buttonScale,
            .65,
            1.4,
            15,
            (v) => profile.buttonScale = v,
          ),
        ],
        _option('快捷键栏', '${profile.shortcuts.length} 个键', () async {
          final result = await editShortcutStrip(context, draft);
          if (mounted && result != null) {
            setState(() => profile.shortcuts = result);
          }
        }),
        _option(
          '触感反馈',
          labels[haptics.indexOf(profile.haptics)],
          () => _choose(
            '触感反馈',
            labels,
            haptics.indexOf(profile.haptics),
            (i) => profile.haptics = haptics[i],
          ),
        ),
      ]),
    ]);
  }

  Widget _plugins() {
    final engines = store.available
        .where((p) => p.kind == PluginKind.engines)
        .toList();
    final features = store.available
        .where((p) => p.kind != PluginKind.engines)
        .toList();
    final selectedEngines = scope
        .where((p) => p.kind == PluginKind.engines)
        .toList();
    final hasConflict = selectedEngines.length > 1;
    final selectedEngine = selectedEngines.length == 1
        ? selectedEngines.single
        : null;
    void pickEngine(OchaPlugin? target) {
      setState(() {
        scope.removeWhere((p) => p.kind == PluginKind.engines);
        if (target != null) scope.add(target);
      });
    }

    Widget engineRow(String title, String? subtitle, bool selected, VoidCallback onTap) =>
        ListTile(
          contentPadding: const EdgeInsets.symmetric(horizontal: 16),
          leading: Icon(
            selected
                ? Icons.radio_button_checked_rounded
                : Icons.radio_button_unchecked_rounded,
            color: selected ? store.accent.primary : OchaPalette.muted,
          ),
          title: Text(title, style: titleStyle),
          subtitle: subtitle == null || subtitle.isEmpty
              ? null
              : Text(subtitle, style: noteStyle, maxLines: 1, overflow: TextOverflow.ellipsis),
          onTap: onTap,
        );

    return _page('plugins', [
      _card([
        const Padding(
          padding: EdgeInsets.fromLTRB(16, 12, 16, 4),
          child: Text('引擎插件（单选）', style: sectionStyle),
        ),
        if (hasConflict)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 6),
            child: Text(
              '当前选中了 ${selectedEngines.length} 个引擎，请重新选择一个',
              style: noteStyle.copyWith(color: OchaPalette.danger),
            ),
          ),
        engineRow(
          '不使用引擎',
          null,
          !hasConflict && selectedEngine == null,
          () => pickEngine(null),
        ),
        for (final p in engines)
          engineRow(
            p.label,
            store.enabled(p) ? p.description : '全局已关闭',
            selectedEngine?.id == p.id,
            () => pickEngine(p),
          ),
      ]),
      if (features.isNotEmpty)
        _card([
          const Padding(
            padding: EdgeInsets.fromLTRB(16, 12, 16, 4),
            child: Text('功能插件（多选）', style: sectionStyle),
          ),
          for (final p in features)
            _toggle(p.label, scope.contains(p), (v) {
              if (v) {
                scope.add(p);
              } else {
                scope.remove(p);
              }
            }, hint: store.enabled(p) ? p.description : '全局已关闭'),
        ]),
    ]);
  }
}
