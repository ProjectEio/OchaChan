package dev.ocha.ui.screens

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ocha.core.AppInfo
import dev.ocha.core.CoverApi
import dev.ocha.core.OchaAccentPreset
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.ThemeMode
import dev.ocha.core.Updates
import dev.ocha.core.parseCoverUrl
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.StatusPill
import dev.ocha.ui.components.formatBytes
import dev.ocha.ui.components.rememberBlurredFileBitmap
import dev.ocha.ui.kit.OchaBackButton
import dev.ocha.ui.kit.OchaBarButton
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaCompactTitleScaffold
import dev.ocha.ui.kit.OchaDialog
import dev.ocha.ui.kit.OchaDialogAction
import dev.ocha.ui.kit.OchaDialogActionRole
import dev.ocha.ui.kit.OchaGlassSliderRow
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaListCard
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaProgressBar
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTextField
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.ochaPressScale
import dev.ocha.ui.theme.ochaWallpaperVeilAlpha
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val blurPresets = listOf(
    "清晰" to 0f,
    "轻柔" to 12f,
    "朦胧" to 24f,
    "梦境" to 38f,
)

@Composable
fun ThemeSettingsScreen(
    store: OchaStore,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val cs = OchaTheme.colorScheme

    OchaCompactTitleScaffold(
        title = "主题色调",
        navigationIcon = { OchaBackButton(onClick = onBack) },
        contentSpacing = 26.dp,
    ) {
        // Editorial visual appearance mode selector (no fake AI demo widget!)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OchaText(
                "外观",
                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (mode in ThemeMode.entries) {
                    val selected = store.themeMode == mode
                    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .ochaPressScale(interaction, pressedScale = 0.96f)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                            ) {
                                store.haptic(view)
                                store.setAppThemeMode(mode)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        val previewShape = OchaRoundedRectangle(18.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.76f)
                                .then(
                                    if (selected) Modifier.border(2.dp, cs.primary, previewShape)
                                    else Modifier.border(0.6.dp, cs.outlineVariant, previewShape),
                                )
                                .padding(if (selected) 3.dp else 0.dp)
                                .clip(OchaRoundedRectangle(if (selected) 15.dp else 18.dp)),
                        ) {
                            when (mode) {
                                ThemeMode.LIGHT -> MiniAppearanceMockup(dark = false, accent = store.accent.primary)
                                ThemeMode.DARK -> MiniAppearanceMockup(dark = true, accent = store.accent.primary)
                                ThemeMode.SYSTEM -> {
                                    Row(Modifier.fillMaxSize()) {
                                        Box(Modifier.weight(1f).fillMaxSize()) {
                                            MiniAppearanceMockup(dark = false, accent = store.accent.primary, half = true)
                                        }
                                        Box(Modifier.weight(1f).fillMaxSize()) {
                                            MiniAppearanceMockup(dark = true, accent = store.accent.primary, half = true)
                                        }
                                    }
                                }
                            }
                        }
                        OchaText(
                            mode.label,
                            style = OchaTheme.textStyles.footnote.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (selected) cs.onSurface else cs.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Unboxed mineral accent swatches
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OchaText(
                "强调色",
                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            OchaListCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (preset in OchaAccentPreset.entries) {
                        val selected = store.accent == preset
                        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        val ringScale by animateFloatAsState(
                            if (selected) 1.08f else 1f,
                            animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                            label = "swatchScale",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .ochaPressScale(interaction, pressedScale = 0.92f)
                                .clip(OchaRoundedRectangle(14.dp))
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                ) {
                                    store.haptic(view)
                                    store.setAccentPreset(preset)
                                }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .graphicsLayer { scaleX = ringScale; scaleY = ringScale }
                                    .then(
                                        if (selected) Modifier.border(2.dp, preset.primary, CircleShape)
                                        else Modifier,
                                    )
                                    .padding(3.5.dp)
                                    .clip(CircleShape)
                                    .background(preset.primary, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    OchaIcon("check", tint = Color.White, size = 14.dp)
                                }
                            }
                            OchaText(
                                preset.label,
                                style = OchaTheme.textStyles.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) cs.onSurface else cs.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniAppearanceMockup(
    dark: Boolean,
    accent: Color,
    half: Boolean = false,
) {
    val bg = if (dark) Color(0xFF101116) else Color(0xFFF3F4F7)
    val card = if (dark) Color(0xFF1E2029) else Color.White
    val bar = if (dark) Color(0xFF2B2E3A) else Color(0xFFE6E8EE)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(horizontal = if (half) 6.dp else 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.55f)
                .height(6.dp)
                .background(if (dark) Color.White.copy(0.24f) else Color.Black.copy(0.16f), OchaCapsule),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(card, OchaRoundedRectangle(7.dp))
                .padding(6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth(0.65f)
                    .height(5.dp)
                    .background(bar, OchaCapsule),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .background(accent.copy(alpha = if (dark) 0.85f else 0.92f), OchaRoundedRectangle(6.dp)),
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .fillMaxWidth(0.75f)
                .height(8.dp)
                .background(card, OchaCapsule),
        )
    }
}

@Composable
fun BackgroundSettingsScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: OchaToastState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val bgBmp = rememberBlurredFileBitmap(
        path = if (store.backgroundType == OchaBackgroundType.IMAGE) store.backgroundPath else null,
        blurDp = store.backgroundBlur,
    )
    val hasCustom = store.backgroundPath != null
    val veilColor = if (isDark) Color(0xFF0C0D12) else Color(0xFFF4F4F7)
    val veilAlpha = ochaWallpaperVeilAlpha(store.backgroundOpacity)

    LaunchedEffect(store.backgroundOpacity, store.backgroundBlur) {
        if (!hasCustom) return@LaunchedEffect
        delay(220)
        store.flushPendingSave()
    }
    DisposableEffect(Unit) {
        onDispose { store.flushPendingSave() }
    }

    OchaCompactTitleScaffold(
        title = "界面背景",
        navigationIcon = { OchaBackButton(onClick = onBack) },
        actions = {
            if (hasCustom) {
                OchaBarButton(
                    text = "恢复默认",
                    onClick = {
                        store.setGlobalBg(null, null)
                        toast.show("已恢复默认氛围")
                    },
                )
            }
        },
        contentSpacing = 18.dp,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val frameShape = OchaRoundedRectangle(26.dp)
            Box(
                modifier = Modifier
                    .width(194.dp)
                    .aspectRatio(9f / 16f)
                    .shadow(
                        elevation = if (isDark) 18.dp else 14.dp,
                        shape = frameShape,
                        ambientColor = Color.Black.copy(0.18f),
                        spotColor = Color.Black.copy(0.18f),
                    )
                    .clip(frameShape)
                    .background(cs.background)
                    .border(0.75.dp, cs.outlineVariant, frameShape),
            ) {
                when {
                    bgBmp != null -> {
                        Image(
                            bitmap = bgBmp,
                            contentDescription = "背景预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (veilAlpha > 0.01f) {
                            Box(Modifier.fillMaxSize().background(veilColor.copy(alpha = veilAlpha)))
                        }
                    }
                    store.backgroundType == OchaBackgroundType.VIDEO -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(store.accent.primary.copy(alpha = 0.55f), store.accent.deep.copy(alpha = 0.85f)),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            OchaIcon("film", tint = Color.White.copy(0.85f), size = 34.dp)
                        }
                    }
                    else -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            store.accent.primary.copy(alpha = if (isDark) 0.28f else 0.16f),
                                            cs.background,
                                            Color(0xFFC88A92).copy(alpha = if (isDark) 0.18f else 0.10f),
                                        ),
                                    ),
                                ),
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OchaText(
                        "容器",
                        style = OchaTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        color = cs.onSurface,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(2) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(0.72f)
                                    .clip(OchaRoundedRectangle(10.dp))
                                    .background(cs.surface.copy(alpha = if (hasCustom) 0.72f else 0.92f))
                                    .border(0.5.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.65f), OchaRoundedRectangle(10.dp)),
                            )
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .clip(OchaRoundedRectangle(8.dp))
                            .background(cs.surface.copy(alpha = if (hasCustom) 0.66f else 0.88f)),
                    )
                    Spacer(Modifier.weight(1f))
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .fillMaxWidth(0.88f)
                            .height(24.dp)
                            .clip(OchaCapsule)
                            .background(cs.surface.copy(alpha = if (isDark) 0.72f else 0.82f))
                            .border(0.5.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.7f), OchaCapsule)
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(4) { i ->
                            Box(
                                Modifier
                                    .size(if (i == 0) 9.dp else 7.dp)
                                    .background(
                                        if (i == 0) store.accent.primary else cs.onSurfaceVariant.copy(0.35f),
                                        CircleShape,
                                    ),
                            )
                        }
                    }
                }
            }
        }

        OchaListSection {
            OchaListRow(
                title = if (hasCustom) "更换背景" else "选择背景",
                value = when (store.backgroundType) {
                    OchaBackgroundType.IMAGE -> "图片"
                    OchaBackgroundType.VIDEO -> "视频"
                    null -> null
                },
                leading = { OchaGlyph("image-plus") },
                chevron = true,
                onClick = {
                    pickers.pickBackground { uri ->
                        scope.launch {
                            runCatching {
                                val name = store.storage.queryDisplayName(uri)
                                val (path, type) = store.backgrounds.importFromUri(uri, name)
                                store.setGlobalBg(path, type)
                                toast.show("已应用背景")
                            }.onFailure { toast.show(it.message ?: "导入背景失败") }
                        }
                    }
                },
            )
        }

        if (hasCustom) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OchaText(
                    "氛围预设",
                    style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                OchaListCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for ((label, value) in blurPresets) {
                            val active = kotlin.math.abs(store.backgroundBlur - value) < 4f
                            val bg by animateColorAsState(
                                if (active) cs.primary.copy(alpha = if (isDark) 0.25f else 0.13f) else Color.Transparent,
                                label = "moodBg",
                            )
                            val fg by animateColorAsState(
                                if (active) cs.primary else cs.onSurfaceVariant,
                                label = "moodFg",
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(OchaRoundedRectangle(10.dp))
                                    .background(bg, OchaRoundedRectangle(10.dp))
                                    .clickable { store.setGlobalBgBlur(value) },
                                contentAlignment = Alignment.Center,
                            ) {
                                OchaText(
                                    label,
                                    style = OchaTheme.textStyles.footnote.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    color = fg,
                                )
                            }
                        }
                    }
                }
            }

            OchaListSection {
                OchaGlassSliderRow(
                    value = store.backgroundOpacity,
                    onValueChange = { store.setGlobalBgOpacity(it, persist = false) },
                    valueRange = 0.1f..1f,
                    title = "背景浓度",
                    valueText = "${(store.backgroundOpacity * 100).roundToInt()}%",
                )
                OchaListDivider()
                OchaGlassSliderRow(
                    value = store.backgroundBlur,
                    onValueChange = { store.setGlobalBgBlur(it, persist = false) },
                    valueRange = 0f..40f,
                    title = "模糊程度",
                    valueText = "${store.backgroundBlur.roundToInt()} dp",
                )
            }
        }
    }
}

