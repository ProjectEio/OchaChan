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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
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
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

enum class ShelfDropZone { SETTINGS, DELETE }

class ShelfDragBridge {
    var isDragging by mutableStateOf(false)
    var inGroup by mutableStateOf(false)
    var hoveredZone by mutableStateOf<ShelfDropZone?>(null)
    var pointerRootX by mutableStateOf(0f)
    val zoneBounds = mutableStateMapOf<ShelfDropZone, Rect>()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: MochiToastState,
    dragBridge: ShelfDragBridge = remember { ShelfDragBridge() },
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
    var pendingDeleteItem by remember { mutableStateOf<OchaContainer?>(null) }

    // Launcher-style drag & drop state (bottom tab bar morphs into 设置/移出/删除; 添加游戏 morphs into 新分组)
    val density = LocalDensity.current
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var draggingItem by remember { mutableStateOf<OchaContainer?>(null) }
    var dragRootPos by remember { mutableStateOf(Offset.Zero) }
    var dragGrabOffset by remember { mutableStateOf(Offset.Zero) }
    var dragCardSize by remember { mutableStateOf(IntSize.Zero) }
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

    // Smooth lift & snap-back drop physics
    val liftAnim = remember { Animatable(0f) }
    var settlingItem by remember { mutableStateOf<OchaContainer?>(null) }
    val settleX = remember { Animatable(0f) }
    val settleY = remember { Animatable(0f) }
    val settleScale = remember { Animatable(0.92f) }
    val settleSize = remember { mutableStateOf(IntSize.Zero) }
    // Smooth 0→1 anticipation ring while hovering on 「移出分组」 or a folder card
    val hoverProgress = remember { Animatable(0f) }

