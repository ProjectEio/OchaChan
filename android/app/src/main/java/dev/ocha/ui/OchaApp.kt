package dev.ocha.ui

import android.app.Activity
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import dev.ocha.core.ContainerProfile
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaStore
import dev.ocha.ui.screens.ControlsEditorScreen
import dev.ocha.ui.theme.OchaWallpaperLayer
import dev.ocha.ui.theme.ochaScaffoldBackground
import dev.ocha.ui.screens.BackgroundSettingsScreen
import dev.ocha.ui.screens.ContainerSettingsScreen
import dev.ocha.ui.screens.ContainerStorageScreen
import dev.ocha.ui.screens.CoverSettingsScreen
import dev.ocha.ui.screens.ImporterSheet
import dev.ocha.ui.screens.LibraryScreen
import dev.ocha.ui.screens.ShelfDragBridge
import dev.ocha.ui.screens.ShelfDropZone
import dev.ocha.ui.screens.PluginSettingsScreen
import dev.ocha.ui.screens.PluginsScreen
import dev.ocha.ui.screens.RuntimeScreen
import dev.ocha.ui.screens.SettingsScreen
import dev.ocha.ui.screens.WorkshopScreen
import dev.ocha.ui.screens.AppUpdateDialog
import dev.ocha.ui.theme.OchaIosTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState
import ui.feice.mochi.shape.MochiCapsule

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
    val toast = rememberMochiToastState()
    val nav = rememberMochiNavigator("home")
    val tabState = rememberMochiTabScaffoldState()
    val importerSheet = rememberMochiSheetState()
    var showUpdateDialog by remember { mutableStateOf(false) }
    var activeRuntime by remember { mutableStateOf<OchaContainer?>(null) }
    var activeControlsEditor by remember { mutableStateOf<Pair<ContainerProfile, (ContainerProfile) -> Unit>?>(null) }
    val dragBridge = remember { ShelfDragBridge() }

    LaunchedEffect(Unit) {
        store.startup()
        launch {
            runCatching { store.installBuiltinPluginsIfNeeded() }
        }
        launch {
            runCatching {
                store.checkUpdates()
                if (store.updates.available) showUpdateDialog = true
            }
        }
    }

    val tabs = remember {
        persistentListOf(
            MochiTabItem(
                label = "容器",
                selectedIcon = { tint -> MochiLucideIcon("layout-grid", tint = tint, style = MochiIconStyle.Filled) },
            ) { tint -> MochiLucideIcon("layout-grid", tint = tint) },
            MochiTabItem(
                label = "插件",
                selectedIcon = { tint -> MochiLucideIcon("puzzle", tint = tint, style = MochiIconStyle.Filled) },
            ) { tint -> MochiLucideIcon("puzzle", tint = tint) },
            MochiTabItem(
                label = "工坊",
                selectedIcon = { tint -> MochiLucideIcon("store", tint = tint, style = MochiIconStyle.Filled) },
            ) { tint -> MochiLucideIcon("store", tint = tint) },
            MochiTabItem(
                label = "设置",
                selectedIcon = { tint -> MochiLucideIcon("settings", tint = tint, style = MochiIconStyle.Filled) },
            ) { tint -> MochiLucideIcon("settings", tint = tint) },
        )
    }

    fun openRuntime(item: OchaContainer) {
        store.markOpened(item)
        activeRuntime = item
    }

    OchaIosTheme(store = store) {
        val isDark = ui.feice.mochi.theme.MochiTheme.colorScheme.isDark
        val hasWallpaper = store.backgroundPath != null && store.backgroundType != null
        val scaffoldBg = ochaScaffoldBackground()
        val normalTabColors = ui.feice.mochi.basic.MochiTabBarDefaults.colors()
        val dragTabColors = ui.feice.mochi.basic.MochiTabBarDefaults.colors(
            indicator = Color.Transparent,
            selectedContent = Color.Transparent,
            content = Color.Transparent,
        )
        Box(Modifier.fillMaxSize().background(ui.feice.mochi.theme.MochiTheme.colorScheme.background)) {
            // Only keep a single root video player behind MochiNavHost; image wallpapers render
            // cleanly per-route from the 0ms pre-blurred cache so push/pop transitions never flash gray.
            if (store.backgroundType == dev.ocha.core.OchaBackgroundType.VIDEO && store.backgroundPath != null) {
                OchaWallpaperLayer(
                    backgroundPath = store.backgroundPath,
                    backgroundType = store.backgroundType,
                    opacity = store.backgroundOpacity,
                    blurDp = store.backgroundBlur,
                    accent = store.accent.primary,
                    isDark = isDark,
                )
            }
            MochiNavHost(nav) { route ->
                when {
                    route == "home" -> OchaSubPageSurface(store, isDark, isSubPage = false) {
                        val isShelfDragging = dragBridge.isDragging && tabState.selectedIndex == 0
                        val curMaterials = ui.feice.mochi.theme.MochiTheme.materials
                        val scopedMaterials = remember(curMaterials, isShelfDragging, hasWallpaper) {
                            if (isShelfDragging && !hasWallpaper) {
                                curMaterials.copy(bar = curMaterials.bar?.copy(adaptive = false))
                            } else {
                                curMaterials
                            }
                        }
                        ui.feice.mochi.theme.MochiMaterialsScope(scopedMaterials) {
                            MochiTabScaffold(
                                items = tabs,
                                state = tabState,
                                colors = if (isShelfDragging) dragTabColors else normalTabColors,
                                background = scaffoldBg,
                                collapseOnScroll = true,
                                swipeBetweenTabs = true,
                            ) { index ->
                                when (index) {
                                    0 -> LibraryScreen(
                                        store = store,
                                        pickers = pickers,
                                        toast = toast,
                                        dragBridge = dragBridge,
                                        onImport = { importerSheet.show() },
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
                                        onOpenBackground = { nav.push("settings/background") },
                                        onOpenCover = { nav.push("settings/cover") },
                                        onShowUpdate = { showUpdateDialog = true },
                                    )
                                }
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
                                    onEditControls = { profile, onSaved ->
                                        activeControlsEditor = profile to onSaved
                                    },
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

            // Morphed bottom navigation bar during shelf drag — replaces tabs in-place with 设置 / (移出) / 删除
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

            // Full-screen runtime sits above MochiNavHost so exiting a landscape game
            // never plays a squished horizontal slide animation during rotation.
            activeRuntime?.let { item ->
                RuntimeScreen(
                    store = store,
                    container = item,
                    toast = toast,
                    onExit = { activeRuntime = null },
                )
            }

            activeControlsEditor?.let { (profile, onSaved) ->
                ControlsEditorScreen(
                    store = store,
                    initialProfile = profile,
                    onDone = { updated ->
                        onSaved(updated)
                        activeControlsEditor = null
                    },
                    onCancel = { activeControlsEditor = null },
                )
            }

            ImporterSheet(
                state = importerSheet,
                store = store,
                pickers = pickers,
                toast = toast,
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

            MochiToastHost(toast)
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
    Box(Modifier.fillMaxSize()) {
        val bgPath = store.backgroundPath
        val bgType = store.backgroundType
        if (bgPath != null && bgType != null) {
            if (bgType == dev.ocha.core.OchaBackgroundType.IMAGE || isSubPage) {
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
            dev.ocha.ui.theme.OchaAmbientCanvas(accent = store.accent.primary, isDark = isDark)
        }
        content()
    }
}

@Composable
private fun BottomDragActionBar(dragBridge: ShelfDragBridge) {
    val cs = ui.feice.mochi.theme.MochiTheme.colorScheme
    val isDark = cs.isDark
    val glassOn = ui.feice.mochi.theme.MochiTheme.materials.anyGlass
    val barHeight = ui.feice.mochi.basic.MochiTabBarDefaults.behavior().height
    val hovered = dragBridge.hoveredZone
    val lensActive = hovered == ShelfDropZone.SETTINGS || hovered == ShelfDropZone.DELETE

    // Real optical backdrop capturing the 设置 / 删除 bar so the sliding lens genuinely refracts & magnifies them!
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

        // 1:1 finger-following spring tracking inside the bar bounds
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

        // 1. Labels layer recorded into barBackdrop so the lens ON TOP genuinely refracts & magnifies them!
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

        // 2. Real optical liquid-glass magnifying lens floating ON TOP of 设置 / 删除 (matching MochiGlassTabBar!)
        if (lensProgress > 0.01f) {
            val stretch = (1f + abs(lensPosX.velocity) * 0.00016f).coerceAtMost(1.10f)
            val scaleXVal = (0.90f + 0.18f * lensProgress) * stretch
            val scaleYVal = (0.90f + 0.22f * lensProgress) / (1f + (stretch - 1f) * 0.45f)
            val lensMod = if (glassOn) {
                Modifier.drawBackdrop(
                    backdrop = barBackdrop,
                    shape = { MochiCapsule },
                    effects = {
                        val p = lensProgress
                        lens(
                            refractionHeight = (12.dp.toPx() * p).coerceAtLeast(0.5f),
                            refractionAmount = (24.dp.toPx() * p).coerceAtLeast(0.5f),
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    },
                    highlight = { Highlight.Default.copy(alpha = lensProgress) },
                    shadow = { Shadow.Default.copy(alpha = lensProgress) },
                    innerShadow = { InnerShadow.Default.copy(alpha = lensProgress * 0.75f) },
                    onDrawSurface = { drawRect(lensTint) },
                )
            } else {
                Modifier.background(lensTint, MochiCapsule)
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
private fun BottomDragSegment(
    icon: String,
    label: String,
    hovered: Boolean,
    isDestructive: Boolean,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = ui.feice.mochi.theme.MochiTheme.colorScheme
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
        MochiLucideIcon(icon, tint = fg, size = 18.dp, optical = false)
        ui.feice.mochi.basic.Text(
            label,
            style = ui.feice.mochi.theme.MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
        )
    }
}
