import 'package:material_ui/material_ui.dart';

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
