package dev.ocha.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ocha.core.CoverArt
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
import dev.ocha.ui.kit.OchaBackButton
import dev.ocha.ui.kit.OchaBarButton
import dev.ocha.ui.kit.OchaBarGroup
import dev.ocha.ui.kit.OchaBarGroupDropdownItem
import dev.ocha.ui.kit.OchaBarGroupItem
import dev.ocha.ui.kit.OchaButton
import dev.ocha.ui.kit.OchaButtonStyle
import dev.ocha.ui.kit.OchaChip
import dev.ocha.ui.kit.OchaDialog
import dev.ocha.ui.kit.OchaDialogAction
import dev.ocha.ui.kit.OchaDialogActionRole
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaIconButton
import dev.ocha.ui.kit.OchaLargeTitleScaffold
import dev.ocha.ui.kit.OchaListCard
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaMenuItem
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSearchBar
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaSheet
import dev.ocha.ui.kit.OchaSheetContent
import dev.ocha.ui.kit.OchaSheetHeader
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTextField
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.rememberOchaSheetState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class ShelfDropZone { SETTINGS, DELETE }

class ShelfDragBridge {
    var isDragging by mutableStateOf(false)
    var inGroup by mutableStateOf(false)
    var hoveredZone by mutableStateOf<ShelfDropZone?>(null)
    var pointerRootX by mutableStateOf(0f)
    val zoneBounds = mutableStateMapOf<ShelfDropZone, Rect>()

    var draggingItem by mutableStateOf<OchaContainer?>(null)
    var dragRootPos by mutableStateOf(Offset.Zero)
    var dragGrabOffset by mutableStateOf(Offset.Zero)
    var dragCardSize by mutableStateOf(IntSize.Zero)
    var overTarget by mutableStateOf(false)
    var showMergeBadge by mutableStateOf(false)
    var settlingItem by mutableStateOf<OchaContainer?>(null)
    var settleFromRoot by mutableStateOf(Offset.Zero)
    var settleToRoot by mutableStateOf(Offset.Zero)
    var settleCardSize by mutableStateOf(IntSize.Zero)
    var settleToken by mutableStateOf(0)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: OchaToastState,
    dragBridge: ShelfDragBridge = remember { ShelfDragBridge() },
    onImport: () -> Unit,
    onOpen: (OchaContainer) -> Unit,
    onOpenSettings: (OchaContainer) -> Unit,
    onOpenWorkshop: () -> Unit = {},
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme

    var query by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var batchMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    val groupSheet = rememberOchaSheetState()
    var moveMode by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var deleteGroupTarget by remember { mutableStateOf<String?>(null) }
    var pendingDeleteItem by remember { mutableStateOf<OchaContainer?>(null) }

    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val cardBounds = remember { mutableStateMapOf<String, Rect>() }
    val folderBounds = remember { mutableStateMapOf<String, Rect>() }
    var newGroupSlotBounds by remember { mutableStateOf<Rect?>(null) }
    var hoveredNewGroupSlot by remember { mutableStateOf(false) }
    var hoveredFolderName by remember { mutableStateOf<String?>(null) }
    var hoverExitGroupJob by remember { mutableStateOf<Job?>(null) }
    var hoverEnterFolderJob by remember { mutableStateOf<Job?>(null) }
    var hoveredMergeTargetId by remember { mutableStateOf<String?>(null) }
    var hoverMergeJob by remember { mutableStateOf<Job?>(null) }
    var hoverCandidateId by remember { mutableStateOf<String?>(null) }
    var lastReorderAt by remember { mutableStateOf(0L) }

    val hoverProgress = remember { Animatable(0f) }

    LaunchedEffect(dragBridge.hoveredZone, hoveredNewGroupSlot, hoveredFolderName, hoveredMergeTargetId) {
        dragBridge.overTarget = dragBridge.hoveredZone != null || hoveredNewGroupSlot || hoveredFolderName != null
        dragBridge.showMergeBadge = hoveredMergeTargetId != null
    }

