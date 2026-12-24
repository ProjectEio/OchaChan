import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/storage.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import '../widgets/groups.dart';
import '../widgets/settings_list.dart';

class ContainerStorageScreen extends StatefulWidget {
  const ContainerStorageScreen({super.key, required this.store});

  final OchaStore store;

  @override
  State<ContainerStorageScreen> createState() => _ContainerStorageScreenState();
}

class _ContainerStorageScreenState extends State<ContainerStorageScreen> {
  Map<String, ContainerStorageSnapshot> _snapshots = const {};
  Object? _error;
  bool _loading = false;

  OchaStore get store => widget.store;

  @override
  void initState() {
    super.initState();
    _refresh();
  }

  Future<void> _refresh() async {
    if (_loading) return;
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final items = store.allContainers;
      final snapshots = await Future.wait(
        items.map((item) => store.engine.inspectContainerStorage(item.id)),
      );
      if (!mounted) return;
      setState(() {
        _snapshots = {for (final snapshot in snapshots) snapshot.id: snapshot};
        _loading = false;
      });
    } on Object catch (error) {
      if (!mounted) return;
      setState(() {
        _error = error;
        _loading = false;
      });
    }
  }

  ContainerStorageSnapshot _snapshot(String id) =>
      _snapshots[id] ??
      ContainerStorageSnapshot(
        id: id,
        bytes: 0,
        files: 0,
        directories: 0,
        entries: const [],
      );

  Future<void> _open(OchaContainer item) async {
    await Navigator.push<void>(
      context,
      MaterialPageRoute(
        builder: (_) => ContainerStorageDetailScreen(
          store: store,
          item: item,
          initial: _snapshot(item.id),
        ),
      ),
    );
    if (mounted) await _refresh();
  }

  @override
  Widget build(BuildContext context) => SettingsPage(
    title: '容器存储',
    child: ListenableBuilder(
      listenable: store,
      builder: (context, _) {
        final items = [...store.allContainers]
          ..sort(
            (a, b) => _snapshot(b.id).bytes.compareTo(_snapshot(a.id).bytes),
          );
        final totalBytes = items.fold<int>(
          0,
          (sum, item) => sum + _snapshot(item.id).bytes,
        );
        final totalFiles = items.fold<int>(
          0,
          (sum, item) => sum + _snapshot(item.id).files,
        );
        return RefreshIndicator(
          onRefresh: _refresh,
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              SurfaceCard(
                padding: const EdgeInsets.all(18),
                radius: 24,
                child: Row(
                  children: [
                    Icon(
                      Icons.storage_rounded,
                      size: 32,
                      color: store.accent.primary,
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Text('容器数据', style: titleStyle),
                          const SizedBox(height: 4),
                          Text(
                            '${items.length} 个容器 · $totalFiles 个文件',
                            style: noteStyle,
                          ),
                        ],
                      ),
                    ),
                    Text(
                      formatStorageBytes(totalBytes),
                      style: Theme.of(context).textTheme.titleLarge,
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 18),
              Row(
                children: [
                  const Expanded(child: Text('按容器管理', style: sectionStyle)),
                  IconButton(
                    tooltip: '刷新',
                    onPressed: _loading ? null : _refresh,
                    icon: const Icon(Icons.refresh_rounded),
                  ),
                ],
              ),
              if (_error != null)
                SurfaceCard(
                  radius: 20,
                  padding: const EdgeInsets.all(16),
                  child: Row(
                    children: [
                      const Icon(Icons.error_outline_rounded),
                      const SizedBox(width: 10),
                      Expanded(child: Text(operationError(_error!, '读取存储'))),
                      TextButton(onPressed: _refresh, child: const Text('重试')),
                    ],
                  ),
                )
              else if (items.isEmpty)
                const _StorageEmpty()
              else
                SurfaceCard(
                  radius: 24,
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: Column(
                    children: [
                      for (final (index, item) in items.indexed) ...[
                        if (index > 0) const Divider(height: 1, indent: 48),
                        _ContainerStorageTile(
                          item: item,
                          snapshot: _snapshot(item.id),
                          onTap: () => _open(item),
                        ),
                      ],
                    ],
                  ),
                ),
              const SizedBox(height: 14),
              const Text(
                '容器存储位于应用私有目录。删除文件只会影响对应容器的数据，容器资料和设置会保留。',
                style: noteStyle,
              ),
            ],
          ),
        );
      },
    ),
  );
}

class _StorageEmpty extends StatelessWidget {
  const _StorageEmpty();

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 42),
    child: Column(
      children: [
        const Icon(
          Icons.folder_open_outlined,
          size: 40,
          color: OchaPalette.muted,
        ),
        const SizedBox(height: 12),
        const Text('还没有容器存储', style: titleStyle),
        const SizedBox(height: 5),
        const Text('导入容器后，数据占用会显示在这里', style: noteStyle),
      ],
    ),
  );
}

class _ContainerStorageTile extends StatelessWidget {
  const _ContainerStorageTile({
    required this.item,
    required this.snapshot,
    required this.onTap,
  });

  final OchaContainer item;
  final ContainerStorageSnapshot snapshot;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => ListTile(
    contentPadding: EdgeInsets.zero,
    leading: ContainerCover(
      item.bootTheme,
      id: item.id,
      coverPath: item.coverPath,
      radius: 9,
    ),
    title: Text(item.name, style: titleStyle),
    subtitle: Text(
      snapshot.files == 0
          ? '暂无存储文件'
          : '${snapshot.files} 个文件 · ${formatStorageBytes(snapshot.bytes)}',
      style: noteStyle,
    ),
    trailing: const Icon(Icons.chevron_right_rounded),
    onTap: onTap,
  );
}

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
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Column(
                children: [
                  for (final (index, entry) in _snapshot.entries.indexed) ...[
                    if (index > 0) const Divider(height: 1, indent: 44),
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: Icon(
                        entry.isDirectory
                            ? Icons.folder_outlined
                            : Icons.insert_drive_file_outlined,
                        color: entry.isDirectory
                            ? widget.store.accent.deep
                            : OchaPalette.secondary,
                      ),
                      title: Text(
                        entry.path,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: titleStyle,
                      ),
                      subtitle: Text(
                        entry.isDirectory
                            ? '文件夹'
                            : formatStorageBytes(entry.bytes),
                        style: noteStyle,
                      ),
                      trailing: IconButton(
                        tooltip: entry.isDirectory ? '删除文件夹' : '删除文件',
                        onPressed: _loading ? null : () => _delete(entry),
                        icon: const Icon(Icons.delete_outline_rounded),
                      ),
                    ),
                  ],
                ],
              ),
            ),
        ],
      ),
    ),
  );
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
