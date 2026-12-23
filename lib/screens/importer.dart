import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';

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
    return '${(bytes / 1024).toStringAsFixed(0)} KB';
  }

  @override
  void dispose() {
    if (!_loading) _clear();
    _path.dispose();
    super.dispose();
  }

  void _clear() {
    unawaited(Engine.releaseSelection(_native?['path'] as String?));
    _native = null;
    _progress = null;
    _progressLabel = null;
    _error = null;
  }

  Future<void> _inspect({bool browse = false}) async {
    if (_loading) return;
    FocusScope.of(context).unfocus();
    setState(() {
      _clear();
      _loading = true;
    });
    try {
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
    } catch (e) {
      _error = '$e';
    } finally {
      if (mounted) {
        setState(() => _loading = false);
      } else {
        _clear();
      }
    }
  }

  Future<void> _confirm() async {
    if (_loading || _native == null) return;
    setState(() {
      _loading = true;
      _progress = 0;
      _error = null;
    });
    try {
      final g = await Engine.importGame(_native!, _report);
      if (!mounted) return;
      final profile = ContainerProfile()
        ..ratio = ViewRatio.wide
        ..direction = ScreenDirection.landscape;
      Navigator.pop(
        context,
        OchaContainer(
          id: g['id']!,
          name: g['title']!,
          entry: g['entry']!,
          metadata: {
            'recognition': {
              for (final key in [
                'engine_id',
                'engine',
                'runtime',
                'format',
                'playable',
                'metadata',
                'reason',
              ])
                if (g[key]?.isNotEmpty ?? false) key: g[key],
            },
          },
          bootTheme: BootSceneTheme.matchaWave,
          accentColor: widget.store.accent.primary,
          profile: profile,
        ),
      );
    } catch (e) {
      _error = '$e';
    } finally {
      if (mounted) {
        setState(() => _loading = false);
      } else {
        _clear();
      }
    }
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
          Text(
            manifest['engine'] != null
                ? '初步识别为 ${manifest['engine']}，导入后验证入口。'
                : (manifest['engineIds'] as List).isEmpty
                ? '新容器没有启用的引擎，导入后可在插件页启用。'
                : '暂未匹配文件头，导入后将按引擎顺序检查。',
            style: noteStyle,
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
