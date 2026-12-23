import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import '../widgets/notice.dart';
import 'container_settings.dart';

Future<void> chooseContainerPlan(BuildContext context, OchaStore store) async {
  final plan = await showOchaSheet<ProfilePlan>(
    context,
    Builder(
      builder: (ctx) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('容器方案', style: Theme.of(ctx).textTheme.titleLarge),
          const SizedBox(height: 10),
          for (final plan in ProfilePlan.values)
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(plan.icon, color: store.accent.deep),
              title: Text(plan.label, style: titleStyle),
              subtitle: Text(plan.summary, style: noteStyle),
              trailing: const Icon(Icons.chevron_right_rounded),
              onTap: () => Navigator.pop(ctx, plan),
            ),
        ],
      ),
    ),
  );
  if (plan == null || !context.mounted) return;
  final items = store.allContainers;
  if (items.isEmpty) {
    showNotice(context, '请先导入容器');
    return;
  }
  final item = await showOchaSheet<OchaContainer>(
    context,
    Builder(
      builder: (ctx) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('选择容器', style: Theme.of(ctx).textTheme.titleLarge),
          const SizedBox(height: 6),
          Text('保存设置后应用「${plan.label}」方案', style: noteStyle),
          const SizedBox(height: 12),
          for (final item in items)
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: SizedBox(
                width: 33,
                child: ContainerCover(
                  item.bootTheme,
                  id: item.id,
                  coverPath: item.coverPath,
                  radius: 6,
                ),
              ),
              title: Text(item.name, style: titleStyle),
              trailing: const Icon(Icons.chevron_right_rounded),
              onTap: () => Navigator.pop(ctx, item),
            ),
        ],
      ),
    ),
  );
  if (item == null || !context.mounted) return;
  final saved = await Navigator.push<bool>(
    context,
    MaterialPageRoute(
      builder: (_) =>
          ContainerSettingsScreen(store: store, item: item, initialPlan: plan),
    ),
  );
  if (context.mounted && saved == true) {
    showNotice(context, '已保存「${item.name}」的设置');
  }
}
