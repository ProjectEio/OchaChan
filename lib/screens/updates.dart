import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/release_client.dart';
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
      if (opened) {
        if (mounted) Navigator.pop(context);
        return;
      }
      error = '请在系统设置中允许安装应用后重试';
    } catch (e) {
      error = operationError(e, '更新应用');
    }
    if (mounted) setState(() => progress = null);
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
              '当前版本 $appVersion · ${(app.size / 1048576).toStringAsFixed(1)} MB',
            ),
            if (error != null) ...[const SizedBox(height: 12), Text(error!)],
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
    showNotice(context, updates.error ?? (isPreview ? '已更新' : '已是最新版本'));
  }, '检查更新');

  Future<void> _toggle(bool enabled) async {
    if (enabled) {
      final ok = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('开启开发者模式？'),
          content: const Text('允许加载未签名的本地插件。'),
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

  String _mirrorLabel(Updates service) {
    final id = service.preferredMirror;
    if (id == null) {
      final best = service.mirrorStatuses.where((r) => r.ok).firstOrNull;
      return best == null ? '自动' : '自动（${best.name} · ${best.latencyMs} ms）';
    }
    final status = service.mirrorStatuses.where((r) => r.id == id).firstOrNull;
    final name = findMirror(id)?.name ?? id;
    return status == null ? name : '$name · ${status.summary}';
  }

  Future<void> _openMirrors() => showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    isScrollControlled: true,
    builder: (_) => _MirrorSheet(store: widget.store),
  );

  @override
  Widget build(BuildContext context) {
    final service = widget.store.engine.updates;
    final channel = service.channel;
    return SettingsGroup('更新', [
      ListTile(
        contentPadding: EdgeInsets.zero,
        leading: const Icon(Icons.system_update_rounded),
        title: const Text(isPreview ? '刷新状态' : '检查更新', style: titleStyle),
        subtitle: Text(
          service.error ?? (channel == null ? '点击检查' : 'v$displayVersion'),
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
      ListTile(
        contentPadding: EdgeInsets.zero,
        leading: const Icon(Icons.speed_rounded),
        title: const Text('下载镜像', style: titleStyle),
        subtitle: Text(_mirrorLabel(service), style: noteStyle),
        trailing: const Icon(Icons.chevron_right_rounded),
        onTap: _openMirrors,
      ),
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        secondary: const Icon(Icons.code_rounded),
        title: const Text('开发者模式', style: titleStyle),
        subtitle: Text(
          widget.store.engine.developerMode ? '允许本地未签名插件' : '已关闭',
          style: noteStyle,
        ),
        value: widget.store.engine.developerMode,
        onChanged: busy ? null : _toggle,
      ),
    ]);
  }
}

class _MirrorSheet extends StatefulWidget {
  const _MirrorSheet({required this.store});
  final OchaStore store;

  @override
  State<_MirrorSheet> createState() => _MirrorSheetState();
}

class _MirrorSheetState extends State<_MirrorSheet> {
  bool _testing = false;
  late List<MirrorStatus> _results = widget.store.engine.updates.mirrorStatuses;

  Future<void> _runTest() async {
    if (_testing) return;
    setState(() => _testing = true);
    try {
      final results = await widget.store.engine.updates.testMirrors();
      if (mounted) setState(() => _results = results);
    } finally {
      if (mounted) setState(() => _testing = false);
    }
  }

  Future<void> _select(String? id) async {
    await widget.store.setMirror(id);
    if (mounted) Navigator.pop(context);
  }

  @override
  Widget build(BuildContext context) {
    final selected = widget.store.engine.updates.preferredMirror;
    final byId = {for (final r in _results) r.id: r};
    final ordered = <MirrorSource>[
      for (final r in _results)
        if (findMirror(r.id) case final s?) s,
      for (final s in mirrorSources)
        if (!byId.containsKey(s.id)) s,
    ];
    return SafeArea(
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxHeight: MediaQuery.sizeOf(context).height * 0.72,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 12, 8),
              child: Row(
                children: [
                  const Expanded(child: Text('下载镜像', style: sectionStyle)),
                  TextButton.icon(
                    onPressed: _testing ? null : _runTest,
                    icon: _testing
                        ? const SizedBox.square(
                            dimension: 14,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.speed_rounded, size: 18),
                    label: Text(_testing ? '测速中' : '测速'),
                  ),
                ],
              ),
            ),
            Flexible(
              child: ListView(
                shrinkWrap: true,
                children: [
                  ListTile(
                    leading: Icon(
                      selected == null
                          ? Icons.check_circle_rounded
                          : Icons.radio_button_unchecked,
                    ),
                    title: const Text('自动选择', style: titleStyle),
                    onTap: () => _select(null),
                  ),
                  for (final source in ordered)
                    _row(source, selected, byId[source.id]),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _row(MirrorSource source, String? selected, MirrorStatus? status) {
    final active = selected == source.id;
    return ListTile(
      leading: Icon(
        active ? Icons.check_circle_rounded : Icons.radio_button_unchecked,
      ),
      title: Text(
        status?.recommended == true ? '${source.name} · 推荐' : source.name,
        style: titleStyle,
      ),
      trailing: status == null
          ? null
          : Text(
              status.summary,
              style: noteStyle.copyWith(
                color: status.ok ? null : OchaPalette.danger,
              ),
            ),
      onTap: () => _select(source.id),
    );
  }
}
