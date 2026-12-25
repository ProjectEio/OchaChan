package dev.ocha.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.core.StorePlugin
import dev.ocha.core.searchPlugins
import dev.ocha.ui.components.EmptyStateView
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.formatSyncTime
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDownloadButton
import ui.feice.mochi.basic.MochiDownloadState
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold

@Composable
fun WorkshopScreen(
    store: OchaStore,
    toast: MochiToastState,
    active: Boolean,
) {
    val scope = rememberCoroutineScope()
    val ios = LocalIosPalette.current
    var query by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf(PluginKind.ENGINES) }
    var syncing by remember { mutableStateOf(false) }
    var syncError by remember { mutableStateOf<String?>(null) }
    val downloadStates = remember { mutableStateMapOf<String, MochiDownloadState>() }

    suspend fun sync() {
        if (syncing) return
        syncing = true
        syncError = null
        try {
            if (store.updates.channel?.current != true) store.updates.refresh()
            store.updates.refreshStore()
        } catch (e: Exception) {
            syncError = e.message ?: "无法同步工坊索引"
        } finally {
            syncing = false
        }
    }

    LaunchedEffect(active) {
        if (active && store.updates.plugins.isEmpty() && !syncing) sync()
    }

    val allListings = store.updates.plugins
    val installedMap = remember(store.available) { store.available.associateBy { it.id } }
    val engineCount = allListings.count { it.kind == PluginKind.ENGINES.id }
    val pluginCount = allListings.count { it.kind == PluginKind.PLUGINS.id }
    val upgradable = allListings.filter { listing ->
        val cur = installedMap[listing.id]
        cur != null && listing.newerThan(cur.version)
    }
    val filtered = remember(allListings, query, selectedKind) {
        val byKind = allListings.filter { it.kind == selectedKind.id }
        searchPlugins(byKind, query) { Triple(it.id, it.name, it.description) }
    }

    fun installListing(listing: StorePlugin) {
        downloadStates[listing.id] = MochiDownloadState.Waiting
        scope.launch {
            try {
                val file = store.updates.downloadPlugin(listing) { p ->
                    downloadStates[listing.id] = MochiDownloadState.Loading(p)
                }
                try {
                    withContext(Dispatchers.IO) {
                        store.storage.installPluginFile(file.absolutePath, download = listing, replaceExisting = true)
                    }
                    store.reloadPlugins()
                    downloadStates[listing.id] = MochiDownloadState.Done
                    toast.show("已安装 ${listing.name}")
                } finally {
                    file.delete()
                }
            } catch (e: Exception) {
                downloadStates.remove(listing.id)
                toast.show(e.message ?: "安装失败")
            }
        }
    }

    MochiLargeTitleScaffold(
        title = "工坊",
        subtitle = store.updates.lastSyncedAt.takeIf { it > 0L }?.let { "上次同步 ${formatSyncTime(it)}" }
            ?: if (allListings.isNotEmpty()) "${allListings.size} 个官方插件" else "在线插件索引",
        actions = {
            MochiBarIconButton(
                onClick = { scope.launch { sync() } },
                enabled = !syncing,
                navId = "workshop.refresh",
                contentKey = "refresh",
            ) {
                if (syncing) MochiActivityIndicator()
                else MochiLucideIcon("refresh-cw", size = 20.dp, contentDescription = "刷新")
            }
        },
        searchBar = if (allListings.isNotEmpty()) {
            {
                MochiSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索名称、引擎或格式",
                )
            }
        } else null,
        onRefresh = { sync() },
        contentSpacing = 18.dp,
    ) {
        if (allListings.isNotEmpty()) {
            MochiSegmentedControl(
                selectedIndex = if (selectedKind == PluginKind.ENGINES) 0 else 1,
                onSelect = { selectedKind = if (it == 0) PluginKind.ENGINES else PluginKind.PLUGINS },
                items = persistentListOf("引擎插件 $engineCount", "功能插件 $pluginCount"),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (syncing && allListings.isEmpty()) {
            MochiListSection {
                MochiListRow(title = "正在同步工坊索引…", loading = true)
            }
        } else if (syncError != null && allListings.isEmpty()) {
            EmptyStateView(
                icon = "cloud-off",
                title = "工坊暂不可用",
                subtitle = syncError,
                actionLabel = "重新连接",
                onAction = { scope.launch { sync() } },
            )
        }

        if (upgradable.isNotEmpty()) {
            OchaActionButton(
                text = "更新全部 · ${upgradable.size}",
                onClick = { upgradable.forEach { installListing(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (filtered.isNotEmpty()) {
            MochiListSection(header = if (selectedKind == PluginKind.ENGINES) "引擎插件" else "功能插件") {
                for (listing in filtered) {
                    val cur = installedMap[listing.id]
                    val hasUpdate = cur != null && listing.newerThan(cur.version)
                    val dlState = downloadStates[listing.id] ?: if (cur != null && !hasUpdate) MochiDownloadState.Done else MochiDownloadState.Idle
                    val kb = (listing.size / 1024L).coerceAtLeast(1L)
                    MochiListRow(
                        title = listing.name,
                        subtitle = "v${listing.version} · $kb KB · ${listing.description}",
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        leading = {
                            OchaGlyph(
                                icon = if (listing.kind == PluginKind.ENGINES.id) "cpu" else "blocks",
                                tint = if (listing.kind == PluginKind.ENGINES.id) store.accent.primary else ios.green,
                            )
                        },
                        trailing = {
                            MochiDownloadButton(
                                state = dlState,
                                label = if (hasUpdate) "更新" else "安装",
                                doneLabel = "已安装",
                                enabled = dlState != MochiDownloadState.Done,
                                onClick = {
                                    if (dlState == MochiDownloadState.Idle) installListing(listing)
                                },
                            )
                        },
                    )
                }
            }
        } else if (!syncing && syncError == null && allListings.isNotEmpty()) {
            EmptyStateView(
                icon = "search-x",
                title = "没有找到插件",
                subtitle = "尝试切换分类或更改关键词",
            )
        }
    }
}