@Composable
fun CoverSettingsScreen(
    store: OchaStore,
    toast: OchaToastState,
    onBack: () -> Unit,
) {
    var showCustomDialog by remember { mutableStateOf(false) }
    var draftUrl by remember { mutableStateOf(store.customCoverUrl) }

    OchaCompactTitleScaffold(
        title = "容器封面",
        navigationIcon = { OchaBackButton(onClick = onBack) },
    ) {
        OchaListSection {
            CoverApi.entries.forEachIndexed { idx, api ->
                if (idx > 0) OchaListDivider()
                OchaListRow(
                    title = api.label,
                    subtitle = if (api == CoverApi.CUSTOM && store.customCoverUrl.isNotEmpty()) store.customCoverUrl else null,
                    checked = store.coverApi == api,
                    onClick = {
                        if (api == CoverApi.CUSTOM) {
                            draftUrl = store.customCoverUrl
                            showCustomDialog = true
                        } else {
                            store.setCoverSettings(api)
                        }
                    },
                )
            }
        }
    }

    val urlValid = draftUrl.isNotBlank() && parseCoverUrl(draftUrl.trim()) != null
    OchaDialog(
        visible = showCustomDialog,
        onDismissRequest = { showCustomDialog = false },
        title = "自定义封面接口",
        message = "仅支持 HTTPS 图片直链",
        actions = listOf(
            OchaDialogAction("取消", OchaDialogActionRole.Cancel),
            OchaDialogAction("保存", OchaDialogActionRole.Primary, enabled = urlValid) {
                store.setCoverSettings(CoverApi.CUSTOM, draftUrl.trim())
                toast.show("已保存自定义接口")
            },
        ),
        content = {
            OchaTextField(
                value = draftUrl,
                onValueChange = { draftUrl = it },
                placeholder = "https://example.com/random.php",
                error = if (draftUrl.isNotEmpty() && !urlValid) "请输入有效的 HTTPS 地址" else null,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

@Composable
fun AppUpdateDialog(
    visible: Boolean,
    updates: Updates,
    activity: Activity,
    toast: OchaToastState,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val ch = updates.channel ?: return
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }

    OchaDialog(
        visible = visible,
        onDismissRequest = { if (!downloading) onDismiss() },
        title = "发现新版本 ${ch.app.version}",
        message = "当前版本 ${AppInfo.displayVersion}，安装包 ${formatBytes(ch.app.size)}",
        actions = listOf(
            OchaDialogAction("稍后", OchaDialogActionRole.Cancel, enabled = !downloading),
            OchaDialogAction(
                label = if (error != null) "重试" else "下载更新",
                role = OchaDialogActionRole.Primary,
                enabled = !downloading,
                dismissOnClick = false,
            ) {
                downloading = true
                error = null
                scope.launch {
                    runCatching {
                        val started = updates.installUpdate(activity) { progress = it }
                        if (!started) toast.show("请允许安装未知来源应用后重试")
                        else onDismiss()
                    }.onFailure { error = it.message ?: "下载失败" }
                    downloading = false
                }
            },
        ),
        content = if (downloading || error != null) {
            {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (downloading) OchaProgressBar(progress = progress)
                    error?.let {
                        OchaText(it, style = OchaTheme.textStyles.footnote, color = OchaTheme.colorScheme.error)
                    }
                }
            }
        } else null,
    )
}
