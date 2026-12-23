import 'package:material_ui/material_ui.dart';

import 'components.dart';

/// Shared navigation and search for installed plugins and the workshop.
class PluginPage extends StatefulWidget {
  const PluginPage({
    super.key,
    required this.title,
    required this.hint,
    required this.action,
    required this.onHideDock,
    required this.body,
  });

  final String title, hint;
  final Widget action;
  final ValueChanged<bool> onHideDock;
  final Widget Function(String? query, EdgeInsets padding) body;

  @override
  State<PluginPage> createState() => _PluginPageState();
}

class _PluginPageState extends State<PluginPage> {
  final _search = TextEditingController();
  bool _searching = false;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  void _toggleSearch() {
    FocusScope.of(context).unfocus();
    _search.clear();
    setState(() => _searching = !_searching);
    widget.onHideDock(_searching);
  }

  void _filter(String value) {
    final list = PrimaryScrollController.of(context);
    if (list.hasClients && list.offset > 0) list.jumpTo(0);
    setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    final bottom = MediaQuery.paddingOf(context).bottom;
    return PopScope(
      canPop: !_searching,
      onPopInvokedWithResult: (popped, _) {
        if (!popped && _searching) _toggleSearch();
      },
      child: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 10, 16, 0),
            child: Row(
              children: _searching
                  ? [
                      Expanded(
                        child: SearchBox(
                          hint: widget.hint,
                          controller: _search,
                          onChanged: _filter,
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
                          widget.title,
                          style: Theme.of(context).textTheme.headlineMedium,
                        ),
                      ),
                      RoundAction(
                        Icons.search_rounded,
                        '搜索${widget.title}',
                        _toggleSearch,
                      ),
                      const SizedBox(width: 8),
                      widget.action,
                    ],
            ),
          ),
          Expanded(
            child: widget.body(
              _searching ? _search.text.trim() : null,
              EdgeInsets.fromLTRB(16, 18, 16, bottom + (_searching ? 20 : 100)),
            ),
          ),
        ],
      ),
    );
  }
}
