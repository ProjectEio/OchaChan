package dev.ocha.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ocha.NativeBridge
import dev.ocha.core.OchaPlugin
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.ui.components.CoverArtwork
import dev.ocha.ui.kit.OchaBackButton
import dev.ocha.ui.kit.OchaButton
import dev.ocha.ui.kit.OchaButtonStyle
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaCompactTitleScaffold
import dev.ocha.ui.kit.OchaDialog
import dev.ocha.ui.kit.OchaDialogAction
import dev.ocha.ui.kit.OchaDialogActionRole
import dev.ocha.ui.kit.OchaGlassSliderRow
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaListButton
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSearchBar
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.ochaPressScale
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    val cachedSchema = store.pluginSchema(plugin.id)
    val globalControls = remember(cachedSchema, plugin.globalConfigIds) {
        if (plugin.globalConfigIds.isNotEmpty()) {
            cachedSchema.filter { it.id in plugin.globalConfigIds }
        } else {
            cachedSchema
        }
    }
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
                        "$categoryLabel  v${plugin.version}",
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

        // Dynamic plugin-declared configuration controls (ocha_ui + ui_global / ui_container)
        if (globalControls.isNotEmpty()) {
            OchaListSection(
                header = "全局配置",
                footer = if (plugin.containerConfigIds.isNotEmpty()) "另支持 ${plugin.containerConfigIds.size} 项容器独立配置" else null,
            ) {
                PluginConfigControlRows(
                    controls = globalControls,
                    values = globalSaved,
                    onChange = { id, value -> store.setGlobalPluginConfig(plugin.id, id, value) },
                )
                if (globalSaved.isNotEmpty()) {
                    OchaListDivider()
                    OchaListButton(
                        text = "恢复默认配置",
                        centered = true,
                        onClick = {
                            store.clearGlobalPluginConfig(plugin.id)
                            toast.show("已恢复默认配置")
                        },
                    )
                }
            }
        } else if (plugin.globalConfigIds.isNotEmpty() || plugin.containerConfigIds.isNotEmpty() || globalSaved.isNotEmpty()) {
            OchaListSection(header = "动态配置") {
                if (plugin.globalConfigIds.isNotEmpty() || globalSaved.isNotEmpty()) {
                    val count = maxOf(plugin.globalConfigIds.size, globalSaved.size)
                    OchaListRow(
                        title = "全局配置",
                        subtitle = "运行容器后自动载入可调项",
                        value = "$count 项",
                        trailing = if (globalSaved.isNotEmpty()) {
                            {
                                OchaButton(
                                    onClick = {
                                        store.clearGlobalPluginConfig(plugin.id)
                                        toast.show("已恢复默认配置")
                                    },
                                    style = OchaButtonStyle.Text,
                                    minHeight = 32.dp,
                                ) {
                                    OchaText("重置", style = OchaTheme.textStyles.footnote, color = cs.primary)
                                }
                            }
                        } else null,
                    )
                }
                if (plugin.containerConfigIds.isNotEmpty()) {
                    if (plugin.globalConfigIds.isNotEmpty() || globalSaved.isNotEmpty()) OchaListDivider()
                    OchaListRow(
                        title = "容器独立配置",
                        subtitle = "可在对应容器设置中单独调整",
                        value = "${plugin.containerConfigIds.size} 项",
                    )
                }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PluginConfigControlRows(
    controls: List<NativeBridge.PluginControl>,
    values: Map<Int, Int>,
    fallbackValues: Map<Int, Int> = emptyMap(),
    onChange: (Int, Int) -> Unit,
) {
    val cs = OchaTheme.colorScheme
    controls.forEachIndexed { idx, ctrl ->
        if (idx > 0) OchaListDivider()
        val currentVal = values[ctrl.id] ?: fallbackValues[ctrl.id] ?: ctrl.value
        when (ctrl.kind) {
            NativeBridge.ControlKind.TOGGLE -> {
                OchaListRow(
                    title = ctrl.label,
                    trailing = {
                        OchaSwitch(
                            checked = currentVal != 0,
                            onCheckedChange = { on -> onChange(ctrl.id, if (on) 1 else 0) },
                        )
                    },
                )
            }
            NativeBridge.ControlKind.SLIDER -> {
                val minF = ctrl.min.toFloat()
                val maxF = ctrl.max.coerceAtLeast(ctrl.min + 1).toFloat()
                val step = ctrl.step.coerceAtLeast(1)
                OchaGlassSliderRow(
                    title = ctrl.label,
                    valueText = currentVal.toString(),
                    value = currentVal.toFloat().coerceIn(minF, maxF),
                    valueRange = minF..maxF,
                    onValueChange = { raw ->
                        val snapped = (((raw - ctrl.min) / step).roundToInt() * step + ctrl.min)
                            .coerceIn(ctrl.min, ctrl.max)
                        if (snapped != currentVal) onChange(ctrl.id, snapped)
                    },
                )
            }
            NativeBridge.ControlKind.SELECT -> {
                if (ctrl.options.isNotEmpty()) {
                    val selected = currentVal.coerceIn(0, ctrl.options.lastIndex)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OchaText(ctrl.label, style = OchaTheme.textStyles.body, color = cs.onSurface)
                            if (ctrl.options.size > 4) {
                                OchaText(
                                    ctrl.options[selected],
                                    style = OchaTheme.textStyles.subhead,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        if (ctrl.options.size <= 4) {
                            OchaSegmentedControl(
                                selectedIndex = selected,
                                onSelect = { next -> if (next != selected) onChange(ctrl.id, next) },
                                items = ctrl.options,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ctrl.options.forEachIndexed { optIdx, optLabel ->
                                    val isSel = optIdx == selected
                                    val interaction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .height(34.dp)
                                            .ochaPressScale(interaction, pressedScale = 0.94f)
                                            .clip(OchaCapsule)
                                            .background(
                                                if (isSel) cs.primary.copy(alpha = if (cs.isDark) 0.28f else 0.14f)
                                                else if (cs.isDark) Color.White.copy(alpha = 0.08f)
                                                else Color.Black.copy(alpha = 0.05f),
                                                OchaCapsule,
                                            )
                                            .clickable(interactionSource = interaction, indication = null) {
                                                if (!isSel) onChange(ctrl.id, optIdx)
                                            }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        OchaText(
                                            text = optLabel,
                                            style = OchaTheme.textStyles.footnote.copy(
                                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = if (isSel) cs.primary else cs.onSurface,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            NativeBridge.ControlKind.BUTTON -> Unit
        }
    }
}
