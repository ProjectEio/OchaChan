import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/storage.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/groups.dart';
import '../widgets/settings_list.dart';

class ContainerStorageDetailScreen extends StatefulWidget {
  const ContainerStorageDetailScreen({
    super.key,
    required this.store,
    required this.item,
    required this.initial,
  });

  final OchaStore store;
  final OchaContainer item;
  final ContainerStorageSnapshot initial;

  @override
  State<ContainerStorageDetailScreen> createState() =>
      _ContainerStorageDetailScreenState();
}

class _ContainerStorageDetailScreenState
    extends State<ContainerStorageDetailScreen> {
  late ContainerStorageSnapshot _snapshot = widget.initial;
  bool _loading = false;

  @override
  void initState() {
    super.initState();
    unawaited(_refresh());
  }

  Future<void> _refresh() async {
    if (_loading) return;
    setState(() => _loading = true);
    try {
      final snapshot = await widget.store.engine.inspectContainerStorage(
        widget.item.id,
      );
      if (mounted) setState(() => _snapshot = snapshot);
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, '读取存储'));
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _delete(ContainerStorageEntry entry) async {
    final action = entry.isDirectory ? '删除文件夹' : '删除文件';
    final ok = await confirmRemoval(
      context,
      '删除「${entry.path}」？',
      entry.isDirectory ? '文件夹中的内容也会一并删除。' : '此操作无法撤销。',
      '删除',
    );
    if (!ok || !mounted) return;
    try {
      await widget.store.engine.deleteContainerStorageEntry(
        widget.item.id,
        entry.path,
      );
      await _refresh();
      if (mounted) showNotice(context, '$action成功');
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, action));
    }
  }

  Future<void> _clearGameFiles() async {
    final data = _snapshot.entries.where((entry) => entry.path == 'data');
    if (data.isEmpty) {
      showNotice(context, '没有可清理的游戏文件');
      return;
    }
    final ok = await confirmRemoval(
      context,
      '清空「${widget.item.name}」的游戏文件？',
      '容器设置和资料会保留，游戏文件将被删除。',
      '清空文件',
    );
    if (!ok || !mounted) return;
    try {
      await widget.store.engine.deleteContainerStorageEntry(
        widget.item.id,
        'data',
      );
      await _refresh();
      if (mounted) showNotice(context, '游戏文件已清空');
    } catch (error) {
      if (mounted) showNotice(context, operationError(error, '清空游戏文件'));
    }
  }

  @override
  Widget build(BuildContext context) => SettingsPage(
    title: widget.item.name,
    child: RefreshIndicator(
      onRefresh: _refresh,
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
        children: [
          SurfaceCard(
            radius: 24,
            padding: const EdgeInsets.all(18),
            child: Row(
              children: [
                Icon(
                  Icons.folder_rounded,
                  size: 30,
                  color: widget.store.accent.primary,
                ),
                const SizedBox(width: 13),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('${_snapshot.files} 个文件', style: titleStyle),
                      const SizedBox(height: 4),
                      Text(
                        '${formatStorageBytes(_snapshot.bytes)} · ${_snapshot.directories} 个文件夹',
                        style: noteStyle,
                      ),
                    ],
                  ),
                ),
                IconButton(
                  tooltip: '清空游戏文件',
                  onPressed: _loading ? null : _clearGameFiles,
                  icon: const Icon(Icons.delete_sweep_outlined),
                ),
              ],
            ),
          ),
          const SizedBox(height: 18),
          Row(
            children: [
              const Expanded(child: Text('文件清单', style: sectionStyle)),
              IconButton(
                tooltip: '刷新',
                onPressed: _loading ? null : _refresh,
                icon: const Icon(Icons.refresh_rounded),
              ),
            ],
          ),
          if (_snapshot.entries.isEmpty)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: 36),
              child: Center(child: Text('暂无存储文件', style: noteStyle)),
            )
          else
            SurfaceCard(
              radius: 24,
              padding: const EdgeInsets.symmetric(vertical: 4),
              child: _StorageTree(
                entries: _snapshot.entries,
                accent: widget.store.accent.deep,
                enabled: !_loading,
                onDelete: _delete,
              ),
            ),
        ],
      ),
    ),
  );
}

class _StorageTreeNode {
  _StorageTreeNode({required this.name, required this.path});

  final String name;
  final String path;
  bool isDirectory = true;
  int bytes = 0;
  final children = <String, _StorageTreeNode>{};

