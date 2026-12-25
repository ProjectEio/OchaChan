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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ocha.R
import dev.ocha.core.AppInfo
import dev.ocha.core.OchaAccentPreset
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.ThemeMode
import dev.ocha.core.findMirror
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.OchaSwitch
import dev.ocha.ui.components.StatusPill
import dev.ocha.ui.components.rememberFileBitmap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetContent
import ui.feice.mochi.basic.MochiSheetHeader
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
    onShowUpdate: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark

    val accentSheet = rememberMochiSheetState()
    val mirrorSheet = rememberMochiSheetState()
    val aboutSheet = rememberMochiSheetState()
    var checkingUpdate by remember { mutableStateOf(false) }
    var testingMirrors by remember { mutableStateOf(false) }

    val bgThumb = rememberFileBitmap(
        path = if (store.backgroundType == OchaBackgroundType.IMAGE) store.backgroundPath else null,
        maxDimPx = 128,
    )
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
        background = dev.ocha.ui.theme.ochaScaffoldBackground(),
        contentSpacing = 20.dp,
    ) {
        // 1. Unified native MochiListCard identity banner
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
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        AppInfo.appName,
                        style = MochiTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface,
                    )
                    Text(
                        "v${AppInfo.displayVersion}",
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

        // 2. Native MochiSegmentedControl for Appearance Mode (100% unified with 工坊 & 游戏设置!)
        MochiSegmentedControl(
            selectedIndex = ThemeMode.entries.indexOf(store.themeMode).coerceAtLeast(0),
            onSelect = { idx ->
                store.haptic(view)
                store.setAppThemeMode(ThemeMode.entries[idx])
            },
            items = persistentListOf("跟随系统", "浅色", "深色"),
            modifier = Modifier.fillMaxWidth(),
        )

        // 3. Appearance Section — 100% calm, native MochiListSection rows (zero noisy color blocks)
        MochiListSection(header = "外观") {
            MochiListRow(
                title = "主题色调",
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("palette") },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .background(store.accent.primary, CircleShape),
                        )
                        Text(
                            store.accent.label,
                            style = MochiTheme.textStyles.subhead,
                            color = cs.onSurfaceVariant,
                        )
                    }
                },
                chevron = true,
                onClick = { store.haptic(view); accentSheet.show() },
            )
            MochiListRow(
                title = "界面背景",
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("image") },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val thumbShape = MochiRoundedRectangle(7.dp)
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(thumbShape)
                                .border(0.5.dp, cs.outlineVariant, thumbShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                bgThumb != null -> Image(
                                    bitmap = bgThumb,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize(),
                                )
                                store.backgroundType == OchaBackgroundType.VIDEO -> Box(
                                    Modifier
                                        .matchParentSize()
                                        .background(Brush.linearGradient(listOf(cs.primary, store.accent.deep))),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MochiLucideIcon("film", style = MochiIconStyle.Outline, tint = Color.White, size = 12.dp)
                                }
                                else -> Box(
                                    Modifier
                                        .matchParentSize()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(cs.primary.copy(alpha = 0.35f), Color(0xFFC88A92).copy(alpha = 0.25f)),
                                            ),
                                        ),
                                )
                            }
                        }
                        Text(
                            bgSummary,
                            style = MochiTheme.textStyles.subhead,
                            color = cs.onSurfaceVariant,
                        )
                    }
                },
                chevron = true,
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
        }

        // 4. Visual Effects Section — liquid-glass magnifying OchaSwitch
        MochiListSection(header = "显示") {
            MochiListRow(
                title = "液态玻璃",
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("layers") },
                trailing = {
                    OchaSwitch(
                        checked = store.glassEnabled,
                        onCheckedChange = { store.haptic(view); store.setLiquidGlass(it) },
                    )
                },
            )
            MochiListRow(
                title = "边缘模糊",
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("contrast") },
                trailing = {
                    OchaSwitch(
                        checked = store.blurEnabled,
                        onCheckedChange = { store.haptic(view); store.setScrollEdgeBlur(it) },
                    )
                },
            )
            MochiListRow(
                title = "纯黑深色",
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("moon") },
                trailing = {
                    OchaSwitch(
                        checked = store.pureBlackDark,
                        onCheckedChange = { store.haptic(view); store.setPureBlack(it) },
                    )
                },
            )
        }

        // 5. General Section
        MochiListSection(header = "通用") {
            MochiListRow(
                title = "下载镜像",
                value = mirrorSummary,
                chevron = true,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("globe") },
                onClick = { mirrorSheet.show() },
            )
            MochiListRow(
                title = if (AppInfo.isPreview) "刷新状态" else "检查更新",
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
                title = "关于 ${AppInfo.appName}",
                chevron = true,
                leadingStyle = MochiListLeadingStyle.Symbol,
                leading = { OchaGlyph("info") },
                onClick = { aboutSheet.show() },
            )
        }
    }

    // Accent color picker sheet (clean, native, zero home-screen clutter)
    MochiSheet(state = accentSheet) {
        MochiSheetHeader(title = "主题色调")
        MochiSheetContent {
            MochiListSection {
                for (preset in OchaAccentPreset.entries) {
                    MochiListRow(
                        title = preset.label,
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        leading = {
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .background(preset.primary, CircleShape)
                                    .border(
                                        0.75.dp,
                                        Color.White.copy(alpha = if (isDark) 0.25f else 0.7f),
                                        CircleShape,
                                    ),
                            )
                        },
                        checked = store.accent == preset,
                        onClick = {
                            store.haptic(view)
                            store.setAccentPreset(preset)
                            accentSheet.hide()
                        },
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

    // Clean About sheet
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
