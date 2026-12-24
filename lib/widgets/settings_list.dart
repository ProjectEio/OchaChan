import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';
import 'components.dart';

class SettingsPage extends StatelessWidget {
  const SettingsPage({super.key, required this.title, required this.child});

  final String title;
  final Widget child;

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: Colors.transparent,
    appBar: AppBar(
      title: Text(title),
      backgroundColor: Colors.transparent,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
    ),
    body: BackdropGroup(
      child: SafeArea(
        child: Align(
          alignment: Alignment.topCenter,
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 680),
            child: child,
          ),
        ),
      ),
    ),
  );
}

class SettingsGroup extends StatelessWidget {
  const SettingsGroup(this.title, this.items, {super.key});

  final String title;
  final List<Widget> items;

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Padding(
        padding: const EdgeInsets.fromLTRB(6, 6, 6, 8),
        child: Text(title, style: sectionStyle),
      ),
      SurfaceCard(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
        radius: 24,
        child: Column(
          children: [
            for (final (i, item) in items.indexed) ...[
              if (i > 0) const Divider(height: 1, indent: 40),
              item,
            ],
          ],
        ),
      ),
    ],
  );
}

class SettingsLink extends StatelessWidget {
  const SettingsLink(
    this.icon,
    this.title,
    this.onTap, {
    super.key,
    this.summary,
    this.color,
  });

  final IconData icon;
  final String title;
  final VoidCallback onTap;
  final String? summary;
  final Color? color;

  @override
  Widget build(BuildContext context) => ListTile(
    contentPadding: EdgeInsets.zero,
    leading: Icon(icon, color: color),
    title: Text(title, style: titleStyle),
    subtitle: summary == null ? null : Text(summary!, style: noteStyle),
    trailing: const Icon(Icons.chevron_right_rounded),
    onTap: onTap,
  );
}
