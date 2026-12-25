package dev.ocha.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ocha.core.ContainerStorageEntry
import dev.ocha.core.ContainerStorageSnapshot
import dev.ocha.core.OchaStore
import dev.ocha.ui.components.EmptyStateCard
import dev.ocha.ui.components.formatBytes
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@Composable
fun ContainerStorageScreen(
    store: OchaStore,
    containerId: String,
    toast: MochiToastState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    var snapshot by remember { mutableStateOf<ContainerStorageSnapshot?>(null) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var showSweepConfirm by remember { mutableStateOf(false) }
    val expandedDirs = remember { mutableStateMapOf<String, Boolean>() }

    suspend fun reload() {
        snapshot = withContext(Dispatchers.IO) {
            runCatching { store.storage.inspectContainer(containerId) }.getOrNull()
        }
    }

    LaunchedEffect(containerId) { reload() }

    val snap = snapshot
    val visibleEntries = remember(snap, expandedDirs.toMap()) {
        if (snap == null) emptyList()
        else {
            val result = mutableListOf<Pair<ContainerStorageEntry, Int>>()
            val dirSet = snap.entries.filter { it.isDirectory }.map { it.path }.toSet()
            val sorted = snap.entries.sortedWith(
                compareBy({ it.path.substringBeforeLast('/', "") }, { if (it.isDirectory) 0 else 1 }, { it.path }),
            )
            for (e in sorted) {
                val depth = e.path.count { it == '/' }
                val parent = e.path.substringBeforeLast('/', "")
                var hidden = false
                var cur = parent
                while (cur.isNotEmpty()) {
                    if (expandedDirs[cur] != true) { hidden = true; break }
                    cur = cur.substringBeforeLast('/', "")
                }
                if (!hidden) result.add(e to depth)
            }
            result
        }
    }

    MochiCompactTitleScaffold(
        title = "存储明细",
        navigationIcon = { MochiBackButton(onClick = onBack) },
        onRefresh = { reload() },
    ) {
        if (snap == null) {
            MochiListSection {
                MochiListRow(title = "正在读取存储信息…", loading = true)
            }
        } else {
            MochiListSection {
                MochiListRow(
                    title = "${snap.files} 个文件",
                    subtitle = "${formatBytes(snap.bytes)} · ${snap.directories} 个文件夹",
                    trailing = {
                        MochiButton(
                            onClick = { showSweepConfirm = true },
                            style = MochiButtonStyle.Tonal,
                            colors = ui.feice.mochi.basic.MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(content = cs.error),
                            minHeight = 32.dp,
                        ) { Text("清空游戏文件") }
                    },
                )
            }

            if (snap.entries.isEmpty()) {
                EmptyStateCard(icon = "folder-open", title = "暂无文件")
            } else {
                MochiListSection(header = "文件树") {
                    for ((entry, depth) in visibleEntries.take(200)) {
                        val name = entry.path.substringAfterLast('/')
                        val isExpanded = expandedDirs[entry.path] == true
                        MochiListRow(
                            title = name,
                            subtitle = if (entry.isDirectory) "文件夹" else formatBytes(entry.bytes),
                            leading = {
                                MochiLucideIcon(
                                    if (entry.isDirectory) (if (isExpanded) "folder-open" else "folder") else "file",
                                    tint = if (entry.isDirectory) cs.primary else cs.onSurfaceVariant,
                                    size = 20.dp,
                                    modifier = Modifier.padding(start = (depth * 12).dp),
                                )
                            },
                            trailing = {
                                MochiIconButton(
                                    onClick = { deleteTarget = entry.path },
                                    style = MochiButtonStyle.Text,
                                    size = 32.dp,
                                ) {
                                    MochiLucideIcon("trash-2", tint = cs.error, size = 16.dp, contentDescription = "删除")
                                }
                            },
                            onClick = if (entry.isDirectory) {
                                { expandedDirs[entry.path] = !isExpanded }
                            } else null,
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { path ->
        MochiDialog(
            visible = true,
            onDismissRequest = { deleteTarget = null },
            title = "删除「${path.substringAfterLast('/')}」？",
            message = "删除后无法恢复。",
            actions = persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel),
                MochiDialogAction("删除", MochiDialogActionRole.Destructive) {
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { store.storage.deleteContainerEntry(containerId, path) }
                            reload()
                            toast.show("已删除")
                        }.onFailure { toast.show(it.message ?: "删除失败") }
                        deleteTarget = null
                    }
                },
            ),
        )
    }

    MochiDialog(
        visible = showSweepConfirm,
        onDismissRequest = { showSweepConfirm = false },
        title = "清空游戏文件？",
        message = "将删除容器下的 data 目录。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("清空", MochiDialogActionRole.Destructive) {
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { store.storage.deleteContainerEntry(containerId, "data") }
                        reload()
                        toast.show("已清空游戏文件")
                    }.onFailure { toast.show(it.message ?: "清空失败") }
                }
            },
        ),
    )
}
