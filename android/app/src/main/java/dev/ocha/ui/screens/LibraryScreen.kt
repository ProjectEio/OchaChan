package dev.ocha.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaStore
import dev.ocha.core.ShelfSort
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.CoverArtwork
import dev.ocha.ui.components.EmptyStateView
import dev.ocha.ui.components.FolderMosaic
import dev.ocha.ui.components.LibraryEmptyIllustration
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.formatRelativeTime
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiBarGroup
import ui.feice.mochi.basic.MochiBarGroupDropdownItem
import ui.feice.mochi.basic.MochiBarGroupItem
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetContent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: MochiToastState,
    onImport: () -> Unit,
    onOpen: (OchaContainer) -> Unit,
    onOpenSettings: (OchaContainer) -> Unit,
    onOpenWorkshop: () -> Unit = {},
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme

    var query by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var batchMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    val groupSheet = rememberMochiSheetState()
    var moveMode by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var deleteGroupTarget by remember { mutableStateOf<String?>(null) }

    val inGroup = store.currentGroup != null
    val title = store.currentGroup ?: "容器"
    val subtitleText = when {
        batchMode -> null
        inGroup -> "${store.sortedContainers(filterGroup = store.currentGroup).size} 部"
        else -> null
    }
    val hasContainers = store.containers.isNotEmpty()
    val showSearch = !batchMode && store.containers.size > 1
    val showControls = hasContainers && query.isBlank() && !inGroup && !batchMode &&
        (store.containers.size > 1 || store.groups.isNotEmpty())
    val items = store.sortedContainers(
        filterGroup = if (query.isNotBlank()) null else store.currentGroup,
        query = query,
    )
    val showFolders = showControls && store.section == OchaStore.FOLDERS

    val moreMenuItems = remember(store.sort) {
        persistentListOf(
            MochiItem("管理分组", icon = { MochiLucideIcon("folder", tint = it, size = 19.dp) }),
            MochiItem("批量管理", icon = { MochiLucideIcon("check-square", tint = it, size = 19.dp) }),
            MochiItem(
                label = "最近打开",
                divider = true,
                checked = store.sort == ShelfSort.RECENT,
                icon = { MochiLucideIcon("clock", tint = it, size = 19.dp) },
            ),
            MochiItem(
                label = "最近添加",
                checked = store.sort == ShelfSort.ADDED,
                icon = { MochiLucideIcon("calendar-plus", tint = it, size = 19.dp) },
            ),
            MochiItem(
                label = "按名称",
                checked = store.sort == ShelfSort.NAME,
                icon = { MochiLucideIcon("arrow-down-a-z", tint = it, size = 19.dp) },
            ),
        )
    }

    MochiLargeTitleScaffold(
        title = if (batchMode) "已选 ${selectedIds.size}" else title,
        subtitle = subtitleText,
        navigationIcon = when {
            batchMode -> {
                {
                    MochiBarButton(
                        text = if (selectedIds.size == items.size && items.isNotEmpty()) "取消全选" else "全选",
                        onClick = {
                            if (selectedIds.size == items.size && items.isNotEmpty()) selectedIds.clear()
                            else { selectedIds.clear(); selectedIds.addAll(items.map { it.id }) }
                        },
                        navId = "lib.selectAll",
                    )
                }
            }
            inGroup -> {
                { MochiBackButton(onClick = { store.exitGroup() }) }
            }
            else -> null
        },
        actions = {
            if (batchMode) {
                MochiBarButton(
                    text = "完成",
                    onClick = { batchMode = false; selectedIds.clear() },
                    navId = "lib.done",
                )
            } else {
                MochiBarGroup(navId = "lib.actions") {
                    MochiBarGroupItem(
                        onClick = { store.haptic(view); onImport() },
                        navId = "lib.add",
                        contentKey = "plus",
                    ) {
                        MochiLucideIcon("plus", size = 22.dp, contentDescription = "导入容器")
                    }
                    MochiBarGroupDropdownItem(
                        expanded = menuExpanded,
                        onExpandedChange = { menuExpanded = it },
                        items = moreMenuItems,
                        onItemClick = { idx ->
                            when (idx) {
                                0 -> { moveMode = false; groupSheet.show() }
                                1 -> { batchMode = true; selectedIds.clear() }
                                2 -> store.setShelfSort(ShelfSort.RECENT)
                                3 -> store.setShelfSort(ShelfSort.ADDED)
                                4 -> store.setShelfSort(ShelfSort.NAME)
                            }
                        },
                        navId = "lib.more",
                        contentKey = "more",
                    ) {
                        MochiLucideIcon("ellipsis", size = 22.dp, contentDescription = "更多")
                    }
                }
            }
        },
        searchBar = if (showSearch) {
            {
                MochiSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索游戏",
                )
            }
        } else null,
        contentSpacing = 18.dp,
    ) {
        if (showControls) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiSegmentedControl(
                    selectedIndex = if (store.section == OchaStore.ALL) 0 else 1,
                    onSelect = { idx ->
                        store.haptic(view)
                        store.selectSection(if (idx == 0) OchaStore.ALL else OchaStore.FOLDERS)
                    },
                    items = persistentListOf(OchaStore.ALL, OchaStore.FOLDERS),
                    modifier = Modifier.weight(1f),
                )
                ui.feice.mochi.basic.MochiIconButton(
                    onClick = { store.haptic(view); store.setIsListMode(!store.listMode) },
                    style = MochiButtonStyle.Tonal,
                    size = 36.dp,
                ) {
                    MochiLucideIcon(
                        if (store.listMode) "layout-grid" else "list",
                        size = 18.dp,
                        contentDescription = if (store.listMode) "网格视图" else "列表视图",
                    )
                }
            }
        }

        if (batchMode) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MochiChip(
                    label = "移至分组",
                    selected = false,
                    enabled = selectedIds.isNotEmpty(),
                    onClick = { moveMode = true; groupSheet.show() },
                )
                if (selectedIds.size == 1) {
                    MochiChip(
                        label = "换封面",
                        selected = false,
                        onClick = {
                            val id = selectedIds.first()
                            pickers.pickCover { uri ->
                                scope.launch {
                                    runCatching {
                                        val path = store.covers.importFromUri(uri)
                                        val item = store.containers.firstOrNull { it.id == id }
                                        if (item != null) {
                                            store.updateContainer(item.copy(chosenCover = dev.ocha.core.CoverArt.manual(path)))
                                            toast.show("已更换封面")
                                        }
                                    }.onFailure { toast.show(it.message ?: "更换封面失败") }
                                }
                            }
                        },
                    )
                }
                MochiChip(
                    label = "移除",
                    selected = false,
                    enabled = selectedIds.isNotEmpty(),
                    onClick = { showRemoveConfirm = true },
                )
            }
        }

        if (showFolders) {
            val allFolders = buildList {
                addAll(store.groups)
                if (store.containers.any { it.group == null }) add(OchaStore.UNGROUPED)
            }
            if (allFolders.isEmpty()) {
                EmptyStateView(
                    icon = "folder-plus",
                    title = "暂无分组",
                    subtitle = "新建分组来整理你的游戏容器",
                    actionLabel = "管理分组",
                    onAction = { moveMode = false; groupSheet.show() },
                )
            } else {
                val rows = allFolders.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (pair in rows) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (grp in pair) {
                                val grpItems = if (grp == OchaStore.UNGROUPED) {
                                    store.containers.filter { it.group == null }
                                } else {
                                    store.containers.filter { it.group == grp }
                                }
                                MochiListCard(
                                    modifier = Modifier
                                        .weight(1f)
                                        .combinedClickable(
                                            onClick = { store.haptic(view); store.openGroup(grp) },
                                            onLongClick = {
                                                if (grp != OchaStore.UNGROUPED) {
                                                    store.haptic(view, strong = true)
                                                    renameTarget = grp
                                                }
                                            },
                                        ),
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FolderMosaic(
                                            items = grpItems,
                                            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                            cornerRadius = 16.dp,
                                        )
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    grp,
                                                    style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "共 ${grpItems.size} 个",
                                                    style = MochiTheme.textStyles.footnote,
                                                    color = cs.onSurfaceVariant,
                                                )
                                            }
                                            if (grp != OchaStore.UNGROUPED) {
                                                MochiLucideIcon("chevron-right", tint = cs.onSurfaceVariant, size = 18.dp, optical = false)
                                            }
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else if (items.isEmpty()) {
            EmptyStateView(
                icon = if (query.isNotBlank()) "search-x" else "gamepad-2",
                title = if (query.isNotBlank()) "没有找到匹配内容" else "书架还是空的",
                subtitle = if (query.isNotBlank()) "换个关键词试试" else "导入本地游戏包即可开始游玩",
                actionLabel = if (query.isNotBlank()) "清除搜索" else "导入游戏",
                onAction = { if (query.isNotBlank()) query = "" else onImport() },
                secondaryLabel = if (query.isBlank() && !inGroup) "去工坊看看" else null,
                onSecondary = if (query.isBlank() && !inGroup) onOpenWorkshop else null,
                illustration = if (query.isBlank()) {
                    { LibraryEmptyIllustration(accent = store.accent.primary) }
                } else null,
            )
        } else if (store.listMode) {
            MochiListSection {
                for (item in items) {
                    val selected = item.id in selectedIds
                    MochiListRow(
                        title = item.name,
                        subtitle = formatRelativeTime(item.lastOpened).takeIf { it.isNotBlank() },
                        checked = batchMode && selected,
                        chevron = !batchMode,
                        leadingStyle = ui.feice.mochi.list.MochiListLeadingStyle.Tile,
                        leadingSize = 44.dp,
                        leading = {
                            CoverArtwork(item, Modifier.size(44.dp), cornerRadius = 10.dp)
                        },
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                store.haptic(view)
                                if (batchMode) {
                                    if (selected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                } else onOpen(item)
                            },
                            onLongClick = {
                                store.haptic(view, strong = true)
                                onOpenSettings(item)
                            },
                        ),
                    )
                }
            }
        } else {
            val rows = items.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                for (pair in rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (item in pair) {
                            val selected = item.id in selectedIds
                            PosterShelfCard(
                                item = item,
                                batchMode = batchMode,
                                selected = selected,
                                onClick = {
                                    store.haptic(view)
                                    if (batchMode) {
                                        if (selected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                    } else onOpen(item)
                                },
                                onSettings = {
                                    store.haptic(view, strong = true)
                                    onOpenSettings(item)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            if (!batchMode && query.isBlank()) {
                                AddShelfSlotCard(
                                    onClick = { store.haptic(view); onImport() },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    // Remove confirm dialog
    MochiDialog(
        visible = showRemoveConfirm,
        onDismissRequest = { showRemoveConfirm = false },
        title = "移除 ${selectedIds.size} 个容器？",
        message = "同时删除存档和导入的游戏文件，此操作无法撤销。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("移除", MochiDialogActionRole.Destructive) {
                val ids = selectedIds.toSet()
                scope.launch {
                    store.removeContainers(ids)
                    selectedIds.clear()
                    batchMode = false
                    toast.show("已移除 ${ids.size} 个容器")
                }
            },
        ),
    )

    // Group management / move sheet
    MochiSheet(state = groupSheet) {
        var newGroupName by remember { mutableStateOf("") }
        MochiSheetHeader(
            title = if (moveMode) "移至分组" else "管理分组",
        )
        MochiSheetContent {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MochiTextField(
                    value = newGroupName,
                    onValueChange = { if (it.length <= 16) newGroupName = it },
                    placeholder = "新建分组名称",
                    modifier = Modifier.weight(1f),
                )
                OchaActionButton(
                    text = "添加",
                    onClick = {
                        if (store.addGroup(newGroupName)) {
                            newGroupName = ""
                            toast.show("已创建分组")
                        } else {
                            toast.show("名称无效或已存在")
                        }
                    },
                    enabled = newGroupName.isNotBlank(),
                    minHeight = 44.dp,
                )
            }

            MochiListSection {
                if (moveMode) {
                    MochiListRow(
                        title = OchaStore.UNGROUPED,
                        onClick = {
                            store.moveContainersToGroup(selectedIds.toSet(), null)
                            groupSheet.hide()
                            batchMode = false
                            selectedIds.clear()
                            toast.show("已移至未分组")
                        },
                    )
                }
                for (grp in store.groups) {
                    val count = store.containers.count { it.group == grp }
                    MochiListRow(
                        title = grp,
                        value = "$count 个",
                        chevron = moveMode,
                        trailing = if (!moveMode) {
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MochiButton(
                                        onClick = { renameTarget = grp },
                                        style = MochiButtonStyle.Text,
                                        minHeight = 32.dp,
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                    ) { Text("重命名") }
                                    MochiButton(
                                        onClick = { deleteGroupTarget = grp },
                                        style = MochiButtonStyle.Text,
                                        colors = ui.feice.mochi.basic.MochiButtonDefaults.colors(MochiButtonStyle.Text).copy(content = cs.error),
                                        minHeight = 32.dp,
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                    ) { Text("删除") }
                                }
                            }
                        } else null,
                        onClick = if (moveMode) {
                            {
                                store.moveContainersToGroup(selectedIds.toSet(), grp)
                                groupSheet.hide()
                                batchMode = false
                                selectedIds.clear()
                                toast.show("已移至 $grp")
                            }
                        } else null,
                    )
                }
                if (store.groups.isEmpty() && !moveMode) {
                    MochiListRow(title = "暂无分组", enabled = false)
                }
            }
        }
    }

    // Rename group dialog
    renameTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target) }
        MochiDialog(
            visible = true,
            onDismissRequest = { renameTarget = null },
            title = "重命名分组",
            actions = persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel),
                MochiDialogAction("保存", MochiDialogActionRole.Primary, enabled = text.isNotBlank()) {
                    if (store.renameGroup(target, text)) toast.show("已重命名") else toast.show("名称无效或已存在")
                    renameTarget = null
                },
            ),
            content = {
                MochiTextField(
                    value = text,
                    onValueChange = { if (it.length <= 16) text = it },
                    placeholder = "分组名称",
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    }

    // Delete group dialog
    deleteGroupTarget?.let { target ->
        MochiDialog(
            visible = true,
            onDismissRequest = { deleteGroupTarget = null },
            title = "删除「$target」？",
            message = "组内的容器将移至「未分组」。",
            actions = persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel),
                MochiDialogAction("删除", MochiDialogActionRole.Destructive) {
                    store.deleteGroup(target)
                    deleteGroupTarget = null
                    toast.show("已删除分组")
                },
            ),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterShelfCard(
    item: OchaContainer,
    batchMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    val coverShape = MochiRoundedRectangle(20.dp)
    val lastPlayed = formatRelativeTime(item.lastOpened)

    Column(
        modifier = modifier.combinedClickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null,
            onClick = onClick,
            onLongClick = onSettings,
        ),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .shadow(
                    elevation = if (isDark) 10.dp else 12.dp,
                    shape = coverShape,
                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.14f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.14f),
                )
                .clip(coverShape)
                .border(0.5.dp, cs.outlineVariant.copy(alpha = if (isDark) 0.4f else 0.6f), coverShape),
        ) {
            CoverArtwork(item, Modifier.fillMaxSize(), cornerRadius = 20.dp)
            if (batchMode) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(26.dp)
                        .background(
                            if (selected) cs.primary else Color.Black.copy(alpha = 0.4f),
                            CircleShape,
                        )
                        .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        MochiLucideIcon("check", tint = Color.White, size = 14.dp, optical = false)
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 2.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.name,
                    style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lastPlayed.isNotBlank()) {
                    Text(
                        lastPlayed,
                        style = MochiTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!batchMode) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    MochiLucideIcon(
                        "ellipsis",
                        tint = cs.onSurfaceVariant.copy(alpha = 0.75f),
                        size = 16.dp,
                        contentDescription = "设置",
                        optical = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddShelfSlotCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val dashColor = cs.onSurfaceVariant.copy(alpha = if (cs.isDark) 0.28f else 0.22f)
    val shape = MochiRoundedRectangle(20.dp)
    Box(
        modifier = modifier
            .aspectRatio(0.72f)
            .clip(shape)
            .background(cs.surface.copy(alpha = if (cs.isDark) 0.35f else 0.55f), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                color = dashColor,
                cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f),
                ),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(cs.surfaceContainerHigh.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                MochiLucideIcon("plus", tint = cs.onSurfaceVariant, size = 20.dp, optical = false)
            }
            Text(
                "添加游戏",
                style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurfaceVariant,
            )
        }
    }
}
