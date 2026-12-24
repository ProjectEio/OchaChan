import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/theme.dart';
import 'components.dart';

/// Shared navigation and search for installed plugins and the workshop.
class PluginPage extends StatefulWidget {
  const PluginPage({
    super.key,
    required this.title,
    required this.hint,
    required this.action,
    required this.body,
  });

  final String title, hint;
  final Widget action;
  final Widget Function(String? query, EdgeInsets padding) body;

  @override
  State<PluginPage> createState() => _PluginPageState();
}

class _PluginPageState extends State<PluginPage> {
  TextEditingController? _search;

  @override
  void dispose() {
    _search?.dispose();
    super.dispose();
  }

  void _startSearch() {
    FocusScope.of(context).unfocus();
    setState(() => _search = TextEditingController());
    ModalRoute.of(context)!.addLocalHistoryEntry(
      LocalHistoryEntry(
        onRemove: () {
          if (!mounted) return;
          _search!.dispose();
          setState(() => _search = null);
        },
      ),
    );
  }

  void _filter(String _) {
    final list = PrimaryScrollController.of(context);
    if (list.hasClients && list.offset > 0) list.jumpTo(0);
    setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    final bottom = MediaQuery.paddingOf(context).bottom;
    final search = _search;
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 10, 16, 0),
          child: search != null
              ? SearchBox(
                  hint: widget.hint,
                  controller: search,
                  onChanged: _filter,
                  onCancel: () => Navigator.pop(context),
                )
              : Row(
                  children: [
                    Expanded(
                      child: Text(
                        widget.title,
                        style: Theme.of(context).textTheme.headlineMedium,
                      ),
                    ),
                    RoundAction(
                      Icons.search_rounded,
                      '搜索${widget.title}',
                      _startSearch,
                    ),
                    const SizedBox(width: 8),
                    widget.action,
                  ],
                ),
        ),
        Expanded(
          child: widget.body(
            search?.text.trim(),
            EdgeInsets.fromLTRB(
              16,
              18,
              16,
              bottom + (search == null ? 100 : 20),
            ),
          ),
        ),
      ],
    );
  }
}

Future<({OchaPlugin? engine})?> pickEngineSheet(
  BuildContext context,
  List<OchaPlugin> engines, {
  OchaPlugin? selected,
  bool allowNone = true,
  String title = '选择引擎',
}) => showOchaSheet<({OchaPlugin? engine})>(
  context,
  _EnginePickerSheet(
    engines: engines,
    selected: selected,
    allowNone: allowNone,
    title: title,
  ),
);

class _EnginePickerSheet extends StatefulWidget {
  const _EnginePickerSheet({
    required this.engines,
    required this.selected,
    required this.allowNone,
    required this.title,
  });
  final List<OchaPlugin> engines;
  final OchaPlugin? selected;
  final bool allowNone;
  final String title;

  @override
  State<_EnginePickerSheet> createState() => _EnginePickerSheetState();
}

class _EnginePickerSheetState extends State<_EnginePickerSheet> {
  final _controller = TextEditingController();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final query = _controller.text.trim().toLowerCase();
    final results = query.isEmpty
        ? widget.engines
        : widget.engines
              .where(
                (p) =>
                    p.label.toLowerCase().contains(query) ||
                    p.id.toLowerCase().contains(query) ||
                    p.description.toLowerCase().contains(query),
              )
              .toList();
    final maxHeight = MediaQuery.sizeOf(context).height * .55;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(widget.title, style: Theme.of(context).textTheme.titleLarge),
        if (widget.engines.length > 6) ...[
          const SizedBox(height: 12),
          SearchBox(
            hint: '搜索引擎',
            controller: _controller,
            onChanged: (_) => setState(() {}),
            onCancel: () {
              _controller.clear();
              setState(() {});
            },
          ),
        ],
        const SizedBox(height: 8),
        ConstrainedBox(
          constraints: BoxConstraints(maxHeight: maxHeight),
          child: ListView(
            shrinkWrap: true,
            children: [
              if (widget.allowNone && query.isEmpty)
                ListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: 4),
                  title: const Text('不使用', style: titleStyle),
                  trailing: widget.selected == null
                      ? const Icon(Icons.check_rounded)
                      : null,
                  onTap: () => Navigator.pop(context, (engine: null)),
                ),
              for (final p in results)
                ListTile(
                  contentPadding: const EdgeInsets.symmetric(horizontal: 4),
                  title: Text(p.label, style: titleStyle),
                  subtitle: p.description.isEmpty
                      ? null
                      : Text(
                          p.description,
                          style: noteStyle,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                  trailing: widget.selected?.id == p.id
                      ? const Icon(Icons.check_rounded)
                      : null,
                  onTap: () => Navigator.pop(context, (engine: p)),
                ),
            ],
          ),
        ),
      ],
    );
  }
}
