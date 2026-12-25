package dev.ocha.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ocha.core.ContainerStorageEntry
import dev.ocha.core.ContainerStorageSnapshot
import dev.ocha.core.OchaStore
import dev.ocha.ui.components.EmptyStateView
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.formatBytes
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

private enum class StorageSort(val label: String) { SIZE("按大小"), NAME("按名称") }

private data class FolderStats(val bytes: Long, val files: Int)

private data class StorageItemView(
    val entry: ContainerStorageEntry,
    val name: String,
    val parent: String,
    val bytes: Long,
    val fileCount: Int,
)

@Composable
fun ContainerStorageScreen(
    store: OchaStore,
    containerId: String,
    toast: MochiToastState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    var snapshot by remember { mutableStateOf<ContainerStorageSnapshot?>(null) }
    var currentPath by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(StorageSort.SIZE) }
    var deleteTarget by remember { mutableStateOf<StorageItemView?>(null) }

    suspend fun reload() {
        snapshot = withContext(Dispatchers.IO) {
            runCatching { store.storage.inspectContainer(containerId) }.getOrNull()
        }
    }

    LaunchedEffect(containerId) { reload() }

    BackHandler(enabled = currentPath.isNotEmpty()) {
        currentPath = currentPath.substringBeforeLast('/', "")
    }

    val snap = snapshot

    // Pre-compute accurate recursive folder sizes & file counts in O(N * depth)
    val folderStats = remember(snap) {
        val map = HashMap<String, FolderStats>()
        if (snap != null) {
            for (e in snap.entries) {
                if (e.isDirectory) {
                    map.putIfAbsent(e.path, FolderStats(0L, 0))
                    continue
                }
                var parent = e.path.substringBeforeLast('/', "")
                while (parent.isNotEmpty()) {
                    val prev = map[parent]
                    map[parent] = if (prev == null) FolderStats(e.bytes, 1)
                    else FolderStats(prev.bytes + e.bytes, prev.files + 1)
                    parent = parent.substringBeforeLast('/', "")
                }
            }
        }
        map
    }

    // Build top-level proportional breakdown bar
    val topSlices = remember(snap, folderStats) {
        if (snap == null || snap.bytes <= 0L) emptyList()
        else {
            val topLevel = snap.entries
                .filter { '/' !in it.path }
                .map { e ->
                    val sz = if (e.isDirectory) folderStats[e.path]?.bytes ?: 0L else e.bytes
                    e.path to sz
                }
                .filter { it.second > 0L }
                .sortedByDescending { it.second }
            if (topLevel.size <= 3) topLevel
            else {
                val head = topLevel.take(3)
                val rest = topLevel.drop(3).sumOf { it.second }
                if (rest > 0L) head + ("其他" to rest) else head
            }
        }
    }

    val allItemsInScope = remember(snap, currentPath, query, sort, folderStats) {
        if (snap == null) emptyList()
        else {
            val q = query.trim().lowercase()
            val raw = if (q.isNotEmpty()) {
                snap.entries.filter { it.path.substringAfterLast('/').lowercase().contains(q) }
            } else {
                snap.entries.filter { it.path.substringBeforeLast('/', "") == currentPath }
            }
            val views = raw.map { e ->
                val stats = if (e.isDirectory) folderStats[e.path] else null
                StorageItemView(
                    entry = e,
                    name = e.path.substringAfterLast('/'),
                    parent = e.path.substringBeforeLast('/', ""),
                    bytes = if (e.isDirectory) stats?.bytes ?: 0L else e.bytes,
                    fileCount = stats?.files ?: 0,
                )
            }
            when (sort) {
                StorageSort.SIZE -> views.sortedWith(compareByDescending<StorageItemView> { it.bytes }.thenBy { it.name.lowercase() })
                StorageSort.NAME -> views.sortedWith(compareBy<StorageItemView> { if (it.entry.isDirectory) 0 else 1 }.thenBy { it.name.lowercase() })
            }
        }
    }

    val scopeMaxBytes = remember(allItemsInScope) {
        allItemsInScope.maxOfOrNull { it.bytes }?.coerceAtLeast(1L) ?: 1L
    }

    val sliceColors = remember(cs.primary, isDark) {
        listOf(
            cs.primary,
            if (isDark) Color(0xFF7B9E8E) else Color(0xFF5D8A76),
            if (isDark) Color(0xFF9F8EB5) else Color(0xFF7D6C94),
            if (isDark) Color(0xFF6B6F7B) else Color(0xFFADB2BD),
        )
    }

    MochiCompactTitleScaffold(
        title = "存储文件",
        background = dev.ocha.ui.theme.ochaScaffoldBackground(),
        navigationIcon = {
            MochiBackButton(
                onClick = {
                    if (currentPath.isNotEmpty()) currentPath = currentPath.substringBeforeLast('/', "")
                    else onBack()
                },
            )
        },
        actions = {
            if (snap != null && snap.entries.isNotEmpty()) {
                MochiBarButton(
                    text = sort.label,
                    onClick = {
                        sort = if (sort == StorageSort.SIZE) StorageSort.NAME else StorageSort.SIZE
                    },
                    navId = "storage.sort",
                )
            }
        },
        searchBar = if (snap != null && snap.entries.isNotEmpty()) {
            {
                MochiSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索文件或目录",
                )
            }
        } else null,
        onRefresh = { reload() },
        contentSpacing = 16.dp,
    ) {
        if (snap == null) {
            MochiListSection {
                MochiListRow(title = "正在分析存储空间…", loading = true)
            }
        } else {
            // 1. Hero Storage Overview Card (clean total + proportional stacked bar)
            if (currentPath.isEmpty() && query.isBlank()) {
                MochiListCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                formatBytes(snap.bytes),
                                style = MochiTheme.textStyles.displaySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = cs.onSurface,
                            )
                            Text(
                                "${snap.files} 个文件 · ${snap.directories} 个文件夹",
                                style = MochiTheme.textStyles.footnote,
                                color = cs.onSurfaceVariant,
                            )
                        }

                        if (topSlices.isNotEmpty()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(MochiCapsule)
                                    .background(cs.surfaceContainerHigh),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                topSlices.forEachIndexed { idx, (_, sz) ->
                                    val frac = (sz.toFloat() / snap.bytes.coerceAtLeast(1L)).coerceAtLeast(0.02f)
                                    Box(
                                        Modifier
                                            .weight(frac)
                                            .fillMaxHeight()
                                            .background(sliceColors.getOrElse(idx) { cs.outlineVariant }),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                topSlices.forEachIndexed { idx, (label, sz) ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Box(
                                            Modifier
                                                .size(7.dp)
                                                .background(sliceColors.getOrElse(idx) { cs.outlineVariant }, CircleShape),
                                        )
                                        Text(
                                            "$label ${formatBytes(sz)}",
                                            style = MochiTheme.textStyles.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Clickable Breadcrumb Strip when browsing subdirectories
            if (currentPath.isNotEmpty() && query.isBlank()) {
                val segments = currentPath.split('/')
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BreadcrumbChip(
                        label = "根目录",
                        active = false,
                        onClick = { currentPath = "" },
                    )
                    segments.forEachIndexed { idx, seg ->
                        MochiLucideIcon(
                            "chevron-right",
                            style = MochiIconStyle.Outline,
                            tint = cs.onSurfaceVariant.copy(alpha = 0.5f),
                            size = 13.dp,
                            optical = false,
                        )
                        val isLast = idx == segments.lastIndex
                        BreadcrumbChip(
                            label = seg,
                            active = isLast,
                            onClick = {
                                if (!isLast) currentPath = segments.take(idx + 1).joinToString("/")
                            },
                        )
                    }
                }
            }

            // 3. Drill-Down File & Folder List
            AnimatedContent(
                targetState = currentPath to query.isNotBlank(),
                transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(70)) },
                label = "storageDir",
            ) { (_, searching) ->
                if (allItemsInScope.isEmpty()) {
                    EmptyStateView(
                        icon = if (searching) "search-x" else "folder-open",
                        title = if (searching) "未找到匹配项" else "此目录为空",
                        subtitle = if (searching) "换个关键词试试" else null,
                    )
                } else {
                    val displayed = allItemsInScope.take(200)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MochiListSection(
                            header = when {
                                searching -> "搜索结果 · ${allItemsInScope.size}"
                                currentPath.isEmpty() -> "内容"
                                else -> "${currentPath.substringAfterLast('/')} · ${allItemsInScope.size}"
                            },
                        ) {
                            for (item in displayed) {
                                val isDir = item.entry.isDirectory
                                val ratio = (item.bytes.toFloat() / scopeMaxBytes).coerceIn(0f, 1f)
                                val meta = buildList {
                                    add(formatBytes(item.bytes))
                                    if (isDir) add("${item.fileCount} 项")
                                    if (searching && item.parent.isNotEmpty()) add(item.parent)
                                }.joinToString(" · ")

                                MochiListRow(
                                    title = item.name,
                                    subtitle = meta,
                                    leadingStyle = MochiListLeadingStyle.Symbol,
                                    leading = {
                                        OchaGlyph(
                                            icon = if (isDir) "folder" else fileIconFor(item.name),
                                            tint = if (isDir) cs.primary else cs.onSurfaceVariant,
                                            size = 20.dp,
                                        )
                                    },
                                    trailing = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            if (item.bytes > 0L && !searching) {
                                                Box(
                                                    Modifier
                                                        .size(width = 36.dp, height = 4.dp)
                                                        .clip(MochiCapsule)
                                                        .background(cs.surfaceContainerHigh),
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxHeight()
                                                            .fillMaxWidth(ratio.coerceAtLeast(0.08f))
                                                            .background(
                                                                if (isDir) cs.primary.copy(alpha = 0.72f)
                                                                else cs.onSurfaceVariant.copy(alpha = 0.45f),
                                                                MochiCapsule,
                                                            ),
                                                    )
                                                }
                                            }
                                            MochiIconButton(
                                                onClick = { deleteTarget = item },
                                                style = MochiButtonStyle.Text,
                                                size = 32.dp,
                                            ) {
                                                MochiLucideIcon(
                                                    "trash-2",
                                                    style = MochiIconStyle.Outline,
                                                    tint = cs.error.copy(alpha = 0.85f),
                                                    size = 16.dp,
                                                    contentDescription = "删除",
                                                )
                                            }
                                        }
                                    },
                                    chevron = isDir,
                                    onClick = if (isDir) {
                                        {
                                            query = ""
                                            currentPath = item.entry.path
                                        }
                                    } else null,
                                )
                            }
                        }

                        if (allItemsInScope.size > displayed.size) {
                            Text(
                                "仅显示前 ${displayed.size} 项（共 ${allItemsInScope.size} 项），可用顶部搜索快速定位",
                                style = MochiTheme.textStyles.labelSmall,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        val detail = if (target.entry.isDirectory) {
            "包含 ${target.fileCount} 个文件，删除后将释放 ${formatBytes(target.bytes)}，无法恢复。"
        } else {
            "删除后将释放 ${formatBytes(target.bytes)}，无法恢复。"
        }
        MochiDialog(
            visible = true,
            onDismissRequest = { deleteTarget = null },
            title = "删除「${target.name}」？",
            message = detail,
            actions = persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel),
                MochiDialogAction("删除", MochiDialogActionRole.Destructive) {
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                store.storage.deleteContainerEntry(containerId, target.entry.path)
                            }
                            if (currentPath == target.entry.path || currentPath.startsWith("${target.entry.path}/")) {
                                currentPath = target.parent
                            }
                            reload()
                            toast.show("已释放 ${formatBytes(target.bytes)}")
                        }.onFailure { toast.show(it.message ?: "删除失败") }
                        deleteTarget = null
                    }
                },
            ),
        )
    }
}

@Composable
private fun BreadcrumbChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(MochiRoundedRectangle(8.dp))
            .background(
                if (active) cs.surfaceContainerHigh else Color.Transparent,
                MochiRoundedRectangle(8.dp),
            )
            .clickable(enabled = !active, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            label,
            style = MochiTheme.textStyles.footnote.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (active) cs.onSurface else cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun fileIconFor(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "png", "jpg", "jpeg", "webp", "bmp", "gif" -> "image"
        "mp3", "ogg", "wav", "flac", "m4a" -> "music"
        "mp4", "mkv", "webm", "avi", "mov" -> "film"
        "zip", "rar", "7z", "tar", "gz", "xp3", "pak" -> "archive"
        "json", "ini", "cfg", "toml", "txt", "log", "xml" -> "file-text"
        "sav", "dat", "save" -> "save"
        else -> "file"
    }
}
