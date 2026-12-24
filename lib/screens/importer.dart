import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/storage.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';

class ImporterSheet extends StatefulWidget {
  const ImporterSheet({super.key, required this.store});
  final OchaStore store;

  @override
  State<ImporterSheet> createState() => _ImporterSheetState();
}

class _ImporterSheetState extends State<ImporterSheet> {
  TextEditingController? _path;
  GameSelection? _selection;
  String? _error;
  String? _cover;
  late final _covers = widget.store.engine.covers;
  ImportProgress? _progress;
  bool get _loading => _progress != null;

  void _report(ImportProgress progress) {
    if (mounted) setState(() => _progress = progress);
  }

  Widget _indicator(ImportProgress progress) {
    final (:bytes, :total, :file) = progress;
    final fraction = total > 0 ? (bytes / total).clamp(0.0, 1.0) : null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        LinearProgressIndicator(value: fraction),
        if (fraction != null)
          Text(
            '${(fraction * 100).round()}% · ${_formatBytes(bytes)} / ${_formatBytes(total)}',
            style: noteStyle,
          ),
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
    unawaited(_selection?.release?.call());
    unawaited(_covers.discard(_cover));
    _cover = null;
    _selection = null;
    _error = null;
  }

  Future<void> _run(Future<void> Function() task, String action) async {
    if (_loading) return;
    setState(() {
      _progress = (
        bytes: 0,
        total: _selection?.preview.totalBytes ?? 0,
        file: '',
      );
      _error = null;
    });
    try {
      await task();
    } catch (error) {
      _error = operationError(error, action);
    } finally {
      if (mounted) {
        setState(() => _progress = null);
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
    _selection = await store.engine.selectGame(
      path,
      engines: [
        for (final p in store.available)
          if (p.kind == PluginKind.engines &&
              store.enabled(p) &&
              store.includesNew(p))
            p.id,
      ],
    );
  }, '读取游戏文件');

  Future<void> _chooseCover() => _run(() async {
    final path = await _covers.pick();
    if (path == null) return;
    unawaited(_covers.discard(_cover));
    _cover = path;
  }, '读取封面');

  String get _coverLabel {
    if (_cover != null) return '手动选择';
    return widget.store.coverEndpoint == null ? '使用游戏封面或默认封面' : '无游戏封面时使用随机插画';
  }

  Future<void> _confirm(GamePreview preview) => _run(() async {
    final engine = widget.store.engine;
    final game = await engine.importGame(preview, onProgress: _report);
    if (!mounted || ModalRoute.of(context)?.isCurrent != true) {
      await engine.discard(game['id']!);
      return;
    }
    Navigator.pop(
      context,
      OchaContainer.fromImport(
        game,
        widget.store.accent.primary,
        cover: _cover,
      ),
    );
    _cover = null;
  }, '导入游戏文件');

  String _hint(GamePreview preview) {
    if (preview.engine?.name case final engine?) {
      return '可能使用 $engine。导入时会验证游戏入口。';
    }
    if (preview.engineIds.isEmpty) {
      return '未启用引擎。导入后可在插件页启用。';
    }
    return '尚未识别引擎。导入时会按插件顺序检查。';
  }

  @override
  Widget build(BuildContext context) {
    final preview = _selection?.preview;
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
            '可导入 ZIP、PCK、LÖVE 或卡带文件。支持的格式取决于已启用的引擎。',
            textAlign: TextAlign.center,
            style: noteStyle,
          ),
          if (_path == null)
            TextButton(
              onPressed: _loading
                  ? null
                  : () => setState(() => _path = TextEditingController()),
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
          const SizedBox(height: 12),
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: _cover == null
                ? const Icon(Icons.add_photo_alternate_outlined)
                : SizedBox(
                    width: 42,
                    child: ContainerCover(
                      BootSceneTheme.matchaWave,
                      id: 'import',
                      radius: 6,
                      coverPath: _cover,
                    ),
                  ),
            title: Text(_cover == null ? '选择封面' : '更换封面', style: titleStyle),
            subtitle: Text(_coverLabel, style: noteStyle),
            trailing: _cover == null
                ? const Icon(Icons.chevron_right_rounded)
                : IconButton(
                    tooltip: '恢复自动封面',
                    onPressed: _loading
                        ? null
                        : () {
                            unawaited(_covers.discard(_cover));
                            setState(() => _cover = null);
                          },
                    icon: const Icon(Icons.close_rounded),
                  ),
            onTap: _loading ? null : _chooseCover,
          ),
          if (_progress case final progress?) ...[
            const SizedBox(height: 12),
            _indicator(progress),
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
