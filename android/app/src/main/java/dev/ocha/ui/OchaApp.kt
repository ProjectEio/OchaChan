package dev.ocha.ui

import android.app.Activity
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaStore
import dev.ocha.ui.components.CoverArtwork
import dev.ocha.ui.kit.LocalOchaBackdrop
import dev.ocha.ui.kit.LocalOchaOverlayRegistry
import dev.ocha.ui.kit.LocalOchaRootBackdrop
import dev.ocha.ui.kit.OCHA_TAB_BAR_HEIGHT
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaNavHost
import dev.ocha.ui.kit.OchaOverlayHost
import dev.ocha.ui.kit.OchaOverlayRegistry
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaTabItem
import dev.ocha.ui.kit.OchaTabScaffold
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastHost
import dev.ocha.ui.kit.rememberOchaNavigator
import dev.ocha.ui.kit.rememberOchaSheetState
import dev.ocha.ui.kit.rememberOchaTabScaffoldState
import dev.ocha.ui.kit.rememberOchaToastState
import dev.ocha.ui.screens.AppUpdateDialog
import dev.ocha.ui.screens.BackgroundSettingsScreen
import dev.ocha.ui.screens.ContainerSettingsScreen
import dev.ocha.ui.screens.ContainerStorageScreen
import dev.ocha.ui.screens.CoverSettingsScreen
import dev.ocha.ui.screens.ImporterSheet
import dev.ocha.ui.screens.LibraryScreen
import dev.ocha.ui.screens.PluginSettingsScreen
import dev.ocha.ui.screens.PluginsScreen
import dev.ocha.ui.screens.RuntimeScreen
import dev.ocha.ui.screens.SettingsScreen
import dev.ocha.ui.screens.ShelfDragBridge
import dev.ocha.ui.screens.ShelfDropZone
import dev.ocha.ui.screens.ThemeSettingsScreen
import dev.ocha.ui.screens.WorkshopScreen
import dev.ocha.ui.theme.OchaAmbientCanvas
import dev.ocha.ui.theme.OchaIosTheme
import dev.ocha.ui.theme.OchaWallpaperLayer
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class OchaPickers(
    val pickGame: (onPicked: (Uri) -> Unit) -> Unit,
    val pickPlugin: (onPicked: (Uri) -> Unit) -> Unit,
    val pickCover: (onPicked: (Uri) -> Unit) -> Unit,
    val pickBackground: (onPicked: (Uri) -> Unit) -> Unit,
)

