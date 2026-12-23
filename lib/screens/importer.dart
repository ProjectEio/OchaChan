import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/cover_files.dart';
import '../core/engine.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/cover.dart';
import '../widgets/notice.dart';

class ImporterSheet extends StatefulWidget {
  const ImporterSheet({super.key, required this.store});
  final OchaStore store;

  @override
  State<ImporterSheet> createState() => _ImporterSheetState();
}

class _ImporterSheetState extends State<ImporterSheet> {
  final _path = TextEditingController();
  Map<String, dynamic>? _native;
  String? _error;

  bool _loading = false;
  bool _manual = false;
  double? _progress;
  String? _progressLabel;
  String? _cover;

  void _report(int bytes, int totalBytes, String file) {
    if (!mounted) return;
    final done = bytes.toDouble(), total = totalBytes.toDouble();
    final pct = total > 0 ? (done / total).clamp(0.0, 1.0) : null;
    setState(() {
      _progress = pct;
      _progressLabel = total > 0
          ? '${((pct ?? 0) * 100).toStringAsFixed(0)}% · ${_formatBytes(done)} / ${_formatBytes(total)}${file.isNotEmpty ? '\n$file' : ''}'
          : file;
    });
  }

  static String _formatBytes(double bytes) {
    if (bytes >= 1024 * 1024 * 1024) {
      return '${(bytes / (1024 * 1024 * 1024)).toStringAsFixed(2)} GB';
    }
    if (bytes >= 1024 * 1024) {
      return '${(bytes / (1024 * 1024)).toStringAsFixed(1)} MB';
    }
    if (bytes < 1024) return '${bytes.round()} B';
    return '${(bytes / 1024).toStringAsFixed(0)} KB';
  }

  @override
  void dispose() {
    if (!_loading) _clear();
    _path.dispose();
    super.dispose();
  }

  void _clear() {
    unawaited(CoverFiles.discard(_cover));
    _cover = null;
    unawaited(Engine.releaseSelection(_native?['path'] as String?));
    _native = null;
    _progress = null;
    _progressLabel = null;
    _error = null;
  }

  Future<void> _run(String action, Future<void> Function() task) async {
    if (_loading) return;
    FocusScope.of(context).unfocus();
    setState(() {
      _loading = true;
      _error = null;
      _progress = null;
      _progressLabel = null;
    });
    try {
      await task();
    } catch (error) {
      _error = error is StateError
          ? error.message
          : operationError(error, action);
    } finally {
      if (mounted) {
        setState(() => _loading = false);
      } else {
        _clear();
      }
    }
  }

  Future<void> _inspect({bool browse = false}) => _run('读取游戏', () async {
    _clear();
    final store = widget.store;
    _native = await Engine.inspect(
      browse ? null : _path.text.trim(),
      engines: [
        for (final p in store.available)
          if (p.kind == PluginKind.engines &&
              store.enabled(p) &&
              store.includesNew(p))
            p.name,
      ],
    );
  });

  Future<void> _chooseCover() => _run('读取封面', () async {
    final path = await CoverFiles.pick();
    if (path == null) return;
    unawaited(CoverFiles.discard(_cover));
    _cover = path;
  });

  Future<void> _confirm() => _run('导入游戏', () async {
    final game = await Engine.importGame(_native!, _report);
    if (!mounted || ModalRoute.of(context)?.isCurrent != true) {
      await Engine.discard(game['id']!);
      return;
    }
    Navigator.pop(
      context,
      OchaContainer.imported(
        game,
        accent: widget.store.accent.primary,
        cover: _cover,
      ),
    );
    _cover = null;
  });

  String _recognition(Map<String, dynamic> manifest) {
    if (manifest['engine'] case final String name)
      return '初步识别为 $name，导入后验证入口。';
    if ((manifest['engineIds'] as List).isEmpty) return '尚未启用引擎，可在插件页开启。';
    return '导入后自动识别引擎';
  }

  String get _coverLabel {
    if (_cover != null) return '手动选择';
    return widget.store.coverEndpoint == null ? '使用游戏封面或默认封面' : '无游戏封面时使用随机插画';
  }

  @override
  Widget build(BuildContext context) {
    final manifest = _native;
    final hasPreview = manifest != null;
    final metaSummary = manifest == null
        ? null
        : '${manifest["fileCount"]} 个文件 · ${_formatBytes((manifest["totalBytes"] as num).toDouble())}';
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text('导入容器', style: Theme.of(context).textTheme.titleLarge),
        const SizedBox(height: 18),
        if (!hasPreview) ...[
          FilledButton.icon(
            onPressed: _loading ? null : () => _inspect(browse: true),
            icon: const Icon(Icons.folder_open_rounded),
            label: const Text('选择文件'),
          ),
          const SizedBox(height: 8),
          const Text(
            '支持 ZIP 游戏包、PCK、LÖVE、PICO-8、TIC-80 和 GB 卡带等原版文件',
            textAlign: TextAlign.center,
            style: noteStyle,
          ),
          if (!_manual)
            TextButton(
              onPressed: _loading ? null : () => setState(() => _manual = true),
              child: const Text('输入路径'),
            ),
          if (_loading) const LinearProgressIndicator(),
        ],
        if (_manual && !hasPreview) ...[
          const SizedBox(height: 12),
          TextField(
            controller: _path,
            enabled: !_loading,
            autofocus: true,
            onChanged: (_) => setState(_clear),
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
        if (hasPreview) ...[
          Text(manifest['name'].toString(), style: titleStyle),
          if (metaSummary != null) ...[
            const SizedBox(height: 4),
            Text(metaSummary, style: noteStyle),
          ],
          const SizedBox(height: 4),
          Text(_recognition(manifest), style: noteStyle),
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
                            unawaited(CoverFiles.discard(_cover));
                            setState(() => _cover = null);
                          },
                    icon: const Icon(Icons.close_rounded),
                  ),
            onTap: _loading ? null : _chooseCover,
          ),
          if (_loading) ...[
            const SizedBox(height: 12),
            LinearProgressIndicator(value: _progress),
            if (_progressLabel != null) ...[
              const SizedBox(height: 6),
              Text(_progressLabel!, style: noteStyle),
            ],
          ],
          const SizedBox(height: 16),
          FilledButton(
            onPressed: _loading ? null : _confirm,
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
