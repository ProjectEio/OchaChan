package dev.ocha.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ocha.NativeBridge
import dev.ocha.R
import dev.ocha.core.AppInfo
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.findMirror
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.StatusPill
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaIconButton
import dev.ocha.ui.kit.OchaLargeTitleScaffold
import dev.ocha.ui.kit.OchaListCard
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSheet
import dev.ocha.ui.kit.OchaSheetActionButton
import dev.ocha.ui.kit.OchaSheetContent
import dev.ocha.ui.kit.OchaSheetHeader
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.rememberOchaSheetState
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    store: OchaStore,
    toast: OchaToastState,
    onOpenTheme: () -> Unit,
    onOpenBackground: () -> Unit,
    onOpenCover: () -> Unit,
    onShowUpdate: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme

    val mirrorSheet = rememberOchaSheetState()
    val aboutSheet = rememberOchaSheetState()
    var checkingUpdate by remember { mutableStateOf(false) }
    var testingMirrors by remember { mutableStateOf(false) }

    val bgSummary = when (store.backgroundType) {
        OchaBackgroundType.IMAGE -> "自定义图片"
        OchaBackgroundType.VIDEO -> "动态视频"
        null -> "默认氛围"
    }
    val mirrorSummary = remember(store.preferredMirror, store.updates.mirrorStatuses, store.version) {
        val selected = findMirror(store.preferredMirror)
        val best = store.updates.mirrorStatuses.firstOrNull { it.recommended && it.ok }
        when {
            selected == null && best != null -> "自动 (${best.latencyMs} ms)"
            selected == null -> "自动"
            else -> {
                val st = store.updates.mirrorStatuses.firstOrNull { it.id == selected.id }
                if (st != null) "${selected.name}  ${st.summary}" else selected.name
            }
        }
    }

    OchaLargeTitleScaffold(
        title = "设置",
        contentSpacing = 22.dp,
    ) {
        // Unboxed editorial identity banner — clean icon, title, version, zero heavy wireframe card!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(OchaRoundedRectangle(18.dp))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                ) { aboutSheet.show() }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val iconShape = OchaRoundedRectangle(15.dp)
            Image(
                painter = painterResource(R.drawable.ocha_app_icon),
                contentDescription = AppInfo.appName,
                modifier = Modifier
                    .size(56.dp)
                    .shadow(
                        elevation = if (cs.isDark) 6.dp else 8.dp,
                        shape = iconShape,
                        ambientColor = Color.Black.copy(0.12f),
                        spotColor = Color.Black.copy(0.12f),
                    )
                    .clip(iconShape),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                OchaText(
                    AppInfo.appName,
                    style = OchaTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                )
                OchaText(
                    "v${AppInfo.displayVersion}  多引擎插件容器",
                    style = OchaTheme.textStyles.footnote,
                    color = cs.onSurfaceVariant,
                )
            }
            OchaIcon(
                "chevron-right",
                tint = cs.onSurfaceVariant.copy(alpha = 0.45f),
                size = 16.dp,
            )
        }

        OchaListSection(header = "外观") {
            OchaListRow(
                title = "主题色调",
                value = "${store.accent.label}  ${store.themeMode.label}",
                leading = { OchaGlyph("palette") },
                chevron = true,
                onClick = { store.haptic(view); onOpenTheme() },
            )
            OchaListDivider(startIndent = 50.dp)
            OchaListRow(
                title = "界面背景",
                value = bgSummary,
                leading = { OchaGlyph("image") },
                chevron = true,
                onClick = onOpenBackground,
            )
            OchaListDivider(startIndent = 50.dp)
            OchaListRow(
                title = "容器封面",
                value = store.coverApi.label,
                chevron = true,
                leading = { OchaGlyph("sparkles") },
                onClick = onOpenCover,
            )
        }

        OchaListSection(header = "显示") {
            OchaListRow(
                title = "液态玻璃",
                leading = { OchaGlyph("layers") },
                trailing = {
                    OchaSwitch(
                        checked = store.glassEnabled,
                        onCheckedChange = { store.haptic(view); store.setLiquidGlass(it) },
                    )
                },
            )
            OchaListDivider(startIndent = 50.dp)
            OchaListRow(
                title = "边缘模糊",
                leading = { OchaGlyph("contrast") },
                trailing = {
                    OchaSwitch(
                        checked = store.blurEnabled,
                        onCheckedChange = { store.haptic(view); store.setScrollEdgeBlur(it) },
                    )
                },
            )
            OchaListDivider(startIndent = 50.dp)
            OchaListRow(
                title = "纯黑深色",
                leading = { OchaGlyph("moon") },
                trailing = {
                    OchaSwitch(
                        checked = store.pureBlackDark,
                        onCheckedChange = { store.haptic(view); store.setPureBlack(it) },
                    )
                },
            )
        }

        // Dynamic plugin-declared global defaults (from installed plugins' ui_global + ui_schema / ocha_ui)
        val sharedGlobalConfigs = remember(store.available, store.pluginRevision) {
            data class Key(
                val id: Int,
                val kind: NativeBridge.ControlKind,
                val label: String,
                val min: Int,
                val max: Int,
                val step: Int,
                val options: List<String>,
                val slot: String,
            )
            val grouped = LinkedHashMap<Key, Pair<NativeBridge.PluginControl, MutableList<Pair<String, String>>>>()
            for (plugin in store.available) {
                if (plugin.globalConfigIds.isEmpty()) continue
                val schema = store.pluginSchema(plugin.id).filter { it.id in plugin.globalConfigIds }
                for (ctrl in schema) {
                    val key = Key(ctrl.id, ctrl.kind, ctrl.label, ctrl.min, ctrl.max, ctrl.step, ctrl.options, ctrl.slot)
                    val entry = grouped.getOrPut(key) { ctrl to mutableListOf() }
                    entry.second.add(plugin.id to plugin.label)
                }
            }
            grouped.values.map { (ctrl, owners) ->
                val displayCtrl = if (owners.size == 1) ctrl.copy(label = "${owners.first().second} ${ctrl.label}") else ctrl
                displayCtrl to owners.map { it.first }
            }
        }

        if (sharedGlobalConfigs.isNotEmpty()) {
            OchaListSection(header = "扩展默认") {
                val resolvedControls = sharedGlobalConfigs.mapIndexed { idx, (ctrl, _) ->
                    // Use synthetic sequential key if two different plugins reuse an ID with different schemas
                    ctrl.copy(id = idx + 1)
                }
                val resolvedValues = buildMap {
                    sharedGlobalConfigs.forEachIndexed { idx, (ctrl, pluginIds) ->
                        val votes = pluginIds.map { pid ->
                            store.globalPluginConfig(pid)[ctrl.id] ?: ctrl.value
                        }
                        val majority = votes.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: ctrl.value
                        put(idx + 1, majority)
                    }
                }
                PluginConfigControlRows(
                    controls = resolvedControls,
                    values = resolvedValues,
                    onChange = { syntheticId, nextVal ->
                        val (ctrl, pluginIds) = sharedGlobalConfigs.getOrNull(syntheticId - 1) ?: return@PluginConfigControlRows
                        store.setGlobalPluginConfigBatch(pluginIds, ctrl.id, nextVal)
                    },
                )
            }
        }

        OchaListSection(header = "通用") {
            OchaListRow(
                title = "下载镜像",
                value = mirrorSummary,
                chevron = true,
                leading = { OchaGlyph("globe") },
                onClick = { mirrorSheet.show() },
            )
            OchaListDivider(startIndent = 50.dp)
            OchaListRow(
                title = if (AppInfo.isPreview) "刷新状态" else "检查更新",
                value = if (checkingUpdate) null else "v${AppInfo.displayVersion}",
                loading = checkingUpdate,
                chevron = !checkingUpdate,
                leading = { OchaGlyph("arrow-up-circle") },
                onClick = {
                    if (checkingUpdate) return@OchaListRow
                    checkingUpdate = true
                    scope.launch {
                        runCatching { store.checkUpdates() }
                        checkingUpdate = false
                        if (store.updates.available) onShowUpdate()
                        else toast.show(store.updates.error ?: "已是最新版本")
                    }
                },
            )
            OchaListDivider(startIndent = 50.dp)
            OchaListRow(
                title = "关于 ${AppInfo.appName}",
                chevron = true,
                leading = { OchaGlyph("info") },
                onClick = { aboutSheet.show() },
            )
        }
    }

    OchaSheet(state = mirrorSheet) {
        val statuses = store.updates.mirrorStatuses
        OchaSheetHeader(
            title = "下载镜像",
            actions = {
                OchaSheetActionButton(
                    text = if (testingMirrors) "测速中" else "测速",
                    enabled = !testingMirrors,
                    onClick = {
                        testingMirrors = true
                        scope.launch {
                            runCatching { store.updates.testMirrors(force = true) }
                            testingMirrors = false
                        }
                    },
                )
            },
        )
        OchaSheetContent {
            OchaListSection {
                OchaListRow(
                    title = "自动选择",
                    checked = store.preferredMirror == null,
                    onClick = { store.setMirror(null); mirrorSheet.hide() },
                )
            }
            OchaListSection(header = "镜像源") {
                if (statuses.isEmpty()) {
                    dev.ocha.core.MIRROR_SOURCES.forEachIndexed { idx, src ->
                        if (idx > 0) OchaListDivider()
                        OchaListRow(
                            title = src.name,
                            checked = store.preferredMirror == src.id,
                            onClick = { store.setMirror(src.id); mirrorSheet.hide() },
                        )
                    }
                } else {
                    statuses.forEachIndexed { idx, st ->
                        if (idx > 0) OchaListDivider()
                        OchaListRow(
                            title = if (st.recommended) "${st.name} (推荐)" else st.name,
                            subtitle = st.summary,
                            checked = store.preferredMirror == st.id,
                            onClick = { store.setMirror(st.id); mirrorSheet.hide() },
                        )
                    }
                }
            }
        }
    }

    OchaSheet(state = aboutSheet) {
        OchaSheetHeader(
            title = "关于",
            actions = {
                OchaIconButton(
                    onClick = { aboutSheet.hide() },
                    size = 34.dp,
                ) {
                    OchaIcon("x", tint = cs.onSurfaceVariant, size = 18.dp, contentDescription = "关闭")
                }
            },
        )
        OchaSheetContent {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(116.dp)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        cs.primary.copy(alpha = if (cs.isDark) 0.28f else 0.16f),
                                        Color.Transparent,
                                    ),
                                ),
                                CircleShape,
                            ),
                    )
                    val iconShape = OchaRoundedRectangle(22.dp)
                    Image(
                        painter = painterResource(R.drawable.ocha_app_icon),
                        contentDescription = AppInfo.appName,
                        modifier = Modifier
                            .size(80.dp)
                            .shadow(
                                elevation = if (cs.isDark) 12.dp else 14.dp,
                                shape = iconShape,
                                ambientColor = cs.primary.copy(alpha = 0.25f),
                                spotColor = cs.primary.copy(alpha = 0.25f),
                            )
                            .clip(iconShape)
                            .border(
                                0.75.dp,
                                Color.White.copy(alpha = if (cs.isDark) 0.22f else 0.85f),
                                iconShape,
                            ),
                    )
                }
                OchaText(
                    AppInfo.appName,
                    style = OchaTheme.textStyles.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                OchaText(
                    "多引擎与插件运行容器",
                    style = OchaTheme.textStyles.subhead,
                    color = cs.onSurfaceVariant,
                )
                StatusPill("v${AppInfo.displayVersion} (${AppInfo.appBuild})", color = cs.primary)
            }
            OchaListSection {
                OchaListRow(
                    title = "版本",
                    value = "v${AppInfo.displayVersion}",
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("version", "${AppInfo.appName} v${AppInfo.displayVersion} (${AppInfo.appBuild})"))
                        toast.show("已复制版本信息")
                    },
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
