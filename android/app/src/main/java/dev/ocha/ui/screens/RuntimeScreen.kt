package dev.ocha.ui.screens

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp as floatLerp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.ocha.LocalGameBrowser
import dev.ocha.MainActivity
import dev.ocha.NativeBridge
import dev.ocha.core.InputMode
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaStore
import dev.ocha.core.OverlayKey
import dev.ocha.core.PointNorm
import dev.ocha.core.ScreenDirection
import dev.ocha.core.SurfaceMode
import dev.ocha.ui.kit.LocalInGlassOverlay
import dev.ocha.ui.kit.LocalOchaBackdrop
import dev.ocha.ui.kit.LocalOchaColorScheme
import dev.ocha.ui.kit.OchaActivityIndicator
import dev.ocha.ui.kit.OchaButton
import dev.ocha.ui.kit.OchaButtonStyle
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaColorScheme
import dev.ocha.ui.kit.OchaDampedDragAnimation
import dev.ocha.ui.kit.OchaGlassSlider
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaInteractiveHighlight
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.ochaPressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private const val LOGICAL_WIDTH = 1280f
private const val LOGICAL_HEIGHT = 720f
private const val LOGICAL_ASPECT = LOGICAL_WIDTH / LOGICAL_HEIGHT
private const val ENGINE_FILL_MODE_CONTROL_ID = 9001
private val SURFACE_SIZE_REGEX = Regex("^(\\d{1,4})x(\\d{1,4})$")

