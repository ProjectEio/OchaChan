import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/plugin_index.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/plugin_page.dart';

class WorkshopScreen extends StatefulWidget {
  const WorkshopScreen({super.key, required this.store, required this.active});

  final OchaStore store;
  final bool active;

  @override
  State<WorkshopScreen> createState() => _WorkshopScreenState();
}

class _WorkshopScreenState extends State<WorkshopScreen> {
  PluginKind _kind = PluginKind.engines;
  ({String? plugin, int percent})? _operation;
  String? _error;
  DateTime? _syncedAt;
  bool get _busy => _operation != null;
  bool get _refreshing => _busy && _operation!.plugin == null;

  @override
  void initState() {
    super.initState();
    if (widget.active) _load();
  }

  @override
  void didUpdateWidget(WorkshopScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active && !oldWidget.active) _load();
  }

  void _load() {
    final service = widget.store.engine.updates;
    if (service.plugins.isNotEmpty) return;
    _refresh(checkPolicy: service.channel?.current != true);
  }

  Future<void> _refresh({bool checkPolicy = true}) async {
    if (_busy) return;
    final service = widget.store.engine.updates;
    setState(() {
      _operation = (plugin: null, percent: 0);
      _error = null;
    });
    try {
      if (checkPolicy) await widget.store.checkUpdates();
      await service.refreshStore();
      _syncedAt = DateTime.now();
    } catch (e) {
      if (service.channel != null || service.error == null) {
        _error = operationError(e, '刷新工坊');
      }
    } finally {
      if (mounted) setState(() => _operation = null);
    }
  }

  List<StorePlugin> get _pendingUpdates {
    final installed = {for (final p in widget.store.available) p.id: p.version};
    return [
      for (final item in widget.store.engine.updates.plugins)
        if (installed[item.id] case final version? when item.newerThan(version))
          item,
    ];
  }

  Future<void> _install(StorePlugin listing, bool update) =>
      _installOne(listing, update);

  Future<void> _installOne(StorePlugin listing, bool update) async {
    if (_busy) return;
    FocusScope.of(context).unfocus();
    setState(() => _operation = (plugin: listing.id, percent: 0));
    try {
      await widget.store.engine.download(listing, (value) {
        final percent = (value * 100).floor();
        if (!mounted || percent == _operation?.percent) return;
        setState(() => _operation = (plugin: listing.id, percent: percent));
      });
      if (!mounted) return;
      await widget.store.reloadPlugins();
      if (mounted) {
        showNotice(context, '${listing.name} 已${update ? '更新' : '安装'}');
      }
    } catch (e) {
      if (mounted) showNotice(context, operationError(e, '安装插件'));
    } finally {
      if (mounted) setState(() => _operation = null);
    }
  }

  Future<void> _installAll() async {
    if (_busy) return;
    for (final listing in _pendingUpdates) {
      if (!mounted) return;
      await _installOne(listing, true);
    }
  }

  @override
  Widget build(BuildContext context) => PluginPage(
    title: '工坊',
    hint: '搜索名称、引擎或格式',
    action: RoundAction(Icons.refresh_rounded, '刷新工坊', _busy ? null : _refresh),
    body: _catalog,
  );

  Widget _catalog(String? search, EdgeInsets padding) {
    final query = search ?? '';
    final service = widget.store.engine.updates;
    final entries = service.plugins;
    final results = searchPlugins(
      entries.where((p) => p.kind == _kind.id),
      query,
      (p) => (p.id, p.name, p.description),
    );
    final installed = {for (final p in widget.store.available) p.id: p.version};
    final error = _error ?? service.error;
    final empty = results.isEmpty && !_refreshing && error == null;
    return ListView.builder(
      key: const PageStorageKey('workshop'),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      padding: padding,
      itemCount: 1 + results.length + (empty ? 1 : 0),
      itemBuilder: (_, index) {
        if (index == 0) return _filters(entries, error);
        if (empty) {
          return Padding(
            padding: const EdgeInsets.only(top: 64),
            child: Center(
              child: Text(
                query.isEmpty ? '暂无${_kind.label}' : '未找到匹配的插件',
                style: noteStyle,
              ),
            ),
          );
        }
        final item = results[index - 1];
        final version = installed[item.id];
        final current = version != null && !item.newerThan(version);
        return _ListingCard(
          item: item,
          action: current
              ? '已安装'
              : version == null
              ? '安装'
              : '更新',
          percent: _operation?.plugin == item.id ? _operation!.percent : null,
          install: _busy || current
              ? null
              : () => _install(item, version != null),
        );
      },
    );
  }

  Widget _filters(List<StorePlugin> items, String? error) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Wrap(
        spacing: 8,
        children: [
          for (final kind in PluginKind.values)
            ChoiceChip(
              label: Text(
                items.isEmpty && (_refreshing || error != null)
                    ? kind.label
                    : '${kind.label}  ${items.where((p) => p.kind == kind.id).length}',
              ),
              selected: _kind == kind,
              onSelected: (_) => setState(() => _kind = kind),
            ),
        ],
      ),
      if (_refreshing) ...[
        const SizedBox(height: 12),
        const _WorkshopStatus('正在同步工坊索引…'),
      ] else if (error != null) ...[
        const SizedBox(height: 12),
        _WorkshopStatus(error, retry: _busy ? null : _refresh),
      ] else ...[
        const SizedBox(height: 12),
        if (_pendingUpdates.isNotEmpty)
          FilledButton.tonalIcon(
            onPressed: _busy ? null : _installAll,
            icon: const Icon(Icons.download_for_offline_rounded),
            label: Text('更新全部 · ${_pendingUpdates.length}'),
          ),
        if (_syncedAt case final time?)
          Padding(
            padding: const EdgeInsets.only(top: 8),
            child: Text(
              '上次同步 ${time.hour.toString().padLeft(2, '0')}:${time.minute.toString().padLeft(2, '0')}',
              style: noteStyle,
            ),
          ),
      ],
    ],
  );
}

class _WorkshopStatus extends StatelessWidget {
  const _WorkshopStatus(this.message, {this.retry});
  final String message;
  final VoidCallback? retry;

  @override
  Widget build(BuildContext context) => SurfaceCard(
    radius: 18,
    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
    child: Row(
      children: [
        Icon(
          retry == null ? Icons.sync_rounded : Icons.cloud_off_rounded,
          size: 20,
          color: OchaPalette.muted,
        ),
        const SizedBox(width: 10),
        Expanded(child: Text(message, style: noteStyle)),
        if (retry != null)
          TextButton(onPressed: retry, child: const Text('重试')),
      ],
    ),
  );
}

class _ListingCard extends StatelessWidget {
  const _ListingCard({
    required this.item,
    required this.action,
    required this.percent,
    required this.install,
  });
  final StorePlugin item;
  final String action;
  final int? percent;
  final VoidCallback? install;

  String get label => switch (percent) {
    null => action,
    0 => '连接中',
    100 => '验证中',
    _ => '$percent%',
  };

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(top: 10),
    child: SurfaceCard(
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
              FilledButton.tonal(onPressed: install, child: Text(label)),
            ],
          ),
          if (item.description.isNotEmpty) ...[
            const SizedBox(height: 6),
            Text(
              item.description,
              style: noteStyle,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ],
          if (percent != null)
            Padding(
              padding: const EdgeInsets.only(top: 10),
              child: Text(
                percent == 0 ? '正在连接…' : '正在校验 · $percent%',
                style: noteStyle,
              ),
            ),
        ],
      ),
    ),
  );
}
