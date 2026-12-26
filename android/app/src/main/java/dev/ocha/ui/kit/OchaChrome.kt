package dev.ocha.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// ── Navigator & NavHost (iOS parallax slide push/pop, zero fade flash) ──

@Stable
class OchaNavigator(initialRoute: String) {
    private val stack = mutableStateListOf(initialRoute)
    var lastDirection by mutableIntStateOf(1)
        private set

    val current: String get() = stack.last()
    val canPop: Boolean get() = stack.size > 1

    fun push(route: String) {
        if (stack.lastOrNull() == route) return
        lastDirection = 1
        stack.add(route)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        lastDirection = -1
        stack.removeAt(stack.lastIndex)
        return true
    }
}

@Composable
fun rememberOchaNavigator(initialRoute: String): OchaNavigator =
    remember(initialRoute) { OchaNavigator(initialRoute) }

@Composable
fun OchaNavHost(
    navigator: OchaNavigator,
    modifier: Modifier = Modifier,
    content: @Composable (route: String) -> Unit,
) {
    BackHandler(enabled = navigator.canPop) { navigator.pop() }
    val slideSpec = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.94f, stiffness = 380f)
    AnimatedContent(
        targetState = navigator.current,
        transitionSpec = {
            if (navigator.lastDirection >= 0) {
                slideInHorizontally(slideSpec) { it }
                    .togetherWith(slideOutHorizontally(slideSpec) { -it / 4 })
                    .apply { targetContentZIndex = 2f }
            } else {
                slideInHorizontally(slideSpec) { -it / 4 }
                    .togetherWith(slideOutHorizontally(slideSpec) { it })
                    .apply { targetContentZIndex = 0f }
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "ochaNav",
    ) { route ->
        content(route)
    }
}

// ── Floating iOS 26 Liquid-Glass Tab Scaffold & 3-Layer Refractive Tab Bar ──

data class OchaTabItem(
    val label: String,
    val selectedIcon: @Composable (Color) -> Unit,
    val icon: @Composable (Color) -> Unit,
)

@Stable
class OchaTabScaffoldState(initialIndex: Int = 0) {
    var selectedIndex by mutableIntStateOf(initialIndex)
        internal set
    var pendingSelect by mutableIntStateOf(-1)
        internal set

    fun select(index: Int) {
        selectedIndex = index
        pendingSelect = index
    }
}

@Composable
fun rememberOchaTabScaffoldState(initialIndex: Int = 0): OchaTabScaffoldState =
    remember { OchaTabScaffoldState(initialIndex) }

val OCHA_TAB_BAR_HEIGHT: Dp = 64.dp

@Composable
fun OchaTabScaffold(
    items: List<OchaTabItem>,
    state: OchaTabScaffoldState,
    hideTabContent: Boolean = false,
    swipeBetweenTabs: Boolean = true,
    pageBackdrop: Backdrop? = LocalOchaBackdrop.current,
    content: @Composable (index: Int) -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = state.selectedIndex, pageCount = { items.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        state.selectedIndex = pagerState.currentPage
    }
    LaunchedEffect(state.pendingSelect) {
        val target = state.pendingSelect
        if (target in items.indices && target != pagerState.currentPage) {
            pagerState.animateScrollToPage(target)
        }
        state.pendingSelect = -1
    }

    val pagerBackdrop = rememberLayerBackdrop()
    // Combine root wallpaper/ambient backdrop + live pager content so the glass tab bar
    // ALWAYS refracts real colors & scrolled cards with ZERO transparent-black muddying!
    val combinedTabBackdrop = if (pageBackdrop != null) {
        rememberCombinedBackdrop(pageBackdrop, pagerBackdrop)
    } else {
        pagerBackdrop
    }

    val pagerIsDragged by pagerState.interactionSource.collectIsDraggedAsState()

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalOchaBottomInset provides (OCHA_TAB_BAR_HEIGHT + 28.dp)) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = swipeBetweenTabs && !hideTabContent,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(pagerBackdrop),
            ) { page ->
                content(page)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(30f)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            OchaLiquidTabBar(
                items = items,
                selectedIndex = state.selectedIndex,
                pagerScrollPosition = {
                    (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        .fastCoerceIn(0f, (items.size - 1).coerceAtLeast(0).toFloat())
                },
                isPagerDragged = { pagerIsDragged },
                hideTabContent = hideTabContent,
                backdrop = combinedTabBackdrop,
                onSelect = { idx ->
                    state.selectedIndex = idx
                    scope.launch {
                        pagerState.animateScrollToPage(
                            page = idx,
                            animationSpec = spring(dampingRatio = 0.90f, stiffness = 420f),
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun OchaLiquidTabBar(
    items: List<OchaTabItem>,
    selectedIndex: Int,
    pagerScrollPosition: () -> Float,
    isPagerDragged: () -> Boolean,
    hideTabContent: Boolean,
    backdrop: Backdrop,
    onSelect: (Int) -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val glassOn = OchaTheme.glass.glassEnabled
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()
    val tabsCount = items.size.coerceAtLeast(1)

    val containerColor = if (isDark) Color(0xFF14161D).copy(alpha = 0.42f) else Color(0xFFFAFAFA).copy(alpha = 0.44f)
    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val barWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val tabWidth = with(density) { (barWidthPx - 8f.dp.toPx()) / tabsCount }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, barWidthPx) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / barWidthPx).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val dampedDrag = remember(scope, tabsCount) {
            OchaDampedDragAnimation(
                animationScope = scope,
                initialValue = selectedIndex.toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 76f / 56f,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    animateToValue(targetIndex.toFloat())
                    onSelect(targetIndex)
                    scope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    val next = (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    updateValue(next)
                    scope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }

        // Only let HorizontalPager override indicator position while the user is actively dragging
        // the page with their finger — never fight programmatic tab-tap droplet animations!
        LaunchedEffect(dampedDrag) {
            snapshotFlow {
                if (isPagerDragged()) pagerScrollPosition() else Float.NaN
            }.collectLatest { pos ->
                if (!pos.isNaN() && dampedDrag.pressProgress < 0.05f) {
                    dampedDrag.snapValue(pos)
                }
            }
        }

        // Sync programmatic / settled page switches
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

        val tabRowContent: @Composable RowScope.(tinted: Boolean) -> Unit = { tinted ->
            val iconScale = if (tinted) lerp(1f, 1.18f, dampedDrag.pressProgress) else 1f
            items.forEachIndexed { idx, item ->
                val isSelected = idx == selectedIndex
                // When liquid glass is on, Layer 1 always renders crisp neutral outline icons while
                // Layer 2 (inside the sliding glass droplet) renders the filled accent-colored icon!
                val showFilled = tinted || (!glassOn && isSelected)
                val itemTint = if (showFilled) cs.primary else cs.onSurface.copy(alpha = if (isDark) 0.86f else 0.78f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                        .then(
                            if (!tinted && !hideTabContent) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    dampedDrag.animateToValue(idx.toFloat())
                                    onSelect(idx)
                                }
                            } else Modifier,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    if (showFilled) item.selectedIcon(itemTint) else item.icon(itemTint)
                    OchaText(
                        text = item.label,
                        style = OchaTheme.textStyles.labelSmall.copy(
                            fontWeight = if (showFilled) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = itemTint,
                        maxLines = 1,
                    )
                }
            }
        }

        // 1. Visible Liquid-Glass Shell (crystal-clear vibrancy + 8dp blur + 24dp edge lens)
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
                    shadow = {
                        Shadow(
                            radius = 20.dp,
                            color = Color.Black.copy(alpha = if (isDark) 0.28f else 0.08f),
                        )
                    },
                    layerBlock = {
                        val p = dampedDrag.pressProgress
                        val s = lerp(1f, 1f + 14f.dp.toPx() / size.width.coerceAtLeast(1f), p)
                        scaleX = s
                        scaleY = s
                    },
                    onDrawSurface = { drawRect(containerColor) },
                )
                .then(interactiveHighlight.modifier)
        } else {
            Modifier
                .clip(OchaCapsule)
                .background(if (isDark) Color(0xEB1B1D26) else Color(0xF2FFFFFF), OchaCapsule)
                .border(0.75.dp, cs.outlineVariant, OchaCapsule)
        }

        Row(
            modifier = shellMod
                .height(OCHA_TAB_BAR_HEIGHT)
                .fillMaxWidth()
                .padding(4.dp)
                .alpha(if (hideTabContent) 0f else 1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabRowContent(false)
        }

        // 2. Hidden Accent-Tinted Magnified Layer recorded into tabsBackdrop —
        //    so wherever the glass droplet slides, it optically refracts & reveals magnified accent icons!
        //    The subtle resting pill tint sits BEHIND tabRowContent(true) so active icons & labels remain 100% razor-sharp!
        if (glassOn && !hideTabContent) {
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
                                drawRect(
                                    color = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.065f),
                                    alpha = restAlpha,
                                )
                            }
                        },
                    )
                    .then(interactiveHighlight.modifier)
                    .height(56.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(cs.primary)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabRowContent(true)
            }
        }

        // 3. Sliding Optical Droplet Indicator (jelly velocity squash/stretch + chromatic lens refraction)
        if (!hideTabContent) {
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
                    shadow = {
                        Shadow(
                            radius = 12.dp,
                            color = Color.Black.copy(alpha = (if (isDark) 0.30f else 0.12f) * dampedDrag.pressProgress),
                        )
                    },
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
                        if (p > 0.005f) {
                            drawRect(Color.White.copy(alpha = (if (isDark) 0.04f else 0.06f) * p))
                        }
                    },
                )
            } else {
                Modifier.background(
                    if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.07f),
                    OchaCapsule,
                )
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
                    .height(56.dp)
                    .fillMaxWidth(1f / tabsCount),
            )
        }
    }
}

