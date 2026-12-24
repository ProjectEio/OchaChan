import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/settings_list.dart';
import 'container_storage.dart';
import 'cover_settings.dart';
import 'updates.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.store});
  final OchaStore store;

  @override
  Widget build(BuildContext context) => OchaPage(
    title: '设置',
    children: [
      SettingsGroup('外观与容器', [
        SettingsLink(
          Icons.palette_rounded,
          '主题色',
          () => _appearance(context),
          color: store.accent.primary,
          summary: store.accent.label,
        ),
        SettingsLink(
          Icons.photo_outlined,
          '游戏封面',
          () => Navigator.push<void>(
            context,
            MaterialPageRoute(
              builder: (_) => CoverSettingsScreen(store: store),
            ),
          ),
          summary: store.coverApi.label,
        ),
        SettingsLink(
          Icons.auto_awesome_rounded,
          '全局预设',
          () => _globalPreset(context),
          summary: store.globalPreset.label,
        ),
        SettingsLink(
          Icons.storage_rounded,
          '容器存储',
          () => Navigator.push<void>(
            context,
            MaterialPageRoute(
              builder: (_) => ContainerStorageScreen(store: store),
            ),
          ),
          summary: '${store.allContainers.length} 个容器',
        ),
      ]),
      SettingsGroup('操作', [
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          secondary: const Icon(Icons.vibration_rounded),
          title: const Text('触感反馈', style: titleStyle),
          value: store.haptics,
          onChanged: (value) {
            store.setHaptics(value);
            store.selectionHaptic();
          },
        ),
      ]),
      UpdateSettings(store: store),
      SettingsGroup('应用信息', [
        SettingsLink(
          Icons.info_outline_rounded,
          '关于',
          () => showOchaSheet<void>(context, const _AboutSheet()),
          summary: '$appName · v$displayVersion',
        ),
      ]),
    ],
  );

  Future<void> _appearance(BuildContext context) async {
    final preset = await showOchaSheet<OchaAccentPreset>(
      context,
      Builder(
        builder: (ctx) => Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('主题色', style: Theme.of(ctx).textTheme.titleLarge),
            const SizedBox(height: 12),
            for (final color in OchaAccentPreset.values)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: CircleAvatar(
                  backgroundColor: color.primary,
                  radius: 15,
                ),
                title: Text(color.label, style: titleStyle),
                selected: color == store.accent,
                trailing: color == store.accent
                    ? const Icon(Icons.check_rounded)
                    : null,
                onTap: () => Navigator.pop(ctx, color),
              ),
          ],
        ),
      ),
    );
    if (preset == null || !context.mounted || preset == store.accent) return;
    store.selectionHaptic();
    store.setAccent(preset);
  }

  Future<void> _globalPreset(BuildContext context) async {
    final preset = await showOchaSheet<GlobalPreset>(
      context,
      Builder(
        builder: (ctx) => Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('全局预设', style: Theme.of(ctx).textTheme.titleLarge),
            const SizedBox(height: 6),
            const Text('用于新建容器。单个容器仍可在容器设置中独立调整。', style: noteStyle),
            const SizedBox(height: 12),
            for (final preset in GlobalPreset.values)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: Icon(preset.icon, color: store.accent.deep),
                title: Text(preset.label, style: titleStyle),
                subtitle: Text(preset.summary, style: noteStyle),
                trailing: preset == store.globalPreset
                    ? Icon(Icons.check_rounded, color: store.accent.primary)
                    : null,
                onTap: () => Navigator.pop(ctx, preset),
              ),
          ],
        ),
      ),
    );
    if (preset == null || !context.mounted) return;
    final apply = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('应用全局预设'),
        content: const Text('是否同时替换已有容器的显示和操控设置？插件选择与容器资料会保留。'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('只用于新容器'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('应用到已有容器'),
          ),
        ],
      ),
    );
    if (!context.mounted) return;
    store.setGlobalPreset(preset, applyToExisting: apply == true);
  }
}

class _AboutSheet extends StatelessWidget {
  const _AboutSheet();

  static Widget _icon(double size) => ClipRRect(
    borderRadius: BorderRadius.circular(size * .25),
    child: Image.asset('assets/app_icon.png', width: size, height: size),
  );

  @override
  Widget build(BuildContext context) => Column(
    mainAxisSize: MainAxisSize.min,
    children: [
      _icon(82),
      const SizedBox(height: 14),
      Text(appName, style: Theme.of(context).textTheme.headlineMedium),
      const SizedBox(height: 6),
      const Text('本地游戏引擎与插件容器', style: noteStyle),
      const SizedBox(height: 24),
      const Divider(height: 1),
      ListTile(
        contentPadding: EdgeInsets.zero,
        title: const Text('版本', style: titleStyle),
        trailing: const Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text('v$displayVersion', style: noteStyle),
            SizedBox(width: 10),
            Icon(Icons.copy_rounded, size: 18),
          ],
        ),
        onTap: () async {
          await Clipboard.setData(
            const ClipboardData(text: '$appName $displayVersion'),
          );
          if (!context.mounted) return;
          Navigator.pop(context);
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(
              margin: EdgeInsets.fromLTRB(20, 0, 20, 94),
              content: Text('已复制版本信息'),
            ),
          );
        },
      ),
      ListTile(
        contentPadding: EdgeInsets.zero,
        title: const Text('开源许可', style: titleStyle),
        trailing: const Icon(Icons.chevron_right_rounded),
        onTap: () => showLicensePage(
          context: context,
          applicationName: appName,
          applicationVersion: displayVersion,
          applicationIcon: _icon(48),
        ),
      ),
    ],
  );
}
