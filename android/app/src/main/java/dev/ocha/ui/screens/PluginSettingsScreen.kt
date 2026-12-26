package dev.ocha.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ocha.core.OchaPlugin
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.ui.components.CoverArtwork
import dev.ocha.ui.components.StatusPill
import dev.ocha.ui.kit.OchaBackButton
import dev.ocha.ui.kit.OchaButton
import dev.ocha.ui.kit.OchaButtonStyle
import dev.ocha.ui.kit.OchaCompactTitleScaffold
import dev.ocha.ui.kit.OchaDialog
import dev.ocha.ui.kit.OchaDialogAction
import dev.ocha.ui.kit.OchaDialogActionRole
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaListButton
import dev.ocha.ui.kit.OchaListCard
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSearchBar
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import kotlinx.coroutines.launch

@Composable
fun PluginSettingsScreen(
    store: OchaStore,
    plugin: OchaPlugin,
    toast: OchaToastState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var showUninstall by remember { mutableStateOf(false) }

    val globalSaved = store.globalPluginConfig(plugin.id)
    val categoryLabel = remember(plugin) {
        if (plugin.kind == PluginKind.ENGINES) classifyEngine(plugin).label else plugin.kind.label
    }
    val filteredContainers = remember(store.containers.toList(), query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) store.containers.toList()
        else store.containers.filter { it.name.lowercase().contains(q) }
    }

    OchaCompactTitleScaffold(
        title = "插件详情",
        navigationIcon = { OchaBackButton(onClick = onBack) },
        contentSpacing = 22.dp,
    ) {
        // Unboxed editorial plugin header directly on the canvas
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val badgeShape = OchaRoundedRectangle(15.dp)
                val accent = if (plugin.kind == PluginKind.ENGINES) cs.primary else cs.green
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(badgeShape)
                        .background(accent.copy(alpha = if (cs.isDark) 0.22f else 0.12f), badgeShape),
                    contentAlignment = Alignment.Center,
                ) {
                    OchaIcon(
                        if (plugin.kind == PluginKind.ENGINES) "cpu" else "blocks",
                        tint = accent,
                        size = 22.dp,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    OchaText(
                        plugin.label,
                        style = OchaTheme.textStyles.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface,
                    )
                    OchaText(
                        "$categoryLabel · v${plugin.version}",
                        style = OchaTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            if (plugin.description.isNotBlank()) {
                OchaText(
                    plugin.description,
                    style = OchaTheme.textStyles.subhead,
                    color = cs.onSurfaceVariant,
                )
            }
        }

        // Plugin-registered saved parameters (only shown when the plugin has actual saved values;
        // runtime UI controls registered by the plugin via ocha_ui render inside the game overlay)
        if (globalSaved.isNotEmpty()) {
            OchaListSection(header = "已保存参数") {
                OchaListRow(
                    title = "插件参数",
                    value = "${globalSaved.size} 项",
                    trailing = {
                        OchaButton(
                            onClick = {
                                store.clearGlobalPluginConfig(plugin.id)
                                toast.show("已重置插件参数")
                            },
                            style = OchaButtonStyle.Text,
                            minHeight = 32.dp,
                        ) {
                            OchaText("重置", style = OchaTheme.textStyles.footnote, color = cs.primary)
                        }
                    },
                )
            }
        }

        // Enabled containers list
        OchaListSection(header = "启用容器") {
            if (store.containers.size > 5) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    OchaSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "筛选容器",
                    )
                }
                OchaListDivider()
            }
            if (filteredContainers.isEmpty()) {
                OchaListRow(title = "暂无容器", enabled = false)
            } else {
                filteredContainers.forEachIndexed { idx, c ->
                    if (idx > 0) OchaListDivider(startIndent = 60.dp)
                    val isOn = store.pluginEnabled(plugin.id, c.id)
                    OchaListRow(
                        title = c.name,
                        subtitle = c.group ?: OchaStore.UNGROUPED,
                        leading = { CoverArtwork(c, Modifier.size(34.dp), cornerRadius = 8.dp) },
                        trailing = {
                            OchaSwitch(
                                checked = isOn,
                                onCheckedChange = { store.setPluginEnabled(plugin.id, c.id, it) },
                            )
                        },
                    )
                }
            }
        }

        OchaListSection {
            OchaListButton(
                text = "卸载插件",
                destructive = true,
                centered = true,
                onClick = { showUninstall = true },
            )
        }
    }

    OchaDialog(
        visible = showUninstall,
        onDismissRequest = { showUninstall = false },
        title = "卸载 ${plugin.label}？",
        message = "容器数据不受影响。",
        actions = listOf(
            OchaDialogAction("取消", OchaDialogActionRole.Cancel),
            OchaDialogAction("卸载", OchaDialogActionRole.Destructive) {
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