    LaunchedEffect(draggingItem?.id) {
        if (draggingItem != null) {
            liftAnim.snapTo(0f)
            liftAnim.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 460f))
        }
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

    fun startSnapBack(item: OchaContainer, fromX: Float, fromY: Float, size: IntSize) {
        val targetRect = cardBounds[item.id] ?: return
        val toX = targetRect.left - overlayOrigin.x
        val toY = targetRect.top - overlayOrigin.y
        settlingItem = item
        settleSize.value = size
        scope.launch {
            settleX.snapTo(fromX)
            settleY.snapTo(fromY)
            settleScale.snapTo(0.92f)
            launch { settleX.animateTo(toX, spring(dampingRatio = 0.80f, stiffness = 440f)) }
            launch { settleY.animateTo(toY, spring(dampingRatio = 0.80f, stiffness = 440f)) }
            settleScale.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 440f))
            settlingItem = null
        }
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
        dragBridge.isDragging = false
        dragBridge.zoneBounds.clear()
        draggingItem = null
    }

    DisposableEffect(Unit) {
        onDispose {
            dragBridge.isDragging = false
            dragBridge.hoveredZone = null
            dragBridge.zoneBounds.clear()
        }
    }

    fun updateHover(pos: Offset, currentDrag: OchaContainer) {
        dragBridge.pointerRootX = pos.x
        // 1. Bottom liquid-glass capsule (设置 / 删除)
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

        // 2. Folder cards (ONLY when the 分组 folder grid is actually displayed on screen!)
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
                        if (draggingItem?.id == currentDrag.id && hoveredFolderName == hitFolder) {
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

        // 3. Right-hand 「新分组」 / 「移出分组」 slot
        val slotHit = newGroupSlotBounds?.contains(pos) == true
        if (slotHit != hoveredNewGroupSlot) {
            hoveredNewGroupSlot = slotHit
            if (slotHit) {
                store.haptic(view)
                // Inside a group, hovering on 「移出分组」 pops back outside WITHOUT breaking drag!
                val curGrp = store.currentGroup
                if (curGrp != null && curGrp != OchaStore.UNGROUPED) {
                    hoverExitGroupJob?.cancel()
                    hoverExitGroupJob = scope.launch {
                        delay(420)
                        if (draggingItem?.id == currentDrag.id && hoveredNewGroupSlot) {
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

        // 4. Other poster cards (center hold = merge into group; edge = reorder)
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
                    if (draggingItem?.id == currentDrag.id && hoverCandidateId == targetId) {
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
        val item = draggingItem ?: return
        val dropStartX = dragRootPos.x - overlayOrigin.x - dragGrabOffset.x
        val dropStartY = dragRootPos.y - overlayOrigin.y - dragGrabOffset.y
        val dropSize = dragCardSize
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
                // Smooth spring snap-back into the poster's slot!
                startSnapBack(item, dropStartX, dropStartY, dropSize)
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

    // Keep hit-test bounds tidy whenever visible items or folders change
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
            MochiItem(
                label = "手动排序",
                checked = store.sort == ShelfSort.CUSTOM,
                icon = { MochiLucideIcon("grip-vertical", tint = it, size = 19.dp) },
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

                    // Wait for long press without stealing normal taps or scrolls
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
                    dragGrabOffset = downRoot - hitRect.topLeft
                    dragCardSize = IntSize(hitRect.width.toInt(), hitRect.height.toInt())
                    dragRootPos = downRoot
                    dragBridge.pointerRootX = downRoot.x
                    draggingItem = item
                    dragBridge.inGroup = store.currentGroup != null && store.currentGroup != OchaStore.UNGROUPED
                    dragBridge.isDragging = true

                    // Unbroken root-level drag tracking — survives exitGroup(), openGroup(), and reordering!
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null || !ch.pressed) {
                            ch?.consume()
                            finishDrag()
                            break
                        }
                        ch.consume()
                        dragRootPos = overlayOrigin + ch.position
                        draggingItem?.let { updateHover(dragRootPos, it) }
                    }
                }
            },
    ) {
    MochiLargeTitleScaffold(
        title = if (batchMode) "已选 ${selectedIds.size}" else title,
        subtitle = subtitleText,
        background = dev.ocha.ui.theme.ochaScaffoldBackground(),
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
                                5 -> store.setShelfSort(ShelfSort.CUSTOM)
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
                                val isFolderHovered = hoveredFolderName == grp
                                val folderScale by animateFloatAsState(
                                    if (isFolderHovered) 1.04f else 1f,
                                    animationSpec = spring(stiffness = 460f),
                                    label = "folderScale",
                                )
                                MochiListCard(
                                    modifier = Modifier
                                        .weight(1f)
                                        .onGloballyPositioned { folderBounds[grp] = it.boundsInRoot() }
                                        .graphicsLayer { scaleX = folderScale; scaleY = folderScale }
                                        .then(
                                            if (isFolderHovered) {
                                                Modifier.border(
                                                    1.5.dp,
                                                    if (cs.isDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.14f),
                                                    MochiRoundedRectangle(24.dp),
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
                            val isDragged = draggingItem?.id == item.id || settlingItem?.id == item.id
                            val isMergeTarget = hoveredMergeTargetId == item.id
                            PosterShelfCard(
                                item = item,
                                batchMode = batchMode,
                                selected = selected,
                                isDragged = isDragged,
                                isMergeTarget = isMergeTarget,
                                onBoundsChanged = { rect -> cardBounds[item.id] = rect },
                                onClick = {
                                    if (draggingItem != null) return@PosterShelfCard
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
                                    isDragMode = draggingItem != null,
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
                if (draggingItem != null && !batchMode && query.isBlank() && items.size % 2 == 0) {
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

    // Floating ghost poster card isolated in its own composable so dragRootPos only recomposes the ghost
    DragGhostOverlay(
        activeDrag = draggingItem,
        overTarget = dragBridge.hoveredZone != null || hoveredNewGroupSlot || hoveredFolderName != null,
        showMergeBadge = hoveredMergeTargetId != null,
        liftProgress = liftAnim.value,
        cardSize = dragCardSize,
        offsetProvider = {
            IntOffset(
                (dragRootPos.x - overlayOrigin.x - dragGrabOffset.x).roundToInt(),
                (dragRootPos.y - overlayOrigin.y - dragGrabOffset.y).roundToInt(),
            )
        },
    )

    // Smooth spring snap-back animation after releasing on the shelf
    val settling = settlingItem
    if (settling != null && draggingItem == null) {
        val widthDp = with(density) { settleSize.value.width.toDp().coerceAtLeast(120.dp) }
        val ghostShape = MochiRoundedRectangle(20.dp)
        Box(
            Modifier
                .zIndex(20f)
                .offset { IntOffset(settleX.value.roundToInt(), settleY.value.roundToInt()) }
                .width(widthDp)
                .graphicsLayer {
                    scaleX = settleScale.value
                    scaleY = settleScale.value
                },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .shadow(10.dp, ghostShape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f))
                    .clip(ghostShape),
            ) {
                CoverArtwork(settling, Modifier.fillMaxSize(), cornerRadius = 20.dp)
            }
        }
    }
    } // root overlay Box

    // Single-item remove confirm dialog (from drag-to-delete dock)
    pendingDeleteItem?.let { target ->
        MochiDialog(
            visible = true,
            onDismissRequest = { pendingDeleteItem = null },
            title = "移除「${target.name}」？",
            message = "同时删除存档和导入的游戏文件，此操作无法撤销。",
            actions = persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel),
                MochiDialogAction("移除", MochiDialogActionRole.Destructive) {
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
    isDragged: Boolean,
    isMergeTarget: Boolean,
    onBoundsChanged: (Rect) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    val coverShape = MochiRoundedRectangle(20.dp)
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
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (isDragged) {
            // Clean empty slot placeholder (zero overlapping double-ghost artwork!)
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
                Text(
                    item.name,
                    style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                )
                if (lastPlayed.isNotBlank()) {
                    Text(lastPlayed, style = MochiTheme.textStyles.footnote, maxLines = 1)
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
                            MochiLucideIcon("check", tint = Color.White, size = 14.dp, optical = false)
                        }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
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
    val cs = MochiTheme.colorScheme
    val hasWallpaper = dev.ocha.ui.theme.LocalHasWallpaper.current
    val shape = MochiRoundedRectangle(20.dp)
    val cardBg by animateColorAsState(
        when {
            isDragMode && hovered -> if (cs.isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.78f)
            hasWallpaper && cs.isDark -> Color(0xFF1A1C24).copy(alpha = 0.56f)
            hasWallpaper -> Color.White.copy(alpha = 0.54f)
            cs.isDark -> cs.surfaceContainerHigh.copy(alpha = 0.55f)
            else -> Color(0xFFE7E7EC).copy(alpha = 0.72f)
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
                MochiLucideIcon(
                    when {
                        !isDragMode -> "plus"
                        isRemoveFromGroup -> "folder-output"
                        else -> "folder-plus"
                    },
                    tint = iconTint,
                    size = 20.dp,
                    optical = false,
                )
            }
            Text(
                when {
                    !isDragMode -> "添加游戏"
                    isRemoveFromGroup -> "移出分组"
                    else -> "新分组"
                },
                style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = fg,
            )
        }
    }
}

@Composable
private fun DragGhostOverlay(
    activeDrag: OchaContainer?,
    overTarget: Boolean,
    showMergeBadge: Boolean,
    liftProgress: Float,
    cardSize: IntSize,
    offsetProvider: () -> IntOffset,
) {
    if (activeDrag == null) return
    val density = LocalDensity.current
    val targetScale = if (overTarget) 0.56f else (1f - 0.08f * liftProgress)
    val ghostScale by animateFloatAsState(
        targetScale,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "ghostScale",
    )
    val ghostAlpha by animateFloatAsState(
        if (overTarget) 0.72f else 0.98f,
        animationSpec = spring(stiffness = 500f),
        label = "ghostAlpha",
    )
    val ghostElevation = (6f + 16f * liftProgress).dp
    val widthDp = with(density) { cardSize.width.toDp().coerceAtLeast(120.dp) }
    val ghostShape = MochiRoundedRectangle(20.dp)
    Box(
        Modifier
            .zIndex(20f)
            .offset { offsetProvider() }
            .width(widthDp)
            .graphicsLayer {
                scaleX = ghostScale
                scaleY = ghostScale
                alpha = ghostAlpha
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .shadow(
                    ghostElevation,
                    ghostShape,
                    ambientColor = Color.Black.copy(alpha = 0.22f),
                    spotColor = Color.Black.copy(alpha = 0.22f),
                )
                .clip(ghostShape),
        ) {
            CoverArtwork(activeDrag, Modifier.fillMaxSize(), cornerRadius = 20.dp)
            if (showMergeBadge) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                        .background(Color.Black.copy(alpha = 0.62f), ui.feice.mochi.shape.MochiCapsule)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("放入分组", style = MochiTheme.textStyles.labelSmall, color = Color.White)
                }
            }
        }
    }
}
