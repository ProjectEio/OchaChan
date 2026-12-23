import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/settings_list.dart';
import 'cover_settings.dart';
import 'profile_plans.dart';
import 'runtime.dart';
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
          Icons.tune_rounded,
          '容器方案',
          () => chooseContainerPlan(context, store),
        ),
      ]),
      SettingsGroup('操作', [
        SettingsLink(
          Icons.sports_esports_outlined,
          '按键布局',
          () => _layout(context),
          summary: store.touchPreset.label,
        ),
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

  void _layout(BuildContext context) {
    final preview = OchaContainer(
      id: '_layout_preview',
      name: '布局预览',
      entry: '',
      bootTheme: BootSceneTheme.matchaWave,
      accentColor: store.accent.primary,
      profile: ContainerProfile()..inputMode = InputMode.preset,
    );
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => ListenableBuilder(
          listenable: store,
          builder: (_, _) => RuntimeStageScreen(
            container: preview,
            store: store,
            design: true,
          ),
        ),
      ),
    );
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