    LaunchedEffect(hoveredNewGroupSlot, hoveredFolderName, store.currentGroup) {
        val activeSlotHover = hoveredNewGroupSlot && store.currentGroup != null && store.currentGroup != OchaStore.UNGROUPED
        val activeFolderHover = hoveredFolderName != null && hoveredFolderName != OchaStore.UNGROUPED && store.currentGroup == null
        if (activeSlotHover || activeFolderHover) {
            hoverProgress.snapTo(0f)
            hoverProgress.animateTo(1f, tween(durationMillis = 420, easing = LinearEasing))
        } else {
            hoverProgress.snapTo(0f)
        }
    }

    fun startSnapBack(item: OchaContainer, fromRoot: Offset, size: IntSize) {
        val targetRect = cardBounds[item.id] ?: return
        dragBridge.settleFromRoot = fromRoot
        dragBridge.settleToRoot = targetRect.topLeft
        dragBridge.settleCardSize = size
        dragBridge.settlingItem = item
        dragBridge.settleToken++
    }

    fun cancelDrag() {
        hoverMergeJob?.cancel(); hoverMergeJob = null
        hoverExitGroupJob?.cancel(); hoverExitGroupJob = null
        hoverEnterFolderJob?.cancel(); hoverEnterFolderJob = null
        hoverCandidateId = null
        hoveredMergeTargetId = null
        hoveredNewGroupSlot = false
        hoveredFolderName = null
        dragBridge.hoveredZone = null
        dragBridge.overTarget = false
        dragBridge.showMergeBadge = false
        dragBridge.isDragging = false
        dragBridge.zoneBounds.clear()
        dragBridge.draggingItem = null
    }

    DisposableEffect(Unit) {
        onDispose {
            cancelDrag()
            dragBridge.settlingItem = null
        }
    }

