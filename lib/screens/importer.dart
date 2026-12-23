import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/storage.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';

class ImporterSheet extends StatefulWidget {
  const ImporterSheet({super.key, required this.store});
  final OchaStore store;

  @override
  State<ImporterSheet> createState() => _ImporterSheetState();
}

class _ImporterSheetState extends State<ImporterSheet> {
  TextEditingController? _path;
  GamePreview? _preview;
  String? _error;
  bool _loading = false;
  ({int bytes, int total, String file})? _progress;

  void _report(int bytes, int total, String file) {
    if (mounted) setState(() => _progress = (bytes: bytes, total: total, file: file));
  }

  Widget _indicator() {
    final progress = _progress;
    if (progress == null) return const LinearProgressIndicator();
    final (:bytes, :total, :file) = progress;
    final fraction = total > 0 ? (bytes / total).clamp(0.0, 1.0) : null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        LinearProgressIndicator(value: fraction),
        if (fraction != null)
          Text('${(fraction * 100).round()}% · ${_formatBytes(bytes)} / ${_formatBytes(total)}', style: noteStyle),
        if (file.isNotEmpty) Text(file, style: noteStyle),
      ],
    );
  }

  static String _formatBytes(int bytes) {
    if (bytes >= 1 << 30) return '${(bytes / (1 << 30)).toStringAsFixed(2)} GB';
    if (bytes >= 1 << 20) return '${(bytes / (1 << 20)).toStringAsFixed(1)} MB';
    if (bytes >= 1024) return '${(bytes / 1024).round()} KB';
    return '$bytes B';
  }

  @override
  void dispose() {
    if (!_loading) _clear();
    _path?.dispose();
    super.dispose();
  }

  void _clear() {
    unawaited(Engine.releaseSelection(_preview?.path));
    _preview = null;
    _error = null;
  }

  Future<void> _run(Future<void> Function() task, String failure) async {
    if (_loading) return;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      await task();
    } catch (error) {
      _error = errorMessage(error, failure);
    } finally {
      if (mounted) {
        setState(() {
          _loading = false;
          _progress = null;
        });
      } else {
        _clear();
      }
    }
  }

  Future<void> _inspect({bool browse = false}) => _run(() async {
    FocusScope.of(context).unfocus();
    final path = browse ? null : _path!.text.trim();
    if (path != null && path.isEmpty) throw const FormatException('请输入文件路径');
    final store = widget.store;
    _preview = await Engine.inspect(
      path,
      engines: [
        for (final p in store.available)
          if (p.kind == PluginKind.engines && store.enabled(p) && store.includesNew(p))
            p.name,
      ],
    );
  }, '无法读取文件，请检查文件格式');

  Future<void> _confirm(GamePreview preview) => _run(() async {
    final game = await Engine.importGame(preview, _report);
    if (!mounted) {
      await Engine.discard(game['id']!);
      return;
    }
    Navigator.pop(context, OchaContainer.fromImport(game, widget.store.accent.primary));
  }, '导入失败，请检查游戏文件');

  String _hint(GamePreview preview) {
    if (preview.engine?.name case final engine?) {
      return '初步识别为 $engine，导入后验证入口。';
    }
    if (preview.engineIds.isEmpty) {
      return '未启用引擎。导入后可在插件页启用。';
    }
    return '暂未识别引擎，导入后将按顺序检查。';
  }

  @override
  Widget build(BuildContext context) {
    final preview = _preview;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text('导入容器', style: Theme.of(context).textTheme.titleLarge),
        const SizedBox(height: 18),
        if (preview == null) ...[
          FilledButton.icon(
            onPressed: _loading ? null : () => _inspect(browse: true),
            icon: const Icon(Icons.folder_open_rounded),
            label: const Text('选择文件'),
          ),
          const SizedBox(height: 8),
          const Text(
            '支持 ZIP 游戏包、PCK、LÖVE 和卡带文件等，具体格式取决于已安装的插件。',
            textAlign: TextAlign.center,
            style: noteStyle,
          ),
          if (_path == null)
            TextButton(
              onPressed: _loading ? null : () => setState(() => _path = TextEditingController()),
              child: const Text('输入路径'),
            ),
          if (_loading) const LinearProgressIndicator(),
        ],
        if (_path != null && preview == null) ...[
          const SizedBox(height: 12),
          TextField(
            controller: _path,
            enabled: !_loading,
            autofocus: true,
            onChanged: (_) {
              if (_error != null) setState(() => _error = null);
            },
            textInputAction: TextInputAction.done,
            onSubmitted: (_) => _inspect(),
            decoration: InputDecoration(
              hintText: '文件路径',
              suffixIcon: TextButton(
                onPressed: _loading ? null : _inspect,
                child: const Text('读取'),
              ),
            ),
          ),
        ],
        if (_error != null)
          Padding(
            padding: const EdgeInsets.only(top: 12),
            child: Semantics(
              liveRegion: true,
              child: Text(
                _error!,
                style: const TextStyle(color: OchaPalette.danger),
              ),
            ),
          ),
        if (preview != null) ...[
          Text(preview.name, style: titleStyle),
          const SizedBox(height: 4),
          Text(
            '${preview.fileCount} 个文件 · ${_formatBytes(preview.totalBytes)}',
            style: noteStyle,
          ),
          const SizedBox(height: 4),
          Text(_hint(preview), style: noteStyle),
          if (_loading) ...[
            const SizedBox(height: 12),
            _indicator(),
          ],
          const SizedBox(height: 16),
          FilledButton(
            onPressed: _loading ? null : () => _confirm(preview),
            child: const Text('确认导入'),
          ),
          TextButton(
            onPressed: _loading ? null : () => setState(_clear),
            child: const Text('重选'),
          ),
        ],
      ],
    );
  }
}
