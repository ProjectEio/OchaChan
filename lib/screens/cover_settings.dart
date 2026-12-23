import 'package:material_ui/material_ui.dart';

import '../core/cover_api.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/settings_list.dart';

class CoverSettingsScreen extends StatelessWidget {
  const CoverSettingsScreen({super.key, required this.store});

  final OchaStore store;

  Future<void> _select(BuildContext context, CoverApi source) async {
    String? url;
    if (source == CoverApi.custom) {
      url = await showDialog<String>(
        context: context,
        builder: (_) => _CoverUrlDialog(store.customCoverUrl),
      );
      if (!context.mounted || url == null) return;
    }
    store.selectionHaptic();
    store.setCoverApi(source, url: url);
  }

  @override
  Widget build(BuildContext context) => SettingsPage(
    title: '游戏封面',
    child: ListenableBuilder(
      listenable: store,
      builder: (context, _) => ListView(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
        children: [
          const Padding(
            padding: EdgeInsets.fromLTRB(6, 4, 6, 12),
            child: Text(
              '导入时优先保留手选图片，其次使用游戏封面。两者都没有时，才会获取随机插画。离线或获取失败时显示默认封面。',
              style: noteStyle,
            ),
          ),
          SettingsGroup('随机插画来源', [
            for (final source in CoverApi.values) _option(context, source),
          ]),
          const Padding(
            padding: EdgeInsets.fromLTRB(6, 16, 6, 0),
            child: Text(
              '仅在导入或恢复自动封面时请求图片，不会附带游戏名称或文件。图片由第三方提供，保存到本机后可离线显示。切换来源不会替换已有封面。',
              style: noteStyle,
            ),
          ),
        ],
      ),
    ),
  );

  Widget _option(BuildContext context, CoverApi source) {
    final active = source == store.coverApi;
    final description = switch (source) {
      CoverApi.disabled => '缺少游戏封面时使用默认封面',
      CoverApi.custom =>
        parseCoverUrl(store.customCoverUrl)?.host ?? 'HTTPS 图片直链',
      _ => source.url!,
    };
    return ListTile(
      contentPadding: EdgeInsets.zero,
      selected: active,
      leading: Icon(
        active ? Icons.check_circle_rounded : Icons.radio_button_unchecked,
      ),
      title: Text(source.label, style: titleStyle),
      subtitle: Text(description, style: noteStyle),
      trailing: source == CoverApi.custom
          ? const Icon(Icons.edit_outlined)
          : null,
      onTap: () => _select(context, source),
    );
  }
}

class _CoverUrlDialog extends StatefulWidget {
  const _CoverUrlDialog(this.current);
  final String current;

  @override
  State<_CoverUrlDialog> createState() => _CoverUrlDialogState();
}

class _CoverUrlDialogState extends State<_CoverUrlDialog> {
  late final _text = TextEditingController(text: widget.current);
  String? _error;

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  void _save() {
    final url = _text.text.trim();
    if (parseCoverUrl(url) == null) {
      setState(() => _error = '请填写有效的 HTTPS 图片地址');
      return;
    }
    Navigator.pop(context, url);
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
    scrollable: true,
    title: const Text('自定义接口'),
    content: Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text(
          '接口需直接返回 PNG、JPEG 或 WebP 图片，大小不超过 8 MB。请勿填写密钥。',
          style: noteStyle,
        ),
        const SizedBox(height: 16),
        TextField(
          controller: _text,
          autofocus: true,
          autocorrect: false,
          enableSuggestions: false,
          keyboardType: TextInputType.url,
          textInputAction: TextInputAction.done,
          onSubmitted: (_) => _save(),
          decoration: InputDecoration(
            labelText: '图片地址',
            hintText: 'https://',
            errorText: _error,
            errorMaxLines: 2,
            border: const OutlineInputBorder(),
          ),
        ),
      ],
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.pop(context),
        child: const Text('取消'),
      ),
      FilledButton(onPressed: _save, child: const Text('保存')),
    ],
  );
}
