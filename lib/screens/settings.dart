import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import 'runtime.dart';
import 'updates.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.store});
  final OchaStore store;

  @override
  Widget build(BuildContext context) => OchaPage(
    title: '设置',
    children: [
      SurfaceCard(
        child: Column(
          children: [
            const SectionTitle(Icons.palette_outlined, '设计'),
            const SizedBox(height: 18),
            const Align(
              alignment: Alignment.centerLeft,
              child: Text('主题色', style: noteStyle),
            ),
            const SizedBox(height: 18),
            Row(
              children: [
                for (final preset in OchaAccentPreset.values)
                  Expanded(
                    child: Pressable(
                      selected: store.accent == preset,
                      onTap: () {
                        store.selectionHaptic();
                        store.setAccent(preset);
                      },
                      child: Column(
                        children: [
                          AnimatedContainer(
                            duration: shortMotion,
                            width: 38,
                            height: 38,
                            padding: const EdgeInsets.all(3),
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              border: Border.all(
                                color: store.accent == preset
                                    ? preset.primary
                                    : Colors.transparent,
                                width: 2,
                              ),
                            ),
                            child: DecoratedBox(
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                color: preset.primary,
                              ),
                              child: store.accent == preset
                                  ? const Icon(
                                      Icons.check_rounded,
                                      size: 18,
                                      color: Colors.white,
                                    )
                                  : null,
                            ),
                          ),
                          const SizedBox(height: 6),
                          Text(preset.label, style: noteStyle),
                        ],
                      ),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 16),
            const Divider(height: 1),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.sports_esports_outlined),
              title: const Text('按键布局', style: titleStyle),
              subtitle: Text(store.touchPreset.label, style: noteStyle),
              trailing: const Icon(Icons.chevron_right_rounded),
              onTap: () {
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
              },
            ),
          ],
        ),
      ),
      SurfaceCard(
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 10),
        child: SwitchListTile(
          contentPadding: EdgeInsets.zero,
          secondary: const Icon(Icons.vibration_rounded, size: 22),
          title: const Text('触感反馈', style: titleStyle),
          value: store.haptics,
          onChanged: (v) {
            store.setHaptics(v);
            store.selectionHaptic();
          },
        ),
      ),
      UpdateSettings(store: store),
      SurfaceCard(
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 9),
        child: ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.info_outline_rounded, size: 22),
          title: const Text('关于', style: titleStyle),
          trailing: const Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text('v$appVersion', style: noteStyle),
              SizedBox(width: 6),
              Icon(Icons.chevron_right_rounded),
            ],
          ),
          onTap: () => showOchaSheet<void>(context, const _AboutSheet()),
        ),
      ),
    ],
  );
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
      Text('Ocha-Chan', style: Theme.of(context).textTheme.headlineMedium),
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
            Text('v$appVersion', style: noteStyle),
            SizedBox(width: 10),
            Icon(Icons.copy_rounded, size: 18),
          ],
        ),
        onTap: () async {
          await Clipboard.setData(
            const ClipboardData(text: 'Ocha-Chan $appVersion'),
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
          applicationName: 'Ocha-Chan',
          applicationVersion: appVersion,
          applicationIcon: _icon(48),
        ),
      ),
    ],
  );
}