  int get totalBytes => isDirectory
      ? children.values.fold(0, (sum, child) => sum + child.totalBytes)
      : bytes;

  factory _StorageTreeNode.root(Iterable<ContainerStorageEntry> entries) {
    final root = _StorageTreeNode(name: '', path: '');
    for (final entry in entries) {
      final parts = entry.path.split('/').where((part) => part.isNotEmpty);
      var current = root;
      var path = '';
      final list = parts.toList(growable: false);
      for (var i = 0; i < list.length; i++) {
        final part = list[i];
        path = path.isEmpty ? part : '$path/$part';
        final child = current.children.putIfAbsent(
          part,
          () => _StorageTreeNode(name: part, path: path),
        );
        if (i == list.length - 1) {
          child.isDirectory = entry.isDirectory;
          child.bytes = entry.bytes;
        }
        current = child;
      }
    }
    return root;
  }
}

class _StorageTree extends StatelessWidget {
  const _StorageTree({
    required this.entries,
    required this.accent,
    required this.enabled,
    required this.onDelete,
  });

  final List<ContainerStorageEntry> entries;
  final Color accent;
  final bool enabled;
  final Future<void> Function(ContainerStorageEntry) onDelete;

  @override
  Widget build(BuildContext context) {
    final root = _StorageTreeNode.root(entries);
    final children = root.children.values.toList()
      ..sort((a, b) {
        final directory = (b.isDirectory ? 1 : 0).compareTo(
          a.isDirectory ? 1 : 0,
        );
        return directory == 0 ? a.name.compareTo(b.name) : directory;
      });
    return Column(
      children: [
        for (final (index, node) in children.indexed) ...[
          if (index > 0) const Divider(height: 1, indent: 16, endIndent: 16),
          _node(context, node, 0),
        ],
      ],
    );
  }

  Widget _node(BuildContext context, _StorageTreeNode node, int depth) {
    final entry = entries.firstWhere(
      (item) => item.path == node.path,
      orElse: () => ContainerStorageEntry(
        path: node.path,
        isDirectory: node.isDirectory,
        bytes: node.bytes,
        modified: DateTime.fromMillisecondsSinceEpoch(0),
      ),
    );
    final children = node.children.values.toList()
      ..sort((a, b) {
        final directory = (b.isDirectory ? 1 : 0).compareTo(
          a.isDirectory ? 1 : 0,
        );
        return directory == 0 ? a.name.compareTo(b.name) : directory;
      });
    if (!node.isDirectory) {
      return ListTile(
        dense: true,
        contentPadding: EdgeInsets.only(left: 18 + depth * 18, right: 8),
        leading: const Icon(Icons.insert_drive_file_outlined),
        title: Text(node.name, style: titleStyle),
        subtitle: Text(formatStorageBytes(node.bytes), style: noteStyle),
        trailing: IconButton(
          tooltip: '删除文件',
          onPressed: enabled ? () => onDelete(entry) : null,
          icon: const Icon(Icons.delete_outline_rounded),
        ),
      );
    }
    return ExpansionTile(
      key: ValueKey('storage/${node.path}'),
      tilePadding: EdgeInsets.only(left: 10 + depth * 18, right: 8),
      childrenPadding: EdgeInsets.zero,
      leading: Icon(Icons.folder_outlined, color: accent),
      title: Text(node.name, style: titleStyle),
      subtitle: Text(
        '${children.length} 项 · ${formatStorageBytes(node.totalBytes)}',
        style: noteStyle,
      ),
      trailing: IconButton(
        tooltip: '删除文件夹',
        onPressed: enabled ? () => onDelete(entry) : null,
        icon: const Icon(Icons.delete_outline_rounded),
      ),
      children: [
        for (final (index, child) in children.indexed) ...[
          if (index > 0) const Divider(height: 1, indent: 46, endIndent: 16),
          _node(context, child, depth + 1),
        ],
      ],
    );
  }
}

String formatStorageBytes(int bytes) {
  if (bytes < 1024) return '$bytes B';
  const units = ['KB', 'MB', 'GB', 'TB'];
  var value = bytes.toDouble();
  var index = -1;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index++;
  }
  final digits = value >= 100
      ? 0
      : value >= 10
      ? 1
      : 2;
  return '${value.toStringAsFixed(digits)} ${units[index]}';
}
