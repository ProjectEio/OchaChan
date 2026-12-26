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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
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
import dev.ocha.ui.kit.LocalOchaColorScheme
import dev.ocha.ui.kit.LocalOchaGlass
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaColorScheme
import dev.ocha.ui.kit.OchaGlassSlider
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.ochaPressScale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

internal const val CODE_MOUSE_LEFT = "MouseLeft"
internal const val CODE_MOUSE_RIGHT = "MouseRight"
internal const val CODE_MOUSE_MIDDLE = "MouseMiddle"

internal fun isMouseCode(code: String): Boolean =
    code == CODE_MOUSE_LEFT || code == CODE_MOUSE_RIGHT || code == CODE_MOUSE_MIDDLE

internal fun List<OverlayKey>.hasCustomMouseKey(): Boolean = any { k ->
    !k.hidden && (k.keys.any(::isMouseCode) || k.directions.values.flatten().any(::isMouseCode))
}

internal data class KeyOption(val code: String, val label: String)

internal object InputCatalog {
    val mouse: List<KeyOption> = listOf(
        KeyOption(CODE_MOUSE_LEFT, "左键"),
        KeyOption(CODE_MOUSE_MIDDLE, "中键"),
        KeyOption(CODE_MOUSE_RIGHT, "右键"),
    )

    val gamepad: List<KeyOption> = listOf(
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
        KeyOption("GamepadUp", "↑"),
        KeyOption("GamepadDown", "↓"),
        KeyOption("GamepadLeft", "←"),
        KeyOption("GamepadRight", "→"),
    )

    val keyboard: List<KeyOption> = listOf(
        KeyOption("Enter", "Enter"),
        KeyOption("Space", "Space"),
        KeyOption("Escape", "Esc"),
        KeyOption("Tab", "Tab"),
        KeyOption("Backspace", "Bksp"),
        KeyOption("ControlLeft", "Ctrl"),
        KeyOption("ShiftLeft", "Shift"),
        KeyOption("AltLeft", "Alt"),
        KeyOption("ArrowUp", "↑"),
        KeyOption("ArrowDown", "↓"),
        KeyOption("ArrowLeft", "←"),
        KeyOption("ArrowRight", "→"),
        KeyOption("KeyW", "W"),
        KeyOption("KeyA", "A"),
        KeyOption("KeyS", "S"),
        KeyOption("KeyD", "D"),
        KeyOption("KeyZ", "Z"),
        KeyOption("KeyX", "X"),
        KeyOption("KeyC", "C"),
        KeyOption("KeyQ", "Q"),
        KeyOption("KeyE", "E"),
        KeyOption("KeyR", "R"),
        KeyOption("KeyF", "F"),
        KeyOption("KeyI", "I"),
        KeyOption("KeyJ", "J"),
        KeyOption("KeyK", "K"),
        KeyOption("KeyL", "L"),
        KeyOption("Digit1", "1"),
        KeyOption("Digit2", "2"),
        KeyOption("Digit3", "3"),
        KeyOption("Digit4", "4"),
        KeyOption("Digit5", "5"),
        KeyOption("Digit6", "6"),
        KeyOption("Digit7", "7"),
        KeyOption("Digit8", "8"),
        KeyOption("Digit9", "9"),
        KeyOption("Digit0", "0"),
        KeyOption("F1", "F1"),
        KeyOption("F2", "F2"),
        KeyOption("F3", "F3"),
        KeyOption("F4", "F4"),
        KeyOption("F5", "F5"),
        KeyOption("F6", "F6"),
        KeyOption("F7", "F7"),
        KeyOption("F8", "F8"),
        KeyOption("F9", "F9"),
        KeyOption("F10", "F10"),
        KeyOption("F11", "F11"),
        KeyOption("F12", "F12"),
        KeyOption("PageUp", "PgUp"),
        KeyOption("PageDown", "PgDn"),
    )

    private val labelMap: Map<String, String> = (mouse + gamepad + keyboard).associate { it.code to it.label }

    fun displayLabel(code: String, actions: Map<String, NativeBridge.PluginAction> = emptyMap()): String {
        if (code.startsWith("action:")) {
            actions[code]?.let { return it.label }
            val id = code.substringAfterLast(':').toIntOrNull()
            val match = actions.values.firstOrNull { it.id == id }
            if (match != null) return match.label
        }
        return labelMap[code] ?: code.removePrefix("Key").removePrefix("Digit").removePrefix("Gamepad")
    }

    fun shortLabelForCodes(codes: List<String>, actions: Map<String, NativeBridge.PluginAction> = emptyMap()): String {
        if (codes.isEmpty()) return "空"
        return codes.joinToString("+") { displayLabel(it, actions) }.take(InputSpec.MAX_LABEL)
    }

    fun padDefaults(mode: String): Map<String, List<String>> =
        PadDirection.entries.associate { it.prefName to listOf(it.code(mode)) }

    fun resolvePadDirections(key: OverlayKey): Map<String, List<String>> {
        val base = padDefaults(key.pad ?: "arrows")
        return if (key.pad == "custom" && key.directions.isNotEmpty()) base + key.directions else base
    }

