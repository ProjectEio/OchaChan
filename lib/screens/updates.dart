import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../core/updates.dart';
import '../widgets/components.dart';
import '../widgets/settings_list.dart';

Future<void> showAppUpdate(BuildContext context, Updates updates) =>
    showDialog<void>(
      context: context,
      barrierDismissible: false,
      builder: (_) => _AppUpdateDialog(updates),
    );

class _AppUpdateDialog extends StatefulWidget {
  const _AppUpdateDialog(this.updates);
  final Updates updates;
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
      final opened = await widget.updates.installUpdate((p) {
        if (mounted) setState(() => progress = p);
      });
      if (!mounted) return;
      if (opened) {
        Navigator.pop(context);
      } else {
        setState(() => error = '请在系统设置中允许 $appName 安装应用，再返回重试。');
      }
    } catch (e) {
      if (mounted) setState(() => error = operationError(e, '更新应用'));
    } finally {
      if (mounted) setState(() => progress = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    final app = widget.updates.channel!.app;
    return PopScope(
      canPop: progress == null,
      child: AlertDialog(
        title: Text('发现新版本 ${app.version}'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              '当前版本 $appVersion · 下载 ${(app.size / 1048576).toStringAsFixed(1)} MB',
            ),
            const SizedBox(height: 12),
            Text(error ?? '更新清单已验证。下载并校验安装包后，将打开系统安装器。'),
            if (progress != null) ...[
              const SizedBox(height: 16),
              LinearProgressIndicator(value: progress),
              Text('${(progress! * 100).floor()}%'),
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

  Future<void> _run(Future<void> Function() action, String actionName) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      await action();
    } catch (e) {
      if (mounted) showNotice(context, operationError(e, actionName));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> _check() => _run(() async {
    await widget.store.checkUpdates();
    if (!mounted) return;
    final updates = widget.store.engine.updates;
    if (updates.available) return showAppUpdate(context, updates);
    showNotice(context, updates.error ?? (isPreview ? '吊销列表已更新' : '已是最新版本'));
  }, '检查更新');

  Future<void> _toggle(bool enabled) async {
    if (enabled) {
      final ok = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('开启开发者模式？'),
          content: const Text('未签名的本地插件可以读写应用内的全部数据。请只加载可信文件。工坊下载始终验签。'),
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
    await _run(() => widget.store.setDeveloperMode(enabled), '切换开发者模式');
  }

  @override
  Widget build(BuildContext context) {
    final service = widget.store.engine.updates;
    final channel = service.channel;
    return SettingsGroup('更新与安全', [
      ListTile(
        contentPadding: EdgeInsets.zero,
        leading: const Icon(Icons.system_update_rounded),
        title: const Text(isPreview ? '更新吊销列表' : '检查更新', style: titleStyle),
        subtitle: Text(
          service.error ??
              (channel == null
                  ? '联网获取最新吊销列表'
                  : 'v$displayVersion · 已验证吊销列表（${channel.revoked.length} 项）'),
          style: noteStyle,
        ),
        trailing: busy
            ? const SizedBox.square(
                dimension: 18,
                child: CircularProgressIndicator(strokeWidth: 2),
              )
            : const Icon(Icons.chevron_right_rounded),
        onTap: busy ? null : _check,
      ),
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        secondary: const Icon(Icons.code_rounded),
        title: const Text('开发者模式', style: titleStyle),
        subtitle: Text(
          widget.store.engine.developerMode ? '允许手动加载未签名的本地插件' : '仅允许安装已签名的插件',
          style: noteStyle,
        ),
        value: widget.store.engine.developerMode,
        onChanged: busy ? null : _toggle,
      ),
    ]);
  }
}
