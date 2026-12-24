import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import '../widgets/settings_list.dart';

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

  @override
  Widget build(BuildContext context) => SettingsPage(
    title: '插件设置',
    child: ListenableBuilder(
      listenable: store,
      builder: (context, _) => _settings(context),
    ),
  );

  Widget _settings(BuildContext context) {
    final items = store.allContainers;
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
              const SizedBox(height: 14),
              Text(plugin.description, style: noteStyle.copyWith(fontSize: 14)),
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
          SurfaceCard(
            radius: 24,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text('配置范围', style: sectionStyle),
                const SizedBox(height: 6),
                const Text('控件由 ocha_ui 注册，调整值时会自动写入对应范围。', style: noteStyle),
                const SizedBox(height: 10),
                if (plugin.globalConfigIds.isNotEmpty)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: const Icon(Icons.public_rounded),
                    title: const Text('全局配置', style: titleStyle),
                    subtitle: Text(
                      '${plugin.globalConfigIds.length} 个控件 · 已设置 ${store.globalPluginConfig(plugin.id).length} 项 · 对所有容器生效',
                      style: noteStyle,
                    ),
                    trailing: store.globalPluginConfig(plugin.id).isEmpty
                        ? null
                        : IconButton(
                            tooltip: '清除全局配置',
                            icon: const Icon(Icons.restart_alt_rounded),
                            onPressed: () =>
                                store.clearGlobalPluginConfig(plugin.id),
                          ),
                  ),
                if (plugin.containerConfigIds.isNotEmpty)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: const Icon(Icons.dashboard_outlined),
                    title: const Text('容器配置', style: titleStyle),
                    subtitle: Text(
                      '${plugin.containerConfigIds.length} 个控件 · 各容器独立保存',
                      style: noteStyle,
                    ),
                  ),
              ],
            ),
          ),
        ],
        const SizedBox(height: 12),
        SurfaceCard(
          radius: 24,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text('容器', style: sectionStyle),
              const SizedBox(height: 6),
              if (items.isEmpty)
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 16),
                  child: Text('暂无容器', style: noteStyle),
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
            ],
          ),
        ),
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