    /**
     * Automatically maps engine-registered buttons (ocha_button / ControlKind.BUTTON) or registered
     * engine input actions (ocha_input / panel.actions) into an ergonomic ready-to-play layout:
     * - Groups directional actions (up/down/left/right) into a single 8-way directional stick
     * - Places classic face buttons (A/B/X/Y) in a thumb diamond when paired with a stick
     * - Places Start/Select at bottom-center and QuickSave/QuickLoad at top-right
     * - Wraps remaining engine buttons neatly in 1–2 balanced bottom rows (max 5 per row)
     * Uses canonical `action:<plugin>:<id>` targets so saved layouts persist cleanly.
     */
    fun autoMapEngineButtons(panel: NativeBridge.PluginPanel?): List<OverlayKey> {
        if (panel == null) return emptyList()
        data class Spec(val id: Int, val target: String, val label: String)

        val buttonItems = panel.items
            .filter { it.kind == NativeBridge.ControlKind.BUTTON && it.id > 0 && it.label.isNotBlank() }
            .map { Spec(it.id, "action:${panel.plugin}:${it.id}", it.label) }
        val specs = if (buttonItems.isNotEmpty()) {
            buttonItems
        } else {
            panel.actions.values
                .filter { it.id > 0 && it.label.isNotBlank() }
                .sortedBy { it.id }
                .map { Spec(it.id, it.target, it.label) }
        }
        if (specs.isEmpty()) return emptyList()

        val result = mutableListOf<OverlayKey>()
        val consumedIds = mutableSetOf<Int>()

        // 1. Directional pad grouping (OCHA_ACT_UP=12, DOWN=13, LEFT=14, RIGHT=15 or labels 上/下/左/右)
        val up = specs.firstOrNull { it.id == 12 || it.label == "上" }
        val down = specs.firstOrNull { it.id == 13 || it.label == "下" }
        val left = specs.firstOrNull { it.id == 14 || it.label == "左" }
        val right = specs.firstOrNull { it.id == 15 || it.label == "右" }
        val hasDpad = up != null && down != null && left != null && right != null
        if (up != null && down != null && left != null && right != null) {
            consumedIds += listOf(up.id, down.id, left.id, right.id)
            result += OverlayKey.stick(
                id = "eng_stick",
                pad = "custom",
                label = "方向",
                x = 0.06f,
                y = 0.80f,
                diameter = 126f,
                directions = mapOf(
                    "up" to listOf(up.target),
                    "down" to listOf(down.target),
                    "left" to listOf(left.target),
                    "right" to listOf(right.target),
                ),
            )
        }

        // 2. Face buttons diamond when D-pad is present (retro / gamepad engines)
        if (hasDpad) {
            val btnA = specs.firstOrNull { it.id !in consumedIds && (it.label.equals("A", true) || it.id == 1) }
            val btnB = specs.firstOrNull { it.id !in consumedIds && (it.label.equals("B", true) || it.id == 2) }
            val btnX = specs.firstOrNull { it.id !in consumedIds && (it.label.equals("X", true) || it.id == 100) }
            val btnY = specs.firstOrNull { it.id !in consumedIds && (it.label.equals("Y", true) || it.id == 101) }
            val faceSpots = listOf(
                btnA to (0.86f to 0.88f),
                btnB to (0.95f to 0.72f),
                btnX to (0.77f to 0.72f),
                btnY to (0.86f to 0.56f),
            )
            for ((item, pos) in faceSpots) {
                if (item != null && item.id !in consumedIds) {
                    consumedIds += item.id
                    result += OverlayKey.round(
                        id = "eng_${item.id}",
                        keys = listOf(item.target),
                        label = item.label.take(InputSpec.MAX_LABEL),
                        x = pos.first,
                        y = pos.second,
                        diameter = 52f,
                    )
                }
            }

            // Start / Select bottom-center pills
            val start = specs.firstOrNull { it.id !in consumedIds && (it.id == 16 || it.label.equals("Start", true)) }
            val select = specs.firstOrNull { it.id !in consumedIds && (it.id == 102 || it.label.equals("Select", true)) }
            if (select != null) {
                consumedIds += select.id
                result += OverlayKey.bar("eng_${select.id}", listOf(select.target), select.label.take(InputSpec.MAX_LABEL), 0.42f, 0.94f, 64f)
            }
            if (start != null) {
                consumedIds += start.id
                result += OverlayKey.bar("eng_${start.id}", listOf(start.target), start.label.take(InputSpec.MAX_LABEL), 0.58f, 0.94f, 64f)
            }

            // QuickSave / QuickLoad top-right utility pills
            val qsave = specs.firstOrNull { it.id !in consumedIds && (it.id == 8 || it.label.contains("快存")) }
            val qload = specs.firstOrNull { it.id !in consumedIds && (it.id == 9 || it.label.contains("快读")) }
            if (qsave != null) {
                consumedIds += qsave.id
                result += OverlayKey.bar("eng_${qsave.id}", listOf(qsave.target), qsave.label.take(InputSpec.MAX_LABEL), 0.84f, 0.08f, 58f)
            }
            if (qload != null) {
                consumedIds += qload.id
                result += OverlayKey.bar("eng_${qload.id}", listOf(qload.target), qload.label.take(InputSpec.MAX_LABEL), 0.95f, 0.08f, 58f)
            }
        }

        // 3. Remaining engine buttons wrapped into clean rows (max 5 per row)
        val remaining = specs.filter { it.id !in consumedIds }
        if (remaining.isNotEmpty()) {
            val rows = remaining.chunked(5)
            rows.forEachIndexed { rowIdx, rowItems ->
                val yPos = if (hasDpad) {
                    (0.08f + rowIdx * 0.14f).coerceAtMost(0.40f)
                } else {
                    val bottomOffset = (rows.size - 1 - rowIdx) * 0.14f
                    (0.92f - bottomOffset).coerceAtLeast(0.50f)
                }
                val count = rowItems.size
                rowItems.forEachIndexed { idx, item ->
                    val label = item.label.take(InputSpec.MAX_LABEL)
                    val w = (label.length * 13f + 26f).coerceIn(58f, 118f)
                    val xPos = if (count == 1) {
                        0.50f
                    } else {
                        val span = (0.16f * (count - 1)).coerceAtMost(0.84f)
                        val startX = 0.50f - span / 2f
                        startX + span * (idx.toFloat() / (count - 1).toFloat())
                    }
                    result += OverlayKey.bar(
                        id = "eng_${item.id}",
                        keys = listOf(item.target),
                        label = label,
                        x = xPos.coerceIn(0.04f, 0.96f),
                        y = yPos,
                        width = w,
                    )
                }
            }
        }
        return result
    }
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

internal fun ochaCodeToAndroidKeyCode(code: String): Int? = when (code) {
    "GamepadA" -> KeyEvent.KEYCODE_BUTTON_A
    "GamepadB" -> KeyEvent.KEYCODE_BUTTON_B
    "GamepadX" -> KeyEvent.KEYCODE_BUTTON_X
    "GamepadY" -> KeyEvent.KEYCODE_BUTTON_Y
    "GamepadL1" -> KeyEvent.KEYCODE_BUTTON_L1
    "GamepadR1" -> KeyEvent.KEYCODE_BUTTON_R1
    "GamepadL2" -> KeyEvent.KEYCODE_BUTTON_L2
    "GamepadR2" -> KeyEvent.KEYCODE_BUTTON_R2
    "GamepadL3" -> KeyEvent.KEYCODE_BUTTON_THUMBL
    "GamepadR3" -> KeyEvent.KEYCODE_BUTTON_THUMBR
    "GamepadStart" -> KeyEvent.KEYCODE_BUTTON_START
    "GamepadSelect" -> KeyEvent.KEYCODE_BUTTON_SELECT
    "GamepadUp", "ArrowUp" -> KeyEvent.KEYCODE_DPAD_UP
    "GamepadDown", "ArrowDown" -> KeyEvent.KEYCODE_DPAD_DOWN
    "GamepadLeft", "ArrowLeft" -> KeyEvent.KEYCODE_DPAD_LEFT
    "GamepadRight", "ArrowRight" -> KeyEvent.KEYCODE_DPAD_RIGHT
    "Enter" -> KeyEvent.KEYCODE_ENTER
    "Space" -> KeyEvent.KEYCODE_SPACE
    "Escape" -> KeyEvent.KEYCODE_ESCAPE
    "Tab" -> KeyEvent.KEYCODE_TAB
    "Backspace" -> KeyEvent.KEYCODE_DEL
    "Delete" -> KeyEvent.KEYCODE_FORWARD_DEL
    "ControlLeft" -> KeyEvent.KEYCODE_CTRL_LEFT
    "ControlRight" -> KeyEvent.KEYCODE_CTRL_RIGHT
    "ShiftLeft" -> KeyEvent.KEYCODE_SHIFT_LEFT
    "ShiftRight" -> KeyEvent.KEYCODE_SHIFT_RIGHT
    "AltLeft" -> KeyEvent.KEYCODE_ALT_LEFT
    "AltRight" -> KeyEvent.KEYCODE_ALT_RIGHT
    "PageUp" -> KeyEvent.KEYCODE_PAGE_UP
    "PageDown" -> KeyEvent.KEYCODE_PAGE_DOWN
    "F1" -> KeyEvent.KEYCODE_F1
    "F2" -> KeyEvent.KEYCODE_F2
    "F3" -> KeyEvent.KEYCODE_F3
    "F4" -> KeyEvent.KEYCODE_F4
    "F5" -> KeyEvent.KEYCODE_F5
    "F6" -> KeyEvent.KEYCODE_F6
    "F7" -> KeyEvent.KEYCODE_F7
    "F8" -> KeyEvent.KEYCODE_F8
    "F9" -> KeyEvent.KEYCODE_F9
    "F10" -> KeyEvent.KEYCODE_F10
    "F11" -> KeyEvent.KEYCODE_F11
    "F12" -> KeyEvent.KEYCODE_F12
    else -> when {
        code.length == 4 && code.startsWith("Key") && code[3] in 'A'..'Z' ->
            KeyEvent.KEYCODE_A + (code[3] - 'A')
        code.length == 6 && code.startsWith("Digit") && code[5] in '0'..'9' ->
            KeyEvent.KEYCODE_0 + (code[5] - '0')
        else -> null
    }
}

private fun Modifier.runtimeGlassSurface(
    backdrop: Backdrop,
    glassOn: Boolean,
    shape: Shape,
    tint: Color = Color(0x82161820),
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
        shadow = { Shadow(radius = 18.dp, color = Color.Black.copy(alpha = 0.36f)) },
        innerShadow = { InnerShadow(radius = 3.dp, alpha = 0.24f) },
        onDrawSurface = { drawRect(tint) },
    )
} else {
    this
        .shadow(14.dp, shape, ambientColor = Color.Black.copy(0.45f), spotColor = Color.Black.copy(0.45f))
        .clip(shape)
        .background(Color(0xEC1A1C22), shape)
        .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape)
}