// ── Top Bar Liquid-Glass Scaffolds & Interactive Glass Capsules ──

@Composable
fun OchaLargeTitleScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    scrollState: ScrollState = rememberScrollState(),
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    searchBar: (@Composable () -> Unit)? = null,
    contentSpacing: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    OchaTitleScaffoldCore(
        title = title,
        largeTitle = true,
        subtitle = subtitle,
        scrollState = scrollState,
        navigationIcon = navigationIcon,
        actions = actions,
        searchBar = searchBar,
        contentSpacing = contentSpacing,
        modifier = modifier,
        content = content,
    )
}

@Composable
fun OchaCompactTitleScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    scrollState: ScrollState = rememberScrollState(),
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    searchBar: (@Composable () -> Unit)? = null,
    contentSpacing: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    OchaTitleScaffoldCore(
        title = title,
        largeTitle = false,
        subtitle = subtitle,
        scrollState = scrollState,
        navigationIcon = navigationIcon,
        actions = actions,
        searchBar = searchBar,
        contentSpacing = contentSpacing,
        modifier = modifier,
        content = content,
    )
}

@Composable
private fun OchaTitleScaffoldCore(
    title: String,
    largeTitle: Boolean,
    subtitle: String?,
    scrollState: ScrollState,
    navigationIcon: (@Composable () -> Unit)?,
    actions: (@Composable RowScope.() -> Unit)?,
    searchBar: (@Composable () -> Unit)?,
    contentSpacing: Dp,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val glass = OchaTheme.glass
    val bottomInset = LocalOchaBottomInset.current
    val parentBackdrop = LocalOchaBackdrop.current
    val bodyBackdrop = rememberLayerBackdrop()
    val combinedTopBackdrop = if (parentBackdrop != null) {
        rememberCombinedBackdrop(parentBackdrop, bodyBackdrop)
    } else {
        bodyBackdrop
    }

    val scrolledRatio = (scrollState.value / 96f).coerceIn(0f, 1f)
    val compactTitleAlpha = if (largeTitle) ((scrolledRatio - 0.55f) / 0.45f).coerceIn(0f, 1f) else 1f
    val inlineLargeHeader = largeTitle && navigationIcon == null
    val topBarHeight = 56.dp

    Box(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(bodyBackdrop)
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(
                    top = if (inlineLargeHeader) 8.dp else (topBarHeight + 8.dp),
                    start = 18.dp,
                    end = 18.dp,
                    bottom = if (bottomInset > 0.dp) bottomInset + 16.dp else 32.dp,
                )
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
        ) {
            if (largeTitle) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 2.dp,
                            end = if (inlineLargeHeader && actions != null) 96.dp else 2.dp,
                            top = if (inlineLargeHeader) 4.dp else 0.dp,
                        )
                        .alpha((1f - scrolledRatio * 1.15f).coerceIn(0f, 1f)),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    OchaText(
                        text = title,
                        style = OchaTheme.textStyles.displaySmall,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrEmpty()) {
                        OchaText(
                            text = subtitle,
                            style = OchaTheme.textStyles.footnote,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (searchBar != null) searchBar()
            content()
        }

        // Top scroll-edge scrim/blur covering status bar + top bar cleanly so scrolled content never collides with clock or title
        val edgeAlpha = if (largeTitle) scrolledRatio else scrolledRatio.coerceAtLeast(0f)
        if (edgeAlpha > 0.02f) {
            val edgeColor = cs.background
            val topMask = if (glass.blurEnabled && glass.glassEnabled) {
                Modifier.drawBackdrop(
                    backdrop = combinedTopBackdrop,
                    shape = { androidx.compose.ui.graphics.RectangleShape },
                    effects = {
                        blur((14f.dp.toPx() * edgeAlpha).coerceAtLeast(0.5f))
                    },
                    highlight = { null },
                    shadow = { null },
                    innerShadow = { null },
                    onDrawSurface = {
                        drawRect(
                            Brush.verticalGradient(
                                0.0f to edgeColor.copy(alpha = edgeAlpha * (if (glass.hasWallpaper) 0.78f else 0.96f)),
                                0.72f to edgeColor.copy(alpha = edgeAlpha * (if (glass.hasWallpaper) 0.56f else 0.86f)),
                                1.0f to Color.Transparent,
                            ),
                        )
                    },
                )
            } else {
                Modifier.background(
                    Brush.verticalGradient(
                        0.0f to edgeColor.copy(alpha = edgeAlpha * (if (glass.hasWallpaper) 0.82f else 0.98f)),
                        0.75f to edgeColor.copy(alpha = edgeAlpha * (if (glass.hasWallpaper) 0.60f else 0.88f)),
                        1.0f to Color.Transparent,
                    ),
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .then(topMask)
                    .statusBarsPadding()
                    .height(topBarHeight + 18.dp),
            )
        }

        CompositionLocalProvider(LocalOchaBackdrop provides combinedTopBackdrop) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(topBarHeight)
                    .padding(horizontal = 18.dp),
            ) {
                if (navigationIcon != null) {
                    Box(Modifier.align(Alignment.CenterStart)) { navigationIcon() }
                }
                if (compactTitleAlpha > 0.01f) {
                    OchaText(
                        text = title,
                        style = OchaTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface.copy(alpha = compactTitleAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 72.dp),
                    )
                }
                if (actions != null) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        content = actions,
                    )
                }
            }
        }
    }
}

