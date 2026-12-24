import 'dart:io';

import 'package:material_ui/material_ui.dart';

import '../core/background.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/settings_list.dart';

class BackgroundSettingsScreen extends StatefulWidget {
  const BackgroundSettingsScreen({super.key, required this.store});

  final OchaStore store;

  @override
  State<BackgroundSettingsScreen> createState() =>
      _BackgroundSettingsScreenState();
}

class _BackgroundSettingsScreenState extends State<BackgroundSettingsScreen> {
  late final _files = BackgroundFiles(widget.store.engine.updates.base);
  bool _picking = false;

  Future<void> _pick() async {
    if (_picking) return;
    setState(() => _picking = true);
    try {
      final result = await _files.pick();
      if (!mounted || result == null) return;
      final old = widget.store.backgroundPath;
      widget.store.setBackground(result.path, result.type);
      await _files.discard(old);
      if (mounted) showNotice(context, '背景已更新');
    } on Exception catch (error) {
      if (mounted)
        showNotice(
          context,
          error.toString().replaceFirst('FormatException: ', ''),
        );
    } finally {
      if (mounted) setState(() => _picking = false);
    }
  }

  Future<void> _clear() async {
    final old = widget.store.backgroundPath;
    widget.store.setBackground(null, null);
    await _files.discard(old);
    if (mounted) showNotice(context, '已恢复渐变背景');
  }

  @override
  Widget build(BuildContext context) => SettingsPage(
    title: '界面背景',
    child: ListenableBuilder(
      listenable: widget.store,
      builder: (context, _) => ListView(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
        children: [
          _preview(context),
          const SizedBox(height: 16),
          SettingsGroup('背景素材', [
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(
                _picking
                    ? Icons.hourglass_top_rounded
                    : Icons.wallpaper_rounded,
                color: widget.store.accent.primary,
              ),
              title: const Text('导入图片或视频', style: titleStyle),
              subtitle: const Text(
                '图片 ≤ 24 MB · 视频 ≤ 256 MB',
                style: noteStyle,
              ),
              trailing: const Icon(Icons.chevron_right_rounded),
              onTap: _picking ? null : _pick,
            ),
            if (widget.store.backgroundPath != null)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(Icons.restore_rounded),
                title: const Text('恢复默认渐变', style: titleStyle),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: _clear,
              ),
          ]),
          const SizedBox(height: 12),
          SettingsGroup('玻璃透明度', [
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('背景可见度', style: titleStyle),
              subtitle: Text(
                '${(widget.store.backgroundOpacity * 100).round()}%',
                style: noteStyle,
              ),
            ),
            Slider(
              value: widget.store.backgroundOpacity,
              min: .08,
              max: .9,
              divisions: 16,
              onChanged: widget.store.setBackgroundOpacity,
            ),
          ]),
        ],
      ),
    ),
  );

  Widget _preview(BuildContext context) {
    final path = widget.store.backgroundPath;
    final type = widget.store.backgroundType;
    return GlassSurface(
      radius: 26,
      padding: const EdgeInsets.all(16),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(18),
        child: AspectRatio(
          aspectRatio: 16 / 9,
          child: Stack(
            fit: StackFit.expand,
            children: [
              if (path != null && type == OchaBackgroundType.image)
                Image.file(File(path), fit: BoxFit.cover)
              else
                DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      colors: [
                        widget.store.accent.primary,
                        widget.store.accent.deep,
                      ],
                      begin: Alignment.topLeft,
                      end: Alignment.bottomRight,
                    ),
                  ),
                ),
              DecoratedBox(
                decoration: BoxDecoration(
                  color: Colors.black.withAlpha(36),
                  border: Border.all(color: Colors.white.withAlpha(160)),
                  borderRadius: BorderRadius.circular(18),
                ),
              ),
              Center(
                child: Icon(
                  type == OchaBackgroundType.video
                      ? Icons.play_circle_outline_rounded
                      : Icons.auto_awesome_rounded,
                  size: 42,
                  color: Colors.white.withAlpha(220),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
