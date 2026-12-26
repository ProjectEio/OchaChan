package dev.ocha.ui.screens

import android.content.res.Configuration
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.ocha.PluginHostActivity
import dev.ocha.core.ContainerProfile
import dev.ocha.core.InputMode
import dev.ocha.core.OchaAccentPreset
import dev.ocha.core.OverlayKey
import dev.ocha.core.SurfaceMode
import dev.ocha.ui.kit.LocalInGlassOverlay
import dev.ocha.ui.kit.LocalOchaBackdrop
import dev.ocha.ui.kit.LocalOchaColorScheme
import dev.ocha.ui.kit.LocalOchaGlass
import dev.ocha.ui.kit.OchaColorScheme
import dev.ocha.ui.kit.OchaGlassConfig
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Method
import java.nio.charset.StandardCharsets
import kotlin.math.hypot
import kotlin.math.min

/**
 * Controller shared between PluginHostActivity (Java) and its Compose liquid-glass HUD overlay.
 * Gives every isolated plugin delegate (such as PVZ Fusion / UnityPlayer) the exact same Back HUD,
 * live Layout & Mapping Editor, Pointer/Trackpad L/M/R mouse bar, and hardware remapping as native engines.
 */
class PluginHostOverlayController(
    private val activity: PluginHostActivity,
    private val delegateContainer: FrameLayout,
    private val gameId: String?,
    initialProfile: ContainerProfile,
) {
    internal var profile by mutableStateOf(initialProfile)
    internal var menuOpen by mutableStateOf(false)
    internal var layoutEditing by mutableStateOf(false)
    internal var showConfirmExit by mutableStateOf(false)
    internal var controlsHidden by mutableStateOf(false)
    internal var activePointer by mutableStateOf(initialProfile.pointer)

    internal var cursorX by mutableFloatStateOf(0.5f)
    internal var cursorY by mutableFloatStateOf(0.5f)
    internal var cursorPressed by mutableStateOf(false)
    internal var cursorClickToken by mutableIntStateOf(0)
    internal var cursorClickType by mutableIntStateOf(0)
    internal var lastTouchAt by mutableLongStateOf(System.currentTimeMillis())
    internal var lastCursorMoveAt by mutableLongStateOf(System.currentTimeMillis())

    internal var draftKeys by mutableStateOf<List<OverlayKey>>(emptyList())
    internal var draftOpacity by mutableFloatStateOf(initialProfile.opacity)
    internal var draftScale by mutableFloatStateOf(initialProfile.buttonScale)
    internal var draftMouseBar by mutableStateOf(initialProfile.mouseBarVisible)

    private var heldMouseButtons: Int = 0
    private var mouseDownTime: Long = 0L
    private var cachedInjectTarget: Pair<View, Method>? = null

    fun currentProfileJson(): String = profile.toJson().toString()

    internal fun persistProfile(next: ContainerProfile) {
        profile = next
        val id = gameId ?: return
        runCatching {
            val out = File(activity.filesDir, "player-profile-$id.json")
            out.writeText(next.toJson().toString(), StandardCharsets.UTF_8)
        }
    }

    internal fun restoreGameFocusAndBars() {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        delegateContainer.post {
            val child = if (delegateContainer.childCount > 0) delegateContainer.getChildAt(0) else delegateContainer
            child.requestFocus()
        }
    }

    fun onBackPressed() {
        when {
            layoutEditing -> {
                layoutEditing = false
                restoreGameFocusAndBars()
            }
            showConfirmExit -> showConfirmExit = false
            menuOpen -> {
                menuOpen = false
                restoreGameFocusAndBars()
            }
            else -> menuOpen = true
        }
    }

    /**
     * Prevents physical keys from leaking into the game while the HUD menu is open.
     */
    fun onPhysicalKeyEvent(event: KeyEvent): Boolean {
        return menuOpen
    }

    private fun resolveUnityInjector(): Pair<View, Method>? {
        cachedInjectTarget?.let { (v, m) ->
            if (v.isAttachedToWindow) return v to m
            cachedInjectTarget = null
        }
        fun walk(view: View): Pair<View, Method>? {
            if (view.javaClass.name.contains("UnityPlayer")) {
                val m = runCatching {
                    view.javaClass.getMethod("injectEvent", InputEvent::class.java)
                }.getOrNull()
                if (m != null) return view to m
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    walk(view.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        return walk(delegateContainer)?.also { cachedInjectTarget = it }
    }

    private fun injectInputEvent(ev: InputEvent) {
        val unity = resolveUnityInjector()
        if (unity != null) {
            runCatching { unity.second.invoke(unity.first, ev) }
            return
        }
        when (ev) {
            is KeyEvent -> activity.dispatchSyntheticKeyToDelegate(ev)
            is MotionEvent -> {
                val a = ev.actionMasked
                if (a == MotionEvent.ACTION_HOVER_MOVE || a == MotionEvent.ACTION_HOVER_ENTER ||
                    a == MotionEvent.ACTION_HOVER_EXIT || a == MotionEvent.ACTION_SCROLL
                ) {
                    delegateContainer.dispatchGenericMotionEvent(ev)
                } else {
                    delegateContainer.dispatchTouchEvent(ev)
                }
            }
        }
    }

    internal fun dispatchMouseMove(nx: Float, ny: Float) {
        cursorX = nx.coerceIn(0f, 1f)
        cursorY = ny.coerceIn(0f, 1f)
        lastCursorMoveAt = System.currentTimeMillis()
        val w = delegateContainer.width.toFloat()
        val h = delegateContainer.height.toFloat()
        if (w <= 1f || h <= 1f) return
        val px = cursorX * w
        val py = cursorY * h
        val now = SystemClock.uptimeMillis()
        val action = if (heldMouseButtons != 0) MotionEvent.ACTION_MOVE else MotionEvent.ACTION_HOVER_MOVE
        val ev = obtainMouseMotionEvent(
            downTime = if (heldMouseButtons != 0) mouseDownTime else now,
            eventTime = now,
            action = action,
            buttonState = heldMouseButtons,
            px = px,
            py = py,
        )
        try {
            injectInputEvent(ev)
        } finally {
            ev.recycle()
        }
    }

    internal fun dispatchMouseButton(code: String, down: Boolean) {
        lastTouchAt = System.currentTimeMillis()
        lastCursorMoveAt = lastTouchAt
        val bit = when (code) {
            CODE_MOUSE_LEFT -> MotionEvent.BUTTON_PRIMARY
            CODE_MOUSE_RIGHT -> MotionEvent.BUTTON_SECONDARY
            CODE_MOUSE_MIDDLE -> MotionEvent.BUTTON_TERTIARY
            else -> return
        }
        when (code) {
            CODE_MOUSE_LEFT -> {
                cursorPressed = down
                if (!down) {
                    cursorClickType = 0
                    cursorClickToken++
                }
            }
            CODE_MOUSE_RIGHT -> if (!down) {
                cursorClickType = 1
                cursorClickToken++
            }
            CODE_MOUSE_MIDDLE -> if (!down) {
                cursorClickType = 2
                cursorClickToken++
            }
        }
        val w = delegateContainer.width.toFloat()
        val h = delegateContainer.height.toFloat()
        if (w <= 1f || h <= 1f) return
        val px = cursorX * w
        val py = cursorY * h
        val now = SystemClock.uptimeMillis()
        val prevHeld = heldMouseButtons
        val nextHeld = if (down) (prevHeld or bit) else (prevHeld and bit.inv())
        if (nextHeld == prevHeld) return

        // Update mouse position before click down so Input.mousePosition matches cursor on the same frame.
        if (down && prevHeld == 0) {
            val hover = obtainMouseMotionEvent(now, now, MotionEvent.ACTION_HOVER_MOVE, 0, px, py)
            try { injectInputEvent(hover) } finally { hover.recycle() }
            mouseDownTime = now
        }

        val action = when {
            down && prevHeld == 0 -> MotionEvent.ACTION_DOWN
            !down && nextHeld == 0 -> MotionEvent.ACTION_UP
            else -> MotionEvent.ACTION_MOVE
        }
        val ev = obtainMouseMotionEvent(mouseDownTime, now, action, nextHeld, px, py)
        heldMouseButtons = nextHeld
        try {
            injectInputEvent(ev)
        } finally {
            ev.recycle()
        }
    }

    internal fun dispatchOchaCode(code: String, down: Boolean) {
        lastTouchAt = System.currentTimeMillis()
        if (code == CODE_MOUSE_LEFT || code == CODE_MOUSE_RIGHT || code == CODE_MOUSE_MIDDLE) {
            dispatchMouseButton(code, down)
            return
        }
        val keyCode = ochaCodeToAndroidKeyCode(code) ?: return
        val now = SystemClock.uptimeMillis()
        val action = if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        val source = if (code.startsWith("Gamepad")) InputDevice.SOURCE_GAMEPAD else InputDevice.SOURCE_KEYBOARD
        val ev = KeyEvent(now, now, action, keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, source)
        injectInputEvent(ev)
    }

    internal fun openLayoutEditor() {
        draftKeys = if (profile.inputMode == InputMode.LAYOUT) profile.customKeys else emptyList()
        draftOpacity = profile.opacity
        draftScale = profile.buttonScale
        draftMouseBar = profile.mouseBarVisible
        menuOpen = false
        layoutEditing = true
    }

    internal fun commitLayoutEditor() {
        layoutEditing = false
        if (draftKeys.isNotEmpty()) controlsHidden = false
        persistProfile(
            profile.copy(
                inputMode = if (draftKeys.isNotEmpty()) InputMode.LAYOUT else InputMode.DIRECT,
                customKeys = draftKeys,
                opacity = draftOpacity,
                buttonScale = draftScale,
                mouseBarVisible = draftMouseBar && !draftKeys.hasCustomMouseKey(),
            ),
        )
        restoreGameFocusAndBars()
    }

    internal fun requestExit() {
        activity.finishFromOverlay(currentProfileJson())
    }

    private fun obtainMouseMotionEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        buttonState: Int,
        px: Float,
        py: Float,
    ): MotionEvent {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = px
                y = py
                pressure = if (buttonState != 0) 1f else 0f
                size = 1f
            },
        )
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            props,
            coords,
            0,
            buttonState,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0,
        )
    }
}

