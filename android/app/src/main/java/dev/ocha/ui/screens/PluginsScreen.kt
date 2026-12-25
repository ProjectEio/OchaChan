package dev.ocha.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.sp
import dev.ocha.core.OchaPlugin
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.core.searchPlugins
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.EmptyStateView
import dev.ocha.ui.components.IosIconTile
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.StatusPill
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListDisclosure
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.MochiTheme

@Composable
fun PluginsScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: MochiToastState,
    onOpenPlugin: (OchaPlugin) -> Unit,
    onOpenWorkshop: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    val ios = LocalIosPalette.current
    var query by remember { mutableStateOf("") }
    var showInstallDialog by remember { mutableStateOf(false) }
    var devPath by remember { mutableStateOf("") }
    val expanded = remember { mutableStateMapOf(PluginKind.ENGINES to false, PluginKind.PLUGINS to false) }

    val filtered = remember(store.available, query) {
        searchPlugins(store.available, query) { Triple(it.id, it.label, it.description) }
    }
    val engines = filtered.filter { it.kind == PluginKind.ENGINES }
    val features = filtered.filter { it.kind == PluginKind.PLUGINS }
    val totalEngines = store.available.count { it.kind == PluginKind.ENGINES }
    val totalFeatures = store.available.count { it.kind == PluginKind.PLUGINS }
    val total = store.available.size

    fun installFromPicker() {
        pickers.pickPlugin { uri ->
            scope.launch {
                var temp: java.io.File? = null
                try {
                    val (copied, _) = withContext(Dispatchers.IO) { store.storage.copyUriToTemp(uri) }
                    temp = copied
                    val id = withContext(Dispatchers.IO) {
                        store.storage.installPluginFile(copied.absolutePath, requireChannel = false, replaceExisting = true)
                    }
                    store.reloadPlugins()
                    toast.show("已导入 $id")
                } catch (e: Exception) {
                    toast.show(e.message ?: "安装插件失败")
                } finally {
                    temp?.parentFile?.takeIf { it.name.startsWith("ocha-picked-") }?.deleteRecursively()
                }
            }
        }
    }

    MochiLargeTitleScaffold(
        title = "插件",
        subtitle = "共 $total 个已安装",
        actions = {
            MochiBarIconButton(
                onClick = { showInstallDialog = true },
                navId = "plugins.add",
                contentKey = "plus",
            ) {
                MochiLucideIcon("plus", size = 22.dp, contentDescription = "安装插件")
            }
        },
        searchBar = if (total > 0) {
            {
                MochiSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "搜索已安装插件",
                )
            }
        } else null,
        contentSpacing = 20.dp,
    ) {
        if (total > 0 && query.isBlank()) {
            // Apple-style overview telemetry card
            MochiListCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "$total",
                                    style = MochiTheme.textStyles.displaySmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = cs.onSurface,
                                )
                                StatusPill("已验签", cs.primary)
                            }
                            Text(
                                "本地运行时模块就绪，支持完全离线使用",
                                style = MochiTheme.textStyles.footnote,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        OchaActionButton(
                            text = "工坊",
                            primary = false,
                            onClick = onOpenWorkshop,
                            minHeight = 36.dp,
                        )
                    }

                    // Stacked distribution bar
                    val engineFrac = (totalEngines.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(MochiCapsule)
                            .background(cs.tertiaryContainer),
                    ) {
                        if (engineFrac > 0f) {
                            Box(
                                Modifier
                                    .weight(engineFrac)
                                    .fillMaxHeight()
                                    .background(store.accent.primary, MochiCapsule),
                            )
                        }
                        if (totalFeatures > 0) {
                            Box(
                                Modifier
                                    .weight((1f - engineFrac).coerceAtLeast(0.02f))
                                    .fillMaxHeight()
                                    .background(ios.green, MochiCapsule),
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        LegendDot(color = store.accent.primary, label = "引擎插件 $totalEngines")
                        LegendDot(color = ios.green, label = "功能插件 $totalFeatures")
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateView(
                icon = if (query.isNotBlank()) "search-x" else "puzzle",
                title = if (query.isNotBlank()) "没有匹配的插件" else "暂无已安装插件",
                subtitle = if (query.isNotBlank()) "换个关键词试试" else "从 .ocha 插件包安装，或前往工坊下载",
                actionLabel = if (query.isNotBlank()) "清除搜索" else "前往工坊",
                onAction = { if (query.isNotBlank()) query = "" else onOpenWorkshop() },
            )
        } else {
            val searching = query.isNotBlank()
            MochiListSection(header = if (searching) "搜索结果 ${filtered.size}" else "模块分类") {
                if (engines.isNotEmpty()) {
                    MochiListDisclosure(
                        title = "引擎插件",
                        subtitle = "${engines.size} 个",
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        leading = { OchaGlyph("cpu", cs.primary) },
                        expanded = searching || expanded[PluginKind.ENGINES] == true,
                        onExpandedChange = { expanded[PluginKind.ENGINES] = it },
                    ) {
                        for (p in engines) {
                            val count = store.enabledCount(p.id)
                            MochiListRow(
                                title = p.label,
                                subtitle = if (count > 0) "已用于 $count 个容器" else p.description.ifBlank { p.id },
                                value = "v${p.version}",
                                chevron = true,
                                onClick = { onOpenPlugin(p) },
                            )
                        }
                    }
                }
                if (features.isNotEmpty()) {
                    MochiListDisclosure(
                        title = "功能插件",
                        subtitle = "${features.size} 个",
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        leading = { OchaGlyph("blocks", ios.green) },
                        expanded = searching || expanded[PluginKind.PLUGINS] == true,
                        onExpandedChange = { expanded[PluginKind.PLUGINS] = it },
                    ) {
                        for (p in features) {
                            val count = store.enabledCount(p.id)
                            MochiListRow(
                                title = p.label,
                                subtitle = if (count > 0) "已用于 $count 个容器" else p.description.ifBlank { p.id },
                                value = "v${p.version}",
                                chevron = true,
                                onClick = { onOpenPlugin(p) },
                            )
                        }
                    }
                }
            }
        }
    }

    MochiDialog(
        visible = showInstallDialog,
        onDismissRequest = { showInstallDialog = false },
        title = "安装插件",
        message = if (store.developerMode) "选择 .ocha、ZIP 或动态库文件" else "选择已签名的 .ocha 插件包",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("选择文件", MochiDialogActionRole.Primary) { installFromPicker() },
        ),
        content = if (store.developerMode) {
            {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochiTextField(
                        value = devPath,
                        onValueChange = { devPath = it },
                        placeholder = "/data/local/tmp/plugin.so",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        MochiButton(
                            onClick = {
                                val target = devPath.trim()
                                showInstallDialog = false
                                scope.launch {
                                    runCatching {
                                        val id = withContext(Dispatchers.IO) {
                                            store.storage.installDevPlugin(target, direct = true, replaceExisting = true)
                                        }
                                        store.reloadPlugins()
                                        toast.show("已导入 $id")
                                    }.onFailure { toast.show(it.message ?: "加载失败") }
                                }
                            },
                            enabled = devPath.isNotBlank(),
                            style = MochiButtonStyle.Tonal,
                            minHeight = 36.dp,
                        ) { Text("从路径加载") }
                    }
                }
            }
        } else null,
    )
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(
            label,
            style = MochiTheme.textStyles.footnote.copy(fontSize = 12.5.sp),
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
    }
}
