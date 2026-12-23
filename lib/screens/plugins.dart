import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/notice.dart';
import '../widgets/plugin_page.dart';
import 'plugin_settings.dart';

class PluginsScreen extends StatefulWidget {
  const PluginsScreen({
    super.key,
    required this.store,
    required this.onHideDock,
    required this.onWorkshop,
  });

  final OchaStore store;
  final VoidCallback onWorkshop;
  final ValueChanged<bool> onHideDock;

  @override
  State<PluginsScreen> createState() => _PluginsScreenState();
}

class _PluginsScreenState extends State<PluginsScreen> {
  final _expanded = <PluginKind>{};

  Future<void> _install() async {
    final store = widget.store;
    final path = Engine.developerMode
        ? await showDialog<String>(
            context: context,
            builder: (_) => const _InstallPluginDialog(),
          )
        : '';
    if (path == null || !mounted) return;
    try {
      final id = path.isEmpty
          ? await Engine.install()
          : await Engine.installPath(path);
      if (id != null && mounted) await store.reloadPlugins(installed: id);
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, '安装插件'));
    }
  }

  @override
  Widget build(BuildContext context) => PluginPage(
    title: '插件',
    hint: '搜索已安装插件',
    action: RoundAction(Icons.add_rounded, '安装插件', _install),
    onHideDock: widget.onHideDock,
    body: _installed,
  );

  Widget _installed(String? query, EdgeInsets padding) {
    final plugins = searchPlugins(
      widget.store.available,
      query ?? '',
      (p) => (p.name, p.label, p.description),
    );
    final filtering = query?.isNotEmpty == true;
    return CustomScrollView(
      key: const PageStorageKey('installed'),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      slivers: [
        SliverPadding(
          padding: padding,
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
    final count = plugins.where(widget.store.enabled).length;
    final accent = widget.store.accent;
    return [
      SliverToBoxAdapter(
        child: SurfaceCard(
          padding: EdgeInsets.zero,
          radius: 24,
          child: Semantics(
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
              subtitle: Text(
                '已启用 $count / ${plugins.length}',
                style: noteStyle,
              ),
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
        ),
      ),
      if (open)
        SliverList.builder(
          itemCount: plugins.length,
          itemBuilder: (_, index) => _pluginRow(plugins[index]),
        ),
      const SliverToBoxAdapter(child: SizedBox(height: 10)),
    ];
  }

  Widget _pluginRow(OchaPlugin plugin) {
    final store = widget.store;
    final count = store.scopeCount(plugin);
    final scope = store.appliesToAll(plugin)
        ? '全部容器'
        : count == 0
        ? '未选择容器'
        : '$count 个容器';
    return Padding(
      padding: const EdgeInsets.only(top: 6),
      child: SurfaceCard(
        padding: EdgeInsets.zero,
        radius: 20,
        child: Row(
          children: [
            Expanded(
              child: ListTile(
                key: ValueKey(plugin.name),
                contentPadding: const EdgeInsets.only(left: 16, right: 4),
                title: Text(plugin.label, style: titleStyle),
                subtitle: Text('v${plugin.version} · $scope', style: noteStyle),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () {
                  FocusScope.of(context).unfocus();
                  Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) =>
                          PluginSettingsScreen(store: store, plugin: plugin),
                    ),
                  );
                },
              ),
            ),
            Semantics(
              label: '${plugin.label}开关',
              child: Switch(
                key: ValueKey(plugin),
                value: store.enabled(plugin),
                onChanged: (v) {
                  store.selectionHaptic();
                  store.setPlugin(plugin, v);
                },
              ),
            ),
            const SizedBox(width: 10),
          ],
        ),
      ),
    );
  }
}

class _InstallPluginDialog extends StatefulWidget {
  const _InstallPluginDialog();

  @override
  State<_InstallPluginDialog> createState() => _InstallPluginDialogState();
}

class _InstallPluginDialogState extends State<_InstallPluginDialog> {
  final _controller = TextEditingController();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
    scrollable: true,
    title: const Text('本地调试'),
    content: Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text('ZIP 和动态库会跳过验签，请只加载可信文件。'),
        const SizedBox(height: 14),
        TextField(
          controller: _controller,
          decoration: const InputDecoration(
            labelText: '指定 SO 路径（可选）',
            hintText: '/data/local/tmp/unity.so',
            border: OutlineInputBorder(),
            isDense: true,
          ),
          keyboardType: TextInputType.url,
          autocorrect: false,
        ),
      ],
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(context),
        child: const Text('取消'),
      ),
      TextButton(
        onPressed: () => Navigator.pop(context, ''),
        child: const Text('选择文件'),
      ),
      FilledButton(
        onPressed: () => Navigator.pop(context, _controller.text.trim()),
        child: const Text('加载路径'),
      ),
    ],
  );
}
