import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/cover_files.dart';
import '../core/engine.dart';
import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../widgets/components.dart';
import '../widgets/cover.dart';
import '../widgets/groups.dart';
import '../widgets/notice.dart';
import 'container_settings.dart';
import 'importer.dart';

typedef _Entry = ({String? group, List<OchaContainer> items});

class LibraryScreen extends StatefulWidget {
  const LibraryScreen({
    super.key,
    required this.store,
    required this.onOpen,
    required this.onHideDock,
    required this.active,
  });
  final OchaStore store;
  final ValueChanged<OchaContainer> onOpen;
  final ValueChanged<bool> onHideDock;
  final bool active;

  @override
  State<LibraryScreen> createState() => _LibraryScreenState();
}

class _LibraryScreenState extends State<LibraryScreen> {
  final _search = TextEditingController();
  final _activeGroup = GlobalKey();
  bool _searching = false;
  bool _managing = false;
  final Set<String> _selected = {};
  OchaStore get store => widget.store;

  double _swipeDistance = 0;
  List<String> get _tabs => store.inGroup
      ? [...store.groups, OchaStore.ungrouped]
      : OchaStore.sections;

  @override
  void initState() {
    super.initState();
    _revealGroup(animate: false);
  }

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  void _toTop() {
    final scroll = PrimaryScrollController.of(context);
    if (scroll.hasClients) scroll.jumpTo(0);
    _revealGroup();
  }