@Composable
fun RuntimeScreen(
    store: OchaStore,
    container: OchaContainer,
    toast: OchaToastState,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()

    var sessionId by remember { mutableStateOf(0L) }
    var eventMask by remember { mutableStateOf(0) }
    var texts by remember { mutableStateOf<List<NativeBridge.FrameText>>(emptyList()) }
    var loadedTypeface by remember { mutableStateOf<Typeface?>(null) }
    var fontTempFile by remember { mutableStateOf<File?>(null) }
    var panel by remember { mutableStateOf<NativeBridge.PluginPanel?>(null) }
    var ready by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var localWebEntry by remember { mutableStateOf<String?>(null) }
    var activeTexture by remember { mutableStateOf<SurfaceTexture?>(null) }
    var requestedSurfaceSize by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val liveContainer = store.containers.firstOrNull { it.id == container.id } ?: container
    val profile = liveContainer.profile

    var fullscreen by remember { mutableStateOf(true) }
    var controlsHidden by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var isModal by remember { mutableStateOf(false) }
    var layoutEditing by remember { mutableStateOf(false) }
    var showConfirmExit by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var lastTouchAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var controlsIdle by remember { mutableStateOf(false) }
    var surfaceState by remember { mutableStateOf<Triple<android.view.Surface, Int, Int>?>(null) }

    var activePointer by remember { mutableStateOf(profile.pointer) }
    var cursorX by remember { mutableFloatStateOf(0.5f) }
    var cursorY by remember { mutableFloatStateOf(0.5f) }
    var cursorPressed by remember { mutableStateOf(false) }
    var cursorClickToken by remember { mutableIntStateOf(0) }
    var cursorClickType by remember { mutableIntStateOf(0) } // 0=Left, 1=Right, 2=Middle
    var lastCursorMoveAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var cursorIdle by remember { mutableStateOf(false) }

    // Draft state for in-game Liquid-Glass Layout & Mapping Editor
    var draftKeys by remember { mutableStateOf<List<OverlayKey>>(emptyList()) }
    var draftBindings by remember { mutableStateOf(profile.bindings) }
    var draftOpacity by remember { mutableFloatStateOf(profile.opacity) }
    var draftScale by remember { mutableFloatStateOf(profile.buttonScale) }
    var draftMouseBar by remember { mutableStateOf(profile.mouseBarVisible) }

    val activeEngine = store.engineFor(container.id)
    val engineFillCtrl = panel?.items?.firstOrNull { it.id == ENGINE_FILL_MODE_CONTROL_ID }
    val engineControlsFill = engineFillCtrl != null ||
        (activeEngine != null && activeEngine.configs.any { it.id == ENGINE_FILL_MODE_CONTROL_ID })
    val savedFillMode = activeEngine?.let { eng ->
        profile.pluginConfig[eng.id]?.get(ENGINE_FILL_MODE_CONTROL_ID.toString())
            ?: store.globalPluginConfig(eng.id)[ENGINE_FILL_MODE_CONTROL_ID]
    }
    val engineFillStretch = engineControlsFill && ((engineFillCtrl?.value ?: savedFillMode) == 2)

    val latestSessionId by rememberUpdatedState(sessionId)
    val latestEventMask by rememberUpdatedState(eventMask)
    val latestPointerMode by rememberUpdatedState(activePointer)
    val latestPointerSpeed by rememberUpdatedState(profile.pointerSpeed)
    val latestMenuOpen by rememberUpdatedState(menuOpen)
    val latestLayoutEditing by rememberUpdatedState(layoutEditing)
    val latestEngineControlsFill by rememberUpdatedState(engineControlsFill)
    val latestEngineFillStretch by rememberUpdatedState(engineFillStretch)

    val hasOverlayControls = (profile.inputMode == InputMode.LAYOUT && profile.customKeys.isNotEmpty()) ||
        profile.inputMode == InputMode.PRESET ||
        (profile.inputMode == InputMode.STRIP && profile.shortcuts.isNotEmpty())
    val anyOnScreenButtons = (hasOverlayControls && !controlsHidden) ||
        (activePointer != SurfaceMode.TOUCH && profile.mouseBarVisible && !controlsHidden)

    // Pure neutral dark palette for in-game HUD & plugin controls (zero muddy blue-slate tints)
    val runtimeDarkScheme = remember(store.accent) {
        val accent = lerp(store.accent.primary, Color.White, 0.24f)
        OchaColorScheme(
            isDark = true,
            primary = accent,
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

    LaunchedEffect(lastTouchAt, profile.fadeDelay, anyOnScreenButtons, layoutEditing) {
        controlsIdle = false
        if (profile.fadeDelay > 0 && anyOnScreenButtons && !layoutEditing) {
            delay(profile.fadeDelay * 1000L)
            controlsIdle = true
        }
    }

    LaunchedEffect(lastCursorMoveAt, activePointer, cursorPressed) {
        cursorIdle = false
        if (activePointer == SurfaceMode.MOUSE && !cursorPressed) {
            delay(3800L)
            cursorIdle = true
        }
    }

    val effectiveOpacity by animateFloatAsState(
        targetValue = if (controlsIdle) (profile.opacity * 0.28f).coerceAtLeast(0.12f) else profile.opacity,
        animationSpec = spring(stiffness = 220f),
        label = "controlsFade",
    )

    fun exitCleanly() {
        if (exiting) return
        exiting = true
        menuOpen = false
        val id = sessionId
        if (id > 0L) {
            runCatching { MainActivity.nativeSetSurface(id, null, 0, 0) }
        }
        activity?.let {
            it.inRuntimeOrientation = false
            it.restoreLauncherOrientation()
        }
        onExit()
    }

    DisposableEffect(profile.direction, fullscreen) {
        val act = activity
        if (act != null) {
            act.inRuntimeOrientation = true
            act.window.attributes = act.window.attributes.apply {
                rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
            }
            act.requestedOrientation = when (profile.direction) {
                ScreenDirection.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ScreenDirection.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                ScreenDirection.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            act?.let {
                it.inRuntimeOrientation = false
                it.restoreLauncherOrientation()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val id = latestSessionId
            if (id <= 0L) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    NativeBridge.nativeSubmit(id, NativeBridge.Event.PAUSE, 0, 0, 0, 0, 0, null, 0f, 0f, NativeBridge.REQ_POST)
                }
                Lifecycle.Event.ON_RESUME -> {
                    NativeBridge.nativeSubmit(id, NativeBridge.Event.RESUME, 0, 0, 0, 0, 0, null, 0f, 0f, NativeBridge.REQ_POST)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun sendControl(controlId: Int, value: Int, isConfig: Boolean = false, phase: Int = NativeBridge.Phase.UP) {
        val id = latestSessionId
        val p = panel ?: return
        if (id <= 0L) return
        val type = if (isConfig) NativeBridge.Event.CONFIG else NativeBridge.Event.INPUT
        val effectivePhase = if (isConfig) 0 else phase
        NativeBridge.nativeSubmit(
            id,
            type,
            effectivePhase,
            NativeBridge.Device.POINTER,
            controlId,
            value,
            p.revision,
            null,
            0f,
            0f,
            NativeBridge.REQ_POST,
        )
    }

    fun acceptsPointerEvents(): Boolean {
        val mask = latestEventMask
        return (mask and (
            NativeBridge.Event.bit(NativeBridge.Event.DOWN) or
                NativeBridge.Event.bit(NativeBridge.Event.TOUCH) or
                NativeBridge.Event.bit(NativeBridge.Event.CANCEL) or
                NativeBridge.Event.bit(NativeBridge.Event.INPUT)
            )) != 0
    }

    fun submitPointerEvent(type: Int, phase: Int, nx: Float, ny: Float, code: String? = null) {
        val id = latestSessionId
        if (id <= 0L) return
        NativeBridge.nativeSubmit(
            id,
            type,
            phase,
            NativeBridge.Device.POINTER,
            0,
            0,
            0,
            code,
            nx.coerceIn(0f, 1f),
            ny.coerceIn(0f, 1f),
            NativeBridge.REQ_POST,
        )
    }

    fun sendMouseButton(code: String, down: Boolean) {
        lastTouchAt = System.currentTimeMillis()
        lastCursorMoveAt = lastTouchAt
        val phase = if (down) NativeBridge.Phase.DOWN else NativeBridge.Phase.UP
        when (code) {
            CODE_MOUSE_LEFT -> {
                cursorPressed = down
                if (!down) {
                    cursorClickType = 0
                    cursorClickToken++
                }
                submitPointerEvent(
                    if (down) NativeBridge.Event.DOWN else NativeBridge.Event.TOUCH,
                    phase,
                    cursorX,
                    cursorY,
                )
                submitPointerEvent(NativeBridge.Event.INPUT, phase, cursorX, cursorY, CODE_MOUSE_LEFT)
            }
            CODE_MOUSE_RIGHT -> {
                if (!down) {
                    cursorClickType = 1
                    cursorClickToken++
                }
                submitPointerEvent(NativeBridge.Event.INPUT, phase, cursorX, cursorY, CODE_MOUSE_RIGHT)
            }
            CODE_MOUSE_MIDDLE -> {
                if (!down) {
                    cursorClickType = 2
                    cursorClickToken++
                }
                submitPointerEvent(NativeBridge.Event.INPUT, phase, cursorX, cursorY, CODE_MOUSE_MIDDLE)
            }
        }
    }

    fun sendKey(code: String, down: Boolean) {
        val id = latestSessionId
        if (id <= 0L) return
        if (code == CODE_MOUSE_LEFT || code == CODE_MOUSE_RIGHT || code == CODE_MOUSE_MIDDLE) {
            sendMouseButton(code, down)
            return
        }
        if (code.startsWith("action:")) {
            val actId = code.substringAfterLast(':').toIntOrNull() ?: return
            sendControl(actId, if (down) 1 else 0, phase = if (down) NativeBridge.Phase.DOWN else NativeBridge.Phase.UP)
            return
        }
        val phase = if (down) NativeBridge.Phase.DOWN else NativeBridge.Phase.UP
        val device = if (code.startsWith("Gamepad")) NativeBridge.Device.GAMEPAD else NativeBridge.Device.KEY
        NativeBridge.nativeSubmit(
            id,
            NativeBridge.Event.INPUT,
            phase,
            device,
            0,
            0,
            0,
            code,
            0f,
            0f,
            NativeBridge.REQ_POST,
        )
    }

    fun dispatchPhysicalKey(code: String, down: Boolean) {
        val remapped = profile.bindings[code]
        if (remapped != null && remapped.isNotEmpty()) {
            remapped.forEach { sendKey(it, down) }
        } else {
            sendKey(code, down)
        }
    }

    fun openLayoutEditor() {
        val currentKeys = when (profile.inputMode) {
            InputMode.LAYOUT -> profile.customKeys
            InputMode.PRESET -> (profile.layout ?: store.touchLayout).buttons
            else -> emptyList()
        }
        draftKeys = currentKeys
        draftBindings = profile.bindings
        draftOpacity = profile.opacity
        draftScale = profile.buttonScale
        draftMouseBar = profile.mouseBarVisible
        menuOpen = false
        layoutEditing = true
    }

    fun commitLayoutEditor() {
        layoutEditing = false
        if (draftKeys.isNotEmpty()) controlsHidden = false
        store.updateContainerProfile(container.id) {
            it.copy(
                inputMode = if (draftKeys.isNotEmpty()) InputMode.LAYOUT else InputMode.DIRECT,
                customKeys = draftKeys,
                bindings = draftBindings,
                opacity = draftOpacity,
                buttonScale = draftScale,
                mouseBarVisible = draftMouseBar,
            )
        }
    }

    LaunchedEffect(sessionId, surfaceState, requestedSurfaceSize) {
        val id = sessionId
        val (surface, w, h) = surfaceState ?: return@LaunchedEffect
        val req = requestedSurfaceSize
        val targetW = req?.first ?: w
        val targetH = req?.second ?: h
        if (req != null) {
            runCatching { activeTexture?.setDefaultBufferSize(targetW, targetH) }
        }
        if (id > 0L && surface.isValid && targetW > 0 && targetH > 0) {
            MainActivity.nativeSetSurface(id, surface, targetW, targetH)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { fontTempFile?.delete() }
            fontTempFile = null
        }
    }

    fun loadFrameFont(spec: NativeBridge.FrameFont) {
        scope.launch(Dispatchers.IO) {
            val loaded = runCatching {
                val src = File(spec.file)
                if (!src.isFile || spec.length <= 0 || spec.length > (32 shl 20)) return@runCatching null
                val tmp = File.createTempFile("ocha-font-", ".ttf", context.cacheDir)
                RandomAccessFile(src, "r").use { raf ->
                    raf.seek(spec.offset)
                    val buf = ByteArray(64 * 1024)
                    var left = spec.length
                    FileOutputStream(tmp).use { out ->
                        while (left > 0) {
                            val n = raf.read(buf, 0, minOf(buf.size, left))
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            left -= n
                        }
                    }
                }
                tmp to Typeface.createFromFile(tmp)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                runCatching { fontTempFile?.delete() }
                fontTempFile = loaded?.first
                loadedTypeface = loaded?.second
            }
        }
    }

    DisposableEffect(container.id) {
        var activeId = 0L
        scope.launch(Dispatchers.IO) {
            try {
                val enabledIds = store.enabledPluginsFor(container.id)
                val selected = store.storage.sessionPlugins(enabledIds)
                val gamePath = store.storage.gameDir(container.id).absolutePath
                val codePath = store.storage.codeDir.absolutePath

                var lastTexts: List<NativeBridge.FrameText> = emptyList()
                var lastPanel: NativeBridge.PluginPanel? = null
                val replayedConfigs = mutableSetOf<Pair<String, Int>>()

                fun syncPanelAndReplay(id: Long, p: NativeBridge.PluginPanel): NativeBridge.PluginPanel {
                    val meta = store.available.firstOrNull { it.id == p.plugin }
                    val globalIds = meta?.globalConfigs?.map { it.id }?.toSet().orEmpty()
                    val containerIds = meta?.containerConfigs?.map { it.id }?.toSet().orEmpty()
                    val globalCfg = store.globalPluginConfig(p.plugin)
                    val perContainer = profile.pluginConfig[p.plugin].orEmpty()
                    val updatedItems = p.items.map { ctrl ->
                        if (ctrl.kind == NativeBridge.ControlKind.BUTTON ||
                            !replayedConfigs.add(p.plugin to ctrl.id)
                        ) {
                            ctrl
                        } else {
                            val saved = if (ctrl.id in globalIds && ctrl.id !in containerIds) {
                                globalCfg[ctrl.id]
                            } else {
                                perContainer[ctrl.id.toString()] ?: globalCfg[ctrl.id]
                            }
                            if (saved != null && saved != ctrl.value) {
                                NativeBridge.nativeSubmit(
                                    id,
                                    NativeBridge.Event.CONFIG,
                                    0,
                                    NativeBridge.Device.POINTER,
                                    ctrl.id,
                                    saved,
                                    p.revision,
                                    null,
                                    0f,
                                    0f,
                                    NativeBridge.REQ_POST,
                                )
                                ctrl.copy(value = saved)
                            } else {
                                ctrl
                            }
                        }
                    }
                    return p.copy(items = updatedItems)
                }

                val cb = object : NativeBridge.SessionCallback {
                    override fun onEvent(id: Long, delivery: Int, flags: Int, events: Int, data: ByteArray?) {
                        try {
                            val frame = NativeBridge.decodeFrame(flags, data, lastTexts, lastPanel)
                            frame.texts?.let { lastTexts = it }
                            frame.panel?.let { lastPanel = it }
                            scope.launch(Dispatchers.Main) {
                                when (delivery) {
                                    NativeBridge.DELIVERY_OPENED -> {
                                        eventMask = NativeBridge.Event.dispatchMask(events)
                                        isModal = (flags and NativeBridge.FLAG_MODAL) != 0
                                        texts = lastTexts
                                        ready = true
                                        lastPanel?.let { p -> lastPanel = syncPanelAndReplay(id, p) }
                                        panel = lastPanel
                                        if (events and (NativeBridge.Event.bit(NativeBridge.Event.FRAME) or NativeBridge.Event.bit(NativeBridge.Event.TIMER)) != 0) {
                                            NativeBridge.nativeSubmit(id, NativeBridge.Event.START_CLOCK, 0, 0, 0, 0, 0, null, 0f, 0f, NativeBridge.REQ_POST)
                                        }
                                    }
                                    NativeBridge.DELIVERY_UPDATE -> {
                                        isModal = (flags and NativeBridge.FLAG_MODAL) != 0
                                        if (frame.texts != null) texts = lastTexts
                                        if (frame.panel != null) {
                                            lastPanel?.let { p -> lastPanel = syncPanelAndReplay(id, p) }
                                            panel = lastPanel
                                        }
                                    }
                                    NativeBridge.DELIVERY_CLOSED -> {
                                        sessionId = 0L
                                    }
                                }
                                if (frame.font != null) {
                                    loadFrameFont(frame.font)
                                } else if (frame.fontChanged) {
                                    runCatching { fontTempFile?.delete() }
                                    fontTempFile = null
                                    loadedTypeface = null
                                }
                                for (notice in frame.notices) {
                                    when (notice.kind) {
                                        "message" -> toast.show(notice.value)
                                        "fullscreen" -> fullscreen = notice.value != "0"
                                        "surface_size" -> {
                                            SURFACE_SIZE_REGEX.matchEntire(notice.value)?.let { m ->
                                                val rw = m.groupValues[1].toIntOrNull() ?: 0
                                                val rh = m.groupValues[2].toIntOrNull() ?: 0
                                                if (rw in 1..4096 && rh in 1..4096 && rw * rh <= 4096 * 2160) {
                                                    requestedSurfaceSize = rw to rh
                                                }
                                            }
                                        }
                                        "close_game" -> if (notice.value == "1") exitCleanly()
                                        "haptic" -> store.haptic(view, strong = notice.value == "3")
                                        "local_web" -> localWebEntry = notice.value
                                        "open_player" -> {
                                            val eng = notice.engine.orEmpty()
                                            activity?.launchPlayer(container.id, eng, notice.value) { res ->
                                                res.onFailure { toast.show(it.message ?: "启动播放器失败") }
                                                exitCleanly()
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            scope.launch(Dispatchers.Main) {
                                errorMessage = e.message ?: "会话错误"
                            }
                        }
                    }
                }

                val started = NativeBridge.nativeStart(codePath, gamePath, selected, cb)
                activeId = started
                withContext(Dispatchers.Main) {
                    sessionId = started
                    if (started == 0L) errorMessage = "无法启动原生会话"
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { errorMessage = e.message ?: "启动失败" }
            }
        }
        onDispose {
            val id = activeId
            if (id > 0L) {
                NativeBridge.nativeSubmit(id, NativeBridge.Event.STOP, 0, 0, 0, 0, 0, null, 0f, 0f, NativeBridge.REQ_POST)
            }
            sessionId = 0L
        }
    }

    BackHandler {
        when {
            layoutEditing -> layoutEditing = false
            showConfirmExit -> showConfirmExit = false
            menuOpen -> menuOpen = false
            isModal && sessionId > 0L -> {
                NativeBridge.nativeSubmit(
                    sessionId,
                    NativeBridge.Event.BACK,
                    0,
                    0,
                    0,
                    0,
                    0,
                    null,
                    0f,
                    0f,
                    NativeBridge.REQ_POST,
                )
            }
            else -> menuOpen = true
        }
    }

    // Trackpad gesture layer spans the ENTIRE screen (including margins!) when activePointer == TRACKPAD.
    // Supports: 1-finger move/tap (Left), double-tap-drag (Left drag), 2-finger tap (Right), 3-finger tap (Middle).
    val trackpadModifier = if (localWebEntry == null && activePointer == SurfaceMode.TRACKPAD) {
        Modifier.pointerInput(Unit) {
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
                    if (latestMenuOpen || latestLayoutEditing || latestSessionId <= 0L || !acceptsPointerEvents()) continue
                    if (ev.changes.any { it.isConsumed }) continue

                    val pressedChanges = ev.changes.filter { it.pressed }
                    if (pressedChanges.size > maxFingers) maxFingers = pressedChanges.size

                    if (activeId == null) {
                        val down = pressedChanges.firstOrNull() ?: continue
                        activeId = down.id.value
                        downPos = down.position
                        prevPos = down.position
                        downAt = System.currentTimeMillis()
                        moved = false
                        maxFingers = pressedChanges.size
                        // Double-tap-and-hold enters mouse drag mode (just like laptop / UU远程 trackpad)
                        dragging = maxFingers == 1 && (downAt - lastTapAt) < 260L
                        lastCursorMoveAt = downAt
                        if (dragging) {
                            sendMouseButton(CODE_MOUSE_LEFT, true)
                        }
                        ev.changes.forEach { it.consume() }
                    } else if (pressedChanges.isEmpty()) {
                        val now = System.currentTimeMillis()
                        if (dragging) {
                            sendMouseButton(CODE_MOUSE_LEFT, false)
                        } else if (!moved && (now - downAt) < 280L) {
                            when {
                                maxFingers >= 3 -> {
                                    sendMouseButton(CODE_MOUSE_MIDDLE, true)
                                    sendMouseButton(CODE_MOUSE_MIDDLE, false)
                                }
                                maxFingers == 2 -> {
                                    sendMouseButton(CODE_MOUSE_RIGHT, true)
                                    sendMouseButton(CODE_MOUSE_RIGHT, false)
                                }
                                else -> {
                                    lastTapAt = now
                                    sendMouseButton(CODE_MOUSE_LEFT, true)
                                    sendMouseButton(CODE_MOUSE_LEFT, false)
                                }
                            }
                        }
                        activeId = null
                        dragging = false
                        maxFingers = 0
                        ev.changes.forEach { it.consume() }
                    } else {
                        if (maxFingers > 1 && dragging) {
                            sendMouseButton(CODE_MOUSE_LEFT, false)
                            dragging = false
                        }
                        val change = pressedChanges.firstOrNull { it.id.value == activeId } ?: pressedChanges.first()
                        if (change.id.value != activeId) {
                            activeId = change.id.value
                            prevPos = change.position
                        } else if (maxFingers == 1) {
                            val delta = change.position - prevPos
                            prevPos = change.position
                            if (delta != Offset.Zero && size.width > 0 && size.height > 0) {
                                if (!moved && hypot(change.position.x - downPos.x, change.position.y - downPos.y) > slop) {
                                    moved = true
                                }
                                val speed = hypot(delta.x, delta.y)
                                val gain = (1.18f + (speed / 42f).coerceIn(0f, 0.72f)) * latestPointerSpeed.coerceIn(0.4f, 3.0f)
                                val baseSpan = min(size.width.toFloat(), size.height.toFloat()).coerceAtLeast(1f)
                                cursorX = (cursorX + (delta.x / (baseSpan * LOGICAL_ASPECT)) * gain).coerceIn(0f, 1f)
                                cursorY = (cursorY + (delta.y / baseSpan) * gain).coerceIn(0f, 1f)
                                lastCursorMoveAt = System.currentTimeMillis()
                                submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.MOVE, cursorX, cursorY)
                            }
                        }
                        ev.changes.forEach { it.consume() }
                    }
                }
            }
        }
    } else Modifier

    val gameBackdrop = rememberLayerBackdrop()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEv ->
                if (latestLayoutEditing || latestMenuOpen || latestSessionId <= 0L) return@onPreviewKeyEvent false
                val code = androidKeyCodeToOchaCode(keyEv.nativeKeyEvent.keyCode) ?: return@onPreviewKeyEvent false
                when (keyEv.type) {
                    KeyEventType.KeyDown -> {
                        if (keyEv.nativeKeyEvent.repeatCount == 0) dispatchPhysicalKey(code, true)
                        true
                    }
                    KeyEventType.KeyUp -> {
                        dispatchPhysicalKey(code, false)
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            lastTouchAt = System.currentTimeMillis()
                        }
                    }
                }
            }
            .then(trackpadModifier),
    ) {
        // Live game scene recorded into gameBackdrop so liquid-glass HUD genuinely refracts live game frames
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .layerBackdrop(gameBackdrop),
        ) {
        val webEntry = localWebEntry
        if (webEntry != null) {
            AndroidView(
                factory = { ctx ->
                    LocalGameBrowser(ctx, container.id, webEntry) { err ->
                        scope.launch(Dispatchers.Main) { errorMessage = err }
                    }.apply { start() }
                },
                onRelease = { webView ->
                    runCatching {
                        webView.stopLoading()
                        webView.loadUrl("about:blank")
                        webView.destroy()
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!exiting) {
            // Exact 16:9 native stage matching OCHA_LOGICAL_WIDTH x OCHA_LOGICAL_HEIGHT (1280x720)
            // with 1:1 aligned SceneTextOverlay, touch coordinates, and convex 2-strip ambient blurred margin fill.
            val stageBackdrop = rememberLayerBackdrop()
            val density = LocalDensity.current
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                val maxWPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val maxHPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                val containerAspect = maxWPx / maxHPx
                val landscapeFit = containerAspect > LOGICAL_ASPECT
                val stageW = if (landscapeFit) maxHeight * LOGICAL_ASPECT else maxWidth
                val stageH = if (landscapeFit) maxHeight else maxWidth / LOGICAL_ASPECT
                val stageWPx = with(density) { stageW.toPx() }.coerceAtLeast(1f)
                val stageHPx = with(density) { stageH.toPx() }.coerceAtLeast(1f)
                val marginX = ((maxWidth - stageW) / 2f).coerceAtLeast(0.dp)
                val marginY = ((maxHeight - stageH) / 2f).coerceAtLeast(0.dp)
                val marginXPx = with(density) { marginX.toPx() }
                val marginYPx = with(density) { marginY.toPx() }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(stageBackdrop),
                    contentAlignment = Alignment.Center,
                ) {
                val surfaceMod = if (engineControlsFill) Modifier.fillMaxSize() else Modifier.size(stageW, stageH)
                AndroidView(
                    factory = { ctx ->
                        var activePointerId = MotionEvent.INVALID_POINTER_ID
                        var lastNx = 0.5f
                        var lastNy = 0.5f
                        var activeSurface: Surface? = null
                        var mouseMaxPointers = 0
                        var mouseDownAt = 0L

                        fun mapNormalized(rawX: Float, rawY: Float, vw: Int, vh: Int): Pair<Float, Float> {
                            val fw = vw.toFloat().coerceAtLeast(1f)
                            val fh = vh.toFloat().coerceAtLeast(1f)
                            if (latestEngineControlsFill && !latestEngineFillStretch) {
                                val aspect = fw / fh
                                val sw: Float
                                val sh: Float
                                val sx0: Float
                                val sy0: Float
                                if (aspect > LOGICAL_ASPECT) {
                                    sh = fh
                                    sw = fh * LOGICAL_ASPECT
                                    sx0 = (fw - sw) * 0.5f
                                    sy0 = 0f
                                } else {
                                    sw = fw
                                    sh = fw / LOGICAL_ASPECT
                                    sx0 = 0f
                                    sy0 = (fh - sh) * 0.5f
                                }
                                return ((rawX - sx0) / sw).coerceIn(0f, 1f) to ((rawY - sy0) / sh).coerceIn(0f, 1f)
                            }
                            return (rawX / fw).coerceIn(0f, 1f) to (rawY / fh).coerceIn(0f, 1f)
                        }

                        TextureView(ctx).apply {
                            isOpaque = true
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    activeTexture = st
                                    activeSurface?.release()
                                    val s = Surface(st)
                                    activeSurface = s
                                    if (w > 0 && h > 0) {
                                        surfaceState = Triple(s, w, h)
                                    }
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                    activeTexture = st
                                    val s = activeSurface ?: Surface(st).also { activeSurface = it }
                                    if (s.isValid && w > 0 && h > 0) {
                                        surfaceState = Triple(s, w, h)
                                    }
                                }

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    surfaceState = null
                                    activeTexture = null
                                    val id = latestSessionId
                                    if (id > 0L) MainActivity.nativeSetSurface(id, null, 0, 0)
                                    activeSurface?.release()
                                    activeSurface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                            setOnTouchListener { v, ev ->
                                if (latestMenuOpen || latestLayoutEditing || latestPointerMode == SurfaceMode.TRACKPAD) {
                                    return@setOnTouchListener false
                                }
                                    val id = latestSessionId
                                    if (id <= 0L || !acceptsPointerEvents() || v.width <= 0 || v.height <= 0) {
                                        return@setOnTouchListener false
                                    }

                                    val isMouse = latestPointerMode == SurfaceMode.MOUSE
                                    when (ev.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            activePointerId = ev.getPointerId(0)
                                            mouseMaxPointers = 1
                                            mouseDownAt = System.currentTimeMillis()
                                            val (nx, ny) = mapNormalized(ev.x, ev.y, v.width, v.height)
                                            lastNx = nx
                                            lastNy = ny
                                            if (isMouse) {
                                                cursorX = lastNx
                                                cursorY = lastNy
                                                cursorPressed = true
                                                lastCursorMoveAt = mouseDownAt
                                                submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.MOVE, lastNx, lastNy)
                                                submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.DOWN, lastNx, lastNy, CODE_MOUSE_LEFT)
                                            }
                                            submitPointerEvent(NativeBridge.Event.DOWN, NativeBridge.Phase.DOWN, lastNx, lastNy)
                                        }
                                        MotionEvent.ACTION_POINTER_DOWN -> {
                                            if (isMouse) {
                                                if (ev.pointerCount > mouseMaxPointers) mouseMaxPointers = ev.pointerCount
                                                if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                                                    cursorPressed = false
                                                    submitPointerEvent(NativeBridge.Event.CANCEL, NativeBridge.Phase.CANCEL, lastNx, lastNy)
                                                    submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.CANCEL, lastNx, lastNy, CODE_MOUSE_LEFT)
                                                    activePointerId = MotionEvent.INVALID_POINTER_ID
                                                }
                                            }
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val idx = ev.findPointerIndex(activePointerId)
                                            if (idx >= 0) {
                                                val (nx, ny) = mapNormalized(ev.getX(idx), ev.getY(idx), v.width, v.height)
                                                lastNx = nx
                                                lastNy = ny
                                                if (isMouse) {
                                                    cursorX = lastNx
                                                    cursorY = lastNy
                                                    lastCursorMoveAt = System.currentTimeMillis()
                                                }
                                                submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.MOVE, lastNx, lastNy)
                                            }
                                        }
                                        MotionEvent.ACTION_POINTER_UP -> {
                                            val upIdx = ev.actionIndex
                                            if (ev.getPointerId(upIdx) == activePointerId) {
                                                val (nx, ny) = mapNormalized(ev.getX(upIdx), ev.getY(upIdx), v.width, v.height)
                                                lastNx = nx
                                                lastNy = ny
                                                if (isMouse) {
                                                    cursorX = lastNx
                                                    cursorY = lastNy
                                                    cursorPressed = false
                                                    cursorClickType = 0
                                                    cursorClickToken++
                                                    submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.UP, lastNx, lastNy, CODE_MOUSE_LEFT)
                                                }
                                                submitPointerEvent(NativeBridge.Event.TOUCH, NativeBridge.Phase.UP, lastNx, lastNy)
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            }
                                        }
                                        MotionEvent.ACTION_UP -> {
                                            if (isMouse && mouseMaxPointers >= 2) {
                                                val dt = System.currentTimeMillis() - mouseDownAt
                                                if (dt < 320L) {
                                                    val btnCode = if (mouseMaxPointers >= 3) CODE_MOUSE_MIDDLE else CODE_MOUSE_RIGHT
                                                    sendMouseButton(btnCode, true)
                                                    sendMouseButton(btnCode, false)
                                                }
                                                mouseMaxPointers = 0
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            } else if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                                                val idx = ev.findPointerIndex(activePointerId).takeIf { it >= 0 } ?: ev.actionIndex
                                                val (nx, ny) = mapNormalized(ev.getX(idx), ev.getY(idx), v.width, v.height)
                                                lastNx = nx
                                                lastNy = ny
                                                if (isMouse) {
                                                    cursorX = lastNx
                                                    cursorY = lastNy
                                                    cursorPressed = false
                                                    cursorClickType = 0
                                                    cursorClickToken++
                                                    submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.UP, lastNx, lastNy, CODE_MOUSE_LEFT)
                                                }
                                                submitPointerEvent(NativeBridge.Event.TOUCH, NativeBridge.Phase.UP, lastNx, lastNy)
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            }
                                            mouseMaxPointers = 0
                                        }
                                        MotionEvent.ACTION_CANCEL -> {
                                            if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                                                if (isMouse) cursorPressed = false
                                                submitPointerEvent(NativeBridge.Event.CANCEL, NativeBridge.Phase.CANCEL, lastNx, lastNy)
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            }
                                            mouseMaxPointers = 0
                                        }
                                    }
                                    true
                                }
                            }
                        },
                        modifier = surfaceMod,
                    )

                Box(modifier = if (engineFillStretch) Modifier.fillMaxSize() else Modifier.size(stageW, stageH)) {
                if (texts.isNotEmpty()) {
                    val tf = loadedTypeface
                    Canvas(Modifier.fillMaxSize()) {
                        val sx = size.width / LOGICAL_WIDTH
                        val sy = size.height / LOGICAL_HEIGHT
                        val nativeCanvas = drawContext.canvas.nativeCanvas
                        nativeCanvas.save()
                        nativeCanvas.scale(sx, sy)
                        val textPaint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                        if (tf != null) textPaint.typeface = tf
                        for (t in texts) {
                            if (t.text.isEmpty() || t.size <= 0f) continue
                            textPaint.color = t.color
                            textPaint.textSize = t.size
                            val alpha = (t.color ushr 24) and 0xFF
                            val luma = (((t.color ushr 16) and 0xFF) * 299 +
                                ((t.color ushr 8) and 0xFF) * 587 +
                                (t.color and 0xFF) * 114) / 1000
                            val shadowAlpha = if (luma > 128) (alpha * 128 / 255) else 0
                            if (shadowAlpha > 0) {
                                textPaint.setShadowLayer(1.2f, 1.0f, 1.0f, shadowAlpha shl 24)
                            } else {
                                textPaint.clearShadowLayer()
                            }
                            val boxW = (if (t.width > 1f) t.width else (LOGICAL_WIDTH - t.x)).roundToInt().coerceAtLeast(1)
                            val alignment = if (t.centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
                            val layout = StaticLayout.Builder
                                .obtain(t.text, 0, t.text.length, textPaint, boxW)
                                .setAlignment(alignment)
                                .setLineSpacing(0f, 1.30f)
                                .setIncludePad(false)
                                .build()
                            nativeCanvas.save()
                            nativeCanvas.translate(t.x, t.y)
                            layout.draw(nativeCanvas)
                            nativeCanvas.restore()
                        }
                        nativeCanvas.restore()
                    }
                }

                // Render sharp classic arrow mouse pointer whenever non-native touch mode is active (MOUSE or TRACKPAD)
                if (activePointer != SurfaceMode.TOUCH) {
                    MouseCursorOverlay(
                        normX = cursorX,
                        normY = cursorY,
                        pressed = cursorPressed,
                        clickToken = cursorClickToken,
                        clickType = cursorClickType,
                        dimmed = activePointer == SurfaceMode.MOUSE && cursorIdle,
                    )
                }
                }
                }

                // Real-time ambient blurred margin strips fallback ONLY for legacy plugins that do not declare
                // engine-controlled fill mode (new plugins render blur/black/stretch natively in GpuRenderer).
                val coverScale = maxOf(maxWPx / stageWPx, maxHPx / stageHPx) * 1.08f
                if (!engineControlsFill && landscapeFit && marginX > 1.dp) {
                    val leftBackdrop = rememberBackdrop(stageBackdrop) { drawBackdrop ->
                        scale(coverScale, coverScale, pivot = Offset(maxWPx / 2f, maxHPx / 2f)) {
                            drawBackdrop()
                        }
                    }
                    val rightOffsetX = maxWPx - marginXPx
                    val rightBackdrop = rememberBackdrop(stageBackdrop) { drawBackdrop ->
                        scale(coverScale, coverScale, pivot = Offset(maxWPx / 2f - rightOffsetX, maxHPx / 2f)) {
                            drawBackdrop()
                        }
                    }
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .width(marginX)
                            .fillMaxHeight()
                            .drawBackdrop(
                                backdrop = leftBackdrop,
                                shape = { RectangleShape },
                                effects = {
                                    vibrancy()
                                    blur(32f.dp.toPx())
                                },
                                highlight = { null },
                                shadow = { null },
                                innerShadow = { null },
                                onDrawSurface = { drawRect(Color.Black.copy(alpha = 0.28f)) },
                            ),
                    )
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .width(marginX)
                            .fillMaxHeight()
                            .drawBackdrop(
                                backdrop = rightBackdrop,
                                shape = { RectangleShape },
                                effects = {
                                    vibrancy()
                                    blur(32f.dp.toPx())
                                },
                                highlight = { null },
                                shadow = { null },
                                innerShadow = { null },
                                onDrawSurface = { drawRect(Color.Black.copy(alpha = 0.28f)) },
                            ),
                    )
                } else if (!engineControlsFill && !landscapeFit && marginY > 1.dp) {
                    val topBackdrop = rememberBackdrop(stageBackdrop) { drawBackdrop ->
                        scale(coverScale, coverScale, pivot = Offset(maxWPx / 2f, maxHPx / 2f)) {
                            drawBackdrop()
                        }
                    }
                    val bottomOffsetY = maxHPx - marginYPx
                    val bottomBackdrop = rememberBackdrop(stageBackdrop) { drawBackdrop ->
                        scale(coverScale, coverScale, pivot = Offset(maxWPx / 2f, maxHPx / 2f - bottomOffsetY)) {
                            drawBackdrop()
                        }
                    }
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(marginY)
                            .drawBackdrop(
                                backdrop = topBackdrop,
                                shape = { RectangleShape },
                                effects = {
                                    vibrancy()
                                    blur(32f.dp.toPx())
                                },
                                highlight = { null },
                                shadow = { null },
                                innerShadow = { null },
                                onDrawSurface = { drawRect(Color.Black.copy(alpha = 0.28f)) },
                            ),
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(marginY)
                            .drawBackdrop(
                                backdrop = bottomBackdrop,
                                shape = { RectangleShape },
                                effects = {
                                    vibrancy()
                                    blur(32f.dp.toPx())
                                },
                                highlight = { null },
                                shadow = { null },
                                innerShadow = { null },
                                onDrawSurface = { drawRect(Color.Black.copy(alpha = 0.28f)) },
                            ),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !ready && errorMessage == null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OchaActivityIndicator(color = Color.White.copy(alpha = 0.85f), size = 24.dp)
                OchaText(
                    "正在启动 ${container.name}…",
                    style = OchaTheme.textStyles.subhead,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }

        errorMessage?.let { err ->
            Column(
                Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OchaIcon("alert-circle", tint = Color(0xFFFF7A7A), size = 28.dp)
                OchaText(
                    err,
                    style = OchaTheme.textStyles.subhead,
                    color = Color.White.copy(alpha = 0.88f),
                    textAlign = TextAlign.Center,
                )
                OchaButton(
                    onClick = { exitCleanly() },
                    style = OchaButtonStyle.Tonal,
                    containerColor = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                ) { OchaText("返回", color = Color.White) }
            }
        }

        if (!controlsHidden && !layoutEditing && hasOverlayControls) {
            val keysToDraw = when (profile.inputMode) {
                InputMode.LAYOUT -> profile.customKeys
                InputMode.PRESET -> (profile.layout ?: store.touchLayout).buttons
                else -> emptyList()
            }
            if (keysToDraw.isNotEmpty()) {
                OverlayControlsLayer(
                    keys = keysToDraw,
                    opacity = effectiveOpacity,
                    scale = profile.buttonScale,
                    onKey = { code, down ->
                        lastTouchAt = System.currentTimeMillis()
                        sendKey(code, down)
                    },
                )
            }
            if (profile.inputMode == InputMode.STRIP && profile.shortcuts.isNotEmpty()) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
                        .alpha(effectiveOpacity),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (code in profile.shortcuts) {
                        val label = code.removePrefix("Key").removePrefix("ControlLeft").ifEmpty { "Ctrl" }
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(OchaCapsule)
                                .background(Color(0x6B151822), OchaCapsule)
                                .border(0.75.dp, Color.White.copy(alpha = 0.24f), OchaCapsule)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    sendKey(code, true)
                                    sendKey(code, false)
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            OchaText(
                                label,
                                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.94f),
                            )
                        }
                    }
                }
            }
        }

        // Close live gameBackdrop layer before HUD overlay
        }

        // Authentic iOS 26 liquid-glass floating HUD (same 3-layer optics + sliding droplet as bottom nav)
        CompositionLocalProvider(
            LocalOchaColorScheme provides runtimeDarkScheme,
            LocalOchaBackdrop provides gameBackdrop,
            LocalInGlassOverlay provides true,
        ) {
            if (localWebEntry == null && activePointer != SurfaceMode.TOUCH && profile.mouseBarVisible &&
                !controlsHidden && !layoutEditing && !menuOpen
            ) {
                MouseQuickClickDock(
                    backdrop = gameBackdrop,
                    opacity = effectiveOpacity,
                    onMouseButton = { code, down -> sendMouseButton(code, down) },
                )
            }

            if (layoutEditing) {
                InGameLayoutEditor(
                    backdrop = gameBackdrop,
                    isLandscape = isLandscape,
                    keys = draftKeys,
                    bindings = draftBindings,
                    opacity = draftOpacity,
                    scale = draftScale,
                    mouseBarVisible = draftMouseBar,
                    actions = panel?.actions.orEmpty(),
                    onKeysChange = { draftKeys = it },
                    onBindingsChange = { draftBindings = it },
                    onOpacityChange = { draftOpacity = it },
                    onScaleChange = { draftScale = it },
                    onMouseBarVisibleChange = { draftMouseBar = it },
                    onCancel = { layoutEditing = false },
                    onDone = { commitLayoutEditor() },
                )
            }

            RuntimeHudDock(
                visible = menuOpen && !layoutEditing,
                isLandscape = isLandscape,
                backdrop = gameBackdrop,
                activePointer = activePointer,
                hasButtons = hasOverlayControls || (activePointer != SurfaceMode.TOUCH && profile.mouseBarVisible),
                buttonsShown = anyOnScreenButtons,
                confirmingExit = showConfirmExit,
                onDismiss = {
                    showConfirmExit = false
                    menuOpen = false
                },
                onSelectPointer = { next ->
                    activePointer = next
                    lastCursorMoveAt = System.currentTimeMillis()
                    store.updateContainerProfile(container.id) { it.copy(pointer = next) }
                },
                onToggleButtons = {
                    controlsHidden = !controlsHidden
                },
                onEnterLayout = {
                    openLayoutEditor()
                },
                onExitRequest = {
                    if (profile.confirmExit) showConfirmExit = true
                    else exitCleanly()
                },
                onCancelExit = { showConfirmExit = false },
                onConfirmExit = { exitCleanly() },
            )
        }
    }
}