/**
 * Compact floating liquid-glass Left / Middle / Right mouse click bar shown during MOUSE & TRACKPAD modes.
 * Supports hold-to-drag on Left click while moving the cursor with the other hand.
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
            .padding(end = 14.dp, bottom = 14.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Row(
            modifier = Modifier
                .alpha(opacity.coerceIn(0.28f, 1f))
                .runtimeGlassSurface(backdrop, glassOn, OchaCapsule, Color(0x70161820))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val buttons = listOf(
                Triple(CODE_MOUSE_LEFT, "左键", 50.dp),
                Triple(CODE_MOUSE_MIDDLE, "中键", 44.dp),
                Triple(CODE_MOUSE_RIGHT, "右键", 50.dp),
            )
            buttons.forEachIndexed { idx, (code, label, w) ->
                if (idx > 0) {
                    Box(
                        Modifier
                            .width(0.6.dp)
                            .height(16.dp)
                            .background(Color.White.copy(alpha = 0.16f)),
                    )
                }
                var pressed by remember { mutableStateOf(false) }
                val pressScale by animateFloatAsState(
                    targetValue = if (pressed) 0.90f else 1f,
                    animationSpec = spring(stiffness = 620f),
                    label = "mouseBtn_$code",
                )
                val latestCb by rememberUpdatedState(onMouseButton)
                Box(
                    modifier = Modifier
                        .width(w)
                        .height(34.dp)
                        .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                        .clip(OchaCapsule)
                        .background(if (pressed) cs.primary.copy(alpha = 0.34f) else Color.Transparent, OchaCapsule)
                        .pointerInput(code) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                pressed = true
                                latestCb(code, true)
                                try {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (ev.changes.none { it.pressed }) break
                                        ev.changes.forEach { it.consume() }
                                    }
                                } finally {
                                    pressed = false
                                    latestCb(code, false)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    OchaText(
                        text = label,
                        style = OchaTheme.textStyles.labelSmall.copy(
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

private enum class EditorPopover { NONE, ADD, APPEARANCE }
private enum class InspectorTab { BIND, STYLE }

/**
 * Minimal iOS 26 liquid-glass in-game layout studio:
 * - Single compact top pill (`取消 | 添加 · 外观 | 完成`)
 * - Direct canvas drag with center/grid guides
 * - Borderless frosted keycap popovers and compact docked 2-tab inspector (`键位` | `样式`)
 */
