import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import '../widgets/settings_list.dart';
import 'runtime.dart';

class PluginSettingsScreen extends StatefulWidget {
  const PluginSettingsScreen({
    super.key,
    required this.store,
    required this.plugin,
  });
  final OchaStore store;
  final OchaPlugin plugin;

  @override
  State<PluginSettingsScreen> createState() => _PluginSettingsScreenState();
}

class _PluginSettingsScreenState extends State<PluginSettingsScreen> {
  OchaStore get store => widget.store;
  OchaPlugin get plugin => widget.plugin;
  bool _moving = false;
  final _containerSearch = TextEditingController();
  String _containerQuery = '';

  @override
  void dispose() {
    _containerSearch.dispose();
    super.dispose();
  }

  Future<void> _move(int delta) async {
    if (_moving) return;
    setState(() => _moving = true);
    try {
      await store.moveEngine(plugin.id, delta);
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, '调整插件顺序'));
    } finally {
      if (mounted) setState(() => _moving = false);
    }
  }

  Future<void> _uninstall() async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text('卸载 ${plugin.label}？'),
        content: const Text('保留容器和存档。'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('取消'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text(
              '卸载',
              style: TextStyle(color: OchaPalette.danger),
            ),
          ),
        ],
      ),
    );
    if (!mounted || confirmed != true) return;
    try {
      await store.uninstallPlugin(plugin.id);
      if (mounted) Navigator.pop(context);
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, '卸载插件'));
    }
  }

  Future<void> _openGlobalEditor() async {
    final candidates = store.allContainers
        .where((item) => store.includes(plugin, item.id))
        .toList();
    if (candidates.isEmpty) {
      showNotice(context, '先在一个容器中启用此插件');
      return;
    }
    OchaContainer? item;
    if (candidates.length == 1) {
      item = candidates.single;
    } else {
      item = await showOchaSheet<OchaContainer>(
        context,
        Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('选择容器', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: 8),
            for (final candidate in candidates)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: ContainerCover(
                  candidate.bootTheme,
                  id: candidate.id,
                  coverPath: candidate.coverPath,
                  radius: 6,
                ),
                title: Text(candidate.name, style: titleStyle),
                onTap: () => Navigator.pop(context, candidate),
              ),
          ],
        ),
      );
    }
    if (!mounted || item == null) return;
    await openContainerStage(
      context,
      store,
      item,
      mode: StageMode.preview,
      scope: store.scopeOf(item.id),
    );
  }

  @override
  Widget build(BuildContext context) => SettingsPage(
    title: '插件设置',
    child: ListenableBuilder(
      listenable: store,
      builder: (context, _) => _settings(context),
    ),
  );

  Widget _settings(BuildContext context) {
    final query = _containerQuery.trim().toLowerCase();
    final items = store.allContainers
        .where(
          (item) => query.isEmpty || item.name.toLowerCase().contains(query),
        )
        .toList();
    final engines = store.available
        .where((p) => p.kind == PluginKind.engines)
        .toList();
    final index = engines.indexOf(plugin);
    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
      children: [
        SurfaceCard(
          radius: 24,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  CircleAvatar(
                    backgroundColor: alphaOf(store.accent.primary, .12),
                    foregroundColor: store.accent.primary,
                    child: Icon(
                      plugin.kind == PluginKind.engines
                          ? Icons.memory_rounded
                          : Icons.extension_outlined,
                    ),
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          plugin.label,
                          style: Theme.of(context).textTheme.titleLarge,
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '${plugin.kind.label} · v${plugin.version}',
                          style: noteStyle,
                        ),
                      ],
                    ),
                  ),
                ],
              ),
              if (plugin.description.isNotEmpty) ...[
                const SizedBox(height: 10),
                Text(
                  plugin.description,
                  style: noteStyle.copyWith(fontSize: 14),
                ),
              ],
              if (index >= 0 && engines.length > 1) ...[
                const SizedBox(height: 12),
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        '识别顺序  ${index + 1} / ${engines.length}',
                        style: titleStyle,
                      ),
                    ),
                    IconButton(
                      tooltip: '上移',
                      icon: const Icon(Icons.arrow_upward_rounded),
                      onPressed: _moving || index == 0 ? null : () => _move(-1),
                    ),
                    IconButton(
                      tooltip: '下移',
                      icon: const Icon(Icons.arrow_downward_rounded),
                      onPressed: _moving || index == engines.length - 1
                          ? null
                          : () => _move(1),
                    ),
                  ],
                ),
              ],
              const SizedBox(height: 8),
              if (store.engine.developerMode)
                Text(
                  plugin.path,
                  style: noteStyle.copyWith(fontSize: 12),
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                ),
            ],
          ),
        ),
        if (plugin.globalConfigIds.isNotEmpty ||
            plugin.containerConfigIds.isNotEmpty) ...[
          const SizedBox(height: 12),
          SettingsGroup('设置', [
            if (plugin.globalConfigIds.isNotEmpty)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(Icons.public_rounded),
                title: const Text('全局设置', style: titleStyle),
                subtitle: Text(
                  '${plugin.globalConfigIds.length} 项 · 已保存 ${store.globalPluginConfig(plugin.id).length} · 运行时编辑',
                  style: noteStyle,
                ),
                trailing: store.globalPluginConfig(plugin.id).isEmpty
                    ? const Icon(Icons.chevron_right_rounded)
                    : IconButton(
                        tooltip: '清除全局设置',
                        icon: const Icon(Icons.restart_alt_rounded),
                        onPressed: () =>
                            store.clearGlobalPluginConfig(plugin.id),
                      ),
                onTap: _openGlobalEditor,
              ),
            if (plugin.containerConfigIds.isNotEmpty)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(Icons.dashboard_outlined),
                title: const Text('容器设置', style: titleStyle),
                subtitle: Text(
                  '${plugin.containerConfigIds.length} 项 · 每个容器独立保存',
                  style: noteStyle,
                ),
              ),
          ]),
        ],
        const SizedBox(height: 12),
        SettingsGroup('启用容器', [
          if (store.allContainers.length > 5)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: TextField(
                controller: _containerSearch,
                onChanged: (value) => setState(() => _containerQuery = value),
                decoration: const InputDecoration(
                  prefixIcon: Icon(Icons.search_rounded),
                  hintText: '搜索容器',
                  isDense: true,
                ),
              ),
            ),
          if (items.isEmpty)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: 16),
              child: Text('没有匹配的容器', style: noteStyle),
            )
          else
            for (final item in items)
              CheckboxListTile(
                contentPadding: EdgeInsets.zero,
                secondary: SizedBox(
                  width: 30,
                  child: ContainerCover(
                    item.bootTheme,
                    id: item.id,
                    coverPath: item.coverPath,
                    radius: 5,
                  ),
                ),
                title: Text(
                  item.name,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: titleStyle,
                ),
                value: store.includes(plugin, item.id),
                onChanged: (v) => store.include(plugin, item.id, v == true),
              ),
        ]),
        const SizedBox(height: 12),
        TextButton(
          onPressed: _moving ? null : _uninstall,
          child: const Text(
            '卸载插件',
            style: TextStyle(color: OchaPalette.danger),
          ),
        ),
      ],
    );
  }
}
