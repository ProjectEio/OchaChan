import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/plugin_index.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/notice.dart';

class PluginMarket extends StatefulWidget {
  const PluginMarket({super.key, required this.store});
  final OchaStore store;

  @override
  State<PluginMarket> createState() => _PluginMarketState();
}

class _PluginMarketState extends State<PluginMarket> {
  final _search = TextEditingController();
  PluginKind _kind = PluginKind.engines;
  bool _refreshing = false;
  String? _error;
  String? _downloading;
  int _percent = 0;
  bool get _busy => _refreshing || _downloading != null;

  @override
  void initState() {
    super.initState();
    _refresh(checkPolicy: Engine.updates?.channel?.current != true);
  }

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  Future<void> _refresh({bool checkPolicy = true}) async {
    setState(() {
      _refreshing = true;
      _error = null;
    });
    try {
      if (checkPolicy) await widget.store.checkUpdates();
      await Engine.updates?.refreshStore();
    } catch (e) {
      _error = operationError(e, '刷新商店');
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
      await widget.store.reloadPlugins(installed: update ? null : id);
      if (mounted)
        showNotice(context, '${listing.name} 已${update ? '更新' : '安装'}');
    } catch (e) {
      if (mounted) showNotice(context, operationError(e, '安装插件'));
    } finally {
      if (mounted) setState(() => _downloading = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    final service = Engine.updates;
    final entries = service?.plugins ?? const <StorePlugin>[];
    final query = _search.text.trim();
    final results = searchPlugins(
      entries.where((p) => p.kind == _kind.id),
      query,
      (p) => (p.id, p.name, p.description),
    );
    final installed = {
      for (final p in widget.store.available) p.name: p.version,
    };

    return PopScope(
      canPop: _downloading == null,
      child: Scaffold(
        appBar: AppBar(
          title: const Text('插件商店'),
          actions: [
            IconButton(
              onPressed: _busy ? null : _refresh,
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
              child: ListView.builder(
                keyboardDismissBehavior:
                    ScrollViewKeyboardDismissBehavior.onDrag,
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
                itemCount: 1 + (results.isEmpty ? 1 : results.length),
                itemBuilder: (_, index) {
                  if (index == 0)
                    return _filters(entries, _error ?? service?.error);
                  if (results.isEmpty) {
                    if (_refreshing || _error != null)
                      return const SizedBox.shrink();
                    final message = query.isEmpty
                        ? '暂无${_kind.label}'
                        : '未找到匹配的插件';
                    return Padding(
                      padding: const EdgeInsets.only(top: 60),
                      child: Center(child: Text(message, style: noteStyle)),
                    );
                  }
                  final item = results[index - 1];
                  final version = installed[item.id];
                  return _ListingCard(
                    item: item,
                    installed: version,
                    percent: _downloading == item.id ? _percent : null,
                    install:
                        _busy || version != null && !item.newerThan(version)
                        ? null
                        : () => _install(item, version != null),
                  );
                },
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _filters(List<StorePlugin> items, String? error) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      SearchBox(
        hint: '搜索名称、引擎或格式',
        controller: _search,
        onChanged: (_) => setState(() {}),
      ),
      const SizedBox(height: 12),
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
      const SizedBox(height: 8),
      if (error != null) Text(error, style: noteStyle),
      if (_refreshing) const LinearProgressIndicator(),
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