    fun updateHover(pos: Offset, currentDrag: OchaContainer) {
        dragBridge.pointerRootX = pos.x
        val nextZone = dragBridge.zoneBounds.entries.firstOrNull { it.value.contains(pos) }?.key
        if (nextZone != dragBridge.hoveredZone) {
            dragBridge.hoveredZone = nextZone
            if (nextZone != null) store.haptic(view)
        }
        if (nextZone != null) {
            hoveredNewGroupSlot = false
            hoveredFolderName = null
            hoverExitGroupJob?.cancel(); hoverExitGroupJob = null
            hoverEnterFolderJob?.cancel(); hoverEnterFolderJob = null
            hoverMergeJob?.cancel(); hoverMergeJob = null
            hoverCandidateId = null
            hoveredMergeTargetId = null
            return
        }

        val foldersVisible = store.currentGroup == null && store.section == OchaStore.FOLDERS &&
            (store.containers.size > 1 || store.groups.isNotEmpty())
        if (foldersVisible) {
            val hitFolder = folderBounds.entries.firstOrNull { it.value.contains(pos) }?.key
            if (hitFolder != hoveredFolderName) {
                hoveredFolderName = hitFolder
                hoverEnterFolderJob?.cancel(); hoverEnterFolderJob = null
                if (hitFolder != null && hitFolder != OchaStore.UNGROUPED) {
                    store.haptic(view)
                    hoverEnterFolderJob = scope.launch {
                        delay(420)
                        if (dragBridge.draggingItem?.id == currentDrag.id && hoveredFolderName == hitFolder) {
                            store.haptic(view, strong = true)
                            store.moveContainersToGroup(setOf(currentDrag.id), hitFolder)
                            folderBounds.clear()
                            cardBounds.clear()
                            newGroupSlotBounds = null
                            hoveredFolderName = null
                            store.openGroup(hitFolder)
                            dragBridge.inGroup = true
                        }
                    }
                }
            }
            return
        }

        val slotHit = newGroupSlotBounds?.contains(pos) == true
        if (slotHit != hoveredNewGroupSlot) {
            hoveredNewGroupSlot = slotHit
            if (slotHit) {
                store.haptic(view)
                val curGrp = store.currentGroup
                if (curGrp != null && curGrp != OchaStore.UNGROUPED) {
                    hoverExitGroupJob?.cancel()
                    hoverExitGroupJob = scope.launch {
                        delay(420)
                        if (dragBridge.draggingItem?.id == currentDrag.id && hoveredNewGroupSlot) {
                            store.haptic(view, strong = true)
                            cardBounds.clear()
                            folderBounds.clear()
                            newGroupSlotBounds = null
                            hoveredNewGroupSlot = false
                            store.moveContainersToGroup(setOf(currentDrag.id), null)
                            store.exitGroup()
                            dragBridge.inGroup = false
                            toast.show("已移出，松手放置")
                        }
                    }
                }
            } else {
                hoverExitGroupJob?.cancel()
                hoverExitGroupJob = null
            }
        }
        if (slotHit) {
            hoverMergeJob?.cancel(); hoverMergeJob = null
            hoverCandidateId = null
            hoveredMergeTargetId = null
            return
        }

        val hit = cardBounds.entries.firstOrNull { (id, rect) -> id != currentDrag.id && rect.contains(pos) }
        if (hit == null) {
            hoverMergeJob?.cancel(); hoverMergeJob = null
            hoverCandidateId = null
            hoveredMergeTargetId = null
            return
        }
        val (targetId, rect) = hit
        val relX = (pos.x - rect.left) / rect.width.coerceAtLeast(1f)
        val relY = (pos.y - rect.top) / rect.height.coerceAtLeast(1f)
        val inCenter = relX in 0.24f..0.76f && relY in 0.22f..0.78f && store.currentGroup == null
        if (inCenter) {
            if (hoverCandidateId != targetId) {
                hoverMergeJob?.cancel()
                hoverCandidateId = targetId
                hoveredMergeTargetId = null
                hoverMergeJob = scope.launch {
                    delay(420)
                    if (dragBridge.draggingItem?.id == currentDrag.id && hoverCandidateId == targetId) {
                        hoveredMergeTargetId = targetId
                        store.haptic(view, strong = true)
                    }
                }
            }
        } else {
            hoverMergeJob?.cancel(); hoverMergeJob = null
            hoverCandidateId = null
            hoveredMergeTargetId = null
            val now = System.currentTimeMillis()
            if (now - lastReorderAt > 180L) {
                lastReorderAt = now
                store.reorderContainer(currentDrag.id, targetId)
                store.haptic(view)
            }
        }
    }

    fun finishDrag() {
        val item = dragBridge.draggingItem ?: return
        val dropFromRoot = dragBridge.dragRootPos - dragBridge.dragGrabOffset
        val dropSize = dragBridge.dragCardSize
        val zone = dragBridge.hoveredZone
        val dropNewGroup = hoveredNewGroupSlot
        val dropFolder = hoveredFolderName
        val mergeId = hoveredMergeTargetId
        cancelDrag()
        when {
            zone == ShelfDropZone.SETTINGS -> {
                store.haptic(view)
                onOpenSettings(item)
            }
            zone == ShelfDropZone.DELETE -> {
                store.haptic(view, strong = true)
                pendingDeleteItem = item
            }
            dropFolder != null -> {
                val target = if (dropFolder == OchaStore.UNGROUPED) null else dropFolder
                store.moveContainersToGroup(setOf(item.id), target)
                toast.show(if (target == null) "已移出分组" else "已移至「$target」")
            }
            dropNewGroup -> {
                if (store.currentGroup != null && store.currentGroup != OchaStore.UNGROUPED) {
                    store.moveContainersToGroup(setOf(item.id), null)
                    store.exitGroup()
                    toast.show("已移出分组")
                } else {
                    val created = store.createGroupWith(setOf(item.id))
                    toast.show("已创建「$created」")
                    renameTarget = created
                }
            }
            mergeId != null -> {
                val target = store.containers.firstOrNull { it.id == mergeId }
                if (target != null) {
                    val grp = target.group
                    if (grp != null) {
                        store.moveContainersToGroup(setOf(item.id), grp)
                        toast.show("已加入「$grp」")
                    } else {
                        val created = store.createGroupWith(setOf(target.id, item.id))
                        toast.show("已创建「$created」")
                        renameTarget = created
                    }
                }
            }
            else -> {
                startSnapBack(item, dropFromRoot, dropSize)
            }
        }
    }

