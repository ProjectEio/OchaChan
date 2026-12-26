package dev.ocha.ui.screens

import android.content.pm.ActivityInfo
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import dev.ocha.core.ScreenDirection
import dev.ocha.core.SurfaceMode
import dev.ocha.ui.kit.OchaActivityIndicator
import dev.ocha.ui.kit.OchaButton
import dev.ocha.ui.kit.OchaButtonStyle
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaDialog
import dev.ocha.ui.kit.OchaDialogAction
import dev.ocha.ui.kit.OchaDialogActionRole
import dev.ocha.ui.kit.OchaGlassSlider
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaIconButton
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaSheet
import dev.ocha.ui.kit.OchaSheetContent
import dev.ocha.ui.kit.OchaSheetHeader
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.ochaPressScale
import dev.ocha.ui.kit.rememberOchaSheetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private const val LOGICAL_WIDTH = 1280f
private const val LOGICAL_HEIGHT = 720f
private const val LOGICAL_ASPECT = LOGICAL_WIDTH / LOGICAL_HEIGHT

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
    val scope = rememberCoroutineScope()

    var sessionId by remember { mutableStateOf(0L) }
    var eventMask by remember { mutableStateOf(0) }
    var texts by remember { mutableStateOf<List<NativeBridge.FrameText>>(emptyList()) }
    var panel by remember { mutableStateOf<NativeBridge.PluginPanel?>(null) }
    var ready by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var localWebEntry by remember { mutableStateOf<String?>(null) }
    var fullscreen by remember { mutableStateOf(true) }
    var controlsHidden by remember { mutableStateOf(false) }
    var showConfirmExit by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var lastTouchAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var controlsIdle by remember { mutableStateOf(false) }
    var surfaceState by remember { mutableStateOf<Triple<android.view.Surface, Int, Int>?>(null) }
    val menuSheet = rememberOchaSheetState()

    val profile = container.profile
    var activePointer by remember { mutableStateOf(profile.pointer) }
    var cursorX by remember { mutableFloatStateOf(0.5f) }
    var cursorY by remember { mutableFloatStateOf(0.5f) }
    var cursorVisible by remember { mutableStateOf(false) }

    val latestSessionId by rememberUpdatedState(sessionId)
    val latestEventMask by rememberUpdatedState(eventMask)
    val latestPointerMode by rememberUpdatedState(activePointer)

    val hasOverlayControls = profile.inputMode == InputMode.LAYOUT ||
        profile.inputMode == InputMode.PRESET ||
        (profile.inputMode == InputMode.STRIP && profile.shortcuts.isNotEmpty())

    LaunchedEffect(lastTouchAt, profile.fadeDelay, controlsHidden, hasOverlayControls) {
        controlsIdle = false
        if (profile.fadeDelay > 0 && !controlsHidden && hasOverlayControls) {
            delay(profile.fadeDelay * 1000L)
            controlsIdle = true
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

    fun sendKey(code: String, down: Boolean) {
        val id = latestSessionId
        if (id <= 0L) return
        val phase = if (down) NativeBridge.Phase.DOWN else NativeBridge.Phase.UP
        NativeBridge.nativeSubmit(
            id,
            NativeBridge.Event.INPUT,
            phase,
            NativeBridge.Device.KEY,
            0,
            0,
            0,
            code,
            0f,
            0f,
            NativeBridge.REQ_POST,
        )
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

    fun submitPointerEvent(type: Int, phase: Int, nx: Float, ny: Float) {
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
            null,
            nx.coerceIn(0f, 1f),
            ny.coerceIn(0f, 1f),
            NativeBridge.REQ_POST,
        )
    }

    LaunchedEffect(sessionId, surfaceState) {
        val id = sessionId
        val (surface, w, h) = surfaceState ?: return@LaunchedEffect
        if (id > 0L && surface.isValid && w > 0 && h > 0) {
            MainActivity.nativeSetSurface(id, surface, w, h)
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
                                        texts = lastTexts
                                        panel = lastPanel
                                        ready = true
                                        if (events and (NativeBridge.Event.bit(NativeBridge.Event.FRAME) or NativeBridge.Event.bit(NativeBridge.Event.TIMER)) != 0) {
                                            NativeBridge.nativeSubmit(id, NativeBridge.Event.START_CLOCK, 0, 0, 0, 0, 0, null, 0f, 0f, NativeBridge.REQ_POST)
                                        }
                                    }
                                    NativeBridge.DELIVERY_UPDATE -> {
                                        if (frame.texts != null) texts = lastTexts
                                        if (frame.panel != null) panel = lastPanel
                                    }
                                    NativeBridge.DELIVERY_CLOSED -> {
                                        sessionId = 0L
                                    }
                                }
                                for (notice in frame.notices) {
                                    when (notice.kind) {
                                        "message" -> toast.show(notice.value)
                                        "fullscreen" -> fullscreen = notice.value != "0"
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
        if (menuSheet.isVisible) menuSheet.hide()
        else menuSheet.show()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed }) {
                            lastTouchAt = System.currentTimeMillis()
                        }
                    }
                }
            },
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
            // Exact 16:9 letterboxed/pillarboxed stage matching OCHA_LOGICAL_WIDTH x OCHA_LOGICAL_HEIGHT (1280x720)
            // so rendered frames, overlay texts, and pointer coordinates never stretch or drift on wide/tall screens.
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val containerAspect = if (maxHeight > 0.dp) maxWidth / maxHeight else LOGICAL_ASPECT
                val stageModifier = if (containerAspect > LOGICAL_ASPECT) {
                    Modifier.fillMaxHeight().aspectRatio(LOGICAL_ASPECT)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(LOGICAL_ASPECT)
                }

                Box(modifier = stageModifier) {
                    AndroidView(
                        factory = { ctx ->
                            var activePointerId = MotionEvent.INVALID_POINTER_ID
                            var lastNx = 0.5f
                            var lastNy = 0.5f
                            var padDownX = 0f
                            var padDownY = 0f
                            var padPrevX = 0f
                            var padPrevY = 0f
                            var padMoved = false

                            SurfaceView(ctx).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        if (holder.surface.isValid && width > 0 && height > 0) {
                                            surfaceState = Triple(holder.surface, width, height)
                                        }
                                    }

                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                        if (holder.surface.isValid && width > 0 && height > 0) {
                                            surfaceState = Triple(holder.surface, width, height)
                                        }
                                    }

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        surfaceState = null
                                        val id = latestSessionId
                                        if (id > 0L) MainActivity.nativeSetSurface(id, null, 0, 0)
                                    }
                                })
                                setOnTouchListener { v, ev ->
                                    val id = latestSessionId
                                    val mask = latestEventMask
                                    val acceptsPointer = (mask and (
                                        NativeBridge.Event.bit(NativeBridge.Event.DOWN) or
                                            NativeBridge.Event.bit(NativeBridge.Event.TOUCH) or
                                            NativeBridge.Event.bit(NativeBridge.Event.CANCEL) or
                                            NativeBridge.Event.bit(NativeBridge.Event.INPUT)
                                        )) != 0
                                    if (id <= 0L || !acceptsPointer || v.width <= 0 || v.height <= 0) {
                                        return@setOnTouchListener false
                                    }

                                    val mode = latestPointerMode
                                    if (mode == SurfaceMode.TRACKPAD) {
                                        when (ev.actionMasked) {
                                            MotionEvent.ACTION_DOWN -> {
                                                activePointerId = ev.getPointerId(0)
                                                padDownX = ev.x
                                                padDownY = ev.y
                                                padPrevX = ev.x
                                                padPrevY = ev.y
                                                padMoved = false
                                                cursorVisible = true
                                            }
                                            MotionEvent.ACTION_MOVE -> {
                                                val idx = ev.findPointerIndex(activePointerId)
                                                if (idx >= 0) {
                                                    val x = ev.getX(idx)
                                                    val y = ev.getY(idx)
                                                    val dx = (x - padPrevX) / v.width
                                                    val dy = (y - padPrevY) / v.height
                                                    padPrevX = x
                                                    padPrevY = y
                                                    if (hypot(x - padDownX, y - padDownY) > 12f) padMoved = true
                                                    cursorX = (cursorX + dx * 1.15f).coerceIn(0f, 1f)
                                                    cursorY = (cursorY + dy * 1.15f).coerceIn(0f, 1f)
                                                    submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.MOVE, cursorX, cursorY)
                                                }
                                            }
                                            MotionEvent.ACTION_UP -> {
                                                if (!padMoved) {
                                                    submitPointerEvent(NativeBridge.Event.DOWN, NativeBridge.Phase.DOWN, cursorX, cursorY)
                                                    submitPointerEvent(NativeBridge.Event.TOUCH, NativeBridge.Phase.UP, cursorX, cursorY)
                                                }
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            }
                                            MotionEvent.ACTION_CANCEL -> {
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            }
                                        }
                                        return@setOnTouchListener true
                                    }

                                    when (ev.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            activePointerId = ev.getPointerId(0)
                                            lastNx = (ev.x / v.width).coerceIn(0f, 1f)
                                            lastNy = (ev.y / v.height).coerceIn(0f, 1f)
                                            submitPointerEvent(NativeBridge.Event.DOWN, NativeBridge.Phase.DOWN, lastNx, lastNy)
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val idx = ev.findPointerIndex(activePointerId)
                                            if (idx >= 0) {
                                                lastNx = (ev.getX(idx) / v.width).coerceIn(0f, 1f)
                                                lastNy = (ev.getY(idx) / v.height).coerceIn(0f, 1f)
                                                submitPointerEvent(NativeBridge.Event.INPUT, NativeBridge.Phase.MOVE, lastNx, lastNy)
                                            }
                                        }
                                        MotionEvent.ACTION_POINTER_UP -> {
                                            val upIdx = ev.actionIndex
                                            if (ev.getPointerId(upIdx) == activePointerId) {
                                                lastNx = (ev.getX(upIdx) / v.width).coerceIn(0f, 1f)
                                                lastNy = (ev.getY(upIdx) / v.height).coerceIn(0f, 1f)
                                                submitPointerEvent(NativeBridge.Event.TOUCH, NativeBridge.Phase.UP, lastNx, lastNy)
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            }
                                        }
                                        MotionEvent.ACTION_UP -> {
                                            val idx = ev.findPointerIndex(activePointerId).takeIf { it >= 0 } ?: ev.actionIndex
                                            lastNx = (ev.getX(idx) / v.width).coerceIn(0f, 1f)
                                            lastNy = (ev.getY(idx) / v.height).coerceIn(0f, 1f)
                                            submitPointerEvent(NativeBridge.Event.TOUCH, NativeBridge.Phase.UP, lastNx, lastNy)
                                            activePointerId = MotionEvent.INVALID_POINTER_ID
                                        }
                                        MotionEvent.ACTION_CANCEL -> {
                                            if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                                                submitPointerEvent(NativeBridge.Event.CANCEL, NativeBridge.Phase.CANCEL, lastNx, lastNy)
                                                activePointerId = MotionEvent.INVALID_POINTER_ID
                                            }
                                        }
                                    }
                                    true
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (texts.isNotEmpty()) {
                        Canvas(Modifier.fillMaxSize()) {
                            val sx = size.width / LOGICAL_WIDTH
                            val sy = size.height / LOGICAL_HEIGHT
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                            for (t in texts) {
                                paint.color = t.color
                                paint.textSize = t.size * sy
                                paint.textAlign = if (t.centered) android.graphics.Paint.Align.CENTER else android.graphics.Paint.Align.LEFT
                                drawContext.canvas.nativeCanvas.drawText(t.text, t.x * sx, t.y * sy, paint)
                            }
                        }
                    }

                    if (activePointer == SurfaceMode.TRACKPAD && cursorVisible) {
                        Canvas(Modifier.fillMaxSize()) {
                            val cx = size.width * cursorX
                            val cy = size.height * cursorY
                            drawCircle(Color.Black.copy(alpha = 0.45f), radius = 7.dp.toPx(), center = Offset(cx, cy))
                            drawCircle(Color.White.copy(alpha = 0.92f), radius = 4.5.dp.toPx(), center = Offset(cx, cy))
                        }
                    }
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

        if (!controlsHidden && hasOverlayControls) {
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
    }

    OchaSheet(state = menuSheet) {
        val cs = OchaTheme.colorScheme
        OchaSheetHeader(
            title = if (profile.showTitle) container.name else "菜单",
            actions = {
                OchaIconButton(
                    onClick = { menuSheet.hide() },
                    size = 34.dp,
                ) {
                    OchaIcon("x", tint = cs.onSurfaceVariant, size = 18.dp, contentDescription = "关闭")
                }
            },
        )
        OchaSheetContent {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RuntimeMenuTile(
                    icon = "play",
                    label = "继续",
                    tint = cs.primary,
                    bg = cs.primary.copy(alpha = if (cs.isDark) 0.20f else 0.12f),
                    onClick = { menuSheet.hide() },
                    modifier = Modifier.weight(1f),
                )
                if (hasOverlayControls) {
                    RuntimeMenuTile(
                        icon = if (controlsHidden) "eye" else "eye-off",
                        label = if (controlsHidden) "显示按键" else "隐藏按键",
                        tint = cs.onSurface,
                        bg = if (cs.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
                        onClick = { controlsHidden = !controlsHidden; menuSheet.hide() },
                        modifier = Modifier.weight(1f),
                    )
                }
                RuntimeMenuTile(
                    icon = activePointer.iconName,
                    label = activePointer.label,
                    tint = cs.onSurface,
                    bg = if (cs.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
                    onClick = {
                        val all = SurfaceMode.entries
                        activePointer = all[(all.indexOf(activePointer) + 1) % all.size]
                        if (activePointer != SurfaceMode.TRACKPAD) cursorVisible = false
                    },
                    modifier = Modifier.weight(1f),
                )
                RuntimeMenuTile(
                    icon = "log-out",
                    label = "退出",
                    tint = cs.error,
                    bg = cs.error.copy(alpha = if (cs.isDark) 0.18f else 0.10f),
                    destructive = true,
                    onClick = {
                        menuSheet.hide()
                        if (profile.confirmExit) showConfirmExit = true
                        else exitCleanly()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            val activePanel = panel
            if (activePanel != null && activePanel.items.isNotEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(0.5.dp)
                        .background(cs.outlineVariant.copy(alpha = 0.7f)),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    for (ctrl in activePanel.items) {
                        when (ctrl.kind) {
                            NativeBridge.ControlKind.BUTTON -> {
                                OchaButton(
                                    onClick = {
                                        sendControl(ctrl.id, 1, phase = NativeBridge.Phase.DOWN)
                                        sendControl(ctrl.id, 0, phase = NativeBridge.Phase.UP)
                                    },
                                    style = OchaButtonStyle.Tonal,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { OchaText(ctrl.label, color = cs.onSurface) }
                            }
                            NativeBridge.ControlKind.TOGGLE -> {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OchaText(ctrl.label, style = OchaTheme.textStyles.body, color = cs.onSurface)
                                    OchaSwitch(
                                        checked = ctrl.value != 0,
                                        onCheckedChange = { on ->
                                            val next = if (on) 1 else 0
                                            sendControl(ctrl.id, next, isConfig = true)
                                            store.setContainerPluginConfig(container, activePanel.plugin, ctrl.id, next)
                                        },
                                    )
                                }
                            }
                            NativeBridge.ControlKind.SLIDER -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        OchaText(ctrl.label, style = OchaTheme.textStyles.body, color = cs.onSurface)
                                        OchaText(
                                            ctrl.value.toString(),
                                            style = OchaTheme.textStyles.subhead.copy(fontFeatureSettings = "tnum"),
                                            color = cs.onSurfaceVariant,
                                        )
                                    }
                                    OchaGlassSlider(
                                        value = ctrl.value.toFloat().coerceIn(ctrl.min.toFloat(), ctrl.max.toFloat()),
                                        onValueChange = { v ->
                                            val i = v.roundToInt()
                                            sendControl(ctrl.id, i, isConfig = true)
                                            store.setContainerPluginConfig(container, activePanel.plugin, ctrl.id, i)
                                        },
                                        valueRange = ctrl.min.toFloat()..ctrl.max.toFloat(),
                                    )
                                }
                            }
                            NativeBridge.ControlKind.SELECT -> {
                                if (ctrl.options.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OchaText(ctrl.label, style = OchaTheme.textStyles.body, color = cs.onSurface)
                                        OchaSegmentedControl(
                                            selectedIndex = ctrl.value.coerceIn(0, ctrl.options.lastIndex),
                                            onSelect = { idx ->
                                                sendControl(ctrl.id, idx, isConfig = true)
                                                store.setContainerPluginConfig(container, activePanel.plugin, ctrl.id, idx)
                                            },
                                            items = ctrl.options,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    OchaDialog(
        visible = showConfirmExit,
        onDismissRequest = { showConfirmExit = false },
        title = "退出「${container.name}」？",
        actions = listOf(
            OchaDialogAction("取消", OchaDialogActionRole.Cancel),
            OchaDialogAction("退出", OchaDialogActionRole.Destructive) { exitCleanly() },
        ),
    )
}

@Composable
private fun RuntimeMenuTile(
    icon: String,
    label: String,
    tint: Color,
    bg: Color,
    destructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = OchaRoundedRectangle(16.dp)
    Column(
        modifier = modifier
            .height(72.dp)
            .ochaPressScale(interaction, pressedScale = 0.94f)
            .clip(shape)
            .background(bg, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        OchaIcon(icon, tint = tint, size = 20.dp)
        OchaText(
            label,
            style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
            color = if (destructive) cs.error else cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
            val pressScale by animateFloatAsState(
                targetValue = if (pressed) 0.92f else 1f,
                animationSpec = spring(stiffness = 700f),
                label = "keyPress",
            )
            val shape = if (k.circle) CircleShape else OchaRoundedRectangle(14.dp)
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
                        if (pressed) Color(0x88FFFFFF) else Color(0x4214161D),
                        shape,
                    )
                    .border(
                        width = if (pressed) 1.dp else 0.6.dp,
                        color = Color.White.copy(alpha = if (pressed) 0.6f else 0.24f),
                        shape = shape,
                    )
                    .pointerInput(k.id, k.pad, k.keys) {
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
                                        val dx = (down.position.x - size.width / 2f) / (size.width / 2f)
                                        val dy = (down.position.y - size.height / 2f) / (size.height / 2f)
                                        buildSet {
                                            if (dy < -0.28f) addAll(k.directions["up"] ?: listOf(dev.ocha.core.PadDirection.UP.code(padMapping)))
                                            if (dy > 0.28f) addAll(k.directions["down"] ?: listOf(dev.ocha.core.PadDirection.DOWN.code(padMapping)))
                                            if (dx < -0.28f) addAll(k.directions["left"] ?: listOf(dev.ocha.core.PadDirection.LEFT.code(padMapping)))
                                            if (dx > 0.28f) addAll(k.directions["right"] ?: listOf(dev.ocha.core.PadDirection.RIGHT.code(padMapping)))
                                        }
                                    } else emptySet()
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
                    Canvas(Modifier.fillMaxSize(0.56f)) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r = min(size.width, size.height) * 0.42f
                        val stroke = 2.2.dp.toPx()
                        val col = Color.White.copy(alpha = 0.85f)
                        drawLine(col, Offset(cx, cy - r), Offset(cx, cy + r), stroke, StrokeCap.Round)
                        drawLine(col, Offset(cx - r, cy), Offset(cx + r, cy), stroke, StrokeCap.Round)
                        drawCircle(col, radius = 3.dp.toPx(), center = Offset(cx, cy))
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