@Composable
fun OchaApp(
    store: OchaStore,
    pickers: OchaPickers,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val toast = rememberOchaToastState()
    val nav = rememberOchaNavigator("home")
    val tabState = rememberOchaTabScaffoldState()
    val importerSheet = rememberOchaSheetState()
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    val launchImportPicker: () -> Unit = {
        pickers.pickGame { uri ->
            pendingImportUri = uri
            importerSheet.show()
        }
    }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var activeRuntime by remember { mutableStateOf<OchaContainer?>(null) }
    val dragBridge = remember { ShelfDragBridge() }

    LaunchedEffect(Unit) {
        store.startup()
        launch {
            runCatching {
                store.checkUpdates()
                if (store.updates.available) showUpdateDialog = true
            }
        }
    }

    val tabs = remember {
        listOf(
            OchaTabItem(
                label = "容器",
                selectedIcon = { tint -> OchaIcon("layout-grid", tint = tint, filled = true) },
                icon = { tint -> OchaIcon("layout-grid", tint = tint) },
            ),
            OchaTabItem(
                label = "插件",
                selectedIcon = { tint -> OchaIcon("puzzle", tint = tint, filled = true) },
                icon = { tint -> OchaIcon("puzzle", tint = tint) },
            ),
            OchaTabItem(
                label = "工坊",
                selectedIcon = { tint -> OchaIcon("store", tint = tint, filled = true) },
                icon = { tint -> OchaIcon("store", tint = tint) },
            ),
            OchaTabItem(
                label = "设置",
                selectedIcon = { tint -> OchaIcon("settings", tint = tint, filled = true) },
                icon = { tint -> OchaIcon("settings", tint = tint) },
            ),
        )
    }

    fun openRuntime(item: OchaContainer) {
        store.markOpened(item)
        val eng = store.engineFor(item.id)
        val mainAct = activity as? dev.ocha.MainActivity
        if (eng != null && mainAct != null && item.entry.isNotEmpty() && mainAct.hasPlayerDelegate(eng.id)) {
            val liveProf = store.containers.firstOrNull { it.id == item.id }?.profile ?: item.profile
            mainAct.launchPlayer(
                game = item.id,
                engine = eng.id,
                entry = item.entry,
                profileJson = liveProf.toJson().toString(),
                accentId = store.accent.prefName,
                glassEnabled = store.glassEnabled,
            ) { res, updatedProfileJson ->
                if (!updatedProfileJson.isNullOrEmpty()) {
                    runCatching {
                        val updated = dev.ocha.core.ContainerProfile.fromJson(org.json.JSONObject(updatedProfileJson))
                        store.updateContainerProfile(item.id) { updated }
                    }
                }
                res.onFailure { toast.show(it.message ?: "启动播放器失败") }
            }
            return
        }
        activeRuntime = item
    }

    OchaIosTheme(store = store) {
        val isDark = OchaTheme.colorScheme.isDark
        val rootBackdrop = rememberLayerBackdrop()
        val overlayRegistry = remember { OchaOverlayRegistry() }
        CompositionLocalProvider(
            LocalOchaRootBackdrop provides rootBackdrop,
            LocalOchaOverlayRegistry provides overlayRegistry,
        ) {
        Box(Modifier.fillMaxSize().background(OchaTheme.colorScheme.background)) {
            // Everything inside this Box is captured into rootBackdrop so floating liquid-glass
            // sheets, dialogs, dropdown menus, and toasts genuinely refract the entire live app!
            Box(Modifier.fillMaxSize().layerBackdrop(rootBackdrop)) {
            if (store.backgroundType == OchaBackgroundType.VIDEO && store.backgroundPath != null) {
                OchaWallpaperLayer(
                    backgroundPath = store.backgroundPath,
                    backgroundType = store.backgroundType,
                    opacity = store.backgroundOpacity,
                    blurDp = store.backgroundBlur,
                    accent = store.accent.primary,
                    isDark = isDark,
                )
            }
            OchaNavHost(nav) { route ->
                when {
                    route == "home" -> OchaSubPageSurface(store, isDark, isSubPage = false) {
                        val isShelfDragging = dragBridge.isDragging && tabState.selectedIndex == 0
                        OchaTabScaffold(
                            items = tabs,
                            state = tabState,
                            hideTabContent = isShelfDragging,
                            swipeBetweenTabs = true,
                        ) { index ->
                            when (index) {
                                0 -> LibraryScreen(
                                    store = store,
                                    pickers = pickers,
                                    toast = toast,
                                    dragBridge = dragBridge,
                                    onImport = launchImportPicker,
                                    onOpen = { openRuntime(it) },
                                    onOpenSettings = { nav.push("container/${it.id}") },
                                    onOpenWorkshop = { tabState.select(2) },
                                )
                                1 -> PluginsScreen(
                                    store = store,
                                    pickers = pickers,
                                    toast = toast,
                                    onOpenPlugin = { nav.push("plugin/${it.id}") },
                                    onOpenWorkshop = { tabState.select(2) },
                                )
                                2 -> WorkshopScreen(
                                    store = store,
                                    toast = toast,
                                    active = tabState.selectedIndex == 2,
                                )
                                else -> SettingsScreen(
                                    store = store,
                                    toast = toast,
                                    onOpenTheme = { nav.push("settings/theme") },
                                    onOpenBackground = { nav.push("settings/background") },
                                    onOpenCover = { nav.push("settings/cover") },
                                    onShowUpdate = { showUpdateDialog = true },
                                )
                            }
                        }
                    }

                    route.startsWith("container/") -> {
                        val id = route.removePrefix("container/")
                        val item = store.containers.firstOrNull { it.id == id }
                        if (item != null) {
                            OchaSubPageSurface(store, isDark) {
                                ContainerSettingsScreen(
                                    store = store,
                                    initialItem = item,
                                    pickers = pickers,
                                    toast = toast,
                                    onBack = { nav.pop() },
                                    onOpenStorage = { nav.push("storage/$id") },
                                )
                            }
                        } else {
                            LaunchedEffect(Unit) { nav.pop() }
                        }
                    }

                    route.startsWith("storage/") -> {
                        val id = route.removePrefix("storage/")
                        OchaSubPageSurface(store, isDark) {
                            ContainerStorageScreen(
                                store = store,
                                containerId = id,
                                toast = toast,
                                onBack = { nav.pop() },
                            )
                        }
                    }

                    route.startsWith("plugin/") -> {
                        val id = route.removePrefix("plugin/")
                        val plugin = store.available.firstOrNull { it.id == id }
                        if (plugin != null) {
                            OchaSubPageSurface(store, isDark) {
                                PluginSettingsScreen(
                                    store = store,
                                    plugin = plugin,
                                    toast = toast,
                                    onBack = { nav.pop() },
                                )
                            }
                        } else {
                            LaunchedEffect(Unit) { nav.pop() }
                        }
                    }

                    route == "settings/theme" -> OchaSubPageSurface(store, isDark) {
                        ThemeSettingsScreen(
                            store = store,
                            onBack = { nav.pop() },
                        )
                    }

                    route == "settings/background" -> OchaSubPageSurface(store, isDark) {
                        BackgroundSettingsScreen(
                            store = store,
                            pickers = pickers,
                            toast = toast,
                            onBack = { nav.pop() },
                        )
                    }

                    route == "settings/cover" -> OchaSubPageSurface(store, isDark) {
                        CoverSettingsScreen(
                            store = store,
                            toast = toast,
                            onBack = { nav.pop() },
                        )
                    }
                }
            }

            // Morphed bottom navigation bar during shelf drag — replaces tabs in-place with 设置 / 删除
            AnimatedVisibility(
                visible = dragBridge.isDragging && nav.current == "home" && tabState.selectedIndex == 0,
                enter = fadeIn(spring(stiffness = 600f)) + scaleIn(initialScale = 0.96f, animationSpec = spring(stiffness = 600f)),
                exit = fadeOut(spring(stiffness = 650f)) + scaleOut(targetScale = 0.96f, animationSpec = spring(stiffness = 650f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(35f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                BottomDragActionBar(dragBridge = dragBridge)
            }

            RootDragGhostLayer(dragBridge = dragBridge)
            } // end rootBackdrop capture layer

            activeRuntime?.let { item ->
                RuntimeScreen(
                    store = store,
                    container = item,
                    toast = toast,
                    onExit = { activeRuntime = null },
                )
            }

            ImporterSheet(
                state = importerSheet,
                store = store,
                pickers = pickers,
                toast = toast,
                pendingUri = pendingImportUri,
                onUriConsumed = { pendingImportUri = null },
            )

            if (showUpdateDialog && activity != null) {
                AppUpdateDialog(
                    visible = showUpdateDialog,
                    updates = store.updates,
                    activity = activity,
                    toast = toast,
                    onDismiss = { showUpdateDialog = false },
                )
            }

            // Full-screen overlay host ABOVE nav, tab bar, and runtime so ALL sheets/dialogs/menus
            // sit on top cleanly and refract the live rootBackdrop!
            OchaOverlayHost(overlayRegistry)

            OchaToastHost(toast)
        }
        }
    }
}

@Composable
private fun OchaSubPageSurface(
    store: OchaStore,
    isDark: Boolean,
    isSubPage: Boolean = true,
    content: @Composable () -> Unit,
) {
    val surfaceBackdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(surfaceBackdrop)) {
            val bgPath = store.backgroundPath
            val bgType = store.backgroundType
            if (bgPath != null && bgType != null) {
                if (bgType == OchaBackgroundType.IMAGE || isSubPage) {
                    OchaWallpaperLayer(
                        backgroundPath = bgPath,
                        backgroundType = bgType,
                        opacity = store.backgroundOpacity,
                        blurDp = store.backgroundBlur,
                        accent = store.accent.primary,
                        isDark = isDark,
                        allowVideo = false,
                    )
                }
            } else {
                OchaAmbientCanvas(accent = store.accent.primary, isDark = isDark)
            }
        }
        CompositionLocalProvider(LocalOchaBackdrop provides surfaceBackdrop) {
            content()
        }
    }
}

@Composable
private fun BottomDragActionBar(dragBridge: ShelfDragBridge) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val glassOn = OchaTheme.glass.glassEnabled
    val barHeight = OCHA_TAB_BAR_HEIGHT
    val hovered = dragBridge.hoveredZone
    val lensActive = hovered == ShelfDropZone.SETTINGS || hovered == ShelfDropZone.DELETE

    val barBackdrop = rememberLayerBackdrop()
    var barLeftRoot by remember { mutableStateOf(0f) }
    val lensPosX = remember { Animatable(0f) }
    var lastTargetX by remember { mutableStateOf(0f) }

    val lensProgress by animateFloatAsState(
        targetValue = if (lensActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
        label = "lensProgress",
    )
    val lensTint by animateColorAsState(
        targetValue = when {
            hovered == ShelfDropZone.DELETE -> cs.error.copy(alpha = if (isDark) 0.24f else 0.14f)
            isDark -> Color.White.copy(alpha = 0.08f)
            else -> Color.White.copy(alpha = 0.14f)
        },
        animationSpec = spring(stiffness = 480f),
        label = "lensTint",
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .onGloballyPositioned { barLeftRoot = it.boundsInRoot().left }
            .padding(5.dp),
    ) {
        val segWidth = maxWidth / 2f
        val segWidthPx = constraints.maxWidth / 2f
        val maxLensOffset = segWidthPx.coerceAtLeast(0f)

        LaunchedEffect(dragBridge.pointerRootX, lensActive, maxLensOffset) {
            if (!lensActive || maxLensOffset <= 0f) return@LaunchedEffect
            val rawX = (dragBridge.pointerRootX - barLeftRoot - segWidthPx / 2f)
                .coerceIn(0f, maxLensOffset)
            if (lensProgress < 0.05f && abs(lastTargetX - rawX) > 12f) {
                lensPosX.snapTo(rawX)
            } else {
                lensPosX.animateTo(
                    targetValue = rawX,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
                )
            }
            lastTargetX = rawX
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(barBackdrop),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomDragSegment(
                icon = "sliders-horizontal",
                label = "设置",
                hovered = hovered == ShelfDropZone.SETTINGS,
                isDestructive = false,
                onBounds = { dragBridge.zoneBounds[ShelfDropZone.SETTINGS] = it },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            BottomDragSegment(
                icon = "trash-2",
                label = "删除",
                hovered = hovered == ShelfDropZone.DELETE,
                isDestructive = true,
                onBounds = { dragBridge.zoneBounds[ShelfDropZone.DELETE] = it },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        if (lensProgress > 0.01f) {
            val stretch = (1f + abs(lensPosX.velocity) * 0.00014f).coerceAtMost(1.08f)
            val scaleXVal = (0.94f + 0.08f * lensProgress) * stretch
            val scaleYVal = (0.94f + 0.10f * lensProgress) / (1f + (stretch - 1f) * 0.45f)
            val lensMod = if (glassOn) {
                Modifier.drawBackdrop(
                    backdrop = barBackdrop,
                    shape = { OchaCapsule },
                    effects = {
                        val p = lensProgress
                        lens(
                            refractionHeight = (10.dp.toPx() * p).coerceAtLeast(0.5f),
                            refractionAmount = (18.dp.toPx() * p).coerceAtLeast(0.5f),
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    },
                    highlight = { Highlight.Default.copy(alpha = lensProgress) },
                    shadow = { Shadow.Default.copy(alpha = lensProgress) },
                    innerShadow = { InnerShadow.Default.copy(alpha = lensProgress * 0.70f) },
                    onDrawSurface = { drawRect(lensTint) },
                )
            } else {
                Modifier.background(lensTint, OchaCapsule)
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(lensPosX.value.roundToInt(), 0) }
                    .width(segWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        alpha = lensProgress
                        scaleX = scaleXVal
                        scaleY = scaleYVal
                    }
                    .then(lensMod),
            )
        }
    }
}

@Composable
private fun RootDragGhostLayer(dragBridge: ShelfDragBridge) {
    val density = LocalDensity.current
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val liftAnim = remember { Animatable(0f) }
    val settleProgress = remember { Animatable(0f) }

    val activeDrag = dragBridge.draggingItem
    LaunchedEffect(activeDrag?.id) {
        if (activeDrag != null) {
            liftAnim.snapTo(0f)
            liftAnim.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 460f))
        }
    }

    val settling = dragBridge.settlingItem
    LaunchedEffect(dragBridge.settleToken) {
        if (dragBridge.settlingItem != null) {
            settleProgress.snapTo(0f)
            settleProgress.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 460f))
            dragBridge.settlingItem = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(45f)
            .onGloballyPositioned { rootOrigin = it.positionInRoot() },
    ) {
        if (activeDrag != null) {
            val targetScale = if (dragBridge.overTarget) 0.56f else (1f - 0.08f * liftAnim.value)
            val ghostScale by animateFloatAsState(
                targetScale,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                label = "rootGhostScale",
            )
            val ghostAlpha by animateFloatAsState(
                if (dragBridge.overTarget) 0.74f else 0.98f,
                animationSpec = spring(stiffness = 500f),
                label = "rootGhostAlpha",
            )
            val ghostElevation = (6f + 16f * liftAnim.value).dp
            val widthDp = with(density) { dragBridge.dragCardSize.width.toDp().coerceAtLeast(120.dp) }
            val ghostShape = OchaRoundedRectangle(20.dp)
            Box(
                Modifier
                    .offset {
                        val pos = dragBridge.dragRootPos - dragBridge.dragGrabOffset - rootOrigin
                        IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
                    }
                    .width(widthDp)
                    .graphicsLayer {
                        scaleX = ghostScale
                        scaleY = ghostScale
                        alpha = ghostAlpha
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .shadow(
                            ghostElevation,
                            ghostShape,
                            ambientColor = Color.Black.copy(alpha = 0.22f),
                            spotColor = Color.Black.copy(alpha = 0.22f),
                        )
                        .clip(ghostShape),
                ) {
                    CoverArtwork(activeDrag, Modifier.fillMaxSize(), cornerRadius = 20.dp)
                    if (dragBridge.showMergeBadge) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                                .background(Color.Black.copy(alpha = 0.62f), OchaCapsule)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            OchaText(
                                "放入分组",
                                style = OchaTheme.textStyles.labelSmall,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        } else if (settling != null) {
            val p = settleProgress.value.coerceIn(0f, 1f)
            val from = dragBridge.settleFromRoot - rootOrigin
            val to = dragBridge.settleToRoot - rootOrigin
            val x = from.x + (to.x - from.x) * p
            val y = from.y + (to.y - from.y) * p
            val scale = 0.92f + 0.08f * p
            val widthDp = with(density) { dragBridge.settleCardSize.width.toDp().coerceAtLeast(120.dp) }
            val ghostShape = OchaRoundedRectangle(20.dp)
            Box(
                Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .width(widthDp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .shadow(10.dp, ghostShape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f))
                        .clip(ghostShape),
                ) {
                    CoverArtwork(settling, Modifier.fillMaxSize(), cornerRadius = 20.dp)
                }
            }
        }
    }
}

@Composable
private fun BottomDragSegment(
    icon: String,
    label: String,
    hovered: Boolean,
    isDestructive: Boolean,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val fg by animateColorAsState(
        when {
            isDestructive -> cs.error
            hovered -> cs.primary
            else -> cs.onSurface
        },
        animationSpec = spring(stiffness = 500f),
        label = "dragSegFg",
    )
    val contentScale by animateFloatAsState(
        if (hovered) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "dragSegScale",
    )
    Row(
        modifier = modifier
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .graphicsLayer { scaleX = contentScale; scaleY = contentScale },
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OchaIcon(icon, tint = fg, size = 18.dp)
        OchaText(
            label,
            style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
        )
    }
}
