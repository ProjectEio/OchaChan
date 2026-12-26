package dev.ocha.ui.screens

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import dev.ocha.NativeBridge
import dev.ocha.core.InputSpec
import dev.ocha.core.OverlayKey
import dev.ocha.core.PadDirection
import dev.ocha.core.TouchPreset
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaGlassSlider
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTextField
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.ochaPressScale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

internal const val CODE_MOUSE_LEFT = "MouseLeft"
internal const val CODE_MOUSE_RIGHT = "MouseRight"
internal const val CODE_MOUSE_MIDDLE = "MouseMiddle"

internal data class KeyOption(val code: String, val label: String)

internal object InputCatalog {
    val mouseKeys = listOf(
        KeyOption(CODE_MOUSE_LEFT, "左键"),
        KeyOption(CODE_MOUSE_MIDDLE, "中键"),
        KeyOption(CODE_MOUSE_RIGHT, "右键"),
    )

    val gamepadKeys = listOf(
        KeyOption("GamepadA", "A"),
        KeyOption("GamepadB", "B"),
        KeyOption("GamepadX", "X"),
        KeyOption("GamepadY", "Y"),
        KeyOption("GamepadL1", "L1"),
        KeyOption("GamepadR1", "R1"),
        KeyOption("GamepadL2", "L2"),
        KeyOption("GamepadR2", "R2"),
        KeyOption("GamepadL3", "L3"),
        KeyOption("GamepadR3", "R3"),
        KeyOption("GamepadStart", "Start"),
        KeyOption("GamepadSelect", "Select"),
        KeyOption("GamepadUp", "十字上"),
        KeyOption("GamepadDown", "十字下"),
        KeyOption("GamepadLeft", "十字左"),
        KeyOption("GamepadRight", "十字右"),
    )

    val keyboardKeys = listOf(
        KeyOption("Enter", "Enter"),
        KeyOption("Space", "Space"),
        KeyOption("Escape", "Esc"),
        KeyOption("Tab", "Tab"),
        KeyOption("ControlLeft", "Ctrl"),
        KeyOption("ShiftLeft", "Shift"),
        KeyOption("AltLeft", "Alt"),
        KeyOption("Backspace", "退格"),
        KeyOption("Delete", "Del"),
        KeyOption("ArrowUp", "↑"),
        KeyOption("ArrowDown", "↓"),
        KeyOption("ArrowLeft", "←"),
        KeyOption("ArrowRight", "→"),
        KeyOption("PageUp", "PgUp"),
        KeyOption("PageDown", "PgDn"),
        KeyOption("KeyW", "W"),
        KeyOption("KeyA", "A"),
        KeyOption("KeyS", "S"),
        KeyOption("KeyD", "D"),
        KeyOption("KeyZ", "Z"),
        KeyOption("KeyX", "X"),
        KeyOption("KeyC", "C"),
        KeyOption("KeyE", "E"),
        KeyOption("KeyQ", "Q"),
        KeyOption("KeyR", "R"),
        KeyOption("KeyF", "F"),
        KeyOption("KeyH", "H"),
        KeyOption("KeyL", "L"),
        KeyOption("KeyM", "M"),
        KeyOption("F1", "F1"),
        KeyOption("F2", "F2"),
        KeyOption("F5", "F5"),
        KeyOption("F9", "F9"),
        KeyOption("F10", "F10"),
        KeyOption("Digit1", "1"),
        KeyOption("Digit2", "2"),
        KeyOption("Digit3", "3"),
        KeyOption("Digit4", "4"),
    )

    private val labelMap: Map<String, String> = (mouseKeys + gamepadKeys + keyboardKeys)
        .associate { it.code to it.label }

    fun displayLabel(code: String, actions: Map<String, NativeBridge.PluginAction> = emptyMap()): String {
        actions[code]?.let { return it.label }
        labelMap[code]?.let { return it }
        return code
            .removePrefix("Key")
            .removePrefix("Digit")
            .removePrefix("Gamepad")
            .ifEmpty { code }
    }

    fun fullGamepadPreset(): List<OverlayKey> = listOf(
        OverlayKey.stick("stick_left", "gamepad", "摇杆", 0.06f, 0.72f, 126f),
        OverlayKey.round("gp_y", listOf("GamepadY"), "Y", 0.84f, 0.50f, 48f),
        OverlayKey.round("gp_x", listOf("GamepadX"), "X", 0.76f, 0.66f, 48f),
        OverlayKey.round("gp_b", listOf("GamepadB"), "B", 0.92f, 0.66f, 48f),
        OverlayKey.round("gp_a", listOf("GamepadA"), "A", 0.84f, 0.82f, 54f),
        OverlayKey.bar("gp_l1", listOf("GamepadL1"), "L1", 0.05f, 0.14f, 62f),
        OverlayKey.bar("gp_l2", listOf("GamepadL2"), "L2", 0.16f, 0.14f, 62f),
        OverlayKey.bar("gp_r2", listOf("GamepadR2"), "R2", 0.84f, 0.14f, 62f),
        OverlayKey.bar("gp_r1", listOf("GamepadR1"), "R1", 0.95f, 0.14f, 62f),
        OverlayKey.bar("gp_sel", listOf("GamepadSelect"), "Select", 0.42f, 0.90f, 66f),
        OverlayKey.bar("gp_sta", listOf("GamepadStart"), "Start", 0.58f, 0.90f, 66f),
    )

