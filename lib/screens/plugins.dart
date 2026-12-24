import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/plugin_page.dart';
import 'plugin_settings.dart';

class PluginsScreen extends StatefulWidget {
  const PluginsScreen({
    super.key,
    required this.store,
    required this.onWorkshop,
  });

  final OchaStore store;
  final VoidCallback onWorkshop;

  @override
  State<PluginsScreen> createState() => _PluginsScreenState();
}

class _PluginsScreenState extends State<PluginsScreen> {
  final _expanded = <PluginKind>{};

  Future<void> _install() async {
    final action = await showDialog<({String? path})>(
      context: context,
      builder: (_) => _InstallPluginDialog(widget.store.engine.developerMode),
    );
    if (action == null || !mounted) return;
    final store = widget.store;
    final installedIds = {for (final plugin in store.available) plugin.id};
    try {
      final path = action.path;
      final id = path == null
          ? await store.engine.install()
          : await store.engine.installPath(path);
      if (id != null && mounted) {
        await store.reloadPlugins();
        if (mounted) {
          showNotice(
            context,
            '${installedIds.contains(id) ? '已覆盖' : '已导入'} $id',
            aboveDock: true,
          );
        }
      }
    } catch (error) {
      if (mounted)
        showNotice(context, operationError(error, '安装插件'), aboveDock: true);
    }
  }

  @override
  Widget build(BuildContext context) => PluginPage(
    title: '插件',
    hint: '搜索已安装插件',
    action: RoundAction(Icons.add_rounded, '安装插件', _install),
    body: _installed,
  );

