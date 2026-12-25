package dev.ocha.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ocha.R
import dev.ocha.core.AppInfo
import dev.ocha.core.OchaAccentPreset
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.ThemeMode
import dev.ocha.core.findMirror
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.StatusPill
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetContent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

@Composable
fun SettingsScreen(
    store: OchaStore,
    toast: MochiToastState,
    onOpenBackground: () -> Unit,
    onOpenCover: () -> Unit,
    onOpenPreset: () -> Unit,
    onShowUpdate: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme

    val themeSheet = rememberMochiSheetState()
    val mirrorSheet = rememberMochiSheetState()
    val aboutSheet = rememberMochiSheetState()
    var showDevConfirm by remember { mutableStateOf(false) }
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
            selected == null && best != null -> "自动 · ${best.latencyMs} ms"
            selected == null -> "自动"
            else -> {
                val st = store.updates.mirrorStatuses.firstOrNull { it.id == selected.id }
                if (st != null) "${selected.name} · ${st.summary}" else selected.name
            }
        }
    }

    MochiLargeTitleScaffold(
        title = "设置",
        subtitle = "偏好与外观",
        contentSpacing = 20.dp,
    ) {
        // 1. Calm Ocha Identity Banner (matches the About sheet aesthetic)
        MochiListCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { aboutSheet.show() },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ocha_app_icon),
                    contentDescription = AppInfo.appName,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(MochiRoundedRectangle(14.dp))
                        .border(0.5.dp, cs.outlineVariant, MochiRoundedRectangle(14.dp)),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        AppInfo.appName,
                        style = MochiTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface,
                    )
                    Text(
                        "v${AppInfo.displayVersion} · ${store.available.size} 个插件 · ${store.containers.size} 个容器",
                        style = MochiTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                    )
                }
                MochiLucideIcon(
                    "chevron-right",
                    tint = cs.onSurfaceVariant.copy(alpha = 0.45f),
                    size = 18.dp,
                    optical = false,
                )
            }
        }

        // 2. Bento Quick Controls (Control-Center style — no boring Apple Wi-Fi list!)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BentoToggleTile(
                    icon = "layers",
                    title = "液态玻璃",
                    value = if (store.glassEnabled) "已开启" else "纯色",
                    active = store.glassEnabled,
                    onClick = { store.haptic(view); store.setLiquidGlass(!store.glassEnabled) },
                    modifier = Modifier.weight(1f),
                )
                BentoToggleTile(
                    icon = "sun-moon",
                    title = "外观模式",
                    value = store.themeMode.label,
                    active = store.themeMode != ThemeMode.SYSTEM,
                    onClick = { store.haptic(view); themeSheet.show() },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BentoToggleTile(
                    icon = "contrast",
                    title = "边缘模糊",
                    value = if (store.blurEnabled) "已开启" else "关闭",
                    active = store.blurEnabled,
                    onClick = { store.haptic(view); store.setScrollEdgeBlur(!store.blurEnabled) },
                    modifier = Modifier.weight(1f),
                )
                BentoToggleTile(
                    icon = "moon",
                    title = "纯黑深色",
                    value = if (store.pureBlackDark) "已开启" else "深灰",
                    active = store.pureBlackDark,
                    onClick = { store.haptic(view); store.setPureBlack(!store.pureBlackDark) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 3. Dedicated calm Ocha Accent Palette strip
        MochiListCard(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "主题色调",
                        style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                        color = cs.onSurface,
                    )
                    Text(
                        store.accent.label,
                        style = MochiTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (preset in OchaAccentPreset.entries) {
                        val selected = store.accent == preset
                        val ring by animateColorAsState(
                            if (selected) preset.primary else Color.Transparent,
                            label = "swatchRing",
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                store.haptic(view)
                                store.setAccentPreset(preset)
                            },
                        ) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .border(1.75.dp, ring, CircleShape)
                                    .padding(3.5.dp)
                                    .background(preset.primary, CircleShape),
                            )
                            Text(
                                preset.label,
                                style = MochiTheme.textStyles.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 11.5.sp,
                                ),
                                color = if (selected) cs.onSurface else cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // 4. Clean Monochrome Grouped Lists (bare Outline glyphs, zero rainbow boxes)
        MochiListSection(header = "体验与内容") {
            MochiListRow(
                title = "界面背景",
                value = bgSummary,
                chevron = true,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("image") },
                onClick = onOpenBackground,
            )
            MochiListRow(
                title = "游戏封面",
                value = store.coverApi.label,
                chevron = true,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("sparkles") },
                onClick = onOpenCover,
            )
            MochiListRow(
                title = "全局预设",
                value = store.globalPreset.label,
                chevron = true,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("sliders-horizontal") },
                onClick = onOpenPreset,
            )
            MochiListRow(
                title = "触感反馈",
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("activity") },
                trailing = {
                    MochiSwitch(checked = store.haptics, onCheckedChange = { store.setHapticsEnabled(it) })
                },
            )
        }

        MochiListSection(header = "系统与更新") {
            MochiListRow(
                title = if (AppInfo.isPreview) "刷新状态" else "检查更新",
                subtitle = store.updates.error,
                value = if (checkingUpdate) null else "v${AppInfo.displayVersion}",
                loading = checkingUpdate,
                chevron = !checkingUpdate,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("arrow-up-circle") },
                onClick = {
                    if (checkingUpdate) return@MochiListRow
                    checkingUpdate = true
                    scope.launch {
                        runCatching { store.checkUpdates() }
                        checkingUpdate = false
                        if (store.updates.available) onShowUpdate()
                        else toast.show(store.updates.error ?: "已是最新版本")
                    }
                },
            )
            MochiListRow(
                title = "下载镜像",
                value = mirrorSummary,
                chevron = true,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("globe") },
                onClick = { mirrorSheet.show() },
            )
            MochiListRow(
                title = "开发者模式",
                subtitle = "允许加载未签名的本地模块",
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("terminal") },
                trailing = {
                    MochiSwitch(
                        checked = store.developerMode,
                        onCheckedChange = { next ->
                            if (next) showDevConfirm = true
                            else scope.launch { store.setDevMode(false) }
                        },
                    )
                },
            )
        }

        MochiListSection {
            MochiListRow(
                title = "关于 ${AppInfo.appName}",
                value = "v${AppInfo.displayVersion}",
                chevron = true,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("info") },
                onClick = { aboutSheet.show() },
            )
        }
    }

    // Appearance mode sheet
    MochiSheet(state = themeSheet) {
        MochiSheetHeader(title = "外观模式")
        MochiSheetContent {
            MochiListSection {
                for (mode in ThemeMode.entries) {
                    MochiListRow(
                        title = mode.label,
                        checked = store.themeMode == mode,
                        onClick = { store.setAppThemeMode(mode); themeSheet.hide() },
                    )
                }
            }
        }
    }

    // Mirror sheet
    MochiSheet(state = mirrorSheet) {
        val statuses = store.updates.mirrorStatuses
        MochiSheetHeader(
            title = "下载镜像",
            actions = {
                MochiBarButton(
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
        MochiSheetContent {
            MochiListSection {
                MochiListRow(
                    title = "自动选择",
                    subtitle = "优先使用延迟最低且可用的镜像",
                    checked = store.preferredMirror == null,
                    onClick = { store.setMirror(null); mirrorSheet.hide() },
                )
            }
            MochiListSection(header = "镜像源") {
                if (statuses.isEmpty()) {
                    for (src in dev.ocha.core.MIRROR_SOURCES) {
                        MochiListRow(
                            title = src.name,
                            checked = store.preferredMirror == src.id,
                            onClick = { store.setMirror(src.id); mirrorSheet.hide() },
                        )
                    }
                } else {
                    for (st in statuses) {
                        MochiListRow(
                            title = if (st.recommended) "${st.name} · 推荐" else st.name,
                            subtitle = st.summary,
                            checked = store.preferredMirror == st.id,
                            onClick = { store.setMirror(st.id); mirrorSheet.hide() },
                        )
                    }
                }
            }
        }
    }

    // Clean About sheet (user loved this layout!)
    MochiSheet(state = aboutSheet) {
        MochiSheetHeader(title = "关于")
        MochiSheetContent {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ocha_app_icon),
                    contentDescription = AppInfo.appName,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(MochiRoundedRectangle(20.dp))
                        .border(0.5.dp, cs.outlineVariant, MochiRoundedRectangle(20.dp)),
                )
                Text(
                    AppInfo.appName,
                    style = MochiTheme.textStyles.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    "本地游戏引擎与插件容器",
                    style = MochiTheme.textStyles.subhead,
                    color = cs.onSurfaceVariant,
                )
                StatusPill("v${AppInfo.displayVersion} (${AppInfo.appBuild})", color = cs.primary)
            }
            MochiListSection {
                MochiListRow(
                    title = "版本信息",
                    value = "点击复制",
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("version", "${AppInfo.appName} v${AppInfo.displayVersion} (${AppInfo.appBuild})"))
                        toast.show("已复制版本信息")
                    },
                )
                MochiListRow(title = "界面框架", value = "Compose · mochi-ios")
                MochiListRow(title = "渲染材质", value = "AGSL 液态玻璃")
                MochiListRow(title = "核心架构", value = "Kotlin · ARM64 JNI")
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    MochiDialog(
        visible = showDevConfirm,
        onDismissRequest = { showDevConfirm = false },
        title = "开启开发者模式？",
        message = "允许加载未签名的本地插件。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("开启", MochiDialogActionRole.Primary) {
                scope.launch { store.setDevMode(true) }
            },
        ),
    )
}

@Composable
private fun BentoToggleTile(
    icon: String,
    title: String,
    value: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    val bg by animateColorAsState(
        when {
            active && isDark -> cs.primary.copy(alpha = 0.22f)
            active -> cs.primary.copy(alpha = 0.11f)
            else -> cs.surface
        },
        label = "bentoBg",
    )
    val border by animateColorAsState(
        if (active) cs.primary.copy(alpha = 0.28f) else cs.outlineVariant,
        label = "bentoBorder",
    )
    val iconTint by animateColorAsState(
        if (active) cs.primary else cs.onSurfaceVariant,
        label = "bentoIcon",
    )
    val shape = MochiRoundedRectangle(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .border(0.6.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .background(
                        if (active) cs.primary.copy(alpha = if (isDark) 0.28f else 0.15f)
                        else cs.surfaceContainerHigh,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                MochiLucideIcon(
                    name = icon,
                    style = MochiIconStyle.Outline,
                    tint = iconTint,
                    size = 17.dp,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    title,
                    style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.Medium),
                    color = cs.onSurface,
                    maxLines = 1,
                )
                Text(
                    value,
                    style = MochiTheme.textStyles.labelSmall,
                    color = if (active) cs.primary else cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
