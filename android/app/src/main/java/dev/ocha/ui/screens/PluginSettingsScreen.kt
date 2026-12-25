package dev.ocha.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaPlugin
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.ui.components.CoverArtwork
import dev.ocha.ui.components.IosIconTile
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@Composable
fun PluginSettingsScreen(
    store: OchaStore,
    plugin: OchaPlugin,
    toast: MochiToastState,
    onBack: () -> Unit,
    onPreviewContainer: (OchaContainer) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var showUninstall by remember { mutableStateOf(false) }

    val allEngines = store.available.filter { it.kind == PluginKind.ENGINES }
    val engineIdx = allEngines.indexOfFirst { it.id == plugin.id }
    val globalSaved = store.globalPluginConfig(plugin.id)
    val enabledContainers = store.containers.filter { store.pluginEnabled(plugin.id, it.id) }
    val filteredContainers = remember(store.containers.toList(), query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) store.containers.toList()
        else store.containers.filter { it.name.lowercase().contains(q) }
    }

    MochiCompactTitleScaffold(
        title = "插件设置",
        navigationIcon = { MochiBackButton(onClick = onBack) },
    ) {
        MochiListSection {
            MochiListRow(
                title = plugin.label,
                subtitle = "${plugin.kind.label} · v${plugin.version}" +
                    (if (plugin.description.isNotBlank()) "\n${plugin.description}" else ""),
                leadingStyle = MochiListLeadingStyle.Tile,
                leadingSize = 42.dp,
                leading = {
                    IosIconTile(
                        if (plugin.kind == PluginKind.ENGINES) "cpu" else "blocks",
                        if (plugin.kind == PluginKind.ENGINES) Color(0xFF0088FF) else Color(0xFF34C759),
                        size = 42.dp,
                        glyphSize = 21.dp,
                    )
                },
            )
            if (plugin.kind == PluginKind.ENGINES && allEngines.size > 1 && engineIdx >= 0) {
                MochiListRow(
                    title = "识别顺序",
                    value = "${engineIdx + 1} / ${allEngines.size}",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            MochiIconButton(
                                onClick = {
                                    scope.launch {
                                        runCatching { store.moveEngine(plugin.id, -1) }
                                            .onFailure { toast.show(it.message ?: "调整失败") }
                                    }
                                },
                                enabled = engineIdx > 0,
                                style = MochiButtonStyle.Tonal,
                                size = 34.dp,
                            ) { MochiLucideIcon("arrow-up", size = 16.dp) }
                            MochiIconButton(
                                onClick = {
                                    scope.launch {
                                        runCatching { store.moveEngine(plugin.id, 1) }
                                            .onFailure { toast.show(it.message ?: "调整失败") }
                                    }
                                },
                                enabled = engineIdx < allEngines.lastIndex,
                                style = MochiButtonStyle.Tonal,
                                size = 34.dp,
                            ) { MochiLucideIcon("arrow-down", size = 16.dp) }
                        }
                    },
                )
            }
            if (store.developerMode && plugin.path.isNotBlank()) {
                MochiListRow(title = "模块路径", subtitle = plugin.path)
            }
        }

        if (plugin.globalConfigIds.isNotEmpty() || plugin.containerConfigIds.isNotEmpty()) {
            MochiListSection(header = "设置") {
                if (plugin.globalConfigIds.isNotEmpty()) {
                    MochiListRow(
                        title = "全局设置",
                        subtitle = "${plugin.globalConfigIds.size} 项 · 已保存 ${globalSaved.size} · 运行时编辑",
                        trailing = if (globalSaved.isNotEmpty()) {
                            {
                                MochiButton(
                                    onClick = { store.clearGlobalPluginConfig(plugin.id); toast.show("已清除全局设置") },
                                    style = MochiButtonStyle.Text,
                                    minHeight = 32.dp,
                                ) { Text("清除") }
                            }
                        } else null,
                        chevron = enabledContainers.isNotEmpty(),
                        onClick = if (enabledContainers.isNotEmpty()) {
                            { onPreviewContainer(enabledContainers.first()) }
                        } else null,
                    )
                }
                if (plugin.containerConfigIds.isNotEmpty()) {
                    MochiListRow(
                        title = "容器设置",
                        subtitle = "${plugin.containerConfigIds.size} 项 · 每个容器独立保存",
                    )
                }
            }
        }

        MochiListSection(header = "启用容器") {
            if (store.containers.size > 5) {
                MochiSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "筛选容器",
                )
            }
            if (filteredContainers.isEmpty()) {
                MochiListRow(title = "暂无容器", enabled = false)
            } else {
                for (c in filteredContainers) {
                    val isOn = store.pluginEnabled(plugin.id, c.id)
                    MochiListRow(
                        title = c.name,
                        subtitle = c.group ?: OchaStore.UNGROUPED,
                        leadingStyle = MochiListLeadingStyle.Tile,
                        leadingSize = 32.dp,
                        leading = { CoverArtwork(c, Modifier.size(32.dp), cornerRadius = 8.dp) },
                        trailing = {
                            MochiSwitch(
                                checked = isOn,
                                onCheckedChange = { store.setPluginEnabled(plugin.id, c.id, it) },
                            )
                        },
                    )
                }
            }
        }

        MochiListSection {
            MochiListButton(
                text = "卸载插件",
                destructive = true,
                centered = true,
                onClick = { showUninstall = true },
            )
        }
    }

    MochiDialog(
        visible = showUninstall,
        onDismissRequest = { showUninstall = false },
        title = "卸载 ${plugin.label}？",
        message = "保留容器和存档。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("卸载", MochiDialogActionRole.Destructive) {
                scope.launch {
                    runCatching {
                        store.uninstallPlugin(plugin.id)
                        toast.show("已卸载 ${plugin.label}")
                        onBack()
                    }.onFailure { toast.show(it.message ?: "卸载失败") }
                }
            },
        ),
    )
}