  Widget _installed(String? query, EdgeInsets padding) {
    final plugins = searchPlugins(
      widget.store.available,
      query ?? '',
      (p) => (p.id, p.label, p.description),
    );
    final filtering = query?.isNotEmpty == true;
    return CustomScrollView(
      key: const PageStorageKey('installed'),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      slivers: [
        SliverPadding(
          padding: padding.copyWith(bottom: 0),
          sliver: SliverToBoxAdapter(
            child: SurfaceCard(
              radius: 24,
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
              child: Row(
                children: [
                  CircleAvatar(
                    radius: 22,
                    backgroundColor: alphaOf(widget.store.accent.primary, .12),
                    foregroundColor: widget.store.accent.deep,
                    child: const Icon(Icons.extension_outlined),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('${plugins.length} 个插件', style: titleStyle),
                        const SizedBox(height: 3),
                        Text(
                          '${plugins.where((p) => p.kind == PluginKind.engines).length} 个引擎 · ${plugins.where((p) => p.kind != PluginKind.engines).length} 个功能',
                          style: noteStyle,
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        SliverPadding(
          padding: padding.copyWith(top: 12),
          sliver: SliverMainAxisGroup(
            slivers: [
              if (plugins.isEmpty)
                SliverToBoxAdapter(child: _empty(query != null))
              else ...[
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(6, 0, 6, 10),
                    child: Text(
                      filtering
                          ? '匹配结果  ${plugins.length}'
                          : '已安装  ${plugins.length}',
                      style: sectionStyle,
                    ),
                  ),
                ),
                for (final kind in PluginKind.values)
                  ..._section(
                    kind,
                    plugins.where((p) => p.kind == kind).toList(),
                    filtering,
                  ),
              ],
            ],
          ),
        ),
      ],
    );
  }

  Widget _empty(bool filtering) => Padding(
    padding: const EdgeInsets.only(top: 72),
    child: Column(
      children: [
        Icon(
          filtering ? Icons.search_off_rounded : Icons.extension_outlined,
          color: OchaPalette.muted,
          size: 40,
        ),
        const SizedBox(height: 16),
        Text(filtering ? '未找到匹配的插件' : '还没有安装插件', style: titleStyle),
        if (!filtering) ...[
          const SizedBox(height: 16),
          FilledButton.tonalIcon(
            onPressed: widget.onWorkshop,
            icon: const Icon(Icons.storefront_outlined),
            label: const Text('前往工坊'),
          ),
        ],
      ],
    ),
  );

  List<Widget> _section(
    PluginKind kind,
    List<OchaPlugin> plugins,
    bool filtering,
  ) {
    if (plugins.isEmpty) return const [];
    final open = filtering || _expanded.contains(kind);
    final accent = widget.store.accent;
    return [
      SliverToBoxAdapter(
        child: SurfaceCard(
          padding: EdgeInsets.zero,
          radius: 24,
          child: Column(
            children: [
              Semantics(
                expanded: open,
                child: ListTile(
                  key: ValueKey(kind),
                  contentPadding: const EdgeInsets.symmetric(
                    horizontal: 18,
                    vertical: 6,
                  ),
                  leading: CircleAvatar(
                    backgroundColor: alphaOf(accent.primary, .1),
                    foregroundColor: accent.deep,
                    child: Icon(
                      kind == PluginKind.engines
                          ? Icons.memory_rounded
                          : Icons.extension_outlined,
                    ),
                  ),
                  title: Text(kind.label, style: titleStyle),
                  subtitle: Text('${plugins.length} 个', style: noteStyle),
                  trailing: filtering
                      ? null
                      : AnimatedRotation(
                          duration: shortMotion,
                          turns: open ? .5 : 0,
                          child: const Icon(Icons.expand_more_rounded),
                        ),
                  onTap: filtering
                      ? null
                      : () {
                          widget.store.selectionHaptic();
                          setState(() {
                            if (!_expanded.add(kind)) _expanded.remove(kind);
                          });
                        },
                ),
              ),
              if (open) ...[
                const Divider(height: 1, indent: 18, endIndent: 18),
                for (final (index, plugin) in plugins.indexed) ...[
                  if (index > 0)
                    const Divider(height: 1, indent: 72, endIndent: 18),
                  _pluginRow(plugin),
                ],
              ],
            ],
          ),
        ),
      ),
      const SliverToBoxAdapter(child: SizedBox(height: 10)),
    ];
  }

  Widget _pluginRow(OchaPlugin plugin) {
    final store = widget.store;
    final count = store.scopeCount(plugin);
    final subtitle = count == 0
        ? 'v${plugin.version}'
        : 'v${plugin.version} · $count 个容器';
    return ListTile(
      key: ValueKey(plugin.id),
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 2),
      leading: CircleAvatar(
        radius: 20,
        backgroundColor: alphaOf(store.accent.primary, .1),
        foregroundColor: store.accent.deep,
        child: Icon(
          plugin.kind == PluginKind.engines
              ? Icons.memory_rounded
              : Icons.extension_outlined,
          size: 20,
        ),
      ),
      title: Text(plugin.label, style: titleStyle),
      subtitle: Text(subtitle, style: noteStyle),
      trailing: const Icon(Icons.chevron_right_rounded),
      onTap: () {
        FocusScope.of(context).unfocus();
        Navigator.of(context).push(
          MaterialPageRoute<void>(
            builder: (_) => PluginSettingsScreen(store: store, plugin: plugin),
          ),
        );
      },
    );
  }
}

class _InstallPluginDialog extends StatefulWidget {
  const _InstallPluginDialog(this.developerMode);
  final bool developerMode;

  @override
  State<_InstallPluginDialog> createState() => _InstallPluginDialogState();
}

class _InstallPluginDialogState extends State<_InstallPluginDialog> {
  String _path = '';

  @override
  Widget build(BuildContext context) => AlertDialog(
    title: const Text('安装插件'),
    content: Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(widget.developerMode ? '选择 .ocha、ZIP 或动态库' : '选择 .ocha 插件包'),
        if (widget.developerMode) ...[
          const SizedBox(height: 14),
          TextField(
            onChanged: (value) => setState(() => _path = value.trim()),
            decoration: const InputDecoration(
              labelText: '动态库路径（可选）',
              hintText: '/data/local/tmp/plugin.so',
              border: OutlineInputBorder(),
              isDense: true,
            ),
            keyboardType: TextInputType.url,
            autocorrect: false,
          ),
        ],
      ],
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(context),
        child: const Text('取消'),
      ),
      TextButton(
        onPressed: () => Navigator.pop(context, (path: null)),
        child: const Text('选择文件'),
      ),
      if (widget.developerMode)
        FilledButton(
          onPressed: _path.isEmpty
              ? null
              : () => Navigator.pop(context, (path: _path)),
          child: const Text('从路径加载'),
        ),
    ],
  );
}