@Composable
internal fun InGameLayoutEditor(
    backdrop: Backdrop,
    keys: List<OverlayKey>,
    opacity: Float,
    scale: Float,
    mouseBarVisible: Boolean,
    actions: Map<String, NativeBridge.PluginAction>,
    hasEngineButtons: Boolean = false,
    autoMapEnabled: Boolean = true,
    onAutoMapToggle: ((Boolean) -> Unit)? = null,
    onKeysChange: (List<OverlayKey>) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onMouseBarVisibleChange: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val glassCfg = OchaTheme.glass
    val glassOn = glassCfg.glassEnabled
    val density = LocalDensity.current

    val darkRuntimeScheme = remember(cs.primary, cs.onPrimary, cs.error, cs.green) {
        OchaColorScheme(
            isDark = true,
            primary = cs.primary,
            onPrimary = cs.onPrimary,
            background = Color(0xFF0E1016),
            surface = Color(0xFF161820),
            onSurface = Color(0xFFF4F5F8),
            onSurfaceVariant = Color(0xFFA7ABB8),
            surfaceContainerLow = Color(0xFF181B24),
            surfaceContainerHigh = Color(0xFF232734),
            surfaceContainerHighest = Color(0xFF2D3140),
            tertiaryContainer = Color(0xFF262A36),
            outlineVariant = Color(0x28FFFFFF),
            error = cs.error,
            green = cs.green,
        )
    }

    var selectedId by remember { mutableStateOf<String?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    var popover by remember { mutableStateOf(EditorPopover.NONE) }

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
        if (item.keys.any(::isMouseCode)) onMouseBarVisibleChange(false)
        onKeysChange(keys + item)
        selectedId = item.id
        popover = EditorPopover.NONE
    }

    CompositionLocalProvider(
        LocalOchaColorScheme provides darkRuntimeScheme,
        LocalOchaGlass provides glassCfg.copy(hasWallpaper = true),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.24f))
                .pointerInput(Unit) {
                    detectTapGestures {
                        selectedId = null
                        popover = EditorPopover.NONE
                    }
                },
        ) {
            // Subtle alignment grid (brightens gently while dragging)
            Canvas(Modifier.fillMaxSize()) {
                val guide = Color.White.copy(alpha = if (isDragging) 0.14f else 0.05f)
                val center = Color.White.copy(alpha = if (isDragging) 0.26f else 0.10f)
                for (i in 1..3) {
                    val f = i / 4f
                    val col = if (i == 2) center else guide
                    drawLine(col, Offset(size.width * f, 0f), Offset(size.width * f, size.height), strokeWidth = 1f)
                    drawLine(col, Offset(0f, size.height * f), Offset(size.width, size.height * f), strokeWidth = 1f)
                }
            }

            // Draggable live controls canvas
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val canvasW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val canvasH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val effScale = scale.coerceIn(0.75f, 1.45f)

                for (btn in keys) {
                    if (btn.hidden) continue
                    key(btn.id) {
                    val isSel = btn.id == selectedId
                    val isPad = btn.pad != null
                    val wDp = (btn.width * effScale).dp
                    val hDp = (btn.height * effScale).dp
                    val wPx = with(density) { wDp.toPx() }
                    val hPx = with(density) { hDp.toPx() }
                    val travelW = (canvasW - wPx).coerceAtLeast(1f)
                    val travelH = (canvasH - hPx).coerceAtLeast(1f)
                    val leftPx = (travelW * btn.x).roundToInt()
                    val topPx = (travelH * btn.y).roundToInt()
                    val shape = if (btn.circle || isPad) CircleShape else OchaRoundedRectangle(14.dp)

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(leftPx, topPx) }
                            .size(wDp, hDp)
                            .clip(shape)
                            .background(
                                if (isSel) darkRuntimeScheme.primary.copy(alpha = 0.34f) else Color(0x5A161820),
                                shape,
                            )
                            .border(
                                width = if (isSel) 1.6.dp else 0.8.dp,
                                color = if (isSel) darkRuntimeScheme.primary else Color.White.copy(alpha = 0.34f),
                                shape = shape,
                            )
                            .pointerInput(btn.id, travelW, travelH) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    var totalDrag = Offset.Zero
                                    var startedDrag = false
                                    try {
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val change = ev.changes.firstOrNull { it.id == down.id }
                                                ?: ev.changes.firstOrNull()
                                                ?: break
                                            if (!change.pressed) {
                                                if (!startedDrag) {
                                                    selectedId = btn.id
                                                    popover = EditorPopover.NONE
                                                }
                                                break
                                            }
                                            val delta = change.positionChange()
                                            if (delta != Offset.Zero) {
                                                totalDrag += delta
                                                if (!startedDrag && hypot(totalDrag.x, totalDrag.y) > touchSlop) {
                                                    startedDrag = true
                                                    selectedId = btn.id
                                                    popover = EditorPopover.NONE
                                                    isDragging = true
                                                }
                                                if (startedDrag) {
                                                    change.consume()
                                                    val cur = latestKeys.firstOrNull { it.id == btn.id } ?: continue
                                                    var nx = (cur.x + delta.x / travelW).coerceIn(0f, 1f)
                                                    var ny = (cur.y + delta.y / travelH).coerceIn(0f, 1f)
                                                    if (abs(nx - 0.5f) < 0.012f) nx = 0.5f
                                                    if (abs(ny - 0.5f) < 0.016f) ny = 0.5f
                                                    latestOnKeysChange(
                                                        latestKeys.map {
                                                            if (it.id == btn.id) it.copy(x = nx, y = ny) else it
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    } finally {
                                        if (startedDrag) isDragging = false
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isPad) {
                            Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                                val c = Offset(size.width / 2f, size.height / 2f)
                                val r = size.minDimension * 0.32f
                                val col = Color.White.copy(alpha = 0.88f)
                                drawLine(col, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = 3f, cap = StrokeCap.Round)
                                drawLine(col, Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = 3f, cap = StrokeCap.Round)
                            }
                            val padTag = when (btn.pad) {
                                "wasd" -> "WASD"
                                "gamepad" -> "手柄"
                                "custom" -> "自定义"
                                else -> "方向"
                            }
                            OchaText(
                                padTag,
                                style = OchaTheme.textStyles.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White.copy(alpha = 0.82f),
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            ) {
                                OchaText(
                                    btn.label,
                                    style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (btn.keys.size > 1) {
                                    OchaText(
                                        "${btn.keys.size}键",
                                        style = OchaTheme.textStyles.labelSmall,
                                        color = darkRuntimeScheme.primary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }

            // Minimal floating top glass bar: [ 取消 | 添加  外观 | 完成 ]
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .padding(top = 8.dp, start = 10.dp, end = 10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .runtimeGlassSurface(backdrop, glassOn, OchaCapsule, Color(0x7E161820))
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TopBarAction(
                        icon = "x",
                        label = "取消",
                        tint = Color.White.copy(alpha = 0.78f),
                        active = false,
                        onClick = onCancel,
                    )
                    BarDivider()
                    TopBarAction(
                        icon = "plus",
                        label = "添加",
                        tint = if (popover == EditorPopover.ADD) darkRuntimeScheme.primary else Color.White.copy(alpha = 0.92f),
                        active = popover == EditorPopover.ADD,
                        onClick = {
                            selectedId = null
                            popover = if (popover == EditorPopover.ADD) EditorPopover.NONE else EditorPopover.ADD
                        },
                    )
                    if (hasEngineButtons && onAutoMapToggle != null) {
                        val hasMappedOnCanvas = keys.any { it.id.startsWith("eng_") }
                        val isOn = autoMapEnabled && hasMappedOnCanvas
                        TopBarAction(
                            icon = "sparkles",
                            label = "自动映射",
                            tint = if (isOn) darkRuntimeScheme.primary else Color.White.copy(alpha = 0.92f),
                            active = isOn,
                            onClick = {
                                selectedId = null
                                popover = EditorPopover.NONE
                                onAutoMapToggle(!isOn)
                            },
                        )
                    }
                    TopBarAction(
                        icon = "sliders-horizontal",
                        label = "外观",
                        tint = if (popover == EditorPopover.APPEARANCE) darkRuntimeScheme.primary else Color.White.copy(alpha = 0.92f),
                        active = popover == EditorPopover.APPEARANCE,
                        onClick = {
                            selectedId = null
                            popover = if (popover == EditorPopover.APPEARANCE) EditorPopover.NONE else EditorPopover.APPEARANCE
                        },
                    )
                    BarDivider()
                    TopBarAction(
                        icon = "check",
                        label = "完成",
                        tint = darkRuntimeScheme.primary,
                        active = true,
                        onClick = onDone,
                    )
                }
            }

            // Subtle idle hint
            AnimatedVisibility(
                visible = selectedKey == null && popover == EditorPopover.NONE && !isDragging,
                enter = fadeIn(tween(140)),
                exit = fadeOut(tween(80)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(bottom = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .runtimeGlassSurface(backdrop, glassOn, OchaCapsule, Color(0x60161820))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    OchaText(
                        if (keys.isEmpty()) "点上方添加按键" else "拖动调整  点按编辑",
                        style = OchaTheme.textStyles.labelSmall,
                        color = Color.White.copy(alpha = 0.74f),
                    )
                }
            }

            // Compact docked 2-tab inspector for the selected button/stick
            val dockAtTop = selectedKey != null && selectedKey.y > 0.56f
            AnimatedVisibility(
                visible = selectedKey != null && !isDragging && popover == EditorPopover.NONE,
                enter = fadeIn(tween(130)) + scaleIn(initialScale = 0.95f, animationSpec = tween(140)),
                exit = fadeOut(tween(90)) + scaleOut(targetScale = 0.95f, animationSpec = tween(90)),
                modifier = Modifier
                    .align(if (dockAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 56.dp, bottom = 10.dp, start = 12.dp, end = 12.dp),
            ) {
                val key = selectedKey ?: return@AnimatedVisibility
                CompactControlDock(
                    backdrop = backdrop,
                    glassOn = glassOn,
                    key = key,
                    actions = actions,
                    onReplace = { next ->
                        onKeysChange(keys.map { if (it.id == key.id) next else it })
                    },
                    onDuplicate = {
                        addKey(
                            key.copy(
                                id = nextId(if (key.pad != null) "stick" else "btn"),
                                x = (key.x + 0.06f).coerceIn(0.05f, 0.95f),
                                y = (key.y + 0.06f).coerceIn(0.05f, 0.95f),
                            ),
                        )
                    },
                    onDelete = {
                        onKeysChange(keys.filterNot { it.id == key.id })
                        selectedId = null
                    },
                    onClose = { selectedId = null },
                )
            }

            // Compact top-anchored popovers (Add / Appearance)
            AnimatedVisibility(
                visible = popover != EditorPopover.NONE && !isDragging,
                enter = fadeIn(tween(130)) + scaleIn(initialScale = 0.95f, animationSpec = tween(140)),
                exit = fadeOut(tween(90)) + scaleOut(targetScale = 0.95f, animationSpec = tween(90)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 56.dp, bottom = 10.dp, start = 12.dp, end = 12.dp),
            ) {
                when (popover) {
                    EditorPopover.ADD -> CompactAddPopover(
                        backdrop = backdrop,
                        glassOn = glassOn,
                        actions = actions,
                        onAdd = { item -> addKey(item) },
                        nextId = ::nextId,
                    )
                    EditorPopover.APPEARANCE -> CompactAppearancePopover(
                        backdrop = backdrop,
                        glassOn = glassOn,
                        opacity = opacity,
                        scale = scale,
                        mouseBarVisible = mouseBarVisible,
                        hasCustomMouse = keys.hasCustomMouseKey(),
                        hasEngineButtons = hasEngineButtons,
                        autoMapEnabled = autoMapEnabled,
                        onOpacityChange = onOpacityChange,
                        onScaleChange = onScaleChange,
                        onMouseBarVisibleChange = onMouseBarVisibleChange,
                        onAutoMapToggle = onAutoMapToggle,
                    )
                    EditorPopover.NONE -> Unit
                }
            }
        }
    }
}

@Composable
private fun BarDivider() {
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .width(0.6.dp)
            .height(16.dp)
            .background(Color.White.copy(alpha = 0.16f)),
    )
}

@Composable
private fun TopBarAction(
    icon: String,
    label: String,
    tint: Color,
    active: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(OchaCapsule)
            .background(if (active) tint.copy(alpha = 0.20f) else Color.Transparent, OchaCapsule)
            .ochaPressScale(interaction, 0.94f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OchaIcon(icon, tint = tint, size = 13.dp)
        OchaText(
            text = label,
            style = OchaTheme.textStyles.labelSmall.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

/**
 * Unified iOS-style borderless segmented capsule bar used inside both Add and Bind panels.
 */
@Composable
private fun GlassSegmentBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(OchaCapsule)
            .background(Color.White.copy(alpha = 0.08f), OchaCapsule)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        labels.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .clip(OchaCapsule)
                    .background(if (selected) Color.White.copy(alpha = 0.18f) else Color.Transparent, OchaCapsule)
                    .clickable(interactionSource = interaction, indication = null) { onSelect(idx) },
                contentAlignment = Alignment.Center,
            ) {
                OchaText(
                    text = label,
                    style = OchaTheme.textStyles.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Clean, borderless frosted keycap — tactile press scale, soft translucent fill, crisp typography.
 */
@Composable
private fun FrostedKeycap(
    label: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = OchaRoundedRectangle(11.dp)
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(
                if (selected) cs.primary.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.10f),
                shape,
            )
            .ochaPressScale(interaction, 0.93f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            text = label,
            style = OchaTheme.textStyles.footnote.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) Color.White else Color.White.copy(alpha = 0.92f),
            maxLines = 1,
        )
    }
}

/**
 * Compact 2-tab docked inspector (`键位` | `样式`):
 * Zero nested accordions, 1-tap toggle for single/combo keys & 4-way stick directions.
 */
@Composable
private fun CompactControlDock(
    backdrop: Backdrop,
    glassOn: Boolean,
    key: OverlayKey,
    actions: Map<String, NativeBridge.PluginAction>,
    onReplace: (OverlayKey) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    var tab by remember(key.id) { mutableStateOf(InspectorTab.BIND) }
    var activeDir by remember(key.id) { mutableStateOf("up") }
    var labelDraft by remember(key.id) { mutableStateOf(key.label) }
    var customNamed by remember(key.id) { mutableStateOf(false) }

    LaunchedEffect(key.label) {
        if (key.label != labelDraft && labelDraft.isNotBlank()) labelDraft = key.label
    }

    val isPad = key.pad != null
    val summaryText = remember(key, actions) {
        if (isPad) {
            when (key.pad) {
                "wasd" -> "WASD"
                "gamepad" -> "手柄"
                "custom" -> "自定义"
                else -> "方向键"
            }
        } else {
            InputCatalog.shortLabelForCodes(key.keys, actions)
        }
    }

    Column(
        modifier = Modifier
            .widthIn(min = 310.dp, max = 456.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(22.dp), Color(0x8C161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Integrated compact header: [ 键位 | 样式 ]   summary   [ 复制 ][ 删除 ][ 关闭 ]
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(OchaCapsule)
                    .background(Color.White.copy(alpha = 0.08f), OchaCapsule)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                DockTabPill("键位", tab == InspectorTab.BIND) { tab = InspectorTab.BIND }
                DockTabPill("样式", tab == InspectorTab.STYLE) { tab = InspectorTab.STYLE }
            }

            OchaText(
                text = summaryText,
                style = OchaTheme.textStyles.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = Color.White.copy(alpha = 0.68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MiniGlassIcon("copy", Color.White.copy(alpha = 0.85f), onDuplicate)
                MiniGlassIcon("trash-2", Color(0xFFFF6961), onDelete)
                MiniGlassIcon("x", Color.White.copy(alpha = 0.72f), onClose)
            }
        }

        if (tab == InspectorTab.BIND) {
            if (!isPad) {
                // Current bound keys / combo strip (tap any pill to remove)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (key.keys.isEmpty()) {
                        OchaText(
                            "点下方选择键位",
                            style = OchaTheme.textStyles.labelSmall,
                            color = Color.White.copy(alpha = 0.48f),
                        )
                    } else {
                        key.keys.forEachIndexed { idx, code ->
                            if (idx > 0) {
                                OchaText("+", style = OchaTheme.textStyles.labelSmall, color = Color.White.copy(alpha = 0.42f))
                            }
                            Row(
                                modifier = Modifier
                                    .clip(OchaCapsule)
                                    .background(cs.primary.copy(alpha = 0.28f), OchaCapsule)
                                    .clickable {
                                        val next = key.keys.filterIndexed { i, _ -> i != idx }
                                        val autoLabel = if (!customNamed && next.isNotEmpty()) {
                                            InputCatalog.shortLabelForCodes(next, actions)
                                        } else key.label
                                        onReplace(key.copy(keys = next, label = autoLabel))
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OchaText(
                                    InputCatalog.displayLabel(code, actions),
                                    style = OchaTheme.textStyles.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                )
                                OchaIcon("x", tint = Color.White.copy(alpha = 0.68f), size = 10.dp)
                            }
                        }
                    }
                }

                OneTapKeyGrid(
                    actions = actions,
                    selectedCodes = key.keys.toSet(),
                    onToggle = { code ->
                        val next = if (code in key.keys) {
                            key.keys - code
                        } else if (key.keys.size < InputSpec.MAX_CHORD) {
                            key.keys + code
                        } else {
                            key.keys.drop(1) + code
                        }
                        val autoLabel = if (!customNamed && next.isNotEmpty()) {
                            InputCatalog.shortLabelForCodes(next, actions)
                        } else key.label
                        onReplace(key.copy(keys = next, label = autoLabel))
                    },
                )
            } else {
                // Directional stick presets
                val modes = listOf("arrows" to "方向键", "wasd" to "WASD", "gamepad" to "手柄", "custom" to "自定义")
                val modeIdx = modes.indexOfFirst { it.first == key.pad }.coerceAtLeast(0)
                GlassSegmentBar(
                    labels = modes.map { it.second },
                    selectedIndex = modeIdx,
                    onSelect = { idx ->
                        val mode = modes[idx].first
                        val baseDirs = when (mode) {
                            "arrows", "wasd", "gamepad" -> InputCatalog.padDefaults(mode)
                            else -> key.directions.ifEmpty { InputCatalog.padDefaults("arrows") }
                        }
                        onReplace(key.copy(pad = mode, directions = if (mode == "custom") baseDirs else emptyMap()))
                    },
                )

                // 4 direction selector pills
                val resolvedDirs = InputCatalog.resolvePadDirections(key)
                val dirOrder = listOf("up" to "↑", "down" to "↓", "left" to "←", "right" to "→")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for ((dirKey, sym) in dirOrder) {
                        val bound = resolvedDirs[dirKey].orEmpty()
                        val selected = activeDir == dirKey
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(OchaRoundedRectangle(9.dp))
                                .background(
                                    if (selected) cs.primary.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
                                    OchaRoundedRectangle(9.dp),
                                )
                                .clickable { activeDir = dirKey }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            OchaText(
                                "$sym ${InputCatalog.shortLabelForCodes(bound, actions)}",
                                style = OchaTheme.textStyles.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                val currentDirCodes = resolvedDirs[activeDir].orEmpty()
                OneTapKeyGrid(
                    actions = actions,
                    selectedCodes = currentDirCodes.toSet(),
                    onToggle = { code ->
                        val nextCodes = if (code in currentDirCodes) {
                            currentDirCodes - code
                        } else if (currentDirCodes.size < InputSpec.MAX_CHORD) {
                            currentDirCodes + code
                        } else {
                            currentDirCodes.drop(1) + code
                        }
                        val nextDirs = resolvedDirs.toMutableMap().apply { put(activeDir, nextCodes) }
                        onReplace(key.copy(pad = "custom", directions = nextDirs))
                    },
                )
            }
        } else {
            // Tab STYLE: inline label + shape + size sliders
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(OchaRoundedRectangle(10.dp))
                        .background(Color.White.copy(alpha = 0.09f))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (labelDraft.isEmpty()) {
                        OchaText("名称", style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.38f))
                    }
                    BasicTextField(
                        value = labelDraft,
                        onValueChange = { next ->
                            val clipped = next.take(InputSpec.MAX_LABEL)
                            labelDraft = clipped
                            customNamed = true
                            if (clipped.isNotBlank()) onReplace(key.copy(label = clipped))
                        },
                        singleLine = true,
                        textStyle = OchaTheme.textStyles.footnote.copy(color = Color.White),
                        cursorBrush = SolidColor(cs.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (!isPad) {
                    Row(
                        modifier = Modifier
                            .clip(OchaCapsule)
                            .background(Color.White.copy(alpha = 0.08f), OchaCapsule)
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        DockTabPill("圆形", key.circle) {
                            val sz = min(key.width, key.height).coerceIn(40f, 88f)
                            onReplace(key.copy(circle = true, width = sz, height = sz))
                        }
                        DockTabPill("胶囊", !key.circle) {
                            onReplace(key.copy(circle = false, width = key.width.coerceAtLeast(58f), height = key.height.coerceIn(34f, 64f)))
                        }
                    }
                }
            }

            if (isPad) {
                CompactSlider(
                    label = "大小",
                    valueText = "${key.width.roundToInt()}",
                    value = key.width,
                    range = 88f..176f,
                    onChange = { v -> onReplace(key.copy(width = v, height = v)) },
                )
            } else if (key.circle) {
                CompactSlider(
                    label = "大小",
                    valueText = "${key.width.roundToInt()}",
                    value = key.width,
                    range = 38f..92f,
                    onChange = { v -> onReplace(key.copy(width = v, height = v)) },
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CompactSlider(
                        label = "宽",
                        valueText = "${key.width.roundToInt()}",
                        value = key.width,
                        range = 42f..150f,
                        onChange = { v -> onReplace(key.copy(width = v)) },
                        modifier = Modifier.weight(1f),
                    )
                    CompactSlider(
                        label = "高",
                        valueText = "${key.height.roundToInt()}",
                        value = key.height,
                        range = 30f..86f,
                        onChange = { v -> onReplace(key.copy(height = v)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(26.dp)
            .clip(OchaCapsule)
            .background(if (selected) Color.White.copy(alpha = 0.20f) else Color.Transparent, OchaCapsule)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            text = label,
            style = OchaTheme.textStyles.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) Color.White else Color.White.copy(alpha = 0.62f),
            maxLines = 1,
        )
    }
}

/**
 * Tight 1-tap keycap grid using the unified borderless segmented bar + frosted keycaps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OneTapKeyGrid(
    actions: Map<String, NativeBridge.PluginAction>,
    selectedCodes: Set<String>,
    onToggle: (String) -> Unit,
) {
    val hasActions = actions.isNotEmpty()
    val tabs = remember(hasActions) {
        if (hasActions) listOf("鼠键", "手柄", "键盘", "动作") else listOf("鼠键", "手柄", "键盘")
    }
    var cat by remember { mutableIntStateOf(0) }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        GlassSegmentBar(labels = tabs, selectedIndex = cat, onSelect = { cat = it })

        val items = remember(cat, actions) {
            when (cat) {
                0 -> InputCatalog.mouse
                1 -> InputCatalog.gamepad
                2 -> InputCatalog.keyboard
                else -> actions.values.sortedBy { it.id }.map { KeyOption(it.target, it.label) }
            }
        }

        if (cat == 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (opt in items) {
                    FrostedKeycap(
                        label = opt.label,
                        selected = opt.code in selectedCodes,
                        modifier = Modifier.weight(1f),
                        onClick = { onToggle(opt.code) },
                    )
                }
            }
        } else {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 96.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (opt in items) {
                    FrostedKeycap(
                        label = opt.label,
                        selected = opt.code in selectedCodes,
                        onClick = { onToggle(opt.code) },
                    )
                }
            }
        }
    }
}

/**
 * Clean, borderless liquid-glass Add tray:
 * Segmented capsule switcher (`鼠键 | 摇杆 | 手柄 | 键盘 [+ 动作]`) + uniform frosted keycaps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactAddPopover(
    backdrop: Backdrop,
    glassOn: Boolean,
    actions: Map<String, NativeBridge.PluginAction>,
    onAdd: (OverlayKey) -> Unit,
    nextId: (String) -> String,
) {
    val hasActions = actions.isNotEmpty()
    val tabs = remember(hasActions) {
        if (hasActions) listOf("鼠键", "摇杆", "手柄", "键盘", "动作")
        else listOf("鼠键", "摇杆", "手柄", "键盘")
    }
    var cat by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .widthIn(min = 310.dp, max = 440.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(22.dp), Color(0x8C161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        GlassSegmentBar(labels = tabs, selectedIndex = cat, onSelect = { cat = it })

        when (cat) {
            0 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FrostedKeycap("左键", modifier = Modifier.weight(1f)) {
                        onAdd(OverlayKey.bar(nextId("ml"), listOf(CODE_MOUSE_LEFT), "左键", 0.72f, 0.72f, 64f))
                    }
                    FrostedKeycap("中键", modifier = Modifier.weight(1f)) {
                        onAdd(OverlayKey.bar(nextId("mm"), listOf(CODE_MOUSE_MIDDLE), "中键", 0.80f, 0.72f, 60f))
                    }
                    FrostedKeycap("右键", modifier = Modifier.weight(1f)) {
                        onAdd(OverlayKey.bar(nextId("mr"), listOf(CODE_MOUSE_RIGHT), "右键", 0.88f, 0.72f, 64f))
                    }
                    FrostedKeycap("组合键", modifier = Modifier.weight(1f)) {
                        onAdd(OverlayKey.bar(nextId("combo"), listOf("ControlLeft", "KeyZ"), "组合", 0.50f, 0.76f, 68f))
                    }
                }
            }
            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FrostedKeycap("方向键", modifier = Modifier.weight(1f)) {
                        onAdd(OverlayKey.stick(nextId("stick"), "arrows", "摇杆", 0.16f, 0.72f))
                    }
                    FrostedKeycap("WASD", modifier = Modifier.weight(1f)) {
                        onAdd(OverlayKey.stick(nextId("stick"), "wasd", "摇杆", 0.16f, 0.72f))
                    }
                    FrostedKeycap("手柄", modifier = Modifier.weight(1f)) {
                        onAdd(OverlayKey.stick(nextId("stick"), "gamepad", "摇杆", 0.16f, 0.72f))
                    }
                    FrostedKeycap("自定义", modifier = Modifier.weight(1f)) {
                        onAdd(
                            OverlayKey.stick(
                                nextId("stick"),
                                "custom",
                                "摇杆",
                                0.16f,
                                0.72f,
                                directions = InputCatalog.padDefaults("arrows"),
                            ),
                        )
                    }
                }
            }
            2 -> {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 148.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (opt in InputCatalog.gamepad) {
                        FrostedKeycap(opt.label) {
                            val isBar = opt.code == "GamepadStart" || opt.code == "GamepadSelect"
                            val item = if (isBar) {
                                OverlayKey.bar(nextId("gp"), listOf(opt.code), opt.label, 0.50f, 0.86f, 66f)
                            } else {
                                OverlayKey.round(nextId("gp"), listOf(opt.code), opt.label, 0.82f, 0.72f, 54f)
                            }
                            onAdd(item)
                        }
                    }
                }
            }
            3 -> {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 148.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (opt in InputCatalog.keyboard) {
                        FrostedKeycap(opt.label) {
                            val isRound = opt.label.length == 1
                            val item = if (isRound) {
                                OverlayKey.round(nextId("kb"), listOf(opt.code), opt.label, 0.78f, 0.72f, 50f)
                            } else {
                                OverlayKey.bar(nextId("kb"), listOf(opt.code), opt.label, 0.78f, 0.72f, 62f)
                            }
                            onAdd(item)
                        }
                    }
                }
            }
            else -> {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 148.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (act in actions.values.sortedBy { it.id }) {
                        FrostedKeycap(act.label) {
                            onAdd(OverlayKey.bar(nextId("act"), listOf(act.target), act.label.take(InputSpec.MAX_LABEL), 0.50f, 0.80f, 72f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactAppearancePopover(
    backdrop: Backdrop,
    glassOn: Boolean,
    opacity: Float,
    scale: Float,
    mouseBarVisible: Boolean,
    hasCustomMouse: Boolean,
    hasEngineButtons: Boolean,
    autoMapEnabled: Boolean,
    onOpacityChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onMouseBarVisibleChange: (Boolean) -> Unit,
    onAutoMapToggle: ((Boolean) -> Unit)?,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 290.dp, max = 380.dp)
            .runtimeGlassSurface(backdrop, glassOn, OchaRoundedRectangle(22.dp), Color(0x8C161820))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CompactSlider(
                label = "透明度",
                valueText = "${(opacity * 100).roundToInt()}%",
                value = opacity,
                range = 0.25f..1f,
                onChange = onOpacityChange,
                modifier = Modifier.weight(1f),
            )
            CompactSlider(
                label = "缩放",
                valueText = "${(scale * 100).roundToInt()}%",
                value = scale,
                range = 0.75f..1.45f,
                onChange = onScaleChange,
                modifier = Modifier.weight(1f),
            )
        }
        if (hasEngineButtons && onAutoMapToggle != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OchaText("自动映射", style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.90f))
                OchaSwitch(checked = autoMapEnabled, onCheckedChange = onAutoMapToggle)
            }
        }
        if (!hasCustomMouse) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OchaText("快捷鼠键", style = OchaTheme.textStyles.footnote, color = Color.White.copy(alpha = 0.90f))
                OchaSwitch(checked = mouseBarVisible, onCheckedChange = onMouseBarVisibleChange)
            }
        }
    }
}

@Composable
private fun MiniGlassIcon(icon: String, tint: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f), CircleShape)
            .ochaPressScale(interaction, 0.90f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        OchaIcon(icon, tint = tint, size = 13.dp)
    }
}

@Composable
private fun CompactSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OchaText(label, style = OchaTheme.textStyles.labelSmall, color = Color.White.copy(alpha = 0.80f))
            OchaText(
                valueText,
                style = OchaTheme.textStyles.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.62f),
            )
        }
        OchaGlassSlider(value = value, onValueChange = onChange, valueRange = range)
    }
}