  void _revealGroup({bool animate = true}) {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final tab = _activeGroup.currentContext;
      if (tab != null) {
        Scrollable.of(tab).position.ensureVisible(
          tab.findRenderObject()!,
          alignment: .5,
          duration: animate ? shortMotion : Duration.zero,
        );
      }
    });
  }

  void _show(String group) {
    store.selectionHaptic();
    store.showGroup(group);
    _toTop();
  }

  void _swipe(DragEndDetails details) {
    if (_searching || _managing) return;
    final speed = details.primaryVelocity ?? 0;
    if (_swipeDistance.abs() < 42 && speed.abs() < 350) return;
    final delta = _swipeDistance.abs() >= 42 ? _swipeDistance : speed;
    final tabs = _tabs;
    final target = tabs.indexOf(store.scope) + (delta < 0 ? 1 : -1);
    if (target >= 0 && target < tabs.length) _show(tabs[target]);
  }

  void _closeMode() {
    FocusScope.of(context).unfocus();
    setState(() {
      if (_managing) {
        _selected.clear();
        _managing = false;
      } else {
        _searching = false;
        _search.clear();
      }
    });
    if (!_searching && !_managing) {
      widget.onHideDock(false);
      _revealGroup(animate: false);
    }
  }

  void _toggle(String id) {
    widget.onHideDock(true);
    store.selectionHaptic();
    setState(() {
      _managing = true;
      if (!_selected.add(id)) _selected.remove(id);
    });
  }

  Future<void> _add() async {
    final result = await showOchaSheet<OchaContainer>(
      context,
      ImporterSheet(store: store),
    );
    if (result == null) return;
    if (!mounted) {
      await CoverFiles.discard(result.chosenCover?.path);
      await Engine.discard(result.id);
      return;
    }
    store.addContainer(result);
    unawaited(store.fillCover(result));
    _toTop();
    final info = result.metadata['recognition'] as Map;
    final engine = info['engine'];
    final status = switch (info) {
      {'engine_id': _, 'playable': 'yes'} => '入口已验证',
      {'engine_id': _} => '仅索引',
      _ => '未识别引擎',
    };
    _notice(
      [
        '已导入 ${result.name}',
        if (info.containsKey('engine_id') &&
            engine != null &&
            engine != result.name)
          engine,
        status,
      ].join(' · '),
    );
  }

  void _notice(String message) => showNotice(context, message);

  Future<void> _groups({bool move = false}) async {
    final group = await chooseGroup(context, store, moving: move);
    if (!mounted) return;
    if (group == null) return;
    if (move) {
      store.moveItems(_selected, group);
      _closeMode();
      if (_searching) _closeMode();
      _notice('已移至「$group」');
    } else {
      store.showGroup(group);
    }
    _toTop();
  }

  Future<void> _fillGroup() async {
    final target = store.scope;
    final selected = <String>{};
    final items = store.allContainers;
    final accepted = await showOchaSheet<bool>(
      context,
      StatefulBuilder(
        builder: (context, update) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('移至「$target」', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: 12),
            for (final item in items)
              CheckboxListTile(
                contentPadding: EdgeInsets.zero,
                secondary: SizedBox(
                  width: 32,
                  child: ContainerCover(
                    item.bootTheme,
                    id: item.id,
                    coverPath: item.coverPath,
                    radius: 6,
                  ),
                ),
                title: Text(item.name, style: titleStyle),
                subtitle: Text(
                  item.group ?? OchaStore.ungrouped,
                  style: noteStyle,
                ),
                value: selected.contains(item.id),
                onChanged: (v) => update(() {
                  if (!selected.add(item.id)) selected.remove(item.id);
                }),
              ),
            const SizedBox(height: 12),
            FilledButton(
              onPressed: selected.isEmpty
                  ? null
                  : () => Navigator.pop(context, true),
              child: Text(
                selected.isEmpty ? '移入分组' : '移入 ${selected.length} 个容器',
              ),
            ),
          ],
        ),
      ),
    );
    if (mounted && accepted == true) store.moveItems(selected, target);
  }

  Future<void> _remove() async {
    final ok = await confirmRemoval(
      context,
      '移除 ${_selected.length} 个容器？',
      '移除本地记录和整个沙盒（包括程序写入的文件），保留导入时的原文件。',
      '移除',
    );
    if (!ok || !mounted) return;
    store.removeItems(_selected);
    _closeMode();
  }

  // In edit/search mode expose individual containers, even inside folders.
  List<_Entry> _entries(List<OchaContainer> items) {
    if (_managing ||
        _searching ||
        store.inGroup ||
        store.scope == OchaStore.favorites) {
      return [
        for (final item in items) (group: null, items: [item]),
      ];
    }
    final foldersOnly = store.scope == OchaStore.folders;
    final groups = <String, List<OchaContainer>>{};
    final entries = <_Entry>[];
    for (final item in items) {
      if (item.group == null && !foldersOnly) {
        entries.add((group: null, items: [item]));
        continue;
      }
      final name = item.group ?? OchaStore.ungrouped;
      final group = groups.putIfAbsent(name, () => []);
      if (group.isEmpty) entries.add((group: name, items: group));
      group.add(item);
    }
    for (final name in store.groups) {
      if (!groups.containsKey(name)) entries.add((group: name, items: []));
    }
    if (store.sort == ShelfSort.name) {
      String title(_Entry entry) =>
          (entry.group ?? entry.items.first.name).toLowerCase();
      entries.sort((a, b) => title(a).compareTo(title(b)));
    }
    return entries;
  }

  @override
  Widget build(BuildContext context) {
    final items = store.visibleItems(search: _searching ? _search.text : null);
    final entries = _entries(items);
    final wideCovers =
        store.allContainers.length <= 4 &&
        store.scope != OchaStore.folders &&
        store.groups.isEmpty;
    final inlineAdd =
        !_managing &&
        !_searching &&
        !store.listMode &&
        store.scope == OchaStore.all &&
        wideCovers &&
        entries.length.isOdd;
    final safeBottom = MediaQuery.paddingOf(context).bottom;
    final allSelected = _selected.length == items.length;
    final allFavorite =
        _selected.isNotEmpty &&
        items.where((c) => _selected.contains(c.id)).every((c) => c.favorite);
    return PopScope(
      canPop: !widget.active || (!_managing && !_searching && !store.inGroup),
      onPopInvokedWithResult: (popped, _) {
        if (popped || !widget.active) return;
        if (_managing || _searching) {
          _closeMode();
        } else if (store.inGroup) {
          _show(store.groupParent);
        }
      },
      child: Stack(
        fit: StackFit.expand,
        children: [
          Padding(
            padding: const EdgeInsets.only(top: 10),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: _managing
                      ? Row(
                          children: [
                            TextButton(
                              onPressed: () => setState(() {
                                if (allSelected) {
                                  _selected.clear();
                                } else {
                                  _selected.addAll(items.map((c) => c.id));
                                }
                              }),
                              child: Text(allSelected ? '取消全选' : '全选'),
                            ),
                            Expanded(
                              child: Text(
                                '已选 ${_selected.length}',
                                style: sectionStyle,
                                textAlign: TextAlign.center,
                              ),
                            ),
                            TextButton(
                              onPressed: _closeMode,
                              child: const Text('完成'),
                            ),
                          ],
                        )
                      : _searching
                      ? Row(
                          children: [
                            Expanded(
                              child: SearchBox(
                                hint: '搜索全部容器',
                                controller: _search,
                                onChanged: (_) {
                                  setState(() {});
                                  _toTop();
                                },
                              ),
                            ),
                            TextButton(
                              onPressed: _closeMode,
                              child: const Text('取消'),
                            ),
                          ],
                        )
                      : Row(
                          children: [
                            if (store.inGroup)
                              IconButton(
                                tooltip: '返回容器列表',
                                onPressed: () => _show(store.groupParent),
                                icon: const Icon(Icons.arrow_back_rounded),
                              ),
                            Expanded(
                              child: Text(
                                '容器',
                                style: Theme.of(context)
                                    .textTheme
                                    .headlineMedium,
                              ),
                            ),
                            IconButton(
                              tooltip: '搜索',
                              icon: const Icon(Icons.search_rounded, size: 26),
                              onPressed: () {
                                widget.onHideDock(true);
                                setState(() => _searching = true);
                                _toTop();
                              },
                            ),
                            if (!inlineAdd)
                              IconButton(
                                tooltip: '导入容器',
                                icon: Icon(
                                  Icons.add_circle_rounded,
                                  size: 27,
                                  color: store.accent.primary,
                                ),
                                onPressed: _add,
                              ),
                            _options(items.isNotEmpty),
                          ],
                        ),
                ),
                if (!_searching && !_managing)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(18, 4, 16, 12),
                    child: Row(
                      children: [
                        Expanded(child: _groupBar()),
                        IconButton(
                          tooltip: store.listMode ? '网格视图' : '列表视图',
                          onPressed: () {
                            store.toggleView();
                            _toTop();
                          },
                          icon: Icon(
                            store.listMode
                                ? Icons.grid_view_rounded
                                : Icons.view_list_outlined,
                            size: 22,
                            color: OchaPalette.muted,
                          ),
                        ),
                      ],
                    ),
                  )
                else
                  const SizedBox(height: 16),
                Expanded(
                  child: GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onHorizontalDragStart: (_) => _swipeDistance = 0,
                    onHorizontalDragUpdate: (d) => _swipeDistance += d.delta.dx,
                    onHorizontalDragEnd: _swipe,
                    child: CustomScrollView(
                      keyboardDismissBehavior:
                          ScrollViewKeyboardDismissBehavior.onDrag,
                      slivers: [
                        if (entries.isEmpty)
                          SliverFillRemaining(
                            hasScrollBody: false,
                            child: _empty(),
                          )
                        else
                          SliverPadding(
                            padding: const EdgeInsets.symmetric(horizontal: 16),
                            sliver: store.listMode
                                ? SliverList.separated(
                                    itemCount: entries.length,
                                    separatorBuilder: (_, _) =>
                                        const SizedBox(height: 8),
                                    itemBuilder: (_, i) =>
                                        _entry(entries[i], list: true),
                                  )
                                : _gallery(entries, wideCovers, inlineAdd),
                          ),
                        SliverToBoxAdapter(
                          child: SizedBox(height: 106 + safeBottom),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
          if (_managing && MediaQuery.viewInsetsOf(context).bottom == 0)
            Positioned(
              left: 20,
              right: 20,
              bottom: safeBottom + 6,
              child: _batchBar(allFavorite),
            ),
        ],
      ),
    );
  }

  Widget _gallery(List<_Entry> entries, bool wideCovers, bool inlineAdd) =>
      SliverLayoutBuilder(
        builder: (context, constraints) {
          final w = constraints.crossAxisExtent;
          final scale = MediaQuery.textScalerOf(context).scale(14);
          final columns = w < 445
              ? (wideCovers || scale > 18 ? 2 : 3)
              : (w / (wideCovers ? 160 : 120)).round().clamp(3, 5);
          final gap = columns == 2 ? 16.0 : 11.0;
          final width = (w - gap * (columns - 1)) / columns;
          return SliverGrid.builder(
            gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
              crossAxisCount: columns,
              crossAxisSpacing: gap,
              mainAxisSpacing: 13,
              mainAxisExtent: width * 4 / 3 + 14 + scale * 2.9,
            ),
            itemCount: entries.length + (inlineAdd ? 1 : 0),
            itemBuilder: (_, i) =>
                i < entries.length ? _entry(entries[i]) : _addTile(),
          );
        },
      );

  Widget _addTile() => Align(
    alignment: Alignment.topCenter,
    child: Pressable(
      onTap: _add,
      child: AspectRatio(
        aspectRatio: 3 / 4,
        child: Container(
          decoration: BoxDecoration(
            color: OchaPalette.card,
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: OchaPalette.line),
          ),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(Icons.add_rounded, color: store.accent.primary, size: 30),
              const SizedBox(height: 6),
              Text(
                '导入容器',
                style: noteStyle.copyWith(
                  color: store.accent.deep,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ],
          ),
        ),
      ),
    ),
  );

  Widget _groupBar() => SingleChildScrollView(
    scrollDirection: Axis.horizontal,
    child: Row(
      children: [
        for (final group in _tabs)
          Padding(
            padding: const EdgeInsets.only(right: 24),
            child: Pressable(
              key: group == store.scope ? _activeGroup : ValueKey(group),
              onTap: () => _show(group),
              selected: group == store.scope,
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 160),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const SizedBox(height: 10),
                    Text(
                      group,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        color: group == store.scope
                            ? OchaPalette.ink
                            : OchaPalette.muted,
                        fontWeight: group == store.scope
                            ? FontWeight.w800
                            : FontWeight.w500,
                        fontSize: 16,
                      ),
                    ),
                    const SizedBox(height: 6),
                    AnimatedContainer(
                      duration: shortMotion,
                      width: group == store.scope ? 20 : 0,
                      height: 3,
                      decoration: BoxDecoration(
                        color: store.accent.primary,
                        borderRadius: BorderRadius.circular(4),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
      ],
    ),
  );

  Widget _options(bool hasItems) => PopupMenuButton<Object>(
    tooltip: '更多选项',
    position: PopupMenuPosition.under,
    icon: const Icon(Icons.more_horiz_rounded, size: 26),
    color: OchaPalette.card,
    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22)),
    onSelected: (choice) {
      if (choice is ShelfSort) {
        store.setSort(choice);
        _toTop();
      } else if (choice == 'groups') {
        _groups();
      } else if (choice == 'manage') {
        widget.onHideDock(true);
        setState(() => _managing = true);
      }
    },
    itemBuilder: (_) => [
      const PopupMenuItem(
        value: 'groups',
        child: Row(
          children: [
            Icon(Icons.create_new_folder_outlined, size: 21),
            SizedBox(width: 13),
            Text('管理分组'),
          ],
        ),
      ),
      if (hasItems)
        const PopupMenuItem(
          value: 'manage',
          child: Row(
            children: [
              Icon(Icons.checklist_rounded, size: 21),
              SizedBox(width: 13),
              Text('批量管理'),
            ],
          ),
        ),
      const PopupMenuDivider(),
      for (final sort in ShelfSort.values)
        CheckedPopupMenuItem(
          value: sort,
          checked: sort == store.sort,
          child: Text(sort.label),
        ),
    ],
  );

  Future<void> _pickCover(OchaContainer item) async {
    try {
      final path = await CoverFiles.pick();
      if (path == null) return;
      if (!mounted || !store.containsId(item.id)) {
        await CoverFiles.discard(path);
        return;
      }
      store.changeCover(item, path);
      _closeMode();
    } on FormatException catch (error) {
      if (mounted) _notice(error.message);
    } catch (_) {
      if (mounted) _notice('图片读取失败');
    }
  }

  Future<void> _folderActions(String group) async {
    final rename = await showOchaSheet<bool>(
      context,
      Builder(
        builder: (context) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(group, style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: 10),
            ListTile(
              leading: const Icon(Icons.edit_outlined),
              contentPadding: EdgeInsets.zero,
              title: const Text('重命名'),
              onTap: () => Navigator.pop(context, true),
            ),
            ListTile(
              leading: const Icon(
                Icons.delete_outline_rounded,
                color: OchaPalette.danger,
              ),
              contentPadding: EdgeInsets.zero,
              title: const Text(
                '删除分组',
                style: TextStyle(color: OchaPalette.danger),
              ),
              onTap: () => Navigator.pop(context, false),
            ),
          ],
        ),
      ),
    );
    if (!mounted || rename == null) return;
    if (rename) {
      await editGroup(context, store, group);
    } else {
      await deleteGroupWithConfirmation(context, store, group);
    }
  }

  Widget _entry(_Entry entry, {bool list = false}) {
    final group = entry.group;
    if (group == null) return _tile(entry.items.first, list: list);
    final menu = group == OchaStore.ungrouped
        ? null
        : IconButton(
            tooltip: '管理「$group」',
            icon: const Icon(
              Icons.more_vert_rounded,
              size: 19,
              color: OchaPalette.muted,
            ),
            padding: EdgeInsets.zero,
            constraints: const BoxConstraints(minWidth: 32, minHeight: 32),
            style: IconButton.styleFrom(
              tapTargetSize: MaterialTapTargetSize.shrinkWrap,
            ),
            onPressed: () => _folderActions(group),
          );
    final cover = FolderCover(items: entry.items);
    final title = Text(
      group,
      maxLines: 1,
      overflow: TextOverflow.ellipsis,
      style: titleStyle.copyWith(fontSize: list ? 16 : 14),
    );
    final count = Text(
      '共 ${entry.items.length} 个',
      maxLines: 1,
      overflow: TextOverflow.ellipsis,
      style: noteStyle.copyWith(fontSize: 12, color: OchaPalette.muted),
    );
    return Pressable(
      key: ValueKey('group:$group'),
      onTap: () => _show(group),
      onLongPress: menu == null ? null : () => _folderActions(group),
      child: list
          ? SurfaceCard(
              radius: 22,
              padding: const EdgeInsets.symmetric(vertical: 11, horizontal: 14),
              child: Row(
                children: [
                  SizedBox(width: 50, child: cover),
                  const SizedBox(width: 16),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [title, const SizedBox(height: 5), count],
                    ),
                  ),
                  ?menu,
                ],
              ),
            )
          : Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                cover,
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [title, const SizedBox(height: 2), count],
                      ),
                    ),
                    ?menu,
                  ],
                ),
              ],
            ),
    );
  }

  Widget _tile(OchaContainer item, {bool list = false}) {
    final selected = _selected.contains(item.id);
    final cover = Stack(
      children: [
        ContainerCover(
          item.bootTheme,
          id: item.id,
          coverPath: item.coverPath,
          radius: list ? 9 : 13,
        ),
        if (selected)
          Positioned.fill(
            child: DecoratedBox(
              decoration: BoxDecoration(
                color: Colors.black26,
                borderRadius: BorderRadius.circular(list ? 8 : 13),
              ),
            ),
          ),
        if (_managing || item.favorite)
          Positioned(
            right: 5,
            top: 5,
            child: Container(
              padding: const EdgeInsets.all(3),
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: selected ? store.accent.primary : Colors.white,
              ),
              child: Icon(
                _managing ? Icons.check_rounded : Icons.favorite_rounded,
                size: 15,
                color: _managing
                    ? selected
                          ? Colors.white
                          : Colors.transparent
                    : const Color(0xffe04f68),
              ),
            ),
          ),
      ],
    );
    final title = Text(
      item.name,
      maxLines: list ? 2 : 1,
      overflow: TextOverflow.ellipsis,
      style: titleStyle.copyWith(fontSize: list ? 16 : 14),
    );
    final opened = item.lastOpened > 0;
    final status = Text(
      opened ? _lastVisit(item.lastOpened) : '未打开',
      style: noteStyle.copyWith(fontSize: 12, color: OchaPalette.muted),
      maxLines: 1,
      overflow: TextOverflow.ellipsis,
    );
    return Pressable(
      key: ValueKey(item.id),
      selected: _managing ? selected : null,
      onTap: () => _managing ? _toggle(item.id) : widget.onOpen(item),
      onLongPress: () async {
        FocusScope.of(context).unfocus();
        if (_managing) {
          _toggle(item.id);
          return;
        }
        store.lightHaptic();
        final saved = await Navigator.of(context).push<bool>(
          MaterialPageRoute(
            builder: (_) => ContainerSettingsScreen(item: item, store: store),
          ),
        );
        if (mounted && saved == true) _notice('设置已保存');
      },
      child: list
          ? SurfaceCard(
              radius: 22,
              padding: const EdgeInsets.symmetric(vertical: 11, horizontal: 14),
              child: Row(
                children: [
                  SizedBox(width: 50, child: cover),
                  const SizedBox(width: 16),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        title,
                        const SizedBox(height: 5),
                        Text(
                          item.group ?? OchaStore.ungrouped,
                          style: noteStyle,
                        ),
                      ],
                    ),
                  ),
                  if (!_managing)
                    Icon(Icons.play_arrow_rounded, color: store.accent.primary),
                ],
              ),
            )
          : Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                cover,
                const SizedBox(height: 9),
                title,
                const SizedBox(height: 2),
                status,
              ],
            ),
    );
  }

  String _lastVisit(int time) {
    final date = DateTime.fromMillisecondsSinceEpoch(time);
    final now = DateTime.now();
    if (DateUtils.isSameDay(now, date)) {
      return '今天 ${date.hour.toString().padLeft(2, '0')}:${date.minute.toString().padLeft(2, '0')}';
    }
    if (DateUtils.isSameDay(DateTime(now.year, now.month, now.day - 1), date)) {
      return '昨天打开';
    }
    return '${date.month} 月 ${date.day} 日';
  }

  Widget _empty() => Center(
    child: Padding(
      padding: const EdgeInsets.only(bottom: 24),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(
            _searching ? Icons.search_off_rounded : Icons.dashboard_outlined,
            size: 38,
            color: OchaPalette.muted,
          ),
          const SizedBox(height: 12),
          Text(
            _searching
                ? '没有找到容器'
                : store.scope == OchaStore.favorites
                ? '还没有收藏'
                : '暂无容器',
            style: noteStyle,
          ),
          if (!_searching &&
              store.inGroup &&
              store.allContainers.isNotEmpty &&
              store.scope != OchaStore.ungrouped)
            TextButton(onPressed: _fillGroup, child: const Text('从已有容器添加'))
          else if (!_searching)
            TextButton(
              onPressed: store.allContainers.isEmpty
                  ? _add
                  : () => _show(OchaStore.all),
              child: Text(store.allContainers.isEmpty ? '导入容器' : '查看全部'),
            ),
        ],
      ),
    ),
  );

  Widget _batchBar(bool favorites) {
    final enabled = _selected.isNotEmpty;
    Widget action(
      String text,
      IconData icon,
      VoidCallback callback, {
      bool remove = false,
    }) {
      final color = !enabled
          ? OchaPalette.muted
          : remove
          ? OchaPalette.danger
          : OchaPalette.ink;
      return Expanded(
        child: TextButton(
          onPressed: enabled ? callback : null,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(icon, size: 21, color: color),
              const SizedBox(height: 3),
              FittedBox(
                child: Text(text, style: noteStyle.copyWith(color: color)),
              ),
            ],
          ),
        ),
      );
    }

    return SurfaceCard(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
      child: Row(
        children: [
          action(
            favorites ? '取消收藏' : '收藏',
            favorites ? Icons.favorite_rounded : Icons.favorite_outline_rounded,
            () {
              store.favoriteItems(_selected, !favorites);
              _closeMode();
            },
          ),
          action(
            '移至分组',
            Icons.drive_file_move_outlined,
            () => _groups(move: true),
          ),
          if (_selected.length == 1)
            action(
              '换封面',
              Icons.image_outlined,
              () => _pickCover(
                store.allContainers.firstWhere(
                  (item) => item.id == _selected.first,
                ),
              ),
            ),
          action('移除', Icons.delete_outline_rounded, _remove, remove: true),
        ],
      ),
    );
  }
}