    val inGroup = store.currentGroup != null
    val title = store.currentGroup ?: "容器"
    val items = remember(store.containers.toList(), store.currentGroup, store.sort, query) {
        store.sortedContainers(
            filterGroup = if (query.isNotBlank()) null else store.currentGroup,
            query = query,
        )
    }
    val subtitleText = when {
        batchMode -> null
        inGroup -> "${items.size} 部"
        else -> null
    }
    val hasContainers = store.containers.isNotEmpty()
    val showSearch = !batchMode && store.containers.size > 1
    val showControls = hasContainers && query.isBlank() && !inGroup && !batchMode &&
        (store.containers.size > 1 || store.groups.isNotEmpty())
    val showFolders = showControls && store.section == OchaStore.FOLDERS

    LaunchedEffect(items, showFolders) {
        if (showFolders) {
            cardBounds.clear()
        } else {
            val activeIds = items.mapTo(HashSet(items.size)) { it.id }
            cardBounds.keys.retainAll(activeIds)
            folderBounds.clear()
        }
    }

    val moreMenuItems = remember(store.sort) {
        listOf(
            OchaMenuItem("管理分组", icon = { OchaIcon("folder", tint = it, size = 18.dp) }),
            OchaMenuItem("批量管理", icon = { OchaIcon("check-square", tint = it, size = 18.dp) }),
            OchaMenuItem(
                label = "最近打开",
                divider = true,
                checked = store.sort == ShelfSort.RECENT,
                icon = { OchaIcon("clock", tint = it, size = 18.dp) },
            ),
            OchaMenuItem(
                label = "最近添加",
                checked = store.sort == ShelfSort.ADDED,
                icon = { OchaIcon("calendar-plus", tint = it, size = 18.dp) },
            ),
            OchaMenuItem(
                label = "按名称",
                checked = store.sort == ShelfSort.NAME,
                icon = { OchaIcon("arrow-down-a-z", tint = it, size = 18.dp) },
            ),
            OchaMenuItem(
                label = "手动排序",
                checked = store.sort == ShelfSort.CUSTOM,
                icon = { OchaIcon("grip-vertical", tint = it, size = 18.dp) },
            ),
        )
    }