object PluginHostOverlay {
    @JvmStatic
    fun attach(
        activity: PluginHostActivity,
        rootContainer: FrameLayout,
        delegateContainer: FrameLayout,
    ): PluginHostOverlayController {
        val intent = activity.intent
        val gameId = intent.getStringExtra("game")
        val initialProfile = runCatching {
            val raw = intent.getStringExtra("profile_json")
            if (!raw.isNullOrEmpty()) ContainerProfile.fromJson(JSONObject(raw)) else ContainerProfile()
        }.getOrElse { ContainerProfile() }
        val accent = OchaAccentPreset.fromName(intent.getStringExtra("accent_id"))
        val glassEnabled = intent.getBooleanExtra("glass_enabled", true)

        val controller = PluginHostOverlayController(
            activity = activity,
            delegateContainer = delegateContainer,
            gameId = gameId,
            initialProfile = initialProfile,
        )

        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                PluginHostOverlayContent(
                    controller = controller,
                    accent = accent,
                    glassEnabled = glassEnabled,
                )
            }
        }
        rootContainer.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        composeView.bringToFront()
        return controller
    }
}

@Composable
private fun PluginHostOverlayContent(
    controller: PluginHostOverlayController,
    accent: OchaAccentPreset,
    glassEnabled: Boolean,
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val profile = controller.profile
    val activePointer = controller.activePointer
    val menuOpen = controller.menuOpen
    val layoutEditing = controller.layoutEditing
    val controlsHidden = controller.controlsHidden

    val latestMenuOpen by rememberUpdatedState(menuOpen)
    val latestLayoutEditing by rememberUpdatedState(layoutEditing)
    val latestPointerSpeed by rememberUpdatedState(profile.pointerSpeed)

    val activeOverlayKeys = remember(profile.inputMode, profile.customKeys) {
        if (profile.inputMode == InputMode.LAYOUT) profile.customKeys else emptyList()
    }
    val hasCustomMouseKey = remember(activeOverlayKeys) { activeOverlayKeys.hasCustomMouseKey() }
    val showQuickMouseBar = activePointer != SurfaceMode.TOUCH && profile.mouseBarVisible && !hasCustomMouseKey
    val hasOverlayControls = activeOverlayKeys.isNotEmpty()
    val anyOnScreenButtons = (hasOverlayControls && !controlsHidden) ||
        (showQuickMouseBar && !controlsHidden)

    var controlsIdle by remember { mutableStateOf(false) }
    var cursorIdle by remember { mutableStateOf(false) }

    LaunchedEffect(controller.lastTouchAt, profile.fadeDelay, anyOnScreenButtons, layoutEditing) {
        controlsIdle = false
        if (profile.fadeDelay > 0 && anyOnScreenButtons && !layoutEditing) {
            delay(profile.fadeDelay * 1000L)
            controlsIdle = true
        }
    }

    LaunchedEffect(controller.lastCursorMoveAt, activePointer, controller.cursorPressed) {
        cursorIdle = false
        if (activePointer == SurfaceMode.MOUSE && !controller.cursorPressed) {
            delay(3800L)
            cursorIdle = true
        }
    }

    val effectiveOpacity by animateFloatAsState(
        targetValue = if (controlsIdle) (profile.opacity * 0.28f).coerceAtLeast(0.12f) else profile.opacity,
        animationSpec = spring(stiffness = 220f),
        label = "pluginControlsFade",
    )

    val runtimeDarkScheme = remember(accent) {
        val primary = lerp(accent.primary, Color.White, 0.24f)
        OchaColorScheme(
            isDark = true,
            primary = primary,
            onPrimary = Color(0xFF141416),
            background = Color(0xFF141416),
            surface = Color(0xFF1C1C1E),
            onSurface = Color(0xFFF5F5F7),
            onSurfaceVariant = Color(0xFF98989F),
            surfaceContainerLow = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF2C2C2E),
            surfaceContainerHighest = Color(0xFF3A3A3C),
            tertiaryContainer = Color.White.copy(alpha = 0.14f),
            outlineVariant = Color.White.copy(alpha = 0.12f),
            error = Color(0xFFFF5A5F),
            green = Color(0xFF34C759),
        )
    }

    val backdrop = rememberLayerBackdrop()

    // Only intercept fullscreen touch gestures when in POINTER (MOUSE) or TRACKPAD mode.
    // In native TOUCH mode, touches outside virtual controls pass 100% natively to the plugin game.
    val pointerOrTrackpadModifier = when (activePointer) {
        SurfaceMode.MOUSE -> Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                var activeId: Long? = null
                var downPos = Offset.Zero
                var downAt = 0L
                var maxFingers = 0
                var leftDownSent = false
                val slop = viewConfiguration.touchSlop
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Main)
                    if (latestMenuOpen || latestLayoutEditing) continue
                    if (ev.changes.any { it.isConsumed }) continue
                    val pressed = ev.changes.filter { it.pressed }
                    if (pressed.size > maxFingers) maxFingers = pressed.size

                    if (activeId == null) {
                        val down = pressed.firstOrNull() ?: continue
                        activeId = down.id.value
                        downPos = down.position
                        downAt = System.currentTimeMillis()
                        maxFingers = pressed.size
                        leftDownSent = false
                        if (size.width > 0 && size.height > 0 && maxFingers == 1) {
                            val nx = (down.position.x / size.width).coerceIn(0f, 1f)
                            val ny = (down.position.y / size.height).coerceIn(0f, 1f)
                            controller.dispatchMouseMove(nx, ny)
                            controller.dispatchMouseButton(CODE_MOUSE_LEFT, true)
                            leftDownSent = true
                        }
                        ev.changes.forEach { it.consume() }
                    } else if (pressed.isEmpty()) {
                        val elapsed = System.currentTimeMillis() - downAt
                        if (maxFingers >= 3 && elapsed < 320L) {
                            if (leftDownSent) controller.dispatchMouseButton(CODE_MOUSE_LEFT, false)
                            controller.dispatchMouseButton(CODE_MOUSE_MIDDLE, true)
                            controller.dispatchMouseButton(CODE_MOUSE_MIDDLE, false)
                        } else if (maxFingers == 2 && elapsed < 320L) {
                            if (leftDownSent) controller.dispatchMouseButton(CODE_MOUSE_LEFT, false)
                            controller.dispatchMouseButton(CODE_MOUSE_RIGHT, true)
                            controller.dispatchMouseButton(CODE_MOUSE_RIGHT, false)
                        } else if (leftDownSent) {
                            controller.dispatchMouseButton(CODE_MOUSE_LEFT, false)
                        }
                        activeId = null
                        maxFingers = 0
                        leftDownSent = false
                        ev.changes.forEach { it.consume() }
                    } else {
                        if (maxFingers > 1 && leftDownSent) {
                            controller.dispatchMouseButton(CODE_MOUSE_LEFT, false)
                            leftDownSent = false
                        }
                        val ch = pressed.firstOrNull { it.id.value == activeId } ?: pressed.first()
                        if (maxFingers == 1 && size.width > 0 && size.height > 0) {
                            val nx = (ch.position.x / size.width).coerceIn(0f, 1f)
                            val ny = (ch.position.y / size.height).coerceIn(0f, 1f)
                            if (hypot(ch.position.x - downPos.x, ch.position.y - downPos.y) > slop || leftDownSent) {
                                controller.dispatchMouseMove(nx, ny)
                            }
                        }
                        ev.changes.forEach { it.consume() }
                    }
                }
            }
        }
        SurfaceMode.TRACKPAD -> Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                var activeId: Long? = null
                var downPos = Offset.Zero
                var prevPos = Offset.Zero
                var downAt = 0L
                var lastTapAt = 0L
                var moved = false
                var dragging = false
                var maxFingers = 0
                val slop = viewConfiguration.touchSlop
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Main)
                    if (latestMenuOpen || latestLayoutEditing) continue
                    if (ev.changes.any { it.isConsumed }) continue
                    val pressed = ev.changes.filter { it.pressed }
                    if (pressed.size > maxFingers) maxFingers = pressed.size

                    if (activeId == null) {
                        val down = pressed.firstOrNull() ?: continue
                        activeId = down.id.value
                        downPos = down.position
                        prevPos = down.position
                        downAt = System.currentTimeMillis()
                        moved = false
                        maxFingers = pressed.size
                        dragging = maxFingers == 1 && (downAt - lastTapAt) < 260L
                        controller.lastCursorMoveAt = downAt
                        if (dragging) controller.dispatchMouseButton(CODE_MOUSE_LEFT, true)
                        ev.changes.forEach { it.consume() }
                    } else if (pressed.isEmpty()) {
                        val now = System.currentTimeMillis()
                        if (dragging) {
                            controller.dispatchMouseButton(CODE_MOUSE_LEFT, false)
                        } else if (!moved && (now - downAt) < 280L) {
                            when {
                                maxFingers >= 3 -> {
                                    controller.dispatchMouseButton(CODE_MOUSE_MIDDLE, true)
                                    controller.dispatchMouseButton(CODE_MOUSE_MIDDLE, false)
                                }
                                maxFingers == 2 -> {
                                    controller.dispatchMouseButton(CODE_MOUSE_RIGHT, true)
                                    controller.dispatchMouseButton(CODE_MOUSE_RIGHT, false)
                                }
                                else -> {
                                    lastTapAt = now
                                    controller.dispatchMouseButton(CODE_MOUSE_LEFT, true)
                                    controller.dispatchMouseButton(CODE_MOUSE_LEFT, false)
                                }
                            }
                        }
                        activeId = null
                        dragging = false
                        maxFingers = 0
                        ev.changes.forEach { it.consume() }
                    } else {
                        if (maxFingers > 1 && dragging) {
                            controller.dispatchMouseButton(CODE_MOUSE_LEFT, false)
                            dragging = false
                        }
                        val ch = pressed.firstOrNull { it.id.value == activeId } ?: pressed.first()
                        if (ch.id.value != activeId) {
                            activeId = ch.id.value
                            prevPos = ch.position
                        } else if (maxFingers == 1) {
                            val delta = ch.position - prevPos
                            prevPos = ch.position
                            if (delta != Offset.Zero && size.width > 0 && size.height > 0) {
                                if (!moved && hypot(ch.position.x - downPos.x, ch.position.y - downPos.y) > slop) {
                                    moved = true
                                }
                                val speed = hypot(delta.x, delta.y)
                                val gain = (1.18f + (speed / 42f).coerceIn(0f, 0.72f)) * latestPointerSpeed.coerceIn(0.4f, 3.0f)
                                val baseSpan = min(size.width.toFloat(), size.height.toFloat()).coerceAtLeast(1f)
                                val aspect = (size.width.toFloat() / size.height.toFloat()).coerceAtLeast(1f)
                                val nx = (controller.cursorX + (delta.x / (baseSpan * aspect)) * gain).coerceIn(0f, 1f)
                                val ny = (controller.cursorY + (delta.y / baseSpan) * gain).coerceIn(0f, 1f)
                                controller.dispatchMouseMove(nx, ny)
                            }
                        }
                        ev.changes.forEach { it.consume() }
                    }
                }
            }
        }
        SurfaceMode.TOUCH -> Modifier
    }

    CompositionLocalProvider(
        LocalOchaColorScheme provides runtimeDarkScheme,
        LocalOchaGlass provides OchaGlassConfig(glassEnabled = glassEnabled, blurEnabled = true, hasWallpaper = true),
        LocalOchaBackdrop provides backdrop,
        LocalInGlassOverlay provides true,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(pointerOrTrackpadModifier),
        ) {
            if (activePointer != SurfaceMode.TOUCH) {
                MouseCursorOverlay(
                    normX = controller.cursorX,
                    normY = controller.cursorY,
                    pressed = controller.cursorPressed,
                    clickToken = controller.cursorClickToken,
                    clickType = controller.cursorClickType,
                    dimmed = activePointer == SurfaceMode.MOUSE && cursorIdle && !controller.cursorPressed,
                )
            }

            if (!controlsHidden && !layoutEditing && activeOverlayKeys.isNotEmpty()) {
                OverlayControlsLayer(
                    keys = activeOverlayKeys,
                    opacity = effectiveOpacity,
                    scale = profile.buttonScale,
                    onKey = { code, down -> controller.dispatchOchaCode(code, down) },
                )
            }

            if (showQuickMouseBar && !controlsHidden && !layoutEditing && !menuOpen) {
                MouseQuickClickDock(
                    backdrop = backdrop,
                    opacity = effectiveOpacity,
                    onMouseButton = { code, down -> controller.dispatchMouseButton(code, down) },
                )
            }

            if (layoutEditing) {
                InGameLayoutEditor(
                    backdrop = backdrop,
                    keys = controller.draftKeys,
                    opacity = controller.draftOpacity,
                    scale = controller.draftScale,
                    mouseBarVisible = controller.draftMouseBar,
                    actions = emptyMap(),
                    onKeysChange = { controller.draftKeys = it },
                    onOpacityChange = { controller.draftOpacity = it },
                    onScaleChange = { controller.draftScale = it },
                    onMouseBarVisibleChange = { controller.draftMouseBar = it },
                    onCancel = {
                        controller.layoutEditing = false
                        controller.restoreGameFocusAndBars()
                    },
                    onDone = { controller.commitLayoutEditor() },
                )
            }

            RuntimeHudDock(
                visible = menuOpen && !layoutEditing,
                isLandscape = isLandscape,
                backdrop = backdrop,
                activePointer = activePointer,
                hasButtons = hasOverlayControls || showQuickMouseBar,
                buttonsShown = anyOnScreenButtons,
                confirmingExit = controller.showConfirmExit,
                onDismiss = {
                    controller.showConfirmExit = false
                    controller.menuOpen = false
                    controller.restoreGameFocusAndBars()
                },
                onSelectPointer = { next ->
                    controller.activePointer = next
                    controller.lastCursorMoveAt = System.currentTimeMillis()
                    controller.persistProfile(profile.copy(pointer = next))
                },
                onToggleButtons = {
                    controller.controlsHidden = !controller.controlsHidden
                },
                onEnterLayout = {
                    controller.openLayoutEditor()
                },
                onExitRequest = {
                    if (profile.confirmExit) controller.showConfirmExit = true
                    else controller.requestExit()
                },
                onCancelExit = { controller.showConfirmExit = false },
                onConfirmExit = { controller.requestExit() },
            )
        }
    }
}