    fun desktopMousePreset(): List<OverlayKey> = listOf(
        OverlayKey.stick("stick_wasd", "wasd", "WASD", 0.06f, 0.72f, 124f),
        OverlayKey.bar("m_left", listOf(CODE_MOUSE_LEFT), "左键", 0.76f, 0.84f, 66f),
        OverlayKey.bar("m_mid", listOf(CODE_MOUSE_MIDDLE), "中键", 0.86f, 0.84f, 56f),
        OverlayKey.bar("m_right", listOf(CODE_MOUSE_RIGHT), "右键", 0.95f, 0.84f, 66f),
        OverlayKey.bar("k_shift", listOf("ShiftLeft"), "Shift", 0.76f, 0.66f, 64f),
        OverlayKey.bar("k_ctrl", listOf("ControlLeft"), "Ctrl", 0.86f, 0.66f, 58f),
        OverlayKey.bar("k_space", listOf("Space"), "Space", 0.95f, 0.66f, 68f),
        OverlayKey.bar("k_esc", listOf("Escape"), "Esc", 0.06f, 0.14f, 58f),
    )
}

internal fun androidKeyCodeToOchaCode(keyCode: Int): String? = when (keyCode) {
    KeyEvent.KEYCODE_BUTTON_A -> "GamepadA"
    KeyEvent.KEYCODE_BUTTON_B -> "GamepadB"
    KeyEvent.KEYCODE_BUTTON_X -> "GamepadX"
    KeyEvent.KEYCODE_BUTTON_Y -> "GamepadY"
    KeyEvent.KEYCODE_BUTTON_L1 -> "GamepadL1"
    KeyEvent.KEYCODE_BUTTON_R1 -> "GamepadR1"
    KeyEvent.KEYCODE_BUTTON_L2 -> "GamepadL2"
    KeyEvent.KEYCODE_BUTTON_R2 -> "GamepadR2"
    KeyEvent.KEYCODE_BUTTON_THUMBL -> "GamepadL3"
    KeyEvent.KEYCODE_BUTTON_THUMBR -> "GamepadR3"
    KeyEvent.KEYCODE_BUTTON_START -> "GamepadStart"
    KeyEvent.KEYCODE_BUTTON_SELECT -> "GamepadSelect"
    KeyEvent.KEYCODE_DPAD_UP -> "ArrowUp"
    KeyEvent.KEYCODE_DPAD_DOWN -> "ArrowDown"
    KeyEvent.KEYCODE_DPAD_LEFT -> "ArrowLeft"
    KeyEvent.KEYCODE_DPAD_RIGHT -> "ArrowRight"
    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "Enter"
    KeyEvent.KEYCODE_SPACE -> "Space"
    KeyEvent.KEYCODE_ESCAPE -> "Escape"
    KeyEvent.KEYCODE_TAB -> "Tab"
    KeyEvent.KEYCODE_DEL -> "Backspace"
    KeyEvent.KEYCODE_FORWARD_DEL -> "Delete"
    KeyEvent.KEYCODE_CTRL_LEFT -> "ControlLeft"
    KeyEvent.KEYCODE_CTRL_RIGHT -> "ControlRight"
    KeyEvent.KEYCODE_SHIFT_LEFT -> "ShiftLeft"
    KeyEvent.KEYCODE_SHIFT_RIGHT -> "ShiftRight"
    KeyEvent.KEYCODE_ALT_LEFT -> "AltLeft"
    KeyEvent.KEYCODE_ALT_RIGHT -> "AltRight"
    KeyEvent.KEYCODE_PAGE_UP -> "PageUp"
    KeyEvent.KEYCODE_PAGE_DOWN -> "PageDown"
    KeyEvent.KEYCODE_F1 -> "F1"
    KeyEvent.KEYCODE_F2 -> "F2"
    KeyEvent.KEYCODE_F3 -> "F3"
    KeyEvent.KEYCODE_F4 -> "F4"
    KeyEvent.KEYCODE_F5 -> "F5"
    KeyEvent.KEYCODE_F6 -> "F6"
    KeyEvent.KEYCODE_F7 -> "F7"
    KeyEvent.KEYCODE_F8 -> "F8"
    KeyEvent.KEYCODE_F9 -> "F9"
    KeyEvent.KEYCODE_F10 -> "F10"
    KeyEvent.KEYCODE_F11 -> "F11"
    KeyEvent.KEYCODE_F12 -> "F12"
    in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> "Key${('A' + (keyCode - KeyEvent.KEYCODE_A))}"
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "Digit${keyCode - KeyEvent.KEYCODE_0}"
    else -> null
}

private fun Modifier.runtimeGlassSurface(
    backdrop: Backdrop,
    glassOn: Boolean,
    shape: Shape,
    tint: Color = Color(0x78161820),
): Modifier = if (glassOn) {
    this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(16f.dp.toPx())
            lens(14f.dp.toPx(), 20f.dp.toPx(), depthEffect = true)
        },
        highlight = { Highlight.Default },
        shadow = { Shadow(radius = 20.dp, color = Color.Black.copy(alpha = 0.36f)) },
        innerShadow = { InnerShadow(radius = 4.dp, alpha = 0.26f) },
        onDrawSurface = { drawRect(tint) },
    )
} else {
    this
        .shadow(16.dp, shape, ambientColor = Color.Black.copy(0.45f), spotColor = Color.Black.copy(0.45f))
        .clip(shape)
        .background(Color(0xE81C1C1E), shape)
        .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape)
}

/**
 * Sleek floating liquid-glass Left / Middle / Right mouse click dock shown during MOUSE & TRACKPAD modes.
 * Supports press-and-hold Left button for effortless drag while gliding the cursor with the other thumb.
 */
