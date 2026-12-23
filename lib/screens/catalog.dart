import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import 'container_settings.dart';

class CatalogScreen extends StatefulWidget {
  const CatalogScreen({
    super.key,
    required this.store,
    required this.onOpen,
    required this.onHideDock,
  });

  final OchaStore store;
  final ValueChanged<OchaContainer> onOpen;
  final ValueChanged<bool> onHideDock;

  @override
  State<CatalogScreen> createState() => _CatalogScreenState();
}

class _CatalogScreenState extends State<CatalogScreen> {
  Future<void> _applyPlan(ProfilePlan plan) async {
    FocusScope.of(context).unfocus();
    final items = widget.store.allContainers;
    final selected = await showOchaSheet<OchaContainer>(
      context,
      Builder(
        builder: (ctx) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(plan.label, style: Theme.of(ctx).textTheme.titleLarge),
            const SizedBox(height: 6),
            Text(items.isEmpty ? '请先导入 容器' : '选择容器，保存后生效。', style: noteStyle),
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
    if (!mounted || selected == null) return;
    final saved = await Navigator.push<bool>(
      context,
      MaterialPageRoute(
        builder: (_) => ContainerSettingsScreen(
          store: widget.store,
          item: selected,
          initialPlan: plan,
        ),
      ),
    );
    if (mounted && saved == true) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(
            margin: const EdgeInsets.fromLTRB(20, 0, 20, 94),
            content: Text('已保存「${selected.name}」的设置'),
          ),
        );
    }
  }

  @override
  Widget build(BuildContext context) {
    final store = widget.store;
    final modules = store.available;
    return OchaPage(
      title: '模块',
      children: [
        SurfaceCard(
          radius: 26,
          padding: const EdgeInsets.fromLTRB(16, 16, 14, 12),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const SectionTitle(Icons.tune_rounded, '通用方案'),
              const SizedBox(height: 7),
              LayoutBuilder(
                builder: (context, box) {
                  final compact =
                      box.maxWidth < 280 ||
                      MediaQuery.textScalerOf(context).scale(14) > 19;
                  final columns = compact
                      ? 1
                      : box.maxWidth > 610
                      ? 4
                      : 2;
                  return Wrap(
                    children: [
                      for (final plan in ProfilePlan.values)
                        SizedBox(
                          width: box.maxWidth / columns,
                          child: Pressable(
                            onTap: () => _applyPlan(plan),
                            child: Padding(
                              padding: const EdgeInsets.symmetric(vertical: 11),
                              child: Row(
                                children: [
                                  Container(
                                    width: 40,
                                    height: 40,
                                    decoration: BoxDecoration(
                                      color: alphaOf(store.accent.primary, .09),
                                      borderRadius: BorderRadius.circular(14),
                                    ),
                                    child: Icon(
                                      plan.icon,
                                      color: store.accent.deep,
                                      size: 22,
                                    ),
                                  ),
                                  const SizedBox(width: 9),
                                  Expanded(
                                    child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                        Text(
                                          plan.label,
                                          style: titleStyle.copyWith(
                                            fontSize: 14,
                                          ),
                                        ),
                                        const SizedBox(height: 3),
                                        FittedBox(
                                          fit: BoxFit.scaleDown,
                                          child: Text(
                                            plan.summary,
                                            style: noteStyle.copyWith(
                                              fontSize: 12,
                                              color: OchaPalette.muted,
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
                    ],
                  );
                },
              ),
            ],
          ),
        ),
        SurfaceCard(
          radius: 26,
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 12),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionTitle(
                Icons.hub_outlined,
                '插件模块',
                trailing: Text('${modules.length} 个模块', style: noteStyle),
              ),
              const SizedBox(height: 10),
              for (final (i, mod) in modules.indexed) ...[
                if (i > 0) const Divider(height: 1, thickness: .5),
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 9),
                  child: Row(
                    children: [
                      Expanded(
                        flex: 4,
                        child: Text(
                          mod.label,
                          style: titleStyle.copyWith(fontSize: 13.5),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        flex: 6,
                        child: Text(
                          store.enabled(mod) ? '已启用' : '已关闭',
                          style: noteStyle.copyWith(fontSize: 12),
                          textAlign: TextAlign.end,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }
}
