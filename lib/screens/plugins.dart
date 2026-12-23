import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import '../widgets/notice.dart';
import 'plugin_market.dart';

class PluginsScreen extends StatefulWidget {
  const PluginsScreen({
    super.key,
    required this.store,
    required this.onHideDock,
  });

  final OchaStore store;
  final ValueChanged<bool> onHideDock;

  @override
  State<PluginsScreen> createState() => _PluginsScreenState();
}

class _PluginsScreenState extends State<PluginsScreen> {
  final _search = TextEditingController();
  bool _searching = false;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  Future<void> _install() async {
    final store = widget.store;
    final path = Engine.developerMode
        ? await showDialog<String>(
            context: context,
            builder: (_) => const _InstallPluginDialog(),
          )
        : '';
    if (path == null || !mounted) return;
    try {
      final id = path.isEmpty
          ? await Engine.install()
          : await Engine.installPath(path);
      if (id != null && mounted) await store.reloadPlugins(installed: id);
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, '安装插件'));
    }
  }

  void _toggleSearch() {
    FocusScope.of(context).unfocus();
    _search.clear();
    setState(() => _searching = !_searching);
    widget.onHideDock(_searching);
  }

  @override
  Widget build(BuildContext context) {
    final store = widget.store;
    final query = _search.text.trim().toLowerCase();
    final plugins = store.available
        .where((p) => matchesPlugin(query, p.name, p.label, p.description))
        .toList();
    return PopScope(
      canPop: !_searching,
      onPopInvokedWithResult: (popped, _) {
        if (!popped && _searching) _toggleSearch();
      },
      child: Padding(
        padding: const EdgeInsets.only(top: 10),
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Row(
                children: _searching
                    ? [
                        Expanded(
                          child: SearchBox(
                            hint: '搜索插件',
                            controller: _search,
                            onChanged: (_) => setState(() {}),
                          ),
                        ),
                        TextButton(
                          onPressed: _toggleSearch,
                          child: const Text('取消'),
                        ),
                      ]
                    : [
                        Expanded(
                          child: Text(
                            '插件',
                            style: Theme.of(context).textTheme.headlineMedium,
                          ),
                        ),
                        RoundAction(
                          Icons.search_rounded,
                          '搜索插件',
                          _toggleSearch,
                        ),
                        const SizedBox(width: 8),
                        RoundAction(Icons.storefront_outlined, '插件商店', () {
                          Navigator.of(context).push(
                            MaterialPageRoute<void>(
                              builder: (_) => PluginMarket(store: store),
                            ),
                          );
                        }),
                        const SizedBox(width: 8),
                        RoundAction(Icons.add_rounded, '安装插件', _install),
                      ],
              ),
            ),
            Expanded(
              child: ListView(
                keyboardDismissBehavior:
                    ScrollViewKeyboardDismissBehavior.onDrag,
                padding: EdgeInsets.only(
                  left: 16,
                  right: 16,
                  top: 22,
                  bottom: _searching
                      ? 20
                      : 100 + MediaQuery.paddingOf(context).bottom,
                ),
                children: [
                  if (plugins.isEmpty)
                    Padding(
                      padding: const EdgeInsets.only(top: 80),
                      child: Center(
                        child: Text(
                          query.isEmpty
                              ? '还没有插件，请从商店安装或导入 .ocha 文件'
                              : '未找到匹配的插件',
                          textAlign: TextAlign.center,
                          style: noteStyle,
                        ),
                      ),
                    ),
                  for (final active in [true, false])
                    _section(
                      plugins.where((p) => store.enabled(p) == active).toList(),
                      active,
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _section(List<OchaPlugin> plugins, bool active) {
    if (plugins.isEmpty) return const SizedBox.shrink();
    final store = widget.store;
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: SurfaceCard(
        padding: const EdgeInsets.only(top: 19, bottom: 4),
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 20, 4),
              child: Row(
                children: [
                  Icon(
                    active
                        ? Icons.extension_outlined
                        : Icons.pause_circle_outline_rounded,
                    size: 19,
                  ),
                  const SizedBox(width: 9),
                  Text(active ? '已启用' : '未启用', style: sectionStyle),
                  const SizedBox(width: 9),
                  Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 3,
                    ),
                    decoration: BoxDecoration(
                      color: OchaPalette.inset,
                      borderRadius: BorderRadius.circular(32),
                    ),
                    child: Text(
                      '${plugins.length}',
                      style: noteStyle.copyWith(fontWeight: FontWeight.w700),
                    ),
                  ),
                ],
              ),
            ),
            for (final (i, plugin) in plugins.indexed) ...[
              if (i > 0)
                const Divider(
                  indent: 80,
                  endIndent: 16,
                  height: 1,
                  thickness: .7,
                ),
              _pluginRow(store, plugin, active),
            ],
          ],
        ),
      ),
    );
  }

  Widget _pluginRow(OchaStore store, OchaPlugin plugin, bool active) {
    final count = store.scopeCount(plugin);
    final scope = store.appliesToAll(plugin)
        ? '全部容器'
        : count == 0
        ? '未选择容器'
        : '$count 个容器';
    return InkWell(
      borderRadius: BorderRadius.circular(28),
      onTap: () {
        FocusScope.of(context).unfocus();
        showOchaSheet<void>(
          context,
          _PluginDetail(store: store, plugin: plugin),
        );
      },
      child: Padding(
        padding: const EdgeInsets.fromLTRB(19, 15, 14, 17),
        child: Row(
          children: [
            _PluginIcon(plugin),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(plugin.label, style: titleStyle.copyWith(fontSize: 16)),
                  const SizedBox(height: 4),
                  Text(
                    plugin.description,
                    style: noteStyle,
                    maxLines: 3,
                    overflow: TextOverflow.ellipsis,
                  ),
                  const SizedBox(height: 5),
                  Row(
                    children: [
                      Icon(
                        Icons.layers_outlined,
                        color: active ? store.accent.deep : OchaPalette.muted,
                        size: 15,
                      ),
                      const SizedBox(width: 4),
                      Flexible(
                        child: Text(
                          '${plugin.kind.label} · $scope',
                          style: noteStyle.copyWith(
                            fontSize: 12,
                            color: active
                                ? store.accent.deep
                                : OchaPalette.muted,
                          ),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
            const SizedBox(width: 5),
            Semantics(
              label: '${plugin.label}开关',
              child: Switch(
                key: ValueKey(plugin),
                value: active,
                onChanged: (v) {
                  store.selectionHaptic();
                  store.setPlugin(plugin, v);
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _InstallPluginDialog extends StatefulWidget {
  const _InstallPluginDialog();

  @override
  State<_InstallPluginDialog> createState() => _InstallPluginDialogState();
}

class _InstallPluginDialogState extends State<_InstallPluginDialog> {
  final _controller = TextEditingController();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
    scrollable: true,
    title: const Text('本地调试'),
    content: Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text('ZIP 和动态库会跳过验签，请只加载可信文件。'),
        const SizedBox(height: 14),
        TextField(
          controller: _controller,
          decoration: const InputDecoration(
            labelText: '指定 SO 路径（可选）',
            hintText: '/data/local/tmp/unity.so',
            border: OutlineInputBorder(),
            isDense: true,
          ),
          keyboardType: TextInputType.url,
          autocorrect: false,
        ),
      ],
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(context),
        child: const Text('取消'),
      ),
      TextButton(
        onPressed: () => Navigator.pop(context, ''),
        child: const Text('选择文件'),
      ),
      FilledButton(
        onPressed: () => Navigator.pop(context, _controller.text.trim()),
        child: const Text('加载路径'),
      ),
    ],
  );
}

class _PluginDetail extends StatefulWidget {
  const _PluginDetail({required this.store, required this.plugin});
  final OchaStore store;
  final OchaPlugin plugin;

  @override
  State<_PluginDetail> createState() => _PluginDetailState();
}

class _PluginDetailState extends State<_PluginDetail> {
  OchaStore get store => widget.store;
  OchaPlugin get plugin => widget.plugin;
  bool _moving = false;

  Future<void> _move(int delta) async {
    if (_moving) return;
    setState(() => _moving = true);
    final target = store;
    try {
      await Engine.moveEngine(plugin.name, delta);
      await target.reloadPlugins();
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, '调整插件顺序'));
    } finally {
      if (mounted) setState(() => _moving = false);
    }
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
    listenable: store,
    builder: (context, _) {
      final all = store.appliesToAll(plugin);
      final items = store.allContainers;
      final engines = store.available
          .where((p) => p.kind == PluginKind.engines)
          .toList();
      final index = engines.indexOf(plugin);
      return Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              _PluginIcon(plugin),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      plugin.label,
                      style: Theme.of(context).textTheme.titleLarge,
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '${plugin.kind.label} · v${plugin.version}',
                      style: noteStyle,
                    ),
                  ],
                ),
              ),
              Switch(
                value: store.enabled(plugin),
                onChanged: (v) {
                  store.selectionHaptic();
                  store.setPlugin(plugin, v);
                },
              ),
            ],
          ),
          const SizedBox(height: 14),
          Text(plugin.description, style: noteStyle.copyWith(fontSize: 14)),
          if (index >= 0 && engines.length > 1) ...[
            const SizedBox(height: 12),
            Row(
              children: [
                Expanded(
                  child: Text(
                    '识别顺序  ${index + 1} / ${engines.length}',
                    style: titleStyle,
                  ),
                ),
                IconButton(
                  tooltip: '上移',
                  icon: const Icon(Icons.arrow_upward_rounded),
                  onPressed: _moving || index == 0 ? null : () => _move(-1),
                ),
                IconButton(
                  tooltip: '下移',
                  icon: const Icon(Icons.arrow_downward_rounded),
                  onPressed: _moving || index == engines.length - 1
                      ? null
                      : () => _move(1),
                ),
              ],
            ),
            const Text('多个引擎匹配时，优先尝试排在前面的引擎。', style: noteStyle),
          ],
          const SizedBox(height: 8),
          if (Engine.developerMode)
            Text(
              plugin.path,
              style: noteStyle.copyWith(fontSize: 12),
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
            ),
          const SizedBox(height: 22),
          const Divider(height: 1),
          const SizedBox(height: 20),
          const Text('作用范围', style: sectionStyle),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            title: const Text('全部容器', style: titleStyle),
            subtitle: Text(
              store.includesNew(plugin) ? '包含新添加的容器' : '仅限已选容器',
              style: noteStyle,
            ),
            value: all,
            onChanged: (value) => store.applyToAll(plugin, value),
          ),
          if (items.isEmpty)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: 16),
              child: Text('暂无容器', style: noteStyle),
            )
          else
            for (final item in items)
              CheckboxListTile(
                contentPadding: EdgeInsets.zero,
                secondary: SizedBox(
                  width: 30,
                  child: ContainerCover(
                    item.bootTheme,
                    id: item.id,
                    coverPath: item.coverPath,
                    radius: 5,
                  ),
                ),
                title: Text(
                  item.name,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: titleStyle,
                ),
                value: store.includes(plugin, item.id),
                onChanged: (v) => store.include(plugin, item.id, v == true),
              ),
          TextButton(
            onPressed: () async {
              try {
                await store.removePlugin(plugin);
                if (context.mounted) Navigator.pop(context);
              } catch (error) {
                if (context.mounted)
                  showNotice(context, operationError(error, '卸载插件'));
              }
            },
            child: const Text(
              '卸载插件',
              style: TextStyle(color: OchaPalette.danger),
            ),
          ),
          const SizedBox(height: 12),
          SizedBox(
            width: double.infinity,
            child: FilledButton(
              onPressed: () => Navigator.pop(context),
              child: const Text('完成'),
            ),
          ),
        ],
      );
    },
  );
}

