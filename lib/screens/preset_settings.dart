import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/settings_list.dart';

class GlobalPresetScreen extends StatefulWidget {
  const GlobalPresetScreen({super.key, required this.store});

  final OchaStore store;

  @override
  State<GlobalPresetScreen> createState() => _GlobalPresetScreenState();
}

class _GlobalPresetScreenState extends State<GlobalPresetScreen> {
  late GlobalPreset _selected = widget.store.globalPreset;
  bool _applyExisting = false;

  void _apply() {
    widget.store.setGlobalPreset(_selected, applyToExisting: _applyExisting);
    showNotice(context, '已应用${_applyExisting ? '到已有容器' : '到新容器'}');
  }

  @override
  Widget build(BuildContext context) => SettingsPage(
    title: '全局预设',
    child: ListView(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
      children: [
        const Text('选择一套起始操控方案，单个容器仍可单独调整。', style: noteStyle),
        const SizedBox(height: 14),
        for (final preset in GlobalPreset.values) ...[
          _PresetCard(
            preset: preset,
            selected: _selected == preset,
            onTap: () => setState(() => _selected = preset),
          ),
          const SizedBox(height: 10),
        ],
        const SizedBox(height: 8),
        SettingsGroup('应用范围', [
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            value: _applyExisting,
            onChanged: (value) =>
                setState(() => _applyExisting = value == true),
            title: const Text('替换已有容器设置', style: titleStyle),
            subtitle: const Text('关闭时只影响新建容器', style: noteStyle),
          ),
        ]),
        const SizedBox(height: 12),
        FilledButton.icon(
          onPressed: _apply,
          icon: const Icon(Icons.check_rounded),
          label: const Text('应用预设'),
        ),
      ],
    ),
  );
}

class _PresetCard extends StatelessWidget {
  const _PresetCard({
    required this.preset,
    required this.selected,
    required this.onTap,
  });

  final GlobalPreset preset;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final profile = preset.create();
    final details = <String>[
      profile.direction.label,
      if (profile.ratio != ViewRatio.screen) profile.ratio.label,
      profile.inputMode.label,
      profile.pointer.label,
    ];
    return SurfaceCard(
      radius: 24,
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
      child: ListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: 8),
        leading: CircleAvatar(
          radius: 22,
          backgroundColor: selected
              ? Theme.of(context).colorScheme.primary
              : OchaPalette.inset,
          child: Icon(
            preset.icon,
            color: selected ? Colors.white : OchaPalette.secondary,
          ),
        ),
        title: Text(preset.label, style: titleStyle),
        subtitle: Padding(
          padding: const EdgeInsets.only(top: 4),
          child: Wrap(
            spacing: 6,
            runSpacing: 4,
            children: [
              for (final detail in details)
                Chip(
                  label: Text(detail),
                  visualDensity: VisualDensity.compact,
                  padding: EdgeInsets.zero,
                ),
            ],
          ),
        ),
        trailing: selected
            ? Icon(
                Icons.check_circle_rounded,
                color: Theme.of(context).colorScheme.primary,
              )
            : const Icon(Icons.radio_button_unchecked_rounded),
        onTap: onTap,
      ),
    );
  }
}
