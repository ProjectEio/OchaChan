import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../core/trust.dart';
import '../widgets/components.dart';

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
        if (mounted) setState(() => progress = p);
      });
      if (!mounted) return;
      if (opened) {
        Navigator.pop(context);
      } else {
        setState(() => error = '请在系统设置中允许 $appName 安装应用，再返回重试。');
      }
    } catch (e) {
      if (mounted) setState(() => error = errorMessage(e, '更新失败，请稍后重试'));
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

  Future<void> _check() async {
    setState(() => busy = true);
    try {
      await widget.store.checkUpdates();
      if (!mounted) return;
      final updates = Engine.updates!;
      if (updates.available) {
        await showAppUpdate(context);
      } else {
        showNotice(context, updates.error ?? '已是最新版本，证书吊销列表已更新');
      }
    } catch (e) {
      if (mounted) showNotice(context, errorMessage(e, '检查更新失败'));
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
          content: const Text(
            '未签名的本地插件可以读写应用内的全部数据。请只加载可信文件。商店插件仍需验证签名。',
          ),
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
      if (mounted) showNotice(context, errorMessage(e, '无法切换开发者模式'));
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
                      ? '应用版本与插件证书'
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
              Engine.developerMode ? '允许手动加载未签名的本地插件' : '仅加载证书有效的签名插件',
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

class PluginMarket extends StatefulWidget {
  const PluginMarket({super.key, required this.store});
  final OchaStore store;
  @override
  State<PluginMarket> createState() => _PluginMarketState();
}

class _PluginMarketState extends State<PluginMarket> {
  final _search = TextEditingController();
  PluginKind kind = PluginKind.engines;
  bool refreshing = false;
  String? downloading;
  double progress = 0;
  bool get busy => refreshing || downloading != null;

  Future<void> _refresh() async {
    setState(() => refreshing = true);
    try {
      await widget.store.checkUpdates();
    } catch (e) {
      if (mounted) showNotice(context, errorMessage(e, '无法刷新插件商店'));
    } finally {
      if (mounted) setState(() => refreshing = false);
    }
  }

  Future<void> _download(Listing listing) async {
    setState(() {
      downloading = listing.id;
      progress = 0;
    });
    try {
      final store = widget.store;
      final had = store.available.any((p) => p.name == listing.id);
      final id = await Engine.download(listing, (value) {
        if (mounted) setState(() => progress = value);
      });
      await store.reloadPlugins(installed: had ? null : id);
      if (mounted) showNotice(context, '${listing.name} 已验证并安装');
    } catch (e) {
      if (mounted) showNotice(context, errorMessage(e, '插件安装失败'));
    } finally {
      if (mounted) setState(() => downloading = null);
    }
  }

  Widget _listing(Listing item, String? installedVersion) {
    final current = installedVersion == item.version;
    final loading = downloading == item.id;
    final label = switch (installedVersion) {
      _ when loading => '${(progress * 100).floor()}%',
      null => '安装',
      _ when current => '已安装',
      _ => '更新',
    };
    return SurfaceCard(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(item.name, style: titleStyle),
                    const SizedBox(height: 4),
                    Text(
                      'v${item.version} · ${(item.size / 1024).ceil()} KB',
                      style: noteStyle,
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              FilledButton.tonal(
                onPressed: current || busy ? null : () => _download(item),
                child: Text(label),
              ),
            ],
          ),
          if (item.description.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(item.description, style: noteStyle),
          ],
          if (loading) LinearProgressIndicator(value: progress),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final service = Engine.updates;
    final channel = service?.channel;
    final query = _search.text.trim().toLowerCase();
    final counts = <String, int>{};
    final selected = <Listing>[];
    for (final item in channel?.available ?? const <Listing>[]) {
      counts.update(item.kind, (count) => count + 1, ifAbsent: () => 1);
      if (item.kind == kind.id && matchesPlugin(query, item.id, item.name, item.description)) {
        selected.add(item);
      }
    }
    final installed = {
      for (final p in widget.store.available) p.name: p.version,
    };
    return PopScope(
      canPop: !busy,
      child: Scaffold(
        appBar: AppBar(
          title: const Text('插件商店'),
          actions: [
            IconButton(
              onPressed: busy ? null : _refresh,
              tooltip: '刷新商店与证书',
              icon: const Icon(Icons.refresh_rounded),
            ),
          ],
        ),
        body: SafeArea(
          child: Align(
            alignment: Alignment.topCenter,
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 680),
              child: Column(
                children: [
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        SearchBox(
                          hint: '搜索名称、引擎或格式',
                          onChanged: (_) => setState(() {}),
                          controller: _search,
                        ),
                        const SizedBox(height: 12),
                        Wrap(
                          spacing: 8,
                          children: [
                            for (final option in PluginKind.values)
                              ChoiceChip(
                                label: Text('${option.label}  ${counts[option.id] ?? 0}'),
                                selected: kind == option,
                                onSelected: (_) => setState(() => kind = option),
                              ),
                          ],
                        ),
                        const SizedBox(height: 8),
                        Text(
                          service?.error ?? '安装前自动验证签名、证书及吊销状态',
                          style: noteStyle,
                        ),
                        if (refreshing) const LinearProgressIndicator(),
                      ],
                    ),
                  ),
                  Expanded(
                    child: selected.isEmpty
                        ? Center(
                            child: Text(
                              switch (channel) {
                                null => '请联网刷新插件商店',
                                _ when query.isEmpty => '暂无此类插件',
                                _ => '没有匹配的插件',
                              },
                              style: noteStyle,
                            ),
                          )
                        : ListView.separated(
                            padding: const EdgeInsets.fromLTRB(16, 10, 16, 28),
                            itemCount: selected.length,
                            separatorBuilder: (_, _) =>
                                const SizedBox(height: 10),
                            itemBuilder: (_, i) {
                              final item = selected[i];
                              return _listing(item, installed[item.id]);
                            },
                          ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }
}
