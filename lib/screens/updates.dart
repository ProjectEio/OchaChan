import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/notice.dart';

Future<void> showAppUpdate(BuildContext context) => showDialog<void>(
  context: context,
  barrierDismissible: false,
  builder: (_) => const _AppUpdateDialog(),
);

class _AppUpdateDialog extends StatefulWidget {
  const _AppUpdateDialog();
  @override
  State<_AppUpdateDialog> createState() => _AppUpdateDialogState();
}

class _AppUpdateDialogState extends State<_AppUpdateDialog> {
  double? progress;
  String? error;

  Future<void> _install() async {
    setState(() {
      progress = 0;
      error = null;
    });
    try {
      final opened = await Engine.updates!.installUpdate((p) {
        if (!mounted || (progress! * 100).floor() == (p * 100).floor()) return;
        setState(() => progress = p);
      });
      if (!mounted) return;
      if (opened) {
        Navigator.pop(context);
      } else {
        setState(() => error = '请在系统设置中允许 $appName 安装应用，然后返回重试。');
      }
    } catch (e) {
      if (mounted) setState(() => error = operationError(e, '更新应用'));
    } finally {
      if (mounted) setState(() => progress = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    final app = Engine.updates!.channel!.app;
    return PopScope(
      canPop: progress == null,
      child: AlertDialog(
        scrollable: true,
        title: Text('发现新版本 ${app.version}'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              '当前版本 $appVersion · 下载 ${(app.size / 1048576).toStringAsFixed(1)} MB',
            ),
            const SizedBox(height: 12),
            Text(error ?? '下载完成并通过验证后，请在系统安装器中确认更新。'),
            if (progress != null) ...[
              const SizedBox(height: 16),
              LinearProgressIndicator(value: progress == 0 ? null : progress),
              Text(switch (progress) {
                0 => '正在连接下载服务器…',
                1 => '正在验证安装包…',
                _ => '${(progress! * 100).floor()}%',
              }),
            ],
          ],
        ),
        actions: [
          TextButton(
            onPressed: progress == null ? () => Navigator.pop(context) : null,
            child: const Text('稍后'),
          ),
          FilledButton(
            onPressed: progress == null ? _install : null,
            child: Text(error == null ? '下载更新' : '重试'),
          ),
        ],
      ),
    );
  }
}

class UpdateSettings extends StatefulWidget {
  const UpdateSettings({super.key, required this.store});
  final OchaStore store;
  @override
  State<UpdateSettings> createState() => _UpdateSettingsState();
}

class _UpdateSettingsState extends State<UpdateSettings> {
  bool busy = false;

  Future<void> _check() async {
    setState(() => busy = true);
    try {
      await widget.store.checkUpdates();
      if (!mounted) return;
      final updates = Engine.updates!;
      if (updates.available) {
        await showAppUpdate(context);
      } else {
        showNotice(context, updates.error ?? '已是最新版本，证书状态已更新');
      }
    } catch (e) {
      if (mounted) showNotice(context, operationError(e, '检查更新'));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> _toggle(bool enabled) async {
    if (enabled) {
      final ok = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('开启开发者模式？'),
          content: const Text('本地 ZIP 和动态库将跳过验签，并可访问应用数据。请只加载可信文件。商店下载仍需验签。'),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx, false),
              child: const Text('取消'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(ctx, true),
              child: const Text('确认开启'),
            ),
          ],
        ),
      );
      if (!mounted || ok != true) return;
    }
    setState(() => busy = true);
    try {
      await widget.store.setDeveloperMode(enabled);
    } catch (e) {
      if (mounted) showNotice(context, operationError(e, '切换开发者模式'));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final service = Engine.updates;
    final channel = service?.channel;
    return SurfaceCard(
      padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
      child: Column(
        children: [
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: const Icon(Icons.system_update_rounded),
            title: const Text('检查更新', style: titleStyle),
            subtitle: Text(
              service?.error ??
                  (channel == null
                      ? '检查应用版本和插件证书'
                      : 'v$appVersion · 已验证吊销列表（${channel.revoked.length} 项）'),
              style: noteStyle,
            ),
            trailing: busy
                ? const SizedBox.square(
                    dimension: 18,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Icon(Icons.chevron_right_rounded),
            onTap: busy || service == null ? null : _check,
          ),
          const Divider(height: 1),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            secondary: const Icon(Icons.code_rounded),
            title: const Text('开发者模式', style: titleStyle),
            subtitle: Text(
              Engine.developerMode ? '允许手动加载未签名的本地插件' : '仅允许安装已签名的插件',
              style: noteStyle,
            ),
            value: Engine.developerMode,
            onChanged: busy || service == null ? null : _toggle,
          ),
        ],
      ),
    );
  }
}
