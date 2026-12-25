package dev.ocha.ui.screens

import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.ocha.MainActivity
import dev.ocha.core.ContainerProfile
import dev.ocha.core.InputMode
import dev.ocha.core.OchaStore
import dev.ocha.core.OverlayKey
import dev.ocha.core.ScreenDirection
import dev.ocha.ui.components.OchaGlassSlider
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen interactive WYSIWYG overlay editor matching the container's real
 * orientation and exact 1:1 coordinate math from RuntimeScreen.OverlayControlsLayer.
 */
@Composable
fun ControlsEditorScreen(
    store: OchaStore,
    initialProfile: ContainerProfile,
    onDone: (ContainerProfile) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val view = LocalView.current
    val density = LocalDensity.current
    val cs = MochiTheme.colorScheme

    var workingProfile by remember { mutableStateOf(initialProfile) }
    var activeKeyId by remember { mutableStateOf<String?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var opacity by remember { mutableFloatStateOf(initialProfile.opacity) }
    var scale by remember { mutableFloatStateOf(initialProfile.buttonScale) }
    var showTuneBar by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }

    val keys: List<OverlayKey> = when (workingProfile.inputMode) {
        InputMode.LAYOUT -> workingProfile.customKeys
        else -> (workingProfile.layout ?: store.touchLayout).buttons
    }

    fun finish(save: Boolean) {
        if (exiting) return
        exiting = true
        activity?.let {
            it.inRuntimeOrientation = false
            it.restoreLauncherOrientation()
        }
        if (save) {
            onDone(workingProfile.copy(opacity = opacity, buttonScale = scale))
        } else {
            onCancel()
        }
    }

    DisposableEffect(workingProfile.direction) {
        val act = activity
        if (act != null) {
            act.inRuntimeOrientation = true
            act.window.attributes = act.window.attributes.apply {
                rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
            }
            act.requestedOrientation = when (workingProfile.direction) {
                ScreenDirection.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ScreenDirection.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                ScreenDirection.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            act?.let {
                it.inRuntimeOrientation = false
                it.restoreLauncherOrientation()
            }
        }
    }

    BackHandler { finish(save = false) }

    Box(Modifier.fillMaxSize().background(Color(0xFF101218))) {
        // Subtle alignment grid only while dragging for clean zero-clutter canvas
        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val guide = Color.White.copy(alpha = 0.08f)
                val centerGuide = Color.White.copy(alpha = 0.16f)
                val sw = 1.dp.toPx()
                for (i in 1..3) {
                    val x = size.width * (i / 4f)
                    drawLine(if (i == 2) centerGuide else guide, Offset(x, 0f), Offset(x, size.height), sw)
                    val y = size.height * (i / 4f)
                    drawLine(if (i == 2) centerGuide else guide, Offset(0f, y), Offset(size.width, y), sw)
                }
            }
        }

        // Exact 1:1 draggable button canvas
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val areaW = with(density) { maxWidth.toPx() }
            val areaH = with(density) { maxHeight.toPx() }

            for (k in keys) {
                if (k.hidden) continue
                val kwDp = (k.width * scale).dp
                val khDp = (k.height * scale).dp
                val kwPx = with(density) { kwDp.toPx() }
                val khPx = with(density) { khDp.toPx() }
                val availW = (areaW - kwPx).coerceAtLeast(1f)
                val availH = (areaH - khPx).coerceAtLeast(1f)
                val px = (availW * k.x).roundToInt()
                val py = (availH * k.y).roundToInt()
                val selected = activeKeyId == k.id
                val shape = if (k.circle) CircleShape else MochiRoundedRectangle(14.dp)

                Box(
                    modifier = Modifier
                        .offset { IntOffset(px, py) }
                        .size(kwDp, khDp)
                        .alpha(if (selected) 1f else opacity.coerceIn(0.25f, 1f))
                        .clip(shape)
                        .background(
                            if (selected) cs.primary.copy(alpha = 0.45f) else Color(0x52181B24),
                            shape,
                        )
                        .border(
                            width = if (selected) 1.5.dp else 0.75.dp,
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.36f),
                            shape = shape,
                        )
                        .pointerInput(k.id, availW, availH) {
                            detectDragGestures(
                                onDragStart = {
                                    activeKeyId = k.id
                                    isDragging = true
                                    store.haptic(view)
                                },
                                onDragEnd = {
                                    isDragging = false
                                    activeKeyId = null
                                },
                                onDragCancel = {
                                    isDragging = false
                                    activeKeyId = null
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / availW
                                    val dy = dragAmount.y / availH
                                    if (workingProfile.inputMode == InputMode.LAYOUT) {
                                        val nextKeys = workingProfile.customKeys.map { btn ->
                                            if (btn.id != k.id) btn
                                            else {
                                                var nx = (btn.x + dx).coerceIn(0f, 1f)
                                                var ny = (btn.y + dy).coerceIn(0f, 1f)
                                                if (abs(nx - 0.5f) < 0.008f) nx = 0.5f
                                                if (abs(ny - 0.5f) < 0.008f) ny = 0.5f
                                                btn.copy(x = nx, y = ny, landscape = null)
                                            }
                                        }
                                        workingProfile = workingProfile.copy(customKeys = nextKeys)
                                    } else {
                                        val curLayout = workingProfile.layout ?: store.touchLayout
                                        workingProfile = workingProfile.copy(layout = curLayout.move(k.id, dx, dy))
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (k.pad != null) {
                        Canvas(Modifier.fillMaxSize(0.56f)) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val r = min(size.width, size.height) * 0.42f
                            val sw = 2.dp.toPx()
                            val col = Color.White.copy(alpha = 0.9f)
                            drawLine(col, Offset(cx, cy - r), Offset(cx, cy + r), sw, StrokeCap.Round)
                            drawLine(col, Offset(cx - r, cy), Offset(cx + r, cy), sw, StrokeCap.Round)
                            drawCircle(col, radius = 3.dp.toPx(), center = Offset(cx, cy))
                        }
                    } else {
                        Text(
                            k.label,
                            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Top floating editor toolbar inside safe area
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .displayCutoutPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                EditorPillButton(
                    icon = "x",
                    label = "取消",
                    onClick = { finish(save = false) },
                )
                if (workingProfile.inputMode != InputMode.LAYOUT) {
                    EditorPillButton(
                        icon = "rotate-ccw",
                        label = "重置",
                        onClick = {
                            val curLayout = workingProfile.layout ?: store.touchLayout
                            workingProfile = workingProfile.copy(layout = curLayout.reset())
                            store.haptic(view)
                        },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                EditorPillButton(
                    icon = "sliders-horizontal",
                    label = if (showTuneBar) "收起" else "大小/透明",
                    onClick = { showTuneBar = !showTuneBar },
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(MochiCapsule)
                        .background(cs.primary, MochiCapsule)
                        .clickable { finish(save = true) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "完成",
                        style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }
            }
        }

        // Optional compact live tuning strip (toggleable so canvas stays uncluttered!)
        AnimatedVisibility(
            visible = showTuneBar && !isDragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .padding(top = 60.dp, start = 20.dp, end = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(MochiRoundedRectangle(16.dp))
                    .background(Color(0xCC161822), MochiRoundedRectangle(16.dp))
                    .border(0.6.dp, Color.White.copy(alpha = 0.16f), MochiRoundedRectangle(16.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("大小 ${(scale * 100).roundToInt()}%", style = MochiTheme.textStyles.labelSmall, color = Color.White.copy(0.85f))
                    Box(Modifier.width(120.dp)) {
                        OchaGlassSlider(
                            value = scale,
                            onValueChange = { scale = it },
                            valueRange = 0.65f..1.4f,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("透明 ${(opacity * 100).roundToInt()}%", style = MochiTheme.textStyles.labelSmall, color = Color.White.copy(0.85f))
                    Box(Modifier.width(120.dp)) {
                        OchaGlassSlider(
                            value = opacity,
                            onValueChange = { opacity = it },
                            valueRange = 0.25f..1f,
                        )
                    }
                }
            }
        }

        // Whisper-quiet hint text only when idle and tune bar hidden
        AnimatedVisibility(
            visible = !isDragging && !showTuneBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Text(
                "拖动任意按键调整位置",
                style = MochiTheme.textStyles.footnote,
                color = Color.White.copy(alpha = 0.34f),
            )
        }
    }
}

@Composable
private fun EditorPillButton(
    icon: String,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(MochiCapsule)
            .background(Color(0x99191C26), MochiCapsule)
            .border(0.6.dp, Color.White.copy(alpha = 0.18f), MochiCapsule)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        MochiLucideIcon(icon, style = MochiIconStyle.Outline, tint = Color.White.copy(0.92f), size = 14.dp)
        Text(
            label,
            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
            color = Color.White.copy(0.92f),
        )
    }
}