@Composable
private fun MouseCursorOverlay(
    normX: Float,
    normY: Float,
    pressed: Boolean,
    clickToken: Int,
    clickType: Int,
    dimmed: Boolean,
) {
    val cs = OchaTheme.colorScheme
    val rippleProgress = remember { Animatable(1f) }
    LaunchedEffect(clickToken) {
        if (clickToken > 0) {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, tween(280))
        }
    }
    val cursorAlpha by animateFloatAsState(
        targetValue = if (dimmed) 0.45f else 1f,
        animationSpec = tween(240),
        label = "cursorAlpha",
    )
    val cursorScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "cursorScale",
    )

    val arrowPath = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width * normX.coerceIn(0f, 1f)
        val cy = size.height * normY.coerceIn(0f, 1f)

        val rp = rippleProgress.value
        if (rp < 0.99f) {
            val radius = (2.dp.toPx() + 13.dp.toPx() * rp)
            val ringAlpha = (1f - rp) * 0.65f
            val ringColor = when (clickType) {
                1 -> cs.primary
                2 -> Color(0xFF64D2FF)
                else -> Color.White
            }
            drawCircle(
                color = ringColor.copy(alpha = ringAlpha),
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = 1.4.dp.toPx()),
            )
        }

        val unit = 19.dp.toPx() * cursorScale
        arrowPath.reset()
        arrowPath.moveTo(0f, 0f)
        arrowPath.lineTo(0f, unit * 0.88f)
        arrowPath.lineTo(unit * 0.23f, unit * 0.67f)
        arrowPath.lineTo(unit * 0.40f, unit * 0.98f)
        arrowPath.lineTo(unit * 0.53f, unit * 0.91f)
        arrowPath.lineTo(unit * 0.36f, unit * 0.60f)
        arrowPath.lineTo(unit * 0.65f, unit * 0.57f)
        arrowPath.close()

        val shadowDx = 0.8.dp.toPx()
        val shadowDy = 1.4.dp.toPx()
        withTransform({ translate(cx + shadowDx, cy + shadowDy) }) {
            drawPath(arrowPath, color = Color.Black.copy(alpha = 0.38f * cursorAlpha))
        }
        withTransform({ translate(cx, cy) }) {
            drawPath(arrowPath, color = Color.White.copy(alpha = 0.98f * cursorAlpha))
            drawPath(
                arrowPath,
                color = Color(0xFF141416).copy(alpha = 0.92f * cursorAlpha),
                style = Stroke(width = 1.25.dp.toPx(), join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
private fun RuntimeHudDock(
    visible: Boolean,
    isLandscape: Boolean,
    backdrop: Backdrop,
    activePointer: SurfaceMode,
    hasButtons: Boolean,
    buttonsShown: Boolean,
    confirmingExit: Boolean,
    onDismiss: () -> Unit,
    onSelectPointer: (SurfaceMode) -> Unit,
    onToggleButtons: () -> Unit,
    onEnterLayout: () -> Unit,
    onExitRequest: () -> Unit,
    onCancelExit: () -> Unit,
    onConfirmExit: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val glassOn = OchaTheme.glass.glassEnabled

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(120)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.20f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            spring(dampingRatio = 0.78f, stiffness = 420f),
        ) { if (isLandscape) -it / 2 else it / 2 } +
            scaleIn(
                initialScale = 0.88f,
                transformOrigin = TransformOrigin(0.5f, if (isLandscape) 0f else 1f),
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 440f),
            ) +
            fadeIn(tween(150)),
        exit = slideOutVertically(tween(150)) { if (isLandscape) -it / 3 else it / 3 } +
            scaleOut(
                targetScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, if (isLandscape) 0f else 1f),
                animationSpec = tween(130),
            ) +
            fadeOut(tween(110)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    top = if (isLandscape) 16.dp else 0.dp,
                    bottom = if (isLandscape) 16.dp else 28.dp,
                    start = 14.dp,
                    end = 14.dp,
                ),
            contentAlignment = if (isLandscape) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedContent(
                    targetState = confirmingExit,
                    transitionSpec = {
                        (fadeIn(tween(150)) togetherWith fadeOut(tween(90)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "hudBarMode",
                ) { isConfirm ->
                    if (isConfirm) {
                        val confirmTint = Color(0x66161820)
                        val confirmMod = if (glassOn) {
                            Modifier.drawBackdrop(
                                backdrop = backdrop,
                                shape = { OchaCapsule },
                                effects = {
                                    vibrancy()
                                    blur(8f.dp.toPx())
                                    lens(24f.dp.toPx(), 24f.dp.toPx(), depthEffect = true)
                                },
                                highlight = { Highlight.Default },
                                shadow = { Shadow(radius = 20.dp, color = Color.Black.copy(alpha = 0.34f)) },
                                onDrawSurface = { drawRect(confirmTint) },
                            )
                        } else {
                            Modifier
                                .clip(OchaCapsule)
                                .background(Color(0xE61C1C1E), OchaCapsule)
                                .border(0.5.dp, Color.White.copy(alpha = 0.14f), OchaCapsule)
                        }
                        Row(
                            modifier = confirmMod
                                .height(56.dp)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OchaText(
                                text = "退出容器？",
                                style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.94f),
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp),
                            )
                            HudTextAction(
                                label = "取消",
                                color = Color.White.copy(alpha = 0.82f),
                                onClick = onCancelExit,
                            )
                            HudTextAction(
                                label = "退出",
                                color = Color(0xFFFF6961),
                                bold = true,
                                onClick = onConfirmExit,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // 1:1 iOS 26 liquid-glass capsule bar with icons + sliding refractive magnifying droplet
                            LiquidModeSwitchBar(
                                backdrop = backdrop,
                                glassOn = glassOn,
                                activePointer = activePointer,
                                onSelect = onSelectPointer,
                            )

                            if (hasButtons) {
                                LiquidGlassActionOrb(
                                    backdrop = backdrop,
                                    glassOn = glassOn,
                                    icon = "gamepad-2",
                                    tint = if (buttonsShown) cs.primary else Color.White.copy(alpha = 0.88f),
                                    contentDescription = "按键",
                                    onClick = onToggleButtons,
                                )
                            }

                            LiquidGlassActionOrb(
                                backdrop = backdrop,
                                glassOn = glassOn,
                                icon = "sliders-horizontal",
                                tint = Color.White.copy(alpha = 0.92f),
                                contentDescription = "布局调整",
                                onClick = onEnterLayout,
                            )

                            LiquidGlassActionOrb(
                                backdrop = backdrop,
                                glassOn = glassOn,
                                icon = "log-out",
                                tint = Color(0xFFFF6961),
                                contentDescription = "退出",
                                onClick = onExitRequest,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 1:1 replica of OchaLiquidTabBar's 3-layer refractive liquid-glass capsule & sliding magnifying droplet
 * for switching pointer modes (原生 / 指针 / 触控板) directly over the live game frame.
 */
@Composable
private fun LiquidModeSwitchBar(
    backdrop: Backdrop,
    glassOn: Boolean,
    activePointer: SurfaceMode,
    onSelect: (SurfaceMode) -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val modes = remember {
        listOf(
            Triple(SurfaceMode.TOUCH, "hand", "原生"),
            Triple(SurfaceMode.MOUSE, "mouse-pointer-click", "指针"),
            Triple(SurfaceMode.TRACKPAD, "mouse", "触控板"),
        )
    }
    val selectedIndex = modes.indexOfFirst { it.first == activePointer }.coerceAtLeast(0)
    val count = modes.size
    val barHeight = 56.dp
    val innerHeight = 48.dp
    val barWidth = 228.dp
    val containerColor = Color(0x64161820)
    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier = Modifier
            .width(barWidth)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.CenterStart,
    ) {
        val tabWidth = with(density) { ((barWidth - 8.dp) / count).toPx() }.coerceAtLeast(1f)
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(offsetAnimation, tabWidth) {
            androidx.compose.runtime.derivedStateOf {
                val fraction = (offsetAnimation.value / tabWidth).fastCoerceIn(-1f, 1f)
                with(density) { 6.dp.toPx() } * fraction.let { kotlin.math.sign(it) * kotlin.math.abs(it) }
            }
        }

        val dampedDrag = remember(scope, count) {
            OchaDampedDragAnimation(
                animationScope = scope,
                initialValue = selectedIndex.toFloat(),
                valueRange = 0f..(count - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 64f / 48f,
                onDragStarted = {},
                onDragStopped = {
                    val idx = targetValue.fastRoundToInt().fastCoerceIn(0, count - 1)
                    animateToValue(idx.toFloat())
                    onSelect(modes[idx].first)
                    scope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    val next = (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (count - 1).toFloat())
                    updateValue(next)
                    scope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }

        LaunchedEffect(selectedIndex) {
            if (dampedDrag.targetValue.fastRoundToInt() != selectedIndex) {
                dampedDrag.animateToValue(selectedIndex.toFloat())
            }
        }

        val interactiveHighlight = remember(scope, isLtr, tabWidth) {
            OchaInteractiveHighlight(
                animationScope = scope,
                position = { size, _ ->
                    Offset(
                        x = if (isLtr) (dampedDrag.value + 0.5f) * tabWidth + panelOffset
                        else size.width - (dampedDrag.value + 0.5f) * tabWidth + panelOffset,
                        y = size.height / 2f,
                    )
                },
            )
        }

        val rowItems: @Composable androidx.compose.foundation.layout.RowScope.(tinted: Boolean) -> Unit = { tinted ->
            val iconScale = if (tinted) floatLerp(1f, 1.16f, dampedDrag.pressProgress) else 1f
            modes.forEachIndexed { idx, (mode, icon, label) ->
                val isSelected = idx == selectedIndex
                val active = tinted || (!glassOn && isSelected)
                val color = if (active) cs.primary else Color.White.copy(alpha = 0.86f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                        .then(
                            if (!tinted) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    dampedDrag.animateToValue(idx.toFloat())
                                    onSelect(mode)
                                }
                            } else Modifier,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    OchaIcon(icon, tint = color, size = 17.dp)
                    OchaText(
                        text = label,
                        style = OchaTheme.textStyles.labelSmall.copy(
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = color,
                        maxLines = 1,
                    )
                }
            }
        }

        // Layer 1: Visible Liquid-Glass Shell
        val shellMod = if (glassOn) {
            Modifier
                .graphicsLayer { translationX = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { OchaCapsule },
                    effects = {
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(24f.dp.toPx(), 24f.dp.toPx(), depthEffect = true)
                    },
                    highlight = { Highlight.Default },
                    shadow = { Shadow(radius = 20.dp, color = Color.Black.copy(alpha = 0.32f)) },
                    layerBlock = {
                        val p = dampedDrag.pressProgress
                        val s = floatLerp(1f, 1f + 10f.dp.toPx() / size.width.coerceAtLeast(1f), p)
                        scaleX = s
                        scaleY = s
                    },
                    onDrawSurface = { drawRect(containerColor) },
                )
                .then(interactiveHighlight.modifier)
        } else {
            Modifier
                .clip(OchaCapsule)
                .background(Color(0xE61C1C1E), OchaCapsule)
                .border(0.5.dp, Color.White.copy(alpha = 0.14f), OchaCapsule)
        }

        Row(
            modifier = shellMod
                .height(barHeight)
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            rowItems(false)
        }

        // Layer 2: Hidden Accent-Tinted Magnified Layer recorded into tabsBackdrop
        if (glassOn) {
            Row(
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationX = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { OchaCapsule },
                        effects = {
                            val p = dampedDrag.pressProgress
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(24f.dp.toPx() * p, 24f.dp.toPx() * p)
                        },
                        highlight = { Highlight.Default.copy(alpha = dampedDrag.pressProgress) },
                        onDrawSurface = {
                            drawRect(containerColor)
                            val restAlpha = (1f - dampedDrag.pressProgress).fastCoerceIn(0f, 1f)
                            if (restAlpha > 0.01f) {
                                drawRect(color = Color.White.copy(alpha = 0.14f), alpha = restAlpha)
                            }
                        },
                    )
                    .then(interactiveHighlight.modifier)
                    .height(innerHeight)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(cs.primary)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                rowItems(true)
            }
        }

        // Layer 3: Sliding Optical Droplet Indicator (jelly velocity squash + chromatic lens)
        val dropletBackdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop)
        val dropletMod = if (glassOn) {
            Modifier.drawBackdrop(
                backdrop = dropletBackdrop,
                shape = { OchaCapsule },
                effects = {
                    val p = dampedDrag.pressProgress
                    if (p > 0.002f) {
                        lens(
                            refractionHeight = 10f.dp.toPx() * p,
                            refractionAmount = 14f.dp.toPx() * p,
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    }
                },
                highlight = { Highlight.Default.copy(alpha = dampedDrag.pressProgress) },
                shadow = { Shadow(radius = 12.dp, color = Color.Black.copy(alpha = 0.30f * dampedDrag.pressProgress)) },
                innerShadow = {
                    val p = dampedDrag.pressProgress
                    InnerShadow(radius = 8.dp * p, alpha = p)
                },
                layerBlock = {
                    scaleX = dampedDrag.scaleX
                    scaleY = dampedDrag.scaleY
                    val v = dampedDrag.velocity / 10f
                    scaleX /= 1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                    scaleY *= 1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                },
                onDrawSurface = {
                    val p = dampedDrag.pressProgress
                    if (p > 0.005f) drawRect(Color.White.copy(alpha = 0.05f * p))
                },
            )
        } else {
            Modifier.background(Color.White.copy(alpha = 0.14f), OchaCapsule)
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDrag.value * tabWidth + panelOffset
                        else size.width - (dampedDrag.value + 1f) * tabWidth + panelOffset
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDrag.modifier)
                .then(dropletMod)
                .height(innerHeight)
                .width(with(density) { tabWidth.toDp() }),
        )
    }
}

@Composable
private fun LiquidGlassActionOrb(
    backdrop: Backdrop,
    glassOn: Boolean,
    icon: String,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { OchaInteractiveHighlight(scope) }
    val interaction = remember { MutableInteractionSource() }
    val orbTint = Color(0x64161820)
    val glassMod = if (glassOn) {
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(8f.dp.toPx())
                    lens(24f.dp.toPx(), 24f.dp.toPx(), depthEffect = true)
                },
                highlight = { Highlight.Default },
                shadow = { Shadow(radius = 20.dp, color = Color.Black.copy(alpha = 0.32f)) },
                layerBlock = {
                    val p = hl.pressProgress
                    val s = 1f + (5.dp.toPx() / size.height.coerceAtLeast(1f)) * p
                    scaleX = s
                    scaleY = s
                },
                onDrawSurface = { drawRect(orbTint) },
            )
            .then(hl.modifier)
            .then(hl.gestureModifier)
    } else {
        Modifier
            .clip(CircleShape)
            .background(Color(0xE61C1C1E), CircleShape)
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
    }

    Box(
        modifier = glassMod
            .size(56.dp)
            .ochaPressScale(interaction, pressedScale = 0.91f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        OchaIcon(icon, tint = tint, size = 20.dp, contentDescription = contentDescription)
    }
}

@Composable
private fun LiquidGlassActionPill(
    backdrop: Backdrop,
    glassOn: Boolean,
    label: String,
    tint: Color,
    bold: Boolean = false,
    onClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { OchaInteractiveHighlight(scope) }
    val interaction = remember { MutableInteractionSource() }
    val pillTint = Color(0x66161820)
    val glassMod = if (glassOn) {
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { OchaCapsule },
                effects = {
                    vibrancy()
                    blur(8f.dp.toPx())
                    lens(24f.dp.toPx(), 24f.dp.toPx(), depthEffect = true)
                },
                highlight = { Highlight.Default },
                shadow = { Shadow(radius = 20.dp, color = Color.Black.copy(alpha = 0.32f)) },
                layerBlock = {
                    val p = hl.pressProgress
                    val s = 1f + (4.dp.toPx() / size.height.coerceAtLeast(1f)) * p
                    scaleX = s
                    scaleY = s
                },
                onDrawSurface = { drawRect(pillTint) },
            )
            .then(hl.modifier)
            .then(hl.gestureModifier)
    } else {
        Modifier
            .clip(OchaCapsule)
            .background(Color(0xE61C1C1E), OchaCapsule)
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), OchaCapsule)
    }

    Box(
        modifier = glassMod
            .height(50.dp)
            .ochaPressScale(interaction, pressedScale = 0.93f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            text = label,
            style = OchaTheme.textStyles.footnote.copy(
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun HudTextAction(
    label: String,
    color: Color,
    bold: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(38.dp)
            .ochaPressScale(interaction, pressedScale = 0.93f)
            .clip(OchaCapsule)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            text = label,
            style = OchaTheme.textStyles.footnote.copy(
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun OverlayControlsLayer(
    keys: List<OverlayKey>,
    opacity: Float,
    scale: Float,
    onKey: (String, Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val cs = OchaTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val areaW = with(density) { maxWidth.toPx() }
        val areaH = with(density) { maxHeight.toPx() }
        for (k in keys) {
            if (k.hidden) continue
            val kw = with(density) { (k.width * scale).dp.toPx() }
            val kh = with(density) { (k.height * scale).dp.toPx() }
            val x = ((areaW - kw) * k.x).roundToInt()
            val y = ((areaH - kh) * k.y).roundToInt()
            var pressed by remember(k.id) { mutableStateOf(false) }
            var stickOffset by remember(k.id) { mutableStateOf(Offset.Zero) }
            val pressScale by animateFloatAsState(
                targetValue = if (pressed && k.pad == null) 0.92f else 1f,
                animationSpec = spring(stiffness = 700f),
                label = "keyPress",
            )
            val shape = if (k.circle || k.pad != null) CircleShape else OchaRoundedRectangle(14.dp)
            Box(
                modifier = Modifier
                    .offset { IntOffset(x, y) }
                    .size((k.width * scale).dp, (k.height * scale).dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .alpha(opacity.coerceIn(0.25f, 1f))
                    .clip(shape)
                    .background(
                        if (pressed && k.pad == null) Color(0x88FFFFFF) else Color(0x4214161D),
                        shape,
                    )
                    .border(
                        width = if (pressed) 1.dp else 0.6.dp,
                        color = if (pressed && k.pad != null) cs.primary.copy(alpha = 0.72f)
                        else Color.White.copy(alpha = if (pressed) 0.6f else 0.24f),
                        shape = shape,
                    )
                    .pointerInput(k.id, k.pad, k.keys, k.directions) {
                        val padMapping = k.pad
                        if (padMapping == null) {
                            detectTapGestures(
                                onPress = {
                                    pressed = true
                                    k.keys.forEach { onKey(it, true) }
                                    tryAwaitRelease()
                                    pressed = false
                                    k.keys.forEach { onKey(it, false) }
                                },
                            )
                        } else {
                            awaitPointerEventScope {
                                var activeDirs = emptySet<String>()
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val down = ev.changes.firstOrNull { it.pressed }
                                    val nextDirs = if (down != null && size.width > 0 && size.height > 0) {
                                        val rx = (size.width / 2f).coerceAtLeast(1f)
                                        val ry = (size.height / 2f).coerceAtLeast(1f)
                                        val dx = (down.position.x - rx) / rx
                                        val dy = (down.position.y - ry) / ry
                                        val dist = hypot(dx, dy).coerceAtLeast(1f)
                                        stickOffset = Offset(dx / dist, dy / dist)
                                        buildSet {
                                            if (dy < -0.26f) addAll(k.directions["up"] ?: listOf(dev.ocha.core.PadDirection.UP.code(padMapping)))
                                            if (dy > 0.26f) addAll(k.directions["down"] ?: listOf(dev.ocha.core.PadDirection.DOWN.code(padMapping)))
                                            if (dx < -0.26f) addAll(k.directions["left"] ?: listOf(dev.ocha.core.PadDirection.LEFT.code(padMapping)))
                                            if (dx > 0.26f) addAll(k.directions["right"] ?: listOf(dev.ocha.core.PadDirection.RIGHT.code(padMapping)))
                                        }
                                    } else {
                                        stickOffset = Offset.Zero
                                        emptySet()
                                    }
                                    pressed = down != null
                                    for (code in activeDirs - nextDirs) onKey(code, false)
                                    for (code in nextDirs - activeDirs) onKey(code, true)
                                    activeDirs = nextDirs
                                    ev.changes.forEach { it.consume() }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (k.pad != null) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerR = min(size.width, size.height) * 0.42f
                        val stroke = 1.6.dp.toPx()
                        val guideCol = Color.White.copy(alpha = 0.28f)
                        drawLine(guideCol, Offset(cx, cy - outerR * 0.72f), Offset(cx, cy + outerR * 0.72f), stroke, StrokeCap.Round)
                        drawLine(guideCol, Offset(cx - outerR * 0.72f, cy), Offset(cx + outerR * 0.72f, cy), stroke, StrokeCap.Round)
                        val maxTravel = outerR * 0.56f
                        val nubCenter = Offset(cx + stickOffset.x * maxTravel, cy + stickOffset.y * maxTravel)
                        val nubR = outerR * 0.44f
                        drawCircle(
                            color = if (pressed) cs.primary.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.28f),
                            radius = nubR,
                            center = nubCenter,
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = if (pressed) 0.90f else 0.55f),
                            radius = nubR,
                            center = nubCenter,
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                    }
                } else {
                    OchaText(
                        k.label,
                        style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = if (pressed) Color(0xFF141720) else Color.White.copy(alpha = 0.94f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