@Composable
fun OchaBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { OchaInteractiveHighlight(scope) }
    Box(
        modifier = modifier
            .size(42.dp)
            .ochaLiquidGlass(
                shape = CircleShape,
                blurRadius = 3.dp,
                refractionHeight = 12.dp,
                refractionAmount = 22.dp,
                interactiveHighlight = hl,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        OchaIcon("chevron-left", tint = cs.onSurface, size = 20.dp, contentDescription = "返回")
    }
}

@Composable
fun OchaBarButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = OchaTheme.colorScheme
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { OchaInteractiveHighlight(scope) }
    Box(
        modifier = modifier
            .height(42.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .ochaLiquidGlass(
                shape = OchaCapsule,
                blurRadius = 3.dp,
                refractionHeight = 12.dp,
                refractionAmount = 22.dp,
                interactiveHighlight = if (enabled) hl else null,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            text = text,
            style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.Medium),
            color = cs.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
fun OchaBarIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { OchaInteractiveHighlight(scope) }
    Box(
        modifier = modifier
            .size(42.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .ochaLiquidGlass(
                shape = CircleShape,
                blurRadius = 3.dp,
                refractionHeight = 12.dp,
                refractionAmount = 22.dp,
                interactiveHighlight = if (enabled) hl else null,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun OchaBarGroup(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hl = remember(scope) { OchaInteractiveHighlight(scope) }
    Row(
        modifier = modifier
            .height(42.dp)
            .ochaLiquidGlass(
                shape = OchaCapsule,
                blurRadius = 3.dp,
                refractionHeight = 12.dp,
                refractionAmount = 22.dp,
                interactiveHighlight = hl,
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

@Composable
fun OchaBarGroupItem(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 36.dp)
            .ochaPressScale(interaction, pressedScale = 0.88f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun OchaBarGroupDropdownItem(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<OchaMenuItem>,
    onItemClick: (Int) -> Unit,
    content: @Composable () -> Unit,
) {
    var anchorBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Box(
        Modifier.onGloballyPositioned { anchorBounds = it.boundsInRoot() },
    ) {
        OchaBarGroupItem(onClick = { onExpandedChange(!expanded) }, content = content)
        OchaDropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            items = items,
            onItemClick = onItemClick,
            anchorBounds = anchorBounds,
        )
    }
}
