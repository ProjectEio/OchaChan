package dev.ocha.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import dev.ocha.core.PadDirection
import dev.ocha.core.ScreenDirection
import dev.ocha.ui.components.BootSceneBackdrop
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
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
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.abs
import kotlin.math.roundToInt

enum class StageMode { PLAY, PREVIEW, DESIGN, DEFAULTS, TEST }

@Composable
fun RuntimeScreen(
    store: OchaStore,
    container: OchaContainer,
    mode: StageMode,
    toast: MochiToastState,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var sessionId by remember { mutableStateOf(0L) }
    var eventMask by remember { mutableStateOf(0) }
    var texts by remember { mutableStateOf<List<NativeBridge.FrameText>>(emptyList()) }
    var panel by remember { mutableStateOf<NativeBridge.PluginPanel?>(null) }
    var ready by remember { mutableStateOf(mode != StageMode.PLAY) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var localWebEntry by remember { mutableStateOf<String?>(null) }
    var fullscreen by remember { mutableStateOf(true) }
    var controlsHidden by remember { mutableStateOf(false) }
    var sidebarOpen by remember { mutableStateOf(false) }
    var showConfirmExit by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    val menuSheet = rememberMochiSheetState()

    val profile = container.profile
    var activePointer by remember { mutableStateOf(profile.pointer) }
    var cursorPos by remember { mutableStateOf(Offset(0.5f, 0.5f)) }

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
                rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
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

    // Start native session in PLAY mode
    DisposableEffect(container.id, mode) {
        var activeId = 0L
        if (mode == StageMode.PLAY) {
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
        if (sidebarOpen) {
            sidebarOpen = false
        } else if (menuSheet.isVisible) {
            menuSheet.hide()
        } else {
            menuSheet.show()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BootSceneBackdrop(accent = container.accentColor)

        val ratio = profile.ratio.value
        val stageMod = if (ratio != null) {
            Modifier.align(Alignment.Center).aspectRatio(ratio).fillMaxSize()
        } else {
            Modifier.fillMaxSize()
        }

        Box(stageMod) {
            val webEntry = localWebEntry
            if (webEntry != null) {
                AndroidView(
                    factory = { ctx ->
                        LocalGameBrowser(ctx, container.id, webEntry) { err ->
                            scope.launch(Dispatchers.Main) { errorMessage = err }
                        }.apply { start() }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (mode == StageMode.PLAY && !exiting) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    if (sessionId > 0L && holder.surface.isValid) {
                                        MainActivity.nativeSetSurface(sessionId, holder.surface, width, height)
                                    }
                                }
                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                    if (sessionId > 0L && holder.surface.isValid) {
                                        MainActivity.nativeSetSurface(sessionId, holder.surface, width, height)
                                    }
                                }
                                override fun surfaceDestroyed(holder: SurfaceHolder) {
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

            if (profile.dim > 0f) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = profile.dim)))
            }
        }

        // Loading / Error indicator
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
                Text(err, color = Color(0xFFFF6B6B))
                MochiButton(onClick = { exitCleanly() }, style = MochiButtonStyle.Tonal) { Text("返回") }
            }
        }

        // Virtual controls overlay
        if (!controlsHidden && (profile.inputMode == InputMode.LAYOUT || profile.inputMode == InputMode.PRESET || profile.inputMode == InputMode.STRIP)) {
            val keysToDraw = when (profile.inputMode) {
                InputMode.LAYOUT -> profile.customKeys
                InputMode.PRESET -> (profile.layout ?: store.touchLayout).buttons
                else -> emptyList()
            }
            if (keysToDraw.isNotEmpty()) {
                OverlayControlsLayer(
                    keys = keysToDraw,
                    opacity = profile.opacity,
                    scale = profile.buttonScale,
                    onKey = { code, down -> sendInput(code, if (down) 1 else 0) },
                )
            }
            if (profile.inputMode == InputMode.STRIP && profile.shortcuts.isNotEmpty()) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (code in profile.shortcuts) {
                        val label = code.removePrefix("Key").removePrefix("ControlLeft").ifEmpty { "Ctrl" }
                        MochiButton(
                            onClick = {
                                sendInput(code, 1)
                                sendInput(code, 0)
                            },
                            style = MochiButtonStyle.Tonal,
                            minHeight = 36.dp,
                            modifier = Modifier.alpha(profile.opacity),
                        ) { Text(label) }
                    }
                }
            }
        }

        // Top-right sidebar toggle handle when plugin exposes controls
        if (panel?.items?.isNotEmpty() == true) {
            MochiIconButton(
                onClick = { sidebarOpen = !sidebarOpen },
                style = MochiButtonStyle.Glass,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            ) {
                MochiLucideIcon("sliders-horizontal", tint = Color.White, size = 20.dp)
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
                    .padding(16.dp),
            ) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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

        // Top-left menu trigger pill
        MochiIconButton(
            onClick = { menuSheet.show() },
            style = MochiButtonStyle.Glass,
            size = 38.dp,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).alpha(0.65f),
        ) {
            MochiLucideIcon("menu", tint = Color.White, size = 18.dp)
        }
    }

    // Session menu sheet
    MochiSheet(state = menuSheet) {
        MochiSheetHeader(title = if (profile.showTitle) container.name else "菜单")
        MochiSheetContent {
            MochiListSection {
                MochiListRow(
                    title = "继续",
                    leading = { MochiLucideIcon("play", tint = MochiTheme.colorScheme.primary) },
                    onClick = { menuSheet.hide() },
                )
                MochiListRow(
                    title = if (controlsHidden) "显示按键" else "隐藏按键",
                    leading = { MochiLucideIcon(if (controlsHidden) "eye" else "eye-off", tint = MochiTheme.colorScheme.primary) },
                    onClick = { controlsHidden = !controlsHidden; menuSheet.hide() },
                )
                MochiListRow(
                    title = "触控模式",
                    value = activePointer.label,
                    onClick = {
                        val all = dev.ocha.core.SurfaceMode.entries
                        activePointer = all[(all.indexOf(activePointer) + 1) % all.size]
                    },
                )
                MochiListRow(
                    title = if (mode == StageMode.PREVIEW) "退出预览" else "退出容器",
                    destructive = true,
                    onClick = {
                        menuSheet.hide()
                        if (profile.confirmExit && mode == StageMode.PLAY) showConfirmExit = true
                        else exitCleanly()
                    },
                )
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
            val mod = Modifier
                .offset { IntOffset(x, y) }
                .size((k.width * scale).dp, (k.height * scale).dp)
                .alpha(opacity)
                .clip(if (k.circle) CircleShape else MochiRoundedRectangle(12.dp))
                .background(Color.White.copy(alpha = 0.22f))
                .pointerInput(k.id) {
                    detectTapGestures(
                        onPress = {
                            k.keys.forEach { onKey(it, true) }
                            tryAwaitRelease()
                            k.keys.forEach { onKey(it, false) }
                        },
                    )
                }
            Box(mod, contentAlignment = Alignment.Center) {
                Text(k.label, color = Color.White)
            }
        }
    }
}
