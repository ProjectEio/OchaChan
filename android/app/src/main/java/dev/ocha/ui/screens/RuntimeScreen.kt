package dev.ocha.ui.screens

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.ocha.LocalGameBrowser
import dev.ocha.MainActivity
import dev.ocha.NativeBridge
import dev.ocha.core.InputMode
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaStore
import dev.ocha.core.OverlayKey
import dev.ocha.core.ScreenDirection
import dev.ocha.core.SurfaceMode
import dev.ocha.ui.components.BootSceneBackdrop
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetContent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.glass.MochiGlassCapsule
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun RuntimeScreen(
    store: OchaStore,
    container: OchaContainer,
    toast: MochiToastState,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var sessionId by remember { mutableStateOf(0L) }
    var eventMask by remember { mutableStateOf(0) }
    var texts by remember { mutableStateOf<List<NativeBridge.FrameText>>(emptyList()) }
    var panel by remember { mutableStateOf<NativeBridge.PluginPanel?>(null) }
    var ready by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var localWebEntry by remember { mutableStateOf<String?>(null) }
    var fullscreen by remember { mutableStateOf(true) }
    var controlsHidden by remember { mutableStateOf(false) }
    var sidebarOpen by remember { mutableStateOf(false) }
    var showConfirmExit by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    var lastTouchAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var controlsIdle by remember { mutableStateOf(false) }
    var surfaceState by remember { mutableStateOf<Triple<android.view.Surface, Int, Int>?>(null) }
    val menuSheet = rememberMochiSheetState()

    val profile = container.profile
    var activePointer by remember { mutableStateOf(profile.pointer) }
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

    // Apply requested screen orientation and immersive sticky system bars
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

    fun sendInput(code: String, phase: Int, device: Int = 2, x: Float = 0f, y: Float = 0f) {
        val id = sessionId
        if (id <= 0L) return
        NativeBridge.nativeSubmit(id, NativeBridge.Event.INPUT, phase, device, 0, 0, 0, code, x, y, NativeBridge.REQ_POST)
    }

    fun sendControl(controlId: Int, value: Int, isConfig: Boolean = false) {
        val id = sessionId
        val p = panel ?: return
        if (id <= 0L) return
        val type = if (isConfig) NativeBridge.Event.CONFIG else NativeBridge.Event.INPUT
        val phase = if (isConfig) 0 else 2
        NativeBridge.nativeSubmit(id, type, phase, 1, controlId, value, p.revision, null, 0f, 0f, NativeBridge.REQ_POST)
    }

    // Attach surface as soon as both sessionId and SurfaceView are ready (prevents launch race condition)
    LaunchedEffect(sessionId, surfaceState) {
        val id = sessionId
        val (surface, w, h) = surfaceState ?: return@LaunchedEffect
        if (id > 0L && surface.isValid && w > 0 && h > 0) {
            MainActivity.nativeSetSurface(id, surface, w, h)
        }
    }

    // Start native session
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
        when {
            sidebarOpen -> sidebarOpen = false
            menuSheet.isVisible -> menuSheet.hide()
            else -> menuSheet.show()
        }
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
        BootSceneBackdrop(accent = container.accentColor)

        Box(Modifier.fillMaxSize()) {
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
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    if (holder.surface.isValid) {
                                        surfaceState = Triple(holder.surface, width, height)
                                    }
                                }
                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                    if (holder.surface.isValid) {
                                        surfaceState = Triple(holder.surface, width, height)
                                    }
                                }
                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    surfaceState = null
                                    if (sessionId > 0L) MainActivity.nativeSetSurface(sessionId, null, 0, 0)
                                }
                            })
                                    setOnTouchListener { v, ev ->
                                        val id = sessionId
                                        if (id <= 0L || eventMask and NativeBridge.Event.bit(NativeBridge.Event.TOUCH) == 0) {
                                            false
                                        } else {
                                            val phase = when (ev.actionMasked) {
                                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 1
                                                MotionEvent.ACTION_MOVE -> 2
                                                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> 0
                                                MotionEvent.ACTION_CANCEL -> 3
                                                else -> -1
                                            }
                                            if (phase >= 0 && v.width > 0 && v.height > 0) {
                                                val nx = (ev.x / v.width).coerceIn(0f, 1f)
                                                val ny = (ev.y / v.height).coerceIn(0f, 1f)
                                                NativeBridge.nativeSubmit(id, NativeBridge.Event.TOUCH, phase, 1, 0, 0, 0, null, nx, ny, NativeBridge.REQ_POST)
                                            }
                                            true
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // FrameText logical 1280x720 overlay
                    if (texts.isNotEmpty()) {
                        Canvas(Modifier.fillMaxSize()) {
                            val sx = size.width / 1280f
                            val sy = size.height / 720f
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                            for (t in texts) {
                                paint.color = t.color
                                paint.textSize = t.size * sy
                                paint.textAlign = if (t.centered) android.graphics.Paint.Align.CENTER else android.graphics.Paint.Align.LEFT
                                drawContext.canvas.nativeCanvas.drawText(t.text, t.x * sx, t.y * sy, paint)
                            }
                        }
                    }
        }

        // Loading / Error indicator (PLAY mode)
        if (!ready && errorMessage == null) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MochiActivityIndicator()
                Text("正在启动 ${container.name}…", color = Color.White.copy(alpha = 0.85f))
            }
        }
        errorMessage?.let { err ->
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(err, color = Color(0xFFFF8A8A))
                MochiButton(
                    onClick = { exitCleanly() },
                    style = MochiButtonStyle.Tonal,
                ) { Text("返回") }
            }
        }

        // Virtual controls overlay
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
                        sendInput(code, if (down) 1 else 0)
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
                                .clip(MochiCapsule)
                                .background(Color(0x6B151822), MochiCapsule)
                                .border(0.75.dp, Color.White.copy(alpha = 0.24f), MochiCapsule)
                                .clickable {
                                    sendInput(code, 1)
                                    sendInput(code, 0)
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.94f),
                            )
                        }
                    }
                }
            }
        }

        // Top-right sidebar toggle handle when plugin exposes controls
        if (panel?.items?.isNotEmpty() == true) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .displayCutoutPadding()
                    .padding(end = 10.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x88141720), CircleShape)
                    .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .clickable { sidebarOpen = !sidebarOpen },
                contentAlignment = Alignment.Center,
            ) {
                MochiLucideIcon("sliders-horizontal", style = MochiIconStyle.Outline, tint = Color.White, size = 18.dp)
            }
        }

        // Plugin control sidebar
        if (sidebarOpen && panel != null) {
            val p = panel!!
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(304.dp)
                    .fillMaxSize()
                    .background(Color(0xEE171B21))
                    .displayCutoutPadding()
                    .padding(16.dp),
            ) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("插件控制", color = Color.White, style = MochiTheme.textStyles.titleMedium)
                        MochiIconButton(onClick = { sidebarOpen = false }, style = MochiButtonStyle.Text, size = 32.dp) {
                            MochiLucideIcon("x", tint = Color.White, size = 18.dp)
                        }
                    }
                    for (ctrl in p.items) {
                        when (ctrl.kind) {
                            NativeBridge.ControlKind.BUTTON -> {
                                MochiButton(
                                    onClick = { sendControl(ctrl.id, 1); sendControl(ctrl.id, 0) },
                                    style = MochiButtonStyle.Tonal,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(ctrl.label) }
                            }
                            NativeBridge.ControlKind.TOGGLE -> {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(ctrl.label, color = Color.White)
                                    MochiSwitch(
                                        checked = ctrl.value != 0,
                                        onCheckedChange = { on ->
                                            val next = if (on) 1 else 0
                                            sendControl(ctrl.id, next, isConfig = true)
                                            store.setContainerPluginConfig(container, p.plugin, ctrl.id, next)
                                        },
                                    )
                                }
                            }
                            NativeBridge.ControlKind.SLIDER -> {
                                Column {
                                    Text("${ctrl.label}: ${ctrl.value}", color = Color.White)
                                    MochiSlider(
                                        value = ctrl.value.toFloat().coerceIn(ctrl.min.toFloat(), ctrl.max.toFloat()),
                                        onValueChange = { v ->
                                            val i = v.roundToInt()
                                            sendControl(ctrl.id, i, isConfig = true)
                                            store.setContainerPluginConfig(container, p.plugin, ctrl.id, i)
                                        },
                                        valueRange = ctrl.min.toFloat()..ctrl.max.toFloat(),
                                    )
                                }
                            }
                            NativeBridge.ControlKind.SELECT -> {
                                if (ctrl.options.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(ctrl.label, color = Color.White)
                                        MochiSegmentedControl(
                                            selectedIndex = ctrl.value.coerceIn(0, ctrl.options.lastIndex),
                                            onSelect = { idx ->
                                                sendControl(ctrl.id, idx, isConfig = true)
                                                store.setContainerPluginConfig(container, p.plugin, ctrl.id, idx)
                                            },
                                            items = persistentListOf(*ctrl.options.toTypedArray()),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Liquid-glass menu handle inside safe area
        val glassBackdrop = rememberMochiBackdrop(Color(0xFF14161B))
        val glassMaterial = remember {
            MochiGlass(
                style = MochiGlassStyle.Regular,
                tint = Color(0x381A1C24),
                adaptive = false,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .displayCutoutPadding()
                .padding(start = 16.dp, top = 14.dp)
                .size(38.dp)
                .clip(CircleShape)
                .clickable { menuSheet.show() },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlassCapsule(
                backdrop = glassBackdrop,
                material = glassMaterial,
                modifier = Modifier.matchParentSize(),
            ) {}
            Box(
                Modifier
                    .matchParentSize()
                    .background(Color(0x4D1E2028), CircleShape),
            )
            MochiLucideIcon(
                name = "menu",
                style = MochiIconStyle.Outline,
                tint = Color.White.copy(alpha = 0.92f),
                size = 18.dp,
            )
        }
    }

    // Session menu sheet (landscape-safe compact grid so nothing ever clips off-screen!)
    MochiSheet(state = menuSheet) {
        MochiSheetHeader(title = if (profile.showTitle) container.name else "菜单")
        MochiSheetContent {
            if (isLandscape) {
                val cs = MochiTheme.colorScheme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LandscapeMenuTile(
                        icon = "play",
                        label = "继续",
                        tint = cs.primary,
                        onClick = { menuSheet.hide() },
                        modifier = Modifier.weight(1f),
                    )
                    LandscapeMenuTile(
                        icon = if (controlsHidden) "eye" else "eye-off",
                        label = if (controlsHidden) "显示按键" else "隐藏按键",
                        tint = cs.onSurface,
                        onClick = { controlsHidden = !controlsHidden; menuSheet.hide() },
                        modifier = Modifier.weight(1f),
                    )
                    LandscapeMenuTile(
                        icon = activePointer.iconName,
                        label = activePointer.label,
                        tint = cs.onSurface,
                        onClick = {
                            val all = SurfaceMode.entries
                            activePointer = all[(all.indexOf(activePointer) + 1) % all.size]
                        },
                        modifier = Modifier.weight(1f),
                    )
                    LandscapeMenuTile(
                        icon = "log-out",
                        label = "退出游戏",
                        tint = cs.error,
                        destructive = true,
                        onClick = {
                            menuSheet.hide()
                            if (profile.confirmExit) showConfirmExit = true
                            else exitCleanly()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MochiListSection {
                        MochiListRow(
                            title = "继续",
                            leading = { MochiLucideIcon("play", style = MochiIconStyle.Outline, tint = MochiTheme.colorScheme.primary) },
                            onClick = { menuSheet.hide() },
                        )
                        MochiListRow(
                            title = if (controlsHidden) "显示按键" else "隐藏按键",
                            leading = {
                                MochiLucideIcon(
                                    if (controlsHidden) "eye" else "eye-off",
                                    style = MochiIconStyle.Outline,
                                    tint = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            onClick = { controlsHidden = !controlsHidden; menuSheet.hide() },
                        )
                        MochiListRow(
                            title = "触控模式",
                            value = activePointer.label,
                            leading = {
                                MochiLucideIcon(
                                    activePointer.iconName,
                                    style = MochiIconStyle.Outline,
                                    tint = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            onClick = {
                                val all = SurfaceMode.entries
                                activePointer = all[(all.indexOf(activePointer) + 1) % all.size]
                            },
                        )
                        MochiListRow(
                            title = "退出游戏",
                            destructive = true,
                            leading = {
                                MochiLucideIcon(
                                    "log-out",
                                    style = MochiIconStyle.Outline,
                                    tint = MochiTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuSheet.hide()
                                if (profile.confirmExit) showConfirmExit = true
                                else exitCleanly()
                            },
                        )
                    }
                }
            }
        }
    }

    MochiDialog(
        visible = showConfirmExit,
        onDismissRequest = { showConfirmExit = false },
        title = "退出「${container.name}」？",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("退出", MochiDialogActionRole.Destructive) { exitCleanly() },
        ),
    )
}

@Composable
private fun LandscapeMenuTile(
    icon: String,
    label: String,
    tint: Color,
    destructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val bg = when {
        destructive -> cs.error.copy(alpha = if (cs.isDark) 0.18f else 0.10f)
        else -> if (cs.isDark) Color(0xFF272830) else Color(0xFFF0F1F5)
    }
    Column(
        modifier = modifier
            .height(74.dp)
            .clip(MochiRoundedRectangle(16.dp))
            .background(bg, MochiRoundedRectangle(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        MochiLucideIcon(icon, style = MochiIconStyle.Outline, tint = tint, size = 20.dp)
        Text(
            label,
            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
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
            val shape = if (k.circle) CircleShape else MochiRoundedRectangle(14.dp)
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
                    Text(
                        k.label,
                        style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = if (pressed) Color(0xFF141720) else Color.White.copy(alpha = 0.94f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