@Composable
internal fun MouseQuickClickDock(
    backdrop: Backdrop,
    opacity: Float,
    onMouseButton: (String, Boolean) -> Unit,
) {
    val glassOn = OchaTheme.glass.glassEnabled
    val cs = OchaTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(end = 16.dp, bottom = 16.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Row(
            modifier = Modifier
                .alpha(opacity.coerceIn(0.28f, 1f))
                .runtimeGlassSurface(backdrop, glassOn, OchaCapsule, Color(0x5E161820))
                .height(44.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for ((code, label) in listOf(
                CODE_MOUSE_LEFT to "左键",
                CODE_MOUSE_MIDDLE to "中键",
                CODE_MOUSE_RIGHT to "右键",
            )) {
                var pressed by remember(code) { mutableStateOf(false) }
                val pressScale by animateFloatAsState(
                    targetValue = if (pressed) 0.90f else 1f,
                    animationSpec = spring(stiffness = 700f),
                    label = "mouseDockPress",
                )
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .clip(OchaCapsule)
                        .background(
                            if (pressed) cs.primary.copy(alpha = 0.34f) else Color.Transparent,
                            OchaCapsule,
                        )
                        .pointerInput(code) {
                            detectTapGestures(
                                onPress = {
                                    pressed = true
                                    onMouseButton(code, true)
                                    tryAwaitRelease()
                                    pressed = false
                                    onMouseButton(code, false)
                                },
                            )
                        }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    OchaText(
                        text = label,
                        style = OchaTheme.textStyles.footnote.copy(
                            fontWeight = if (pressed) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (pressed) cs.primary else Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private enum class LayoutEditorSheet { NONE, ADD, PRESET, REMAP, APPEARANCE }

/**
 * Full-featured liquid-glass in-game Layout & Mapping Editor:
 * - Drag & snap virtual buttons, chords (组合键), 4/8-way directional sticks (方向捆绑),
 *   gamepad buttons (手柄), mouse L/M/R buttons (左键/中键/右键), and engine actions.
 * - Remap physical keyboard / Bluetooth gamepad inputs (重映射) with live press-to-capture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InGameLayoutEditor(
    backdrop: Backdrop,
    isLandscape: Boolean,
    keys: List<OverlayKey>,
    bindings: Map<String, List<String>>,
    opacity: Float,
    scale: Float,
    mouseBarVisible: Boolean,
    actions: Map<String, NativeBridge.PluginAction>,
    onKeysChange: (List<OverlayKey>) -> Unit,
    onBindingsChange: (Map<String, List<String>>) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onMouseBarVisibleChange: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val glassOn = OchaTheme.glass.glassEnabled
    val density = LocalDensity.current

    var selectedId by remember { mutableStateOf<String?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf(LayoutEditorSheet.NONE) }
    var capturedRemapSource by remember { mutableStateOf<String?>(null) }
    var waitingHardwareCapture by remember { mutableStateOf(false) }

    val selectedKey = remember(keys, selectedId) { keys.firstOrNull { it.id == selectedId } }
    val latestKeys by rememberUpdatedState(keys)
    val latestOnKeysChange by rememberUpdatedState(onKeysChange)

    fun nextId(prefix: String): String {
        var idx = 1
        val existing = keys.map { it.id }.toSet()
        while ("${prefix}_$idx" in existing) idx++
        return "${prefix}_$idx"
    }

    fun addKey(item: OverlayKey) {
        if (keys.size >= InputSpec.MAX_BUTTONS) return
        val next = keys + item
        onKeysChange(next)
        selectedId = item.id
        activeSheet = LayoutEditorSheet.NONE
    }

    fun updateSelected(transform: (OverlayKey) -> OverlayKey) {
        val id = selectedId ?: return
        onKeysChange(keys.map { if (it.id == id) transform(it) else it })
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .onPreviewKeyEvent { ev ->
                if (waitingHardwareCapture && ev.type == KeyEventType.KeyDown) {
                    val code = androidKeyCodeToOchaCode(ev.nativeKeyEvent.keyCode)
                    if (code != null) {
                        capturedRemapSource = code
                        waitingHardwareCapture = false
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    selectedId = null
                    activeSheet = LayoutEditorSheet.NONE
                }
            },
    ) {
        // Subtle 4x4 alignment guides
        Canvas(Modifier.fillMaxSize()) {
            val guide = Color.White.copy(alpha = if (isDragging) 0.13f else 0.06f)
            val centerGuide = Color.White.copy(alpha = if (isDragging) 0.24f else 0.11f)
            val sw = 1.dp.toPx()
            for (i in 1..3) {
                val x = size.width * (i / 4f)
                drawLine(if (i == 2) centerGuide else guide, Offset(x, 0f), Offset(x, size.height), sw)
                val y = size.height * (i / 4f)
                drawLine(if (i == 2) centerGuide else guide, Offset(0f, y), Offset(size.width, y), sw)
            }
        }

        // Interactive draggable controls canvas
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val areaW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val areaH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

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
                val isSel = selectedId == k.id
                val shape = if (k.circle || k.pad != null) CircleShape else OchaRoundedRectangle(14.dp)

                Box(
                    modifier = Modifier
                        .offset { IntOffset(px, py) }
                        .size(kwDp, khDp)
                        .alpha(if (isSel) 1f else opacity.coerceIn(0.32f, 1f))
                        .clip(shape)
                        .background(
                            if (isSel) cs.primary.copy(alpha = 0.36f) else Color(0x58161820),
                            shape,
                        )
                        .border(
                            width = if (isSel) 1.6.dp else 0.8.dp,
                            color = if (isSel) cs.primary else Color.White.copy(alpha = 0.34f),
                            shape = shape,
                        )
                        .pointerInput(k.id, availW, availH) {
                            detectTapGestures {
                                selectedId = if (selectedId == k.id) null else k.id
                                activeSheet = LayoutEditorSheet.NONE
                            }
                        }
                        .pointerInput(k.id, availW, availH) {
                            detectDragGestures(
                                onDragStart = {
                                    selectedId = k.id
                                    activeSheet = LayoutEditorSheet.NONE
                                    isDragging = true
                                },
                                onDragEnd = { isDragging = false },
                                onDragCancel = { isDragging = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / availW
                                    val dy = dragAmount.y / availH
                                    val updated = latestKeys.map { btn ->
                                        if (btn.id != k.id) btn
                                        else {
                                            var nx = (btn.x + dx).coerceIn(0f, 1f)
                                            var ny = (btn.y + dy).coerceIn(0f, 1f)
                                            if (abs(nx - 0.5f) < 0.008f) nx = 0.5f
                                            if (abs(ny - 0.5f) < 0.008f) ny = 0.5f
                                            btn.copy(x = nx, y = ny, landscape = null)
                                        }
                                    }
                                    latestOnKeysChange(updated)
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (k.pad != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Canvas(Modifier.size(min(k.width, k.height).dp * scale * 0.44f)) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val r = min(size.width, size.height) * 0.44f
                                val sw = 2.dp.toPx()
                                val col = Color.White.copy(alpha = 0.90f)
                                drawLine(col, Offset(cx, cy - r), Offset(cx, cy + r), sw, StrokeCap.Round)
                                drawLine(col, Offset(cx - r, cy), Offset(cx + r, cy), sw, StrokeCap.Round)
                                drawCircle(col, radius = 3.5.dp.toPx(), center = Offset(cx, cy))
                            }
                            OchaText(
                                k.label,
                                style = OchaTheme.textStyles.labelSmall,
                                color = Color.White.copy(alpha = 0.80f),
                                maxLines = 1,
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            OchaText(
                                k.label,
                                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (k.keys.size > 1) {
                                OchaText(
                                    "${k.keys.size}键组合",
                                    style = OchaTheme.textStyles.labelSmall,
                                    color = cs.primary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top floating liquid-glass editor toolbar
        AnimatedVisibility(
            visible = !isDragging,
            enter = fadeIn(tween(130)),
            exit = fadeOut(tween(100)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .statusBarsPadding()
                .padding(top = 12.dp, start = 12.dp, end = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .runtimeGlassSurface(backdrop, glassOn, OchaCapsule, Color(0x6E161820))
                    .height(48.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                EditorBarChip(
                    icon = "x",
                    label = "取消",
                    tint = Color.White.copy(alpha = 0.78f),
                    active = false,
                    onClick = onCancel,
                )
                EditorBarChip(
                    icon = "plus",
                    label = "添加",
                    tint = if (activeSheet == LayoutEditorSheet.ADD) cs.primary else Color.White.copy(alpha = 0.92f),
                    active = activeSheet == LayoutEditorSheet.ADD,
                    onClick = {
                        selectedId = null
                        activeSheet = if (activeSheet == LayoutEditorSheet.ADD) LayoutEditorSheet.NONE else LayoutEditorSheet.ADD
                    },
                )
                EditorBarChip(
                    icon = "layers",
                    label = "预设",
                    tint = if (activeSheet == LayoutEditorSheet.PRESET) cs.primary else Color.White.copy(alpha = 0.92f),
                    active = activeSheet == LayoutEditorSheet.PRESET,
                    onClick = {
                        selectedId = null
                        activeSheet = if (activeSheet == LayoutEditorSheet.PRESET) LayoutEditorSheet.NONE else LayoutEditorSheet.PRESET
                    },
                )
                EditorBarChip(
                    icon = "keyboard",
                    label = if (bindings.isEmpty()) "重映射" else "重映射 ${bindings.size}",
                    tint = if (activeSheet == LayoutEditorSheet.REMAP) cs.primary else Color.White.copy(alpha = 0.92f),
                    active = activeSheet == LayoutEditorSheet.REMAP,
                    onClick = {
                        selectedId = null
                        activeSheet = if (activeSheet == LayoutEditorSheet.REMAP) LayoutEditorSheet.NONE else LayoutEditorSheet.REMAP
                    },
                )
                EditorBarChip(
                    icon = "sliders-horizontal",
                    label = "外观",
                    tint = if (activeSheet == LayoutEditorSheet.APPEARANCE) cs.primary else Color.White.copy(alpha = 0.92f),
                    active = activeSheet == LayoutEditorSheet.APPEARANCE,
                    onClick = {
                        selectedId = null
                        activeSheet = if (activeSheet == LayoutEditorSheet.APPEARANCE) LayoutEditorSheet.NONE else LayoutEditorSheet.APPEARANCE
                    },
                )
                EditorBarChip(
                    icon = "check",
                    label = "完成",
                    tint = cs.primary,
                    active = true,
                    onClick = onDone,
                )
            }
        }

        // Empty canvas hint
        AnimatedVisibility(
            visible = keys.isEmpty() && activeSheet == LayoutEditorSheet.NONE && !isDragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OchaText(
                    "点顶部「添加」或「预设」配置布局",
                    style = OchaTheme.textStyles.subhead,
                    color = Color.White.copy(alpha = 0.72f),
                )
                OchaText(
                    "支持手柄、组合键、方向捆绑、鼠标左中右键与硬件重映射",
                    style = OchaTheme.textStyles.footnote,
                    color = Color.White.copy(alpha = 0.45f),
                )
            }
        }

        // Selected control inspector (auto-avoids covering the selected control!)
        val inspectorAlignment = remember(selectedKey?.x, selectedKey?.y, isLandscape) {
            val k = selectedKey
            when {
                k == null -> Alignment.BottomCenter
                isLandscape && k.x < 0.5f -> Alignment.CenterEnd
                isLandscape -> Alignment.CenterStart
                k.y > 0.55f -> Alignment.TopCenter
                else -> Alignment.BottomCenter
            }
        }

        AnimatedVisibility(
            visible = selectedKey != null && !isDragging && activeSheet == LayoutEditorSheet.NONE,
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.94f, animationSpec = tween(150)),
            exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.94f, animationSpec = tween(100)),
            modifier = Modifier
                .align(inspectorAlignment)
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    top = if (inspectorAlignment == Alignment.TopCenter) 68.dp else 64.dp,
                    bottom = 14.dp,
                    start = 14.dp,
                    end = 14.dp,
                ),
        ) {
            val key = selectedKey ?: return@AnimatedVisibility
            SelectedControlInspector(
                backdrop = backdrop,
                glassOn = glassOn,
                key = key,
                actions = actions,
                onUpdate = { updateSelected { it } },
                onReplace = { next ->
                    onKeysChange(keys.map { if (it.id == key.id) next else it })
                },
                onDuplicate = {
                    val copy = key.copy(
                        id = nextId(if (key.pad != null) "stick" else "btn"),
                        x = (key.x + 0.06f).coerceIn(0.05f, 0.95f),
                        y = (key.y + 0.06f).coerceIn(0.05f, 0.95f),
                    )
                    addKey(copy)
                },
                onDelete = {
                    onKeysChange(keys.filterNot { it.id == key.id })
                    selectedId = null
                },
                onClose = { selectedId = null },
            )
        }

        // Top-level floating sheets (Add / Preset / Remap / Appearance)
        AnimatedVisibility(
            visible = activeSheet != LayoutEditorSheet.NONE && !isDragging,
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.94f, animationSpec = tween(150)),
            exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.94f, animationSpec = tween(100)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 68.dp, bottom = 14.dp, start = 14.dp, end = 14.dp),
        ) {
            when (activeSheet) {
                LayoutEditorSheet.ADD -> AddControlSheet(
                    backdrop = backdrop,
                    glassOn = glassOn,
                    actions = actions,
                    onAdd = { addKey(it) },
                    onAddBatch = { batch ->
                        val room = (InputSpec.MAX_BUTTONS - keys.size).coerceAtLeast(0)
                        if (room > 0) {
                            val existing = keys.map { it.id }.toMutableSet()
                            val unique = batch.take(room).map { item ->
                                var id = item.id
                                var n = 1
                                while (id in existing) id = "${item.id}_${n++}"
                                existing.add(id)
                                item.copy(id = id)
                            }
                            onKeysChange(keys + unique)
                        }
                        activeSheet = LayoutEditorSheet.NONE
                    },
                    nextId = ::nextId,
                )
                LayoutEditorSheet.PRESET -> PresetSheet(
                    backdrop = backdrop,
                    glassOn = glassOn,
                    onApply = { presetKeys ->
                        onKeysChange(presetKeys)
                        selectedId = null
                        activeSheet = LayoutEditorSheet.NONE
                    },
                )
                LayoutEditorSheet.REMAP -> RemapSheet(
                    backdrop = backdrop,
                    glassOn = glassOn,
                    bindings = bindings,
                    actions = actions,
                    capturedSource = capturedRemapSource,
                    waitingCapture = waitingHardwareCapture,
                    onRequestCapture = { waitingHardwareCapture = !waitingHardwareCapture },
                    onClearCaptured = { capturedRemapSource = null },
                    onBindingsChange = onBindingsChange,
                )
                LayoutEditorSheet.APPEARANCE -> AppearanceSheet(
                    backdrop = backdrop,
                    glassOn = glassOn,
                    opacity = opacity,
                    scale = scale,
                    mouseBarVisible = mouseBarVisible,
                    onOpacityChange = onOpacityChange,
                    onScaleChange = onScaleChange,
                    onMouseBarVisibleChange = onMouseBarVisibleChange,
                )
                LayoutEditorSheet.NONE -> Unit
            }
        }
    }
}

@Composable
private fun EditorBarChip(
    icon: String,
    label: String,
    tint: Color,
    active: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .height(36.dp)
            .ochaPressScale(interaction, pressedScale = 0.93f)
            .clip(OchaCapsule)
            .background(if (active) tint.copy(alpha = 0.18f) else Color.Transparent, OchaCapsule)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        OchaIcon(icon, tint = tint, size = 15.dp)
        OchaText(
            text = label,
            style = OchaTheme.textStyles.footnote.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedControlInspector(
    backdrop: Backdrop,
    glassOn: Boolean,
    key: OverlayKey,
    actions: Map<String, NativeBridge.PluginAction>,
    onUpdate: ((OverlayKey) -> OverlayKey) -> Unit,
    onReplace: (OverlayKey) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    var pickingForDir by remember(key.id) { mutableStateOf<String?>(null) }
    var addingChordKey by remember(key.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .widthIn(min = 286.dp, max = 352.dp)
            .heightIn(max = 360.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(24.dp), Color(0x8A161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header: title + duplicate + delete + close
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OchaText(
                if (key.pad != null) "方向捆绑编辑" else "按键与组合键编辑",
                style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniGlassIcon("copy", Color.White.copy(alpha = 0.84f), onDuplicate)
                MiniGlassIcon("trash-2", Color(0xFFFF6961), onDelete)
                MiniGlassIcon("x", Color.White.copy(alpha = 0.72f), onClose)
            }
        }

        // Label field
        OchaTextField(
            value = key.label,
            onValueChange = { next ->
                val trimmed = next.take(InputSpec.MAX_LABEL)
                if (trimmed.isNotEmpty()) onReplace(key.copy(label = trimmed))
            },
            placeholder = "按钮名称",
            modifier = Modifier.fillMaxWidth(),
        )

        // Shape & Size
        if (key.pad == null) {
            OchaSegmentedControl(
                selectedIndex = if (key.circle) 0 else 1,
                onSelect = { idx ->
                    val makeCircle = idx == 0
                    val size = if (makeCircle) min(key.width, key.height).coerceIn(40f, 88f) else key.width
                    onReplace(key.copy(circle = makeCircle, width = size, height = if (makeCircle) size else key.height))
                },
                items = listOf("圆形", "胶囊/方形"),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (key.circle || key.pad != null) {
            val minD = if (key.pad != null) 92f else 36f
            val maxD = if (key.pad != null) 188f else 96f
            CompactSliderRow(
                label = "大小",
                valueText = "${key.width.roundToInt()}dp",
                value = key.width.coerceIn(minD, maxD),
                range = minD..maxD,
                onChange = { v -> onReplace(key.copy(width = v, height = v)) },
            )
        } else {
            CompactSliderRow(
                label = "宽度",
                valueText = "${key.width.roundToInt()}dp",
                value = key.width.coerceIn(36f, 160f),
                range = 36f..160f,
                onChange = { v -> onReplace(key.copy(width = v)) },
            )
            CompactSliderRow(
                label = "高度",
                valueText = "${key.height.roundToInt()}dp",
                value = key.height.coerceIn(32f, 110f),
                range = 32f..110f,
                onChange = { v -> onReplace(key.copy(height = v)) },
            )
        }

        // Mapping section: either Directional Pad (方向捆绑) or Button Chord (单键 / 组合键)
        if (key.pad != null) {
            OchaText("预设方向组", style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.65f))
            val padTypes = listOf("arrows" to "方向键", "wasd" to "WASD", "gamepad" to "手柄十字", "custom" to "自定义")
            val curPadIdx = padTypes.indexOfFirst { it.first == key.pad }.coerceAtLeast(0)
            OchaSegmentedControl(
                selectedIndex = curPadIdx,
                onSelect = { idx ->
                    val nextPad = padTypes[idx].first
                    onReplace(
                        key.copy(
                            pad = nextPad,
                            directions = if (nextPad == "custom") key.directions else emptyMap(),
                        ),
                    )
                },
                items = padTypes.map { it.second },
                modifier = Modifier.fillMaxWidth(),
            )

            OchaText("四向独立绑定（支持组合键）", style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.65f))
            for (dir in PadDirection.entries) {
                val bound = key.directions[dir.prefName] ?: listOf(dir.code(key.pad))
                val isEditingDir = pickingForDir == dir.prefName
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(OchaRoundedRectangle(12.dp))
                            .background(if (isEditingDir) cs.primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                            .clickable { pickingForDir = if (isEditingDir) null else dir.prefName }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OchaText(
                            dir.label,
                            style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.primary,
                        )
                        OchaText(
                            bound.joinToString(" + ") { InputCatalog.displayLabel(it, actions) },
                            style = OchaTheme.textStyles.footnote,
                            color = Color.White.copy(alpha = 0.90f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isEditingDir) {
                        ChordChipsRow(
                            codes = bound,
                            actions = actions,
                            onRemove = { code ->
                                val nextList = bound.filterNot { it == code }
                                if (nextList.isNotEmpty()) {
                                    onReplace(key.copy(pad = "custom", directions = key.directions + (dir.prefName to nextList)))
                                }
                            },
                        )
                        KeyPickerGrid(
                            actions = actions,
                            onPick = { code ->
                                val nextList = if (code in bound) bound else (bound + code).take(4)
                                onReplace(key.copy(pad = "custom", directions = key.directions + (dir.prefName to nextList)))
                            },
                            onReplaceSingle = { code ->
                                onReplace(key.copy(pad = "custom", directions = key.directions + (dir.prefName to listOf(code))))
                                pickingForDir = null
                            },
                        )
                    }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OchaText(
                    "绑定按键 / 组合键 (${key.keys.size}/4)",
                    style = OchaTheme.textStyles.footnote,
                    color = Color.White.copy(alpha = 0.68f),
                )
                if (key.keys.size < 4) {
                    OchaText(
                        if (addingChordKey) "收起键表" else "+ 添加组合键",
                        style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.primary,
                        modifier = Modifier.clickable { addingChordKey = !addingChordKey },
                    )
                }
            }

            ChordChipsRow(
                codes = key.keys,
                actions = actions,
                onRemove = { code ->
                    val next = key.keys.filterNot { it == code }
                    if (next.isNotEmpty()) onReplace(key.copy(keys = next))
                },
            )

            if (addingChordKey || key.keys.isEmpty()) {
                KeyPickerGrid(
                    actions = actions,
                    onPick = { code ->
                        val next = if (code in key.keys) key.keys else (key.keys + code).take(4)
                        onReplace(key.copy(keys = next))
                    },
                    onReplaceSingle = { code ->
                        onReplace(key.copy(keys = listOf(code)))
                        addingChordKey = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChordChipsRow(
    codes: List<String>,
    actions: Map<String, NativeBridge.PluginAction>,
    onRemove: (String) -> Unit,
) {
    val cs = OchaTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        codes.forEach { code ->
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(OchaCapsule)
                    .background(cs.primary.copy(alpha = 0.22f), OchaCapsule)
                    .clickable(enabled = codes.size > 1) { onRemove(code) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                OchaText(
                    InputCatalog.displayLabel(code, actions),
                    style = OchaTheme.textStyles.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
                if (codes.size > 1) {
                    OchaIcon("x", tint = Color.White.copy(alpha = 0.72f), size = 11.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyPickerGrid(
    actions: Map<String, NativeBridge.PluginAction>,
    onPick: (String) -> Unit,
    onReplaceSingle: (String) -> Unit,
) {
    val cs = OchaTheme.colorScheme
    var tab by remember { mutableIntStateOf(0) }
    var appendMode by remember { mutableStateOf(true) }
    val tabs = remember(actions) {
        if (actions.isNotEmpty()) listOf("鼠键", "手柄", "键盘", "动作") else listOf("鼠键", "手柄", "键盘")
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                OchaSegmentedControl(
                    selectedIndex = tab.coerceIn(0, tabs.lastIndex),
                    onSelect = { tab = it },
                    items = tabs,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmallModeTag("追加组合", appendMode) { appendMode = true }
            SmallModeTag("替换单键", !appendMode) { appendMode = false }
        }
        val list: List<KeyOption> = when (tab) {
            0 -> InputCatalog.mouseKeys
            1 -> InputCatalog.gamepadKeys
            2 -> InputCatalog.keyboardKeys
            else -> actions.values.map { KeyOption(it.target, it.label) }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (opt in list) {
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(OchaCapsule)
                        .background(Color.White.copy(alpha = 0.10f), OchaCapsule)
                        .clickable { if (appendMode) onPick(opt.code) else onReplaceSingle(opt.code) }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    OchaText(
                        opt.label,
                        style = OchaTheme.textStyles.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallModeTag(label: String, selected: Boolean, onClick: () -> Unit) {
    val cs = OchaTheme.colorScheme
    Box(
        modifier = Modifier
            .height(26.dp)
            .clip(OchaCapsule)
            .background(if (selected) cs.primary.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f), OchaCapsule)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            label,
            style = OchaTheme.textStyles.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) cs.primary else Color.White.copy(alpha = 0.70f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddControlSheet(
    backdrop: Backdrop,
    glassOn: Boolean,
    actions: Map<String, NativeBridge.PluginAction>,
    onAdd: (OverlayKey) -> Unit,
    onAddBatch: (List<OverlayKey>) -> Unit,
    nextId: (String) -> String,
) {
    val cs = OchaTheme.colorScheme
    var tab by remember { mutableIntStateOf(0) }
    val tabs = remember(actions) {
        if (actions.isNotEmpty()) listOf("鼠键", "手柄", "摇杆", "键盘", "动作") else listOf("鼠键", "手柄", "摇杆", "键盘")
    }

    Column(
        modifier = Modifier
            .widthIn(min = 300.dp, max = 380.dp)
            .heightIn(max = 310.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(24.dp), Color(0x88161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OchaSegmentedControl(
            selectedIndex = tab.coerceIn(0, tabs.lastIndex),
            onSelect = { tab = it },
            items = tabs,
            modifier = Modifier.fillMaxWidth(),
        )

        when (tab) {
            0 -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (opt in InputCatalog.mouseKeys) {
                        AddChoicePill(opt.label) {
                            onAdd(OverlayKey.bar(nextId("mouse"), listOf(opt.code), opt.label, 0.82f, 0.82f, 64f))
                        }
                    }
                    AddChoicePill("一键添加 左/中/右", accent = true) {
                        onAddBatch(
                            listOf(
                                OverlayKey.bar("m_left", listOf(CODE_MOUSE_LEFT), "左键", 0.74f, 0.86f, 64f),
                                OverlayKey.bar("m_mid", listOf(CODE_MOUSE_MIDDLE), "中键", 0.84f, 0.86f, 56f),
                                OverlayKey.bar("m_right", listOf(CODE_MOUSE_RIGHT), "右键", 0.94f, 0.86f, 64f),
                            ),
                        )
                    }
                }
            }
            1 -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (opt in InputCatalog.gamepadKeys) {
                        val isShoulder = opt.code.startsWith("GamepadL") || opt.code.startsWith("GamepadR") || opt.code.endsWith("Start") || opt.code.endsWith("Select")
                        AddChoicePill(opt.label) {
                            onAdd(
                                if (isShoulder) OverlayKey.bar(nextId("gp"), listOf(opt.code), opt.label, 0.5f, 0.3f, 62f)
                                else OverlayKey.round(nextId("gp"), listOf(opt.code), opt.label, 0.82f, 0.72f, 50f),
                            )
                        }
                    }
                    AddChoicePill("添加 ABXY 四键", accent = true) {
                        onAddBatch(
                            listOf(
                                OverlayKey.round("gp_y", listOf("GamepadY"), "Y", 0.84f, 0.52f, 48f),
                                OverlayKey.round("gp_x", listOf("GamepadX"), "X", 0.76f, 0.68f, 48f),
                                OverlayKey.round("gp_b", listOf("GamepadB"), "B", 0.92f, 0.68f, 48f),
                                OverlayKey.round("gp_a", listOf("GamepadA"), "A", 0.84f, 0.84f, 52f),
                            ),
                        )
                    }
                }
            }
            2 -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AddChoicePill("方向键摇杆 (↑↓←→)") {
                        onAdd(OverlayKey.stick(nextId("stick"), "arrows", "方向", 0.08f, 0.72f, 124f))
                    }
                    AddChoicePill("WASD 摇杆") {
                        onAdd(OverlayKey.stick(nextId("stick"), "wasd", "WASD", 0.08f, 0.72f, 124f))
                    }
                    AddChoicePill("手柄十字摇杆") {
                        onAdd(OverlayKey.stick(nextId("stick"), "gamepad", "摇杆", 0.08f, 0.72f, 124f))
                    }
                    AddChoicePill("自定义四向捆绑", accent = true) {
                        onAdd(OverlayKey.stick(nextId("stick"), "custom", "自定义", 0.08f, 0.72f, 124f))
                    }
                }
            }
            3 -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AddChoicePill("组合键 (Ctrl+S)", accent = true) {
                        onAdd(OverlayKey.bar(nextId("combo"), listOf("ControlLeft", "KeyS"), "Ctrl+S", 0.5f, 0.75f, 76f))
                    }
                    AddChoicePill("组合键 (Shift+左键)", accent = true) {
                        onAdd(OverlayKey.bar(nextId("combo"), listOf("ShiftLeft", CODE_MOUSE_LEFT), "Shift+左", 0.5f, 0.75f, 84f))
                    }
                    for (opt in InputCatalog.keyboardKeys) {
                        AddChoicePill(opt.label) {
                            onAdd(OverlayKey.bar(nextId("key"), listOf(opt.code), opt.label, 0.5f, 0.72f, 62f))
                        }
                    }
                }
            }
            else -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (act in actions.values) {
                        AddChoicePill(act.label) {
                            onAdd(OverlayKey.bar(nextId("act"), listOf(act.target), act.label, 0.5f, 0.82f, 68f))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetSheet(
    backdrop: Backdrop,
    glassOn: Boolean,
    onApply: (List<OverlayKey>) -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 280.dp, max = 360.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(24.dp), Color(0x88161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OchaText("选择布局模板", style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AddChoicePill("标准手柄") { onApply(TouchPreset.GAMEPAD.buttons) }
            AddChoicePill("完整手柄 (含肩键/摇杆)", accent = true) { onApply(InputCatalog.fullGamepadPreset()) }
            AddChoicePill("桌面键鼠 (WASD+左中右)", accent = true) { onApply(InputCatalog.desktopMousePreset()) }
            AddChoicePill("桌面键盘") { onApply(TouchPreset.DESKTOP.buttons) }
            AddChoicePill("阅读翻页") { onApply(TouchPreset.NOVEL.buttons) }
            AddChoicePill("极简双键") { onApply(TouchPreset.MINIMAL.buttons) }
            AddChoicePill("清空屏幕按键", destructive = true) { onApply(emptyList()) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemapSheet(
    backdrop: Backdrop,
    glassOn: Boolean,
    bindings: Map<String, List<String>>,
    actions: Map<String, NativeBridge.PluginAction>,
    capturedSource: String?,
    waitingCapture: Boolean,
    onRequestCapture: () -> Unit,
    onClearCaptured: () -> Unit,
    onBindingsChange: (Map<String, List<String>>) -> Unit,
) {
    val cs = OchaTheme.colorScheme
    var selectedSource by remember(capturedSource) { mutableStateOf(capturedSource) }
    var targetChord by remember(selectedSource) {
        mutableStateOf(selectedSource?.let { bindings[it] }.orEmpty())
    }

    Column(
        modifier = Modifier
            .widthIn(min = 300.dp, max = 380.dp)
            .heightIn(max = 330.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(24.dp), Color(0x8A161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OchaText("实体手柄 / 键盘重映射", style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .clip(OchaCapsule)
                    .background(if (waitingCapture) cs.primary.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f), OchaCapsule)
                    .clickable(onClick = onRequestCapture)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                OchaText(
                    if (waitingCapture) "请按下实体键…" else "按键捕获",
                    style = OchaTheme.textStyles.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (waitingCapture) cs.primary else Color.White.copy(alpha = 0.90f),
                )
            }
        }

        if (selectedSource == null) {
            // Existing remaps
            if (bindings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((src, targets) in bindings) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(OchaRoundedRectangle(12.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .clickable {
                                    selectedSource = src
                                    targetChord = targets
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OchaText(
                                "${InputCatalog.displayLabel(src, actions)}  →  ${targets.joinToString(" + ") { InputCatalog.displayLabel(it, actions) }}",
                                style = OchaTheme.textStyles.footnote,
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            MiniGlassIcon("trash-2", Color(0xFFFF6961)) {
                                onBindingsChange(bindings - src)
                            }
                        }
                    }
                }
            }

            OchaText("选择要重映射的实体源按键", style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.65f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (opt in InputCatalog.gamepadKeys + InputCatalog.keyboardKeys.take(15)) {
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(OchaCapsule)
                            .background(if (opt.code in bindings) cs.primary.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.09f), OchaCapsule)
                            .clickable {
                                selectedSource = opt.code
                                targetChord = bindings[opt.code].orEmpty()
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        OchaText(opt.label, style = OchaTheme.textStyles.labelSmall, color = Color.White.copy(alpha = 0.92f))
                    }
                }
            }
        } else {
            val src = selectedSource!!
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OchaText(
                    "源按键: ${InputCatalog.displayLabel(src, actions)}",
                    style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.primary,
                )
                OchaText(
                    "返回列表",
                    style = OchaTheme.textStyles.footnote,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.clickable {
                        selectedSource = null
                        onClearCaptured()
                    },
                )
            }
            if (targetChord.isNotEmpty()) {
                ChordChipsRow(
                    codes = targetChord,
                    actions = actions,
                    onRemove = { c ->
                        val next = targetChord.filterNot { it == c }
                        targetChord = next
                        onBindingsChange(if (next.isEmpty()) bindings - src else bindings + (src to next))
                    },
                )
            }
            KeyPickerGrid(
                actions = actions,
                onPick = { c ->
                    val next = if (c in targetChord) targetChord else (targetChord + c).take(4)
                    targetChord = next
                    onBindingsChange(bindings + (src to next))
                },
                onReplaceSingle = { c ->
                    targetChord = listOf(c)
                    onBindingsChange(bindings + (src to listOf(c)))
                },
            )
        }
    }
}

@Composable
private fun AppearanceSheet(
    backdrop: Backdrop,
    glassOn: Boolean,
    opacity: Float,
    scale: Float,
    mouseBarVisible: Boolean,
    onOpacityChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onMouseBarVisibleChange: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 280.dp, max = 340.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(24.dp), Color(0x88161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CompactSliderRow(
            label = "按键透明度",
            valueText = "${(opacity * 100).roundToInt()}%",
            value = opacity.coerceIn(0.25f, 1f),
            range = 0.25f..1f,
            onChange = onOpacityChange,
        )
        CompactSliderRow(
            label = "全局缩放",
            valueText = "${(scale * 100).roundToInt()}%",
            value = scale.coerceIn(0.65f, 1.4f),
            range = 0.65f..1.4f,
            onChange = onScaleChange,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OchaText("指针/触控板快捷鼠键 (左/中/右)", style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.90f))
            OchaSwitch(checked = mouseBarVisible, onCheckedChange = onMouseBarVisibleChange)
        }
    }
}

@Composable
private fun AddChoicePill(
    label: String,
    accent: Boolean = false,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val bg = when {
        destructive -> Color(0xFFFF6961).copy(alpha = 0.20f)
        accent -> cs.primary.copy(alpha = 0.24f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    val fg = when {
        destructive -> Color(0xFFFF6961)
        accent -> cs.primary
        else -> Color.White.copy(alpha = 0.94f)
    }
    Box(
        modifier = Modifier
            .height(34.dp)
            .ochaPressScale(interaction, pressedScale = 0.93f)
            .clip(OchaCapsule)
            .background(bg, OchaCapsule)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            label,
            style = OchaTheme.textStyles.footnote.copy(fontWeight = if (accent || destructive) FontWeight.SemiBold else FontWeight.Medium),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun MiniGlassIcon(icon: String, tint: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(30.dp)
            .ochaPressScale(interaction, pressedScale = 0.90f)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f), CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        OchaIcon(icon, tint = tint, size = 14.dp)
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OchaText(label, style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.85f))
            OchaText(
                valueText,
                style = OchaTheme.textStyles.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.65f),
            )
        }
        OchaGlassSlider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
        )
    }
}