class _PluginIcon extends StatelessWidget {
  const _PluginIcon(this.plugin);
  final OchaPlugin plugin;

  @override
  Widget build(BuildContext context) {
    final tint = plugin.color;
    final colors = switch (plugin.kind) {
      PluginKind.engines => [
        const Color(0xff63c7ff),
        tint,
        const Color(0xff3443d6),
      ],
      PluginKind.plugins => [
        const Color(0xffff99b3),
        tint,
        const Color(0xff4830b8),
      ],
    };
    return Container(
      width: 50,
      height: 50,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(15),
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: colors,
        ),
        boxShadow: [
          BoxShadow(
            color: alphaOf(tint, .20),
            blurRadius: 9,
            offset: const Offset(0, 4),
          ),
        ],
      ),
      child: CustomPaint(painter: _GlyphPainter(plugin)),
    );
  }
}

class _GlyphPainter extends CustomPainter {
  const _GlyphPainter(this.plugin);
  final OchaPlugin plugin;

  @override
  void paint(Canvas canvas, Size size) {
    final pen = Paint()
      ..color = Colors.white
      ..strokeWidth = 2.4
      ..strokeCap = StrokeCap.round;
    switch (plugin.kind) {
      case PluginKind.engines:
        final pad = Path()
          ..moveTo(19, 15)
          ..lineTo(31, 15)
          ..cubicTo(38, 14, 40, 21, 41, 32)
          ..cubicTo(41, 39, 36, 39, 31, 32)
          ..lineTo(19, 32)
          ..cubicTo(14, 39, 9, 39, 9, 32)
          ..cubicTo(10, 21, 12, 14, 19, 15)
          ..close();
        canvas.drawPath(pad, pen);
        pen.color = plugin.color;
        canvas.drawLine(const Offset(14, 24), const Offset(21, 24), pen);
        canvas.drawLine(
          const Offset(17.5, 20.5),
          const Offset(17.5, 27.5),
          pen,
        );
        canvas.drawCircle(const Offset(30, 26), 2, pen);
        canvas.drawCircle(const Offset(34, 22), 2, pen);
      case PluginKind.plugins:
        pen
          ..style = PaintingStyle.stroke
          ..strokeWidth = 3;
        canvas.drawCircle(const Offset(25, 27), 12.5, pen);
        canvas.drawLine(const Offset(22, 9), const Offset(28, 9), pen);
        canvas.drawLine(const Offset(35, 17), const Offset(37, 15), pen);
        canvas.drawLine(const Offset(25, 27), const Offset(30, 21), pen);
        canvas.drawCircle(const Offset(25, 27), 1, pen);
    }
  }

  @override
  bool shouldRepaint(_GlyphPainter oldDelegate) => oldDelegate.plugin != plugin;
}
