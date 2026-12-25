package dev.ocha.ui.screens

import android.app.Activity
import android.os.Build
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ocha.core.AppInfo
import dev.ocha.core.CoverApi
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.Updates
import dev.ocha.core.parseCoverUrl
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.formatBytes
import dev.ocha.ui.components.rememberFileBitmap
import dev.ocha.ui.theme.ochaWallpaperVeilAlpha
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListSliderRow
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

private val blurPresets = listOf(
    "清晰" to 0f,
    "轻柔" to 12f,
    "朦胧" to 24f,
    "梦境" to 38f,
)

@Composable
fun BackgroundSettingsScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: MochiToastState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    // Reuse the exact same downsampled bitmap cache key as OchaWallpaperLayer (0ms instant hit!)
    val cacheDim = if (store.backgroundBlur >= 6f) 720 else 1440
    val bgBmp = rememberFileBitmap(
        path = if (store.backgroundType == OchaBackgroundType.IMAGE) store.backgroundPath else null,
        maxDimPx = cacheDim,
    )
    val hasCustom = store.backgroundPath != null
    val veilColor = if (isDark) Color(0xFF0C0D12) else Color(0xFFF4F4F7)
    val veilAlpha = ochaWallpaperVeilAlpha(store.backgroundOpacity)

    // Debounce persistence so slider drags stay silky 120fps without blocking SharedPreferences/JSON
    LaunchedEffect(store.backgroundOpacity, store.backgroundBlur) {
        if (!hasCustom) return@LaunchedEffect
        delay(220)
        store.flushPendingSave()
    }
    DisposableEffect(Unit) {
        onDispose { store.flushPendingSave() }
    }

    MochiCompactTitleScaffold(
        title = "界面背景",
        background = dev.ocha.ui.theme.ochaScaffoldBackground(),
        navigationIcon = { MochiBackButton(onClick = onBack) },
        actions = {
            if (hasCustom) {
                MochiBarButton(
                    text = "恢复默认",
                    onClick = {
                        store.setGlobalBg(null, null)
                        toast.show("已恢复默认氛围")
                    },
                    navId = "bg.reset",
                )
            }
        },
        contentSpacing = 18.dp,
    ) {
        // Live vertical phone-screen mockup showing real blur, opacity, adaptive veil, and card legibility!
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val frameShape = MochiRoundedRectangle(26.dp)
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
                // Wallpaper layer inside mini phone
                when {
                    bgBmp != null -> {
                        Image(
                            bitmap = bgBmp,
                            contentDescription = "背景预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && store.backgroundBlur > 0.5f) {
                                        Modifier.blur((store.backgroundBlur * 0.45f).dp)
                                    } else Modifier,
                                ),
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
                            MochiLucideIcon("film", style = MochiIconStyle.Outline, tint = Color.White.copy(0.85f), size = 34.dp)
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

                // Mini mock app UI resting on top to test readability honestly
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "容器",
                        style = MochiTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        color = cs.onSurface,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(2) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(0.72f)
                                    .clip(MochiRoundedRectangle(10.dp))
                                    .background(cs.surface.copy(alpha = if (hasCustom) 0.72f else 0.92f))
                                    .border(0.5.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.65f), MochiRoundedRectangle(10.dp)),
                            )
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .clip(MochiRoundedRectangle(8.dp))
                            .background(cs.surface.copy(alpha = if (hasCustom) 0.66f else 0.88f)),
                    )
                    Spacer(Modifier.weight(1f))
                    // Mini bottom liquid-glass capsule pill
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .fillMaxWidth(0.88f)
                            .height(24.dp)
                            .clip(MochiCapsule)
                            .background(cs.surface.copy(alpha = if (isDark) 0.72f else 0.82f))
                            .border(0.5.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.7f), MochiCapsule)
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

        MochiListSection {
            MochiListRow(
                title = if (hasCustom) "更换背景素材" else "导入图片或视频",
                subtitle = when (store.backgroundType) {
                    OchaBackgroundType.IMAGE -> "已应用图片背景"
                    OchaBackgroundType.VIDEO -> "已应用动态视频"
                    null -> "支持图片或短视频"
                },
                leadingStyle = MochiListLeadingStyle.Symbol,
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
                Text(
                    "氛围预设",
                    style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                MochiListCard(Modifier.fillMaxWidth()) {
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
                                    .clip(MochiRoundedRectangle(10.dp))
                                    .background(bg, MochiRoundedRectangle(10.dp))
                                    .clickable { store.setGlobalBgBlur(value) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    style = MochiTheme.textStyles.footnote.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    color = fg,
                                )
                            }
                        }
                    }
                }
            }

            MochiListSection {
                MochiListSliderRow(
                    value = store.backgroundOpacity,
                    onValueChange = { store.setGlobalBgOpacity(it, persist = false) },
                    valueRange = 0.1f..1f,
                    title = "背景浓度",
                    valueText = "${(store.backgroundOpacity * 100).roundToInt()}%",
                )
                MochiListSliderRow(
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
    toast: MochiToastState,
    onBack: () -> Unit,
) {
    var showCustomDialog by remember { mutableStateOf(false) }
    var draftUrl by remember { mutableStateOf(store.customCoverUrl) }

    MochiCompactTitleScaffold(
        title = "游戏封面",
        background = dev.ocha.ui.theme.ochaScaffoldBackground(),
        navigationIcon = { MochiBackButton(onClick = onBack) },
    ) {
        MochiListSection(footer = "自动拉取仅请求所选地址本身，不会附加游戏 ID 或名称。") {
            for (api in CoverApi.entries) {
                MochiListRow(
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
    MochiDialog(
        visible = showCustomDialog,
        onDismissRequest = { showCustomDialog = false },
        title = "自定义封面接口",
        message = "直链返回 PNG / JPEG / WebP（≤ 8 MB），仅支持 HTTPS。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("保存", MochiDialogActionRole.Primary, enabled = urlValid) {
                store.setCoverSettings(CoverApi.CUSTOM, draftUrl.trim())
                toast.show("已保存自定义接口")
            },
        ),
        content = {
            MochiTextField(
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
    toast: MochiToastState,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val ch = updates.channel ?: return
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }

    MochiDialog(
        visible = visible,
        onDismissRequest = { if (!downloading) onDismiss() },
        title = "发现新版本 ${ch.app.version}",
        message = "当前版本 ${AppInfo.displayVersion} · ${formatBytes(ch.app.size)}",
        actions = persistentListOf(
            MochiDialogAction("稍后", MochiDialogActionRole.Cancel, enabled = !downloading),
            MochiDialogAction(
                label = if (error != null) "重试" else "下载更新",
                role = MochiDialogActionRole.Primary,
                enabled = !downloading,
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
                    if (downloading) MochiProgressBar(progress = progress)
                    error?.let {
                        Text(it, style = MochiTheme.textStyles.footnote, color = MochiTheme.colorScheme.error)
                    }
                }
            }
        } else null,
    )
}
