import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/plugin_index.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/notice.dart';
import '../widgets/plugin_page.dart';

class WorkshopScreen extends StatefulWidget {
  const WorkshopScreen({
    super.key,
    required this.store,
    required this.active,
    required this.onHideDock,
  });

  final OchaStore store;
  final bool active;
  final ValueChanged<bool> onHideDock;

  @override
  State<WorkshopScreen> createState() => _WorkshopScreenState();
}

class _WorkshopScreenState extends State<WorkshopScreen> {
  PluginKind _kind = PluginKind.engines;
  bool _refreshing = false;
  String? _error;
  String? _downloading;
  int _percent = 0;
  bool get _busy => _refreshing || _downloading != null;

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
    final service = Engine.updates;
    if (_busy || service == null || service.plugins.isNotEmpty) return;
    _refresh(checkPolicy: service.channel?.current != true);
  }

  Future<void> _refresh({bool checkPolicy = true}) async {
    final service = Engine.updates;
    if (_busy || service == null) return;
    setState(() {
      _refreshing = true;
      _error = null;
    });
    try {
      if (checkPolicy) await widget.store.checkUpdates();
      await service.refreshStore();
    } catch (e) {
      _error = service.channel == null && service.error != null
          ? service.error
          : operationError(e, '刷新工坊');
    } finally {
      if (mounted) setState(() => _refreshing = false);
    }
  }

  Future<void> _install(StorePlugin listing, bool update) async {
    FocusScope.of(context).unfocus();
    setState(() {
      _downloading = listing.id;
      _percent = 0;
    });
    try {
      final id = await Engine.download(listing, (value) {
        final percent = (value * 100).floor();
        if (mounted && percent != _percent) setState(() => _percent = percent);
      });
      if (!mounted) return;
      await widget.store.reloadPlugins(installed: update ? null : id);
      if (mounted) {
        showNotice(context, '${listing.name} 已${update ? '更新' : '安装'}');
      }
    } catch (e) {
      if (mounted) showNotice(context, operationError(e, '安装插件'));
    } finally {
      if (mounted) setState(() => _downloading = null);
    }
  }

  @override
  Widget build(BuildContext context) => PluginPage(
    title: '工坊',
    hint: '搜索名称、引擎或格式',
    action: RoundAction(
      Icons.refresh_rounded,
      '刷新工坊与证书',
      _busy ? null : _refresh,
    ),
    onHideDock: widget.onHideDock,
    body: _catalog,
  );

  Widget _catalog(String? search, EdgeInsets padding) {
    final query = search ?? '';
    final service = Engine.updates;
    final entries = service?.plugins ?? const <StorePlugin>[];
    final results = searchPlugins(
      entries.where((p) => p.kind == _kind.id),
      query,
      (p) => (p.id, p.name, p.description),
    );
    final installed = {
      for (final p in widget.store.available) p.name: p.version,
    };
    final error = _error ?? service?.error;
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
        return _ListingCard(
          item: item,
          installed: version,
          percent: _downloading == item.id ? _percent : null,
          install: _busy || version != null && !item.newerThan(version)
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
        const LinearProgressIndicator(),
      ] else if (error != null) ...[
        const SizedBox(height: 12),
        Text(error, style: noteStyle),
        TextButton(onPressed: _busy ? null : _refresh, child: const Text('重试')),
      ],
    ],
  );
}

class _ListingCard extends StatelessWidget {
  const _ListingCard({
    required this.item,
    required this.installed,
    required this.percent,
    required this.install,
  });
  final StorePlugin item;
  final String? installed;
  final int? percent;
  final VoidCallback? install;

  String get label {
    if (percent != null)
      return switch (percent) {
        0 => '连接中',
        100 => '验证中',
        _ => '$percent%',
      };
    if (installed == null) return '安装';
    return item.newerThan(installed!) ? '更新' : '已安装';
  }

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
            const SizedBox(height: 8),
            Text(item.description, style: noteStyle),
          ],
          if (percent != null)
            LinearProgressIndicator(
              value: percent == 0 ? null : percent! / 100,
            ),
        ],
      ),
    ),
  );
}