    val latestItems by rememberUpdatedState(items)
    val latestDragAllowed by rememberUpdatedState(!batchMode && !showFolders && !store.listMode && !menuExpanded)

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOrigin = it.positionInRoot() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!latestDragAllowed) return@awaitEachGesture
                    val downRoot = overlayOrigin + down.position
                    val hitEntry = cardBounds.entries.firstOrNull { it.value.contains(downRoot) } ?: return@awaitEachGesture
                    val hitId = hitEntry.key
                    val hitRect = hitEntry.value
                    val slop = viewConfiguration.touchSlop
                    val timeoutMs = viewConfiguration.longPressTimeoutMillis

                    val aborted = withTimeoutOrNull(timeoutMs) {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                            if (!ch.pressed) return@withTimeoutOrNull true
                            if ((ch.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                        }
                        @Suppress("UNREACHABLE_CODE")
                        true
                    }
                    if (aborted == true) return@awaitEachGesture

                    val item = latestItems.firstOrNull { it.id == hitId } ?: return@awaitEachGesture
                    store.haptic(view, strong = true)
                    dragBridge.settlingItem = null
                    dragBridge.dragGrabOffset = downRoot - hitRect.topLeft
                    dragBridge.dragCardSize = IntSize(hitRect.width.toInt(), hitRect.height.toInt())
                    dragBridge.dragRootPos = downRoot
                    dragBridge.pointerRootX = downRoot.x
                    dragBridge.draggingItem = item
                    dragBridge.inGroup = store.currentGroup != null && store.currentGroup != OchaStore.UNGROUPED
                    dragBridge.isDragging = true

                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null || !ch.pressed) {
                            ch?.consume()
                            finishDrag()
                            break
                        }
                        ch.consume()
                        val nextRoot = overlayOrigin + ch.position
                        dragBridge.dragRootPos = nextRoot
                        dragBridge.draggingItem?.let { updateHover(nextRoot, it) }
                    }
                }
            },
    ) {
        OchaLargeTitleScaffold(
            title = if (batchMode) "已选 ${selectedIds.size}" else title,
            subtitle = subtitleText,
            navigationIcon = when {
                batchMode -> {
                    {
                        OchaBarButton(
                            text = if (selectedIds.size == items.size && items.isNotEmpty()) "取消全选" else "全选",
                            onClick = {
                                if (selectedIds.size == items.size && items.isNotEmpty()) selectedIds.clear()
                                else { selectedIds.clear(); selectedIds.addAll(items.map { it.id }) }
                            },
                        )
                    }
                }
                inGroup -> {
                    { OchaBackButton(onClick = { store.exitGroup() }) }
                }
                else -> null
            },
            actions = {
                if (batchMode) {
                    OchaBarButton(
                        text = "完成",
                        onClick = { batchMode = false; selectedIds.clear() },
                    )
                } else {
                    OchaBarGroup {
                        OchaBarGroupItem(onClick = { store.haptic(view); onImport() }) {
                            OchaIcon("plus", tint = cs.onSurface, size = 21.dp, contentDescription = "导入容器")
                        }
                        OchaBarGroupDropdownItem(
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
                                    5 -> store.setShelfSort(ShelfSort.CUSTOM)
                                }
                            },
                        ) {
                            OchaIcon("ellipsis", tint = cs.onSurface, size = 21.dp, contentDescription = "更多")
                        }
                    }
                }
            },
            searchBar = if (showSearch) {
                {
                    OchaSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索容器",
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
                    OchaSegmentedControl(
                        selectedIndex = if (store.section == OchaStore.ALL) 0 else 1,
                        onSelect = { idx ->
                            store.haptic(view)
                            store.selectSection(if (idx == 0) OchaStore.ALL else OchaStore.FOLDERS)
                        },
                        items = listOf(OchaStore.ALL, OchaStore.FOLDERS),
                        modifier = Modifier.weight(1f),
                    )
                    OchaIconButton(
                        onClick = { store.haptic(view); store.setIsListMode(!store.listMode) },
                        style = OchaButtonStyle.Tonal,
                        size = 38.dp,
                    ) {
                        OchaIcon(
                            if (store.listMode) "layout-grid" else "list",
                            tint = cs.onSurface,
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
                    OchaChip(
                        label = "移至分组",
                        selected = false,
                        enabled = selectedIds.isNotEmpty(),
                        onClick = { moveMode = true; groupSheet.show() },
                    )
                    if (selectedIds.size == 1) {
                        OchaChip(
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
                                                store.updateContainer(item.copy(chosenCover = CoverArt.manual(path)))
                                                toast.show("已更换封面")
                                            }
                                        }.onFailure { toast.show(it.message ?: "更换封面失败") }
                                    }
                                }
                            },
                        )
                    }
                    OchaChip(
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
                                    val isFolderHovered = hoveredFolderName == grp
                                    val folderScale by animateFloatAsState(
                                        if (isFolderHovered) 1.04f else 1f,
                                        animationSpec = spring(stiffness = 460f),
                                        label = "folderScale",
                                    )
                                    OchaListCard(
                                        modifier = Modifier
                                            .weight(1f)
                                            .onGloballyPositioned { folderBounds[grp] = it.boundsInRoot() }
                                            .graphicsLayer { scaleX = folderScale; scaleY = folderScale }
                                            .then(
                                                if (isFolderHovered) {
                                                    Modifier.border(
                                                        1.5.dp,
                                                        if (cs.isDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.14f),
                                                        OchaRoundedRectangle(22.dp),
                                                    )
                                                } else Modifier,
                                            )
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
                                                    OchaText(
                                                        grp,
                                                        style = OchaTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    OchaText(
                                                        "共 ${grpItems.size} 个",
                                                        style = OchaTheme.textStyles.footnote,
                                                        color = cs.onSurfaceVariant,
                                                    )
                                                }
                                                if (grp != OchaStore.UNGROUPED) {
                                                    OchaIcon("chevron-right", tint = cs.onSurfaceVariant, size = 18.dp)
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
                    title = if (query.isNotBlank()) "无匹配结果" else "暂无容器",
                    actionLabel = if (query.isNotBlank()) "清除搜索" else "导入容器",
                    onAction = { if (query.isNotBlank()) query = "" else onImport() },
                    secondaryLabel = if (query.isBlank() && !inGroup) "前往工坊" else null,
                    onSecondary = if (query.isBlank() && !inGroup) onOpenWorkshop else null,
                    illustration = if (query.isBlank()) {
                        { LibraryEmptyIllustration(accent = store.accent.primary) }
                    } else null,
                )
            } else if (store.listMode) {
                OchaListSection {
                    items.forEachIndexed { idx, item ->
                        if (idx > 0) OchaListDivider(startIndent = 72.dp)
                        val selected = item.id in selectedIds
                        OchaListRow(
                            title = item.name,
                            subtitle = formatRelativeTime(item.lastOpened).takeIf { it.isNotBlank() },
                            checked = batchMode && selected,
                            chevron = !batchMode,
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
                                val isDragged = dragBridge.draggingItem?.id == item.id || dragBridge.settlingItem?.id == item.id
                                val isMergeTarget = hoveredMergeTargetId == item.id
                                PosterShelfCard(
                                    item = item,
                                    batchMode = batchMode,
                                    selected = selected,
                                    isDragged = isDragged,
                                    isMergeTarget = isMergeTarget,
                                    onBoundsChanged = { rect -> cardBounds[item.id] = rect },
                                    onClick = {
                                        if (dragBridge.draggingItem != null) return@PosterShelfCard
                                        store.haptic(view)
                                        if (batchMode) {
                                            if (selected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                        } else onOpen(item)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) {
                                if (!batchMode && query.isBlank()) {
                                    AddShelfSlotCard(
                                        isDragMode = dragBridge.draggingItem != null,
                                        isRemoveFromGroup = inGroup && store.currentGroup != OchaStore.UNGROUPED,
                                        hovered = hoveredNewGroupSlot,
                                        hoverProgress = if (hoveredNewGroupSlot) hoverProgress.value else 0f,
                                        onBoundsChanged = { newGroupSlotBounds = it },
                                        onClick = { store.haptic(view); onImport() },
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (dragBridge.draggingItem != null && !batchMode && query.isBlank() && items.size % 2 == 0) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            AddShelfSlotCard(
                                isDragMode = true,
                                isRemoveFromGroup = inGroup && store.currentGroup != OchaStore.UNGROUPED,
                                hovered = hoveredNewGroupSlot,
                                hoverProgress = if (hoveredNewGroupSlot) hoverProgress.value else 0f,
                                onBoundsChanged = { newGroupSlotBounds = it },
                                onClick = {},
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    pendingDeleteItem?.let { target ->
        OchaDialog(
            visible = true,
            onDismissRequest = { pendingDeleteItem = null },
            title = "移除「${target.name}」？",
            message = "将一并删除容器文件，无法恢复。",
            actions = listOf(
                OchaDialogAction("取消", OchaDialogActionRole.Cancel),
                OchaDialogAction("移除", OchaDialogActionRole.Destructive) {
                    val id = target.id
                    pendingDeleteItem = null
                    scope.launch {
                        store.removeContainers(setOf(id))
                        toast.show("已移除")
                    }
                },
            ),
        )
    }

    OchaDialog(
        visible = showRemoveConfirm,
        onDismissRequest = { showRemoveConfirm = false },
        title = "移除 ${selectedIds.size} 个容器？",
        message = "同时删除存档和导入的游戏文件，此操作无法撤销。",
        actions = listOf(
            OchaDialogAction("取消", OchaDialogActionRole.Cancel),
            OchaDialogAction("移除", OchaDialogActionRole.Destructive) {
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

    OchaSheet(state = groupSheet) {
        var newGroupName by remember { mutableStateOf("") }
        OchaSheetHeader(
            title = if (moveMode) "移至分组" else "管理分组",
        )
        OchaSheetContent {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OchaTextField(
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

            OchaListSection {
                if (moveMode) {
                    OchaListRow(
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
                store.groups.forEachIndexed { idx, grp ->
                    if (moveMode || idx > 0) OchaListDivider()
                    val count = store.containers.count { it.group == grp }
                    OchaListRow(
                        title = grp,
                        value = "$count 个",
                        chevron = moveMode,
                        trailing = if (!moveMode) {
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OchaButton(
                                        onClick = { renameTarget = grp },
                                        style = OchaButtonStyle.Text,
                                        minHeight = 32.dp,
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                    ) { OchaText("重命名", style = OchaTheme.textStyles.footnote, color = cs.primary) }
                                    OchaButton(
                                        onClick = { deleteGroupTarget = grp },
                                        style = OchaButtonStyle.Text,
                                        minHeight = 32.dp,
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                    ) { OchaText("删除", style = OchaTheme.textStyles.footnote, color = cs.error) }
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
                    OchaListRow(title = "暂无分组", enabled = false)
                }
            }
        }
    }

    renameTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target) }
        OchaDialog(
            visible = true,
            onDismissRequest = { renameTarget = null },
            title = "重命名分组",
            actions = listOf(
                OchaDialogAction("取消", OchaDialogActionRole.Cancel),
                OchaDialogAction("保存", OchaDialogActionRole.Primary, enabled = text.isNotBlank()) {
                    if (store.renameGroup(target, text)) toast.show("已重命名") else toast.show("名称无效或已存在")
                    renameTarget = null
                },
            ),
            content = {
                OchaTextField(
                    value = text,
                    onValueChange = { if (it.length <= 16) text = it },
                    placeholder = "分组名称",
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    }

    deleteGroupTarget?.let { target ->
        OchaDialog(
            visible = true,
            onDismissRequest = { deleteGroupTarget = null },
            title = "删除「$target」？",
            message = "组内容器将移至未分组。",
            actions = listOf(
                OchaDialogAction("取消", OchaDialogActionRole.Cancel),
                OchaDialogAction("删除", OchaDialogActionRole.Destructive) {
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
    isDragged: Boolean,
    isMergeTarget: Boolean,
    onBoundsChanged: (Rect) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val coverShape = OchaRoundedRectangle(20.dp)
    val lastPlayed = formatRelativeTime(item.lastOpened)
    val targetScale by animateFloatAsState(
        if (isMergeTarget) 1.045f else 1f,
        animationSpec = spring(stiffness = 460f),
        label = "mergeScale",
    )

    Column(
        modifier = modifier
            .onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
            .graphicsLayer {
                scaleX = targetScale
                scaleY = targetScale
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (isDragged) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(coverShape)
                    .background(
                        if (isDark) cs.surfaceContainerHigh.copy(alpha = 0.45f)
                        else Color(0xFFE7E7EC).copy(alpha = 0.65f),
                        coverShape,
                    ),
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp).alpha(0f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                OchaText(
                    item.name,
                    style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                )
                if (lastPlayed.isNotBlank()) {
                    OchaText(lastPlayed, style = OchaTheme.textStyles.footnote, maxLines = 1)
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .shadow(
                        elevation = if (isDark) 8.dp else 6.dp,
                        shape = coverShape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.08f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.08f),
                    )
                    .clip(coverShape)
                    .then(
                        if (isMergeTarget) {
                            Modifier.border(2.dp, cs.primary, coverShape)
                        } else Modifier,
                    ),
            ) {
                CoverArtwork(item, Modifier.fillMaxSize(), cornerRadius = 20.dp)
                if (isMergeTarget) {
                    Box(Modifier.fillMaxSize().background(cs.primary.copy(alpha = 0.16f)))
                }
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
                            OchaIcon("check", tint = Color.White, size = 14.dp)
                        }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                OchaText(
                    item.name,
                    style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lastPlayed.isNotBlank()) {
                    OchaText(
                        lastPlayed,
                        style = OchaTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddShelfSlotCard(
    isDragMode: Boolean,
    isRemoveFromGroup: Boolean = false,
    hovered: Boolean,
    hoverProgress: Float = 0f,
    onBoundsChanged: (Rect) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val shape = OchaRoundedRectangle(20.dp)
    val cardBg by animateColorAsState(
        when {
            isDragMode && hovered -> if (cs.isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.80f)
            hasWallpaper && cs.isDark -> Color(0xFF1A1C24).copy(alpha = 0.48f)
            hasWallpaper -> Color.White.copy(alpha = 0.48f)
            cs.isDark -> Color.White.copy(alpha = 0.055f)
            else -> Color.Black.copy(alpha = 0.038f)
        },
        label = "slotBg",
    )
    val borderColor by animateColorAsState(
        when {
            isDragMode && hovered -> cs.primary.copy(alpha = 0.45f)
            hasWallpaper && cs.isDark -> Color.White.copy(alpha = 0.14f)
            hasWallpaper -> Color.White.copy(alpha = 0.68f)
            else -> Color.Transparent
        },
        label = "slotBorder",
    )
    val badgeBg by animateColorAsState(
        when {
            isDragMode && hovered -> if (cs.isDark) Color.White.copy(alpha = 0.24f) else Color.White
            cs.isDark -> cs.surface.copy(alpha = 0.65f)
            else -> Color.White.copy(alpha = 0.88f)
        },
        label = "slotBadge",
    )
    val fg by animateColorAsState(
        if (isDragMode && hovered) cs.onSurface else cs.onSurfaceVariant,
        label = "slotFg",
    )
    val iconTint by animateColorAsState(
        if (isDragMode && hovered) cs.primary else cs.onSurfaceVariant,
        label = "slotIcon",
    )
    val scale by animateFloatAsState(
        if (isDragMode && hovered) 1.03f else 1f,
        animationSpec = spring(stiffness = 460f),
        label = "slotScale",
    )
    Box(
        modifier = modifier
            .aspectRatio(0.72f)
            .onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(cardBg, shape)
            .border(0.75.dp, borderColor, shape)
            .clickable(enabled = !isDragMode, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(badgeBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (hoverProgress > 0.01f && isRemoveFromGroup) {
                    val ringColor = cs.primary
                    Canvas(Modifier.fillMaxSize()) {
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * hoverProgress.coerceIn(0f, 1f),
                            useCenter = false,
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
                OchaIcon(
                    when {
                        !isDragMode -> "plus"
                        isRemoveFromGroup -> "folder-output"
                        else -> "folder-plus"
                    },
                    tint = iconTint,
                    size = 20.dp,
                )
            }
            OchaText(
                when {
                    !isDragMode -> "添加容器"
                    isRemoveFromGroup -> "移出分组"
                    else -> "新分组"
                },
                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = fg,
            )
        }
    }
}
