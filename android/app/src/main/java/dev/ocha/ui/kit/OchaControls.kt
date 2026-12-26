package dev.ocha.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

@Composable
fun OchaText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = OchaTheme.textStyles.body,
    color: Color = OchaTheme.colorScheme.onSurface,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
) {
    val merged = if (textAlign != null) style.copy(color = color, textAlign = textAlign) else style.copy(color = color)
    BasicText(
        text = text,
        modifier = modifier,
        style = merged,
        maxLines = maxLines,
        overflow = overflow,
    )
}

enum class OchaButtonStyle { Filled, Tonal, Text }

@Composable
fun OchaButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: OchaButtonStyle = OchaButtonStyle.Filled,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    cornerRadius: Dp = 14.dp,
    minHeight: Dp = 44.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val inGlass = LocalInGlassOverlay.current
    val interaction = remember { MutableInteractionSource() }
    val bg = when {
        containerColor != Color.Unspecified -> containerColor
        style == OchaButtonStyle.Filled -> cs.primary
        style == OchaButtonStyle.Tonal && inGlass ->
            if (cs.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.055f)
        style == OchaButtonStyle.Tonal -> cs.surfaceContainerHigh
        else -> Color.Transparent
    }
    val shape = OchaRoundedRectangle(cornerRadius)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .ochaPressScale(interaction, pressedScale = 0.96f, enabled = enabled)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(bg, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun OchaIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: OchaButtonStyle = OchaButtonStyle.Text,
    size: Dp = 36.dp,
    content: @Composable () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val inGlass = LocalInGlassOverlay.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val restingBg = when (style) {
        OchaButtonStyle.Filled -> cs.primary
        OchaButtonStyle.Tonal ->
            if (inGlass) {
                if (cs.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.055f)
            } else {
                cs.surfaceContainerHigh
            }
        OchaButtonStyle.Text -> Color.Transparent
    }
    val bg by animateColorAsState(
        targetValue = if (pressed && enabled && style == OchaButtonStyle.Text) {
            if (cs.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
        } else {
            restingBg
        },
        animationSpec = tween(if (pressed) 40 else 150),
        label = "iconBtnBg",
    )
    Box(
        modifier = modifier
            .size(size)
            .ochaPressScale(interaction, pressedScale = 0.90f, enabled = enabled)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .clickable(
                interactionSource = interaction,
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
fun OchaChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = OchaTheme.colorScheme
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = when {
            selected -> cs.primary.copy(alpha = if (cs.isDark) 0.28f else 0.13f)
            hasWallpaper && cs.isDark -> Color(0xFF1A1C24).copy(alpha = 0.56f)
            hasWallpaper -> Color.White.copy(alpha = 0.56f)
            else -> cs.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.onSurfaceVariant,
        label = "chipFg",
    )
    Box(
        modifier = modifier
            .height(34.dp)
            .ochaPressScale(interaction, pressedScale = 0.94f, enabled = enabled)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(OchaCapsule)
            .background(bg, OchaCapsule)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            text = label,
            style = OchaTheme.textStyles.footnote.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = fg,
            maxLines = 1,
        )
    }
}

/**
 * Borderless modern frosted segmented control with spring-sliding elevated thumb.
 */
@Composable
fun OchaSegmentedControl(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    items: List<String>,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val thumbFrac by animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 460f),
        label = "segFrac",
    )
    val trackBg = when {
        isDark && hasWallpaper -> Color(0xFF171922).copy(alpha = 0.52f)
        isDark -> Color(0xFF1C1E26)
        hasWallpaper -> Color.White.copy(alpha = 0.48f)
        else -> Color(0xFFE7E8ED)
    }
    val thumbBg = when {
        isDark -> Color(0xFF323542)
        else -> Color.White.copy(alpha = 0.96f)
    }
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .height(38.dp)
            .clip(OchaCapsule)
            .background(trackBg, OchaCapsule)
            .padding(3.dp),
    ) {
        val segW = maxWidth / items.size
        val segWPx = with(density) { segW.toPx() }
        Box(
            Modifier
                .offset { IntOffset((thumbFrac * segWPx).roundToInt(), 0) }
                .width(segW)
                .fillMaxHeight()
                .shadow(
                    elevation = if (isDark) 0.dp else 3.dp,
                    shape = OchaCapsule,
                    ambientColor = Color.Black.copy(0.08f),
                    spotColor = Color.Black.copy(0.08f),
                )
                .background(thumbBg, OchaCapsule),
        )
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { idx, label ->
                val active = idx == safeIndex
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .ochaPressScale(interaction, pressedScale = 0.95f)
                        .clip(OchaCapsule)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                        ) { onSelect(idx) },
                    contentAlignment = Alignment.Center,
                ) {
                    OchaText(
                        text = label,
                        style = OchaTheme.textStyles.footnote.copy(
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (active) cs.onSurface else cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun OchaSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val bg = when {
        isDark && hasWallpaper -> Color(0xFF171922).copy(alpha = 0.56f)
        isDark -> Color(0xFF1C1E26)
        hasWallpaper -> Color.White.copy(alpha = 0.58f)
        else -> Color(0xFFE9EAEF)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(OchaCapsule)
            .background(bg, OchaCapsule)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OchaIcon("search", tint = cs.onSurfaceVariant, size = 16.dp)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                OchaText(placeholder, style = OchaTheme.textStyles.subhead, color = cs.onSurfaceVariant, maxLines = 1)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = OchaTheme.textStyles.subhead.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(cs.onSurfaceVariant.copy(alpha = 0.16f), CircleShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        onQueryChange("")
                    },
                contentAlignment = Alignment.Center,
            ) {
                OchaIcon("x", tint = cs.onSurfaceVariant, size = 12.dp)
            }
        }
    }
}

@Composable
fun OchaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val cs = OchaTheme.colorScheme
    val inGlass = LocalInGlassOverlay.current
    val shape = OchaRoundedRectangle(14.dp)
    val bg = when {
        inGlass && cs.isDark -> Color.White.copy(alpha = 0.09f)
        inGlass -> Color.Black.copy(alpha = 0.055f)
        else -> cs.surfaceContainerHigh
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(bg, shape)
                .then(
                    if (error != null) Modifier.border(1.dp, cs.error, shape) else Modifier,
                )
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (leading != null) leading()
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    OchaText(placeholder, style = OchaTheme.textStyles.body, color = cs.onSurfaceVariant, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    visualTransformation = visualTransformation,
                    textStyle = OchaTheme.textStyles.body.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) trailing()
        }
        if (!error.isNullOrEmpty()) {
            OchaText(error, style = OchaTheme.textStyles.labelSmall, color = cs.error, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
fun OchaProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(OchaCapsule)
            .background(cs.surfaceContainerHigh, OchaCapsule),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped.coerceAtLeast(0.02f))
                .background(cs.primary, OchaCapsule),
        )
    }
}

@Composable
fun OchaActivityIndicator(
    modifier: Modifier = Modifier,
    color: Color = OchaTheme.colorScheme.primary,
    size: Dp = 20.dp,
) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "spinnerAngle",
    )
    Canvas(modifier.size(size)) {
        val sw = 2.2.dp.toPx()
        drawArc(
            color = color.copy(alpha = 0.2f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 100f,
            useCenter = false,
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
    }
}

sealed interface OchaDownloadState {
    data object Idle : OchaDownloadState
    data object Waiting : OchaDownloadState
    data class Loading(val progress: Float) : OchaDownloadState
    data object Done : OchaDownloadState
}

@Composable
fun OchaDownloadButton(
    state: OchaDownloadState,
    label: String,
    doneLabel: String = "已安装",
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    when (state) {
        OchaDownloadState.Waiting -> OchaActivityIndicator(size = 20.dp)
        is OchaDownloadState.Loading -> {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 2.4.dp.toPx()
                    drawArc(cs.surfaceContainerHigh, 0f, 360f, false, style = Stroke(sw, cap = StrokeCap.Round))
                    drawArc(cs.primary, -90f, 360f * state.progress.coerceIn(0f, 1f), false, style = Stroke(sw, cap = StrokeCap.Round))
                }
            }
        }
        OchaDownloadState.Done -> {
            Box(
                Modifier
                    .height(30.dp)
                    .clip(OchaCapsule)
                    .background(cs.surfaceContainerHigh, OchaCapsule)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                OchaText(doneLabel, style = OchaTheme.textStyles.footnote, color = cs.onSurfaceVariant)
            }
        }
        OchaDownloadState.Idle -> {
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .height(32.dp)
                    .ochaPressScale(interaction, pressedScale = 0.93f, enabled = enabled)
                    .alpha(if (enabled) 1f else 0.45f)
                    .clip(OchaCapsule)
                    .background(cs.primary.copy(alpha = if (cs.isDark) 0.25f else 0.13f), OchaCapsule)
                    .border(0.6.dp, cs.primary.copy(alpha = 0.26f), OchaCapsule)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                OchaText(label, style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold), color = cs.primary)
            }
        }
    }
}

/**
 * Authentic iOS 26 liquid-glass toggle switch (54x28dp) using OchaDampedDragAnimation
 * and dual-backdrop refraction (magnifying the track + background through a crystal droplet).
 */
@Composable
fun OchaSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val glassOn = OchaTheme.glass.glassEnabled
    val pageBackdrop = LocalOchaBackdrop.current
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()
    val latestChecked by rememberUpdatedState(checked)
    val latestOnChange by rememberUpdatedState(onCheckedChange)

    val trackOff = when {
        isDark && hasWallpaper -> Color.White.copy(alpha = 0.20f)
        isDark -> Color(0xFF343642)
        hasWallpaper -> Color(0xFF1E2230).copy(alpha = 0.16f)
        else -> Color(0xFF787880).copy(alpha = 0.20f)
    }

    val trackW = 54.dp
    val trackH = 30.dp
    val thumbW = 30.dp
    val thumbH = 24.dp
    val padDp = 3.dp
    val dragWidthPx = with(density) { (trackW - thumbW - padDp * 2).toPx() }.coerceAtLeast(1f)

    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    val dampedDrag = remember(scope, dragWidthPx, isLtr) {
        OchaDampedDragAnimation(
            animationScope = scope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.42f,
            onDragStarted = { didDrag = false },
            onDragStopped = {
                if (!enabled) return@OchaDampedDragAnimation
                val next = if (didDrag) targetValue >= 0.5f else !latestChecked
                fraction = if (next) 1f else 0f
                didDrag = false
                animateToValue(fraction)
                if (next != latestChecked) latestOnChange(next)
            },
            onDrag = { _, dragAmount ->
                if (!enabled) return@OchaDampedDragAnimation
                if (!didDrag && abs(dragAmount.x) > 3f) didDrag = true
                if (didDrag) {
                    val delta = dragAmount.x / dragWidthPx
                    fraction = (if (isLtr) fraction + delta else fraction - delta).fastCoerceIn(0f, 1f)
                    updateValue(fraction)
                }
            },
        )
    }

    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        if (abs(dampedDrag.targetValue - target) > 0.01f) {
            fraction = target
            dampedDrag.animateToValue(target)
        }
    }

    val trackBackdrop = rememberLayerBackdrop()
    val scaledTrackBackdrop = rememberBackdrop(trackBackdrop) { drawBackdrop ->
        val p = dampedDrag.pressProgress
        val sx = lerp(2f / 3f, 0.78f, p)
        val sy = lerp(0f, 0.78f, p)
        scale(sx, sy) { drawBackdrop() }
    }
    val combinedThumbBackdrop = if (pageBackdrop != null) {
        rememberCombinedBackdrop(pageBackdrop, scaledTrackBackdrop)
    } else {
        scaledTrackBackdrop
    }

    Box(
        modifier = modifier
            .size(width = trackW, height = trackH)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
            ) {
                val next = !latestChecked
                fraction = if (next) 1f else 0f
                dampedDrag.animateToValue(fraction)
                latestOnChange(next)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(trackBackdrop)
                .clip(OchaCapsule)
                .drawBehind {
                    drawRect(lerp(trackOff, cs.primary, dampedDrag.value.fastCoerceIn(0f, 1f)))
                },
        )

        val thumbMod = if (glassOn) {
            Modifier.drawBackdrop(
                backdrop = combinedThumbBackdrop,
                shape = { OchaCapsule },
                effects = {
                    val p = dampedDrag.pressProgress
                    if (1f - p > 0.01f) blur(6f.dp.toPx() * (1f - p))
                    if (p > 0.01f) {
                        lens(
                            refractionHeight = 5f.dp.toPx() * p,
                            refractionAmount = 10f.dp.toPx() * p,
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    }
                },
                highlight = {
                    val p = dampedDrag.pressProgress
                    Highlight.Ambient.copy(
                        width = Highlight.Ambient.width / 1.5f,
                        blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                        alpha = p,
                    )
                },
                shadow = {
                    Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.08f))
                },
                innerShadow = {
                    val p = dampedDrag.pressProgress
                    InnerShadow(radius = 4.dp * p, alpha = p)
                },
                layerBlock = {
                    scaleX = dampedDrag.scaleX
                    scaleY = dampedDrag.scaleY
                    val v = dampedDrag.velocity / 50f
                    scaleX /= 1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                    scaleY *= 1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                },
                onDrawSurface = {
                    drawRect(Color.White.copy(alpha = (1f - dampedDrag.pressProgress).fastCoerceIn(0f, 1f)))
                },
            )
        } else {
            Modifier
                .shadow(2.5.dp, OchaCapsule, ambientColor = Color.Black.copy(0.16f), spotColor = Color.Black.copy(0.16f))
                .clip(OchaCapsule)
                .background(Color.White, OchaCapsule)
        }

        Box(
            Modifier
                .graphicsLayer {
                    val padPx = padDp.toPx()
                    val v = dampedDrag.value.fastCoerceIn(0f, 1f)
                    translationX = if (isLtr) lerp(padPx, padPx + dragWidthPx, v)
                    else lerp(-padPx, -(padPx + dragWidthPx), v)
                }
                .then(if (enabled) dampedDrag.modifier else Modifier)
                .then(thumbMod)
                .size(width = thumbW, height = thumbH),
        )
    }
}

/**
 * Authentic iOS 26 liquid-glass slider whose thumb inflates into a crystal-clear optical
 * magnifying droplet (OchaDampedDragAnimation + dual-backdrop chromatic refraction).
 */
@Composable
fun OchaGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val glassOn = OchaTheme.glass.glassEnabled
    val pageBackdrop = LocalOchaBackdrop.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestRange by rememberUpdatedState(valueRange)

    val inactiveTrack = when {
        isDark && hasWallpaper -> Color.White.copy(alpha = 0.20f)
        isDark -> Color(0xFF343642)
        hasWallpaper -> Color(0xFF1F2230).copy(alpha = 0.16f)
        else -> Color(0xFF787880).copy(alpha = 0.20f)
    }
    val trackBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = constraints.maxWidth.coerceAtLeast(1)
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
        var didDrag by remember { mutableStateOf(false) }

        val dampedDrag = remember(scope, valueRange, trackWidth, isLtr) {
            OchaDampedDragAnimation(
                animationScope = scope,
                initialValue = value.coerceIn(valueRange),
                valueRange = valueRange,
                visibilityThreshold = span * 0.001f,
                initialScale = 1f,
                pressedScale = 1.48f,
                onDragStarted = { didDrag = false },
                onDragStopped = {
                    if (didDrag && enabled) latestOnChange(targetValue)
                },
                onDrag = { _, dragAmount ->
                    if (!enabled) return@OchaDampedDragAnimation
                    if (!didDrag && abs(dragAmount.x) > 1f) didDrag = true
                    val r = latestRange
                    val delta = (r.endInclusive - r.start) * (dragAmount.x / trackWidth.toFloat())
                    val next = (if (isLtr) targetValue + delta else targetValue - delta).coerceIn(r)
                    updateValue(next)
                    latestOnChange(next)
                },
            )
        }

        LaunchedEffect(value) {
            val clamped = value.coerceIn(valueRange)
            if (abs(dampedDrag.targetValue - clamped) > span * 0.002f) {
                dampedDrag.updateValue(clamped)
            }
        }

        val scaledTrackBackdrop = rememberBackdrop(trackBackdrop) { drawBackdrop ->
            val p = dampedDrag.pressProgress
            val sx = lerp(2f / 3f, 1f, p)
            val sy = lerp(0f, 1f, p)
            scale(sx, sy) { drawBackdrop() }
        }
        val combinedThumbBackdrop = if (pageBackdrop != null) {
            rememberCombinedBackdrop(pageBackdrop, scaledTrackBackdrop)
        } else {
            scaledTrackBackdrop
        }

        // Track layer
        Box(
            Modifier
                .fillMaxWidth()
                .layerBackdrop(trackBackdrop),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(OchaCapsule)
                    .background(inactiveTrack, OchaCapsule)
                    .pointerInput(enabled, trackWidth, isLtr) {
                        if (!enabled) return@pointerInput
                        detectTapGestures { pos ->
                            val r = latestRange
                            val delta = (r.endInclusive - r.start) * (pos.x / trackWidth.toFloat())
                            val target = (if (isLtr) r.start + delta else r.endInclusive - delta).coerceIn(r)
                            dampedDrag.animateToValue(target)
                            latestOnChange(target)
                        }
                    },
            )
            Box(
                Modifier
                    .clip(OchaCapsule)
                    .background(cs.primary, OchaCapsule)
                    .height(6.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val w = (constraints.maxWidth * dampedDrag.progress).fastRoundToInt().coerceAtLeast(1)
                        layout(w, placeable.height) { placeable.place(0, 0) }
                    },
            )
        }

        // Liquid-glass magnifying droplet thumb
        val thumbMod = if (glassOn) {
            Modifier.drawBackdrop(
                backdrop = combinedThumbBackdrop,
                shape = { OchaCapsule },
                effects = {
                    val p = dampedDrag.pressProgress
                    if (1f - p > 0.01f) blur(8f.dp.toPx() * (1f - p))
                    if (p > 0.01f) {
                        lens(
                            refractionHeight = 10f.dp.toPx() * p,
                            refractionAmount = 14f.dp.toPx() * p,
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    }
                },
                highlight = {
                    val p = dampedDrag.pressProgress
                    Highlight.Ambient.copy(
                        width = Highlight.Ambient.width / 1.5f,
                        blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                        alpha = p,
                    )
                },
                shadow = {
                    Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.08f))
                },
                innerShadow = {
                    val p = dampedDrag.pressProgress
                    InnerShadow(radius = 4.dp * p, alpha = p)
                },
                layerBlock = {
                    scaleX = dampedDrag.scaleX
                    scaleY = dampedDrag.scaleY
                    val v = dampedDrag.velocity / 10f
                    scaleX /= 1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                    scaleY *= 1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                },
                onDrawSurface = {
                    drawRect(Color.White.copy(alpha = (1f - dampedDrag.pressProgress).fastCoerceIn(0f, 1f)))
                },
            )
        } else {
            Modifier
                .shadow(3.dp, OchaCapsule, ambientColor = Color.Black.copy(0.16f), spotColor = Color.Black.copy(0.16f))
                .clip(OchaCapsule)
                .background(Color.White, OchaCapsule)
        }

        Box(
            Modifier
                .graphicsLayer {
                    val tx = (-size.width / 2f + trackWidth * dampedDrag.progress)
                        .fastCoerceIn(-size.width / 4f, trackWidth - size.width * 3f / 4f)
                    translationX = if (isLtr) tx else -tx
                }
                .then(if (enabled) dampedDrag.modifier else Modifier)
                .then(thumbMod)
                .size(width = 38.dp, height = 22.dp),
        )
    }
}

@Composable
fun OchaGlassSliderRow(
    title: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OchaText(title, style = OchaTheme.textStyles.body, color = cs.onSurface)
            OchaText(
                valueText,
                style = OchaTheme.textStyles.subhead.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
            )
        }
        OchaGlassSlider(value = value, onValueChange = onValueChange, valueRange = valueRange)
    }
}

// ── Grouped List Primitives (unified translucent frosted cards across all screens) ──

@Composable
fun OchaListCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val inGlassOverlay = LocalInGlassOverlay.current
    val shape = OchaRoundedRectangle(cornerRadius)
    val cardBg = when {
        inGlassOverlay && cs.isDark -> Color.White.copy(alpha = 0.06f)
        inGlassOverlay -> Color.Black.copy(alpha = 0.035f)
        else -> cs.surface
    }
    // Borderless grouped surface on plain canvas and inside glass sheets; subtle specular rim only over wallpaper
    val borderMod = if (!inGlassOverlay && hasWallpaper) {
        Modifier.border(
            0.5.dp,
            if (cs.isDark) Brush.verticalGradient(listOf(Color.White.copy(0.15f), Color.White.copy(0.03f)))
            else Brush.verticalGradient(listOf(Color.White.copy(0.82f), Color.Black.copy(0.03f))),
            shape,
        )
    } else Modifier
    Column(
        modifier = modifier
            .clip(shape)
            .background(cardBg, shape)
            .then(borderMod),
        content = content,
    )
}

@Composable
fun OchaListSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = OchaTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (!header.isNullOrEmpty()) {
            OchaText(
                text = header,
                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        OchaListCard(Modifier.fillMaxWidth(), content = content)
        if (!footer.isNullOrEmpty()) {
            OchaText(
                text = footer,
                style = OchaTheme.textStyles.labelSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
fun OchaListDivider(startIndent: Dp = 16.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = startIndent, end = 16.dp)
            .height(0.5.dp)
            .background(OchaTheme.colorScheme.outlineVariant),
    )
}

@Composable
fun OchaListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    checked: Boolean = false,
    loading: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val cs = OchaTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressBg by animateColorAsState(
        targetValue = if (pressed && onClick != null && enabled) {
            if (cs.isDark) Color.White.copy(alpha = 0.065f) else Color.Black.copy(alpha = 0.045f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = if (pressed) 40 else 160),
        label = "rowPressBg",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .background(pressBg)
            .alpha(if (enabled) 1f else 0.48f)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        onClick = onClick,
                    )
                } else Modifier,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp),
                contentAlignment = Alignment.Center,
            ) { leading() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            OchaText(
                text = title,
                style = OchaTheme.textStyles.body,
                color = if (destructive) cs.error else cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                OchaText(
                    text = subtitle,
                    style = OchaTheme.textStyles.footnote,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (loading) {
            OchaActivityIndicator(size = 18.dp)
        } else if (!value.isNullOrEmpty() || trailing != null || checked || chevron) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!value.isNullOrEmpty()) {
                    OchaText(
                        text = value,
                        style = OchaTheme.textStyles.subhead,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                trailing?.invoke()
                if (checked) {
                    OchaIcon("check", tint = cs.primary, size = 18.dp)
                }
                if (chevron) {
                    OchaIcon("chevron-right", tint = cs.onSurfaceVariant.copy(alpha = 0.46f), size = 16.dp)
                }
            }
        }
    }
}

@Composable
fun OchaListButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    centered: Boolean = true,
    enabled: Boolean = true,
) {
    val cs = OchaTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressBg by animateColorAsState(
        targetValue = if (pressed && enabled) {
            if (cs.isDark) Color.White.copy(alpha = 0.065f) else Color.Black.copy(alpha = 0.045f)
        } else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 40 else 160),
        label = "listBtnPressBg",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp)
            .background(pressBg)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
    ) {
        OchaText(
            text = text,
            style = OchaTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
            color = if (destructive) cs.error else cs.primary,
        )
    }
}

// ── Sheets, Dialogs, Dropdown Menus & Toasts ──

@Stable
class OchaSheetState(initialVisible: Boolean = false) {
    var isVisible by mutableStateOf(initialVisible)
        private set
    fun show() { isVisible = true }
    fun hide() { isVisible = false }
}

@Composable
fun rememberOchaSheetState(initialVisible: Boolean = false): OchaSheetState =
    remember { OchaSheetState(initialVisible) }

@Composable
fun OchaSheet(
    state: OchaSheetState,
    onDismiss: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val latestContent by rememberUpdatedState(content)

    BackHandler(enabled = state.isVisible) {
        state.hide()
        latestOnDismiss()
    }

    OchaOverlayPortal(zOrder = 10f) {
        val cs = OchaTheme.colorScheme
        val isDark = cs.isDark
        val glassOn = OchaTheme.glass.glassEnabled
        val rootBackdrop = LocalOchaRootBackdrop.current
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val dragOffsetY = remember { Animatable(0f) }
        val dismissThresholdPx = with(density) { 104.dp.toPx() }

        LaunchedEffect(state.isVisible) {
            if (state.isVisible) dragOffsetY.snapTo(0f)
        }

        AnimatedVisibility(
            visible = state.isVisible,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(170)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isDark) 0.44f else 0.24f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        state.hide()
                        latestOnDismiss()
                    },
            )
        }

        AnimatedVisibility(
            visible = state.isVisible,
            enter = slideInVertically(spring(dampingRatio = 0.84f, stiffness = 360f)) { it } +
                scaleIn(initialScale = 0.95f, animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f)) +
                fadeIn(tween(160)),
            exit = slideOutVertically(spring(dampingRatio = 0.92f, stiffness = 460f)) { it } +
                scaleOut(targetScale = 0.96f, animationSpec = tween(150)) +
                fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val shape = OchaRoundedRectangle(32.dp)
                val sheetTint = if (isDark) Color(0x92161822) else Color(0x9CFAFAFC)
                val glassMod = if (glassOn && rootBackdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = rootBackdrop,
                        shape = { shape },
                        effects = {
                            vibrancy()
                            blur(28f.dp.toPx())
                            lens(
                                refractionHeight = 16f.dp.toPx(),
                                refractionAmount = 28f.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default },
                        shadow = {
                            Shadow(
                                radius = 28.dp,
                                color = Color.Black.copy(alpha = if (isDark) 0.42f else 0.14f),
                            )
                        },
                        innerShadow = {
                            InnerShadow(
                                radius = 6.dp,
                                alpha = if (isDark) 0.35f else 0.18f,
                            )
                        },
                        onDrawSurface = { drawRect(sheetTint) },
                    )
                } else {
                    val fallbackBg = if (isDark) Color(0xEC191B22) else Color(0xF2F7F7FA)
                    Modifier
                        .shadow(22.dp, shape, ambientColor = Color.Black.copy(0.22f), spotColor = Color.Black.copy(0.22f))
                        .clip(shape)
                        .background(fallbackBg, shape)
                        .border(0.75.dp, if (isDark) Color.White.copy(0.14f) else Color.White.copy(0.85f), shape)
                }

                CompositionLocalProvider(LocalInGlassOverlay provides true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 540.dp)
                            .graphicsLayer {
                                val raw = dragOffsetY.value
                                translationY = if (raw < 0f) {
                                    // Smooth rubber-band resistance when pulling upward
                                    val maxUp = 36f.dp.toPx()
                                    -maxUp * tanh(-raw / (maxUp * 2.2f))
                                } else {
                                    raw
                                }
                            }
                            .then(glassMod)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                    ) {
                        // Interactive drag-to-dismiss handle bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(Unit) {
                                    var totalDrag = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = { totalDrag = dragOffsetY.value },
                                        onDragCancel = {
                                            scope.launch {
                                                dragOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 460f))
                                            }
                                        },
                                        onDragEnd = {
                                            if (dragOffsetY.value > dismissThresholdPx) {
                                                state.hide()
                                                latestOnDismiss()
                                            } else {
                                                scope.launch {
                                                    dragOffsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 460f))
                                                }
                                            }
                                        },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        totalDrag += dragAmount
                                        scope.launch { dragOffsetY.snapTo(totalDrag) }
                                    }
                                }
                                .padding(top = 10.dp, bottom = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(width = 40.dp, height = 4.5.dp)
                                    .background(cs.onSurfaceVariant.copy(alpha = 0.32f), OchaCapsule),
                            )
                        }
                        latestContent()
                    }
                }
            }
        }
    }
}

@Composable
fun OchaSheetHeader(
    title: String,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val cs = OchaTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        if (navigationIcon != null) {
            Box(Modifier.align(Alignment.CenterStart)) { navigationIcon() }
        }
        OchaText(
            text = title,
            style = OchaTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
            modifier = Modifier.align(Alignment.Center),
        )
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

@Composable
fun OchaSheetActionButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val cs = OchaTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(34.dp)
            .ochaPressScale(interaction, pressedScale = 0.94f, enabled = enabled)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(OchaCapsule)
            .background(cs.primary.copy(alpha = if (cs.isDark) 0.24f else 0.12f), OchaCapsule)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        OchaText(
            text = text,
            style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            color = cs.primary,
            maxLines = 1,
        )
    }
}

@Composable
fun OchaSheetContent(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

enum class OchaDialogActionRole { Cancel, Primary, Destructive }

data class OchaDialogAction(
    val label: String,
    val role: OchaDialogActionRole = OchaDialogActionRole.Primary,
    val enabled: Boolean = true,
    val dismissOnClick: Boolean = true,
    val onClick: () -> Unit = {},
)

@Composable
fun OchaDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    message: String? = null,
    actions: List<OchaDialogAction>,
    content: (@Composable () -> Unit)? = null,
) {
    val latestVisible by rememberUpdatedState(visible)
    val latestTitle by rememberUpdatedState(title)
    val latestMessage by rememberUpdatedState(message)
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val latestActions by rememberUpdatedState(actions)
    val latestContent by rememberUpdatedState(content)
    BackHandler(enabled = latestVisible) { latestOnDismiss() }

    OchaOverlayPortal(zOrder = 20f) {
        val cs = OchaTheme.colorScheme
        val isDark = cs.isDark
        val glassOn = OchaTheme.glass.glassEnabled
        val rootBackdrop = LocalOchaRootBackdrop.current

        AnimatedVisibility(
            visible = latestVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isDark) 0.46f else 0.26f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        latestOnDismiss()
                    },
            )
        }

        AnimatedVisibility(
            visible = latestVisible,
            enter = scaleIn(
                initialScale = 1.12f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
            ) + fadeIn(tween(150)),
            exit = scaleOut(
                targetScale = 0.90f,
                animationSpec = tween(140),
            ) + fadeOut(tween(120)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentAlignment = Alignment.Center,
            ) {
                val shape = OchaRoundedRectangle(28.dp)
                val dialogTint = if (isDark) Color(0xA6181A24) else Color(0xACFAFAFC)
                val glassMod = if (glassOn && rootBackdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = rootBackdrop,
                        shape = { shape },
                        effects = {
                            vibrancy()
                            blur(24f.dp.toPx())
                            lens(
                                refractionHeight = 16f.dp.toPx(),
                                refractionAmount = 28f.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default },
                        shadow = {
                            Shadow(
                                radius = 28.dp,
                                color = Color.Black.copy(alpha = if (isDark) 0.44f else 0.16f),
                            )
                        },
                        innerShadow = {
                            InnerShadow(
                                radius = 6.dp,
                                alpha = if (isDark) 0.35f else 0.18f,
                            )
                        },
                        onDrawSurface = { drawRect(dialogTint) },
                    )
                } else {
                    val fallbackBg = if (isDark) Color(0xEE1B1D26) else Color(0xF5FFFFFF)
                    Modifier
                        .shadow(22.dp, shape, ambientColor = Color.Black.copy(0.24f), spotColor = Color.Black.copy(0.24f))
                        .clip(shape)
                        .background(fallbackBg, shape)
                        .border(0.75.dp, if (isDark) Color.White.copy(0.14f) else Color.White.copy(0.9f), shape)
                }

                CompositionLocalProvider(LocalInGlassOverlay provides true) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 28.dp)
                            .widthIn(max = 350.dp)
                            .fillMaxWidth()
                            .then(glassMod)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OchaText(
                            text = latestTitle,
                            style = OchaTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface,
                        )
                        val msg = latestMessage
                        if (!msg.isNullOrEmpty()) {
                            OchaText(text = msg, style = OchaTheme.textStyles.subhead, color = cs.onSurfaceVariant)
                        }
                        latestContent?.invoke()
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (act in latestActions) {
                                val isPrimary = act.role == OchaDialogActionRole.Primary
                                val isDestructive = act.role == OchaDialogActionRole.Destructive
                                val bg = when {
                                    isPrimary -> cs.primary
                                    isDestructive -> cs.error.copy(alpha = if (isDark) 0.26f else 0.14f)
                                    else -> if (isDark) Color.White.copy(0.10f) else Color.Black.copy(0.065f)
                                }
                                val fg = when {
                                    isPrimary -> cs.onPrimary
                                    isDestructive -> cs.error
                                    else -> cs.onSurface
                                }
                                OchaButton(
                                    onClick = {
                                        act.onClick()
                                        if (act.dismissOnClick) latestOnDismiss()
                                    },
                                    enabled = act.enabled,
                                    style = if (isPrimary) OchaButtonStyle.Filled else OchaButtonStyle.Tonal,
                                    containerColor = bg,
                                    cornerRadius = 14.dp,
                                    minHeight = 42.dp,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    OchaText(
                                        act.label,
                                        style = OchaTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                                        color = fg,
                                        maxLines = 1,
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

data class OchaMenuItem(
    val label: String,
    val divider: Boolean = false,
    val checked: Boolean = false,
    val icon: (@Composable (Color) -> Unit)? = null,
)

@Composable
fun OchaDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<OchaMenuItem>,
    onItemClick: (Int) -> Unit,
    anchorBounds: androidx.compose.ui.geometry.Rect? = null,
) {
    val latestExpanded by rememberUpdatedState(expanded)
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val latestItems by rememberUpdatedState(items)
    val latestOnItemClick by rememberUpdatedState(onItemClick)
    val latestAnchorBounds by rememberUpdatedState(anchorBounds)

    BackHandler(enabled = latestExpanded) { latestOnDismiss() }

    OchaOverlayPortal(zOrder = 15f) {
        val cs = OchaTheme.colorScheme
        val isDark = cs.isDark
        val glassOn = OchaTheme.glass.glassEnabled
        val rootBackdrop = LocalOchaRootBackdrop.current
        val density = LocalDensity.current
        val menuWidth = 212.dp
        val menuWidthPx = with(density) { menuWidth.toPx() }
        val gapPx = with(density) { 8.dp.toPx() }
        val edgePadPx = with(density) { 18.dp.toPx() }
        var hostOrigin by remember { mutableStateOf(Offset.Zero) }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .onGloballyPositioned { hostOrigin = it.positionInRoot() },
        ) {
            AnimatedVisibility(
                visible = latestExpanded,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(120)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            latestOnDismiss()
                        },
                )
            }

            val maxWPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val minTopPx = with(density) { 54.dp.toPx() }
            val validAnchor = latestAnchorBounds?.takeIf { it.width > 1f && it.right > 0f && it.left < maxWPx }
            val targetX = if (validAnchor != null) {
                (validAnchor.right - hostOrigin.x - menuWidthPx)
                    .coerceIn(edgePadPx, (maxWPx - menuWidthPx - edgePadPx).coerceAtLeast(edgePadPx))
            } else {
                (maxWPx - menuWidthPx - edgePadPx).coerceAtLeast(edgePadPx)
            }
            val targetY = if (validAnchor != null) {
                (validAnchor.bottom - hostOrigin.y + gapPx).coerceAtLeast(minTopPx)
            } else {
                minTopPx
            }

            AnimatedVisibility(
                visible = latestExpanded,
                enter = scaleIn(
                    initialScale = 0.72f,
                    transformOrigin = TransformOrigin(0.92f, 0.0f),
                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 480f),
                ) + fadeIn(tween(140)),
                exit = scaleOut(
                    targetScale = 0.78f,
                    transformOrigin = TransformOrigin(0.92f, 0.0f),
                    animationSpec = tween(130),
                ) + fadeOut(tween(110)),
                modifier = Modifier.offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) },
            ) {
                val shape = OchaRoundedRectangle(22.dp)
                val menuTint = if (isDark) Color(0x88181A24) else Color(0x96FAFAFC)
                val glassMod = if (glassOn && rootBackdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = rootBackdrop,
                        shape = { shape },
                        effects = {
                            vibrancy()
                            blur(16f.dp.toPx())
                            lens(
                                refractionHeight = 14f.dp.toPx(),
                                refractionAmount = 24f.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default },
                        shadow = {
                            Shadow(
                                radius = 24.dp,
                                color = Color.Black.copy(alpha = if (isDark) 0.42f else 0.14f),
                            )
                        },
                        innerShadow = {
                            InnerShadow(
                                radius = 5.dp,
                                alpha = if (isDark) 0.35f else 0.16f,
                            )
                        },
                        onDrawSurface = { drawRect(menuTint) },
                    )
                } else {
                    val fallbackBg = if (isDark) Color(0xEE1C1E28) else Color(0xF5FFFFFF)
                    Modifier
                        .shadow(18.dp, shape, ambientColor = Color.Black.copy(0.20f), spotColor = Color.Black.copy(0.20f))
                        .clip(shape)
                        .background(fallbackBg, shape)
                        .border(0.75.dp, if (isDark) Color.White.copy(0.14f) else Color.Black.copy(0.06f), shape)
                }

                Column(
                    modifier = Modifier
                        .width(menuWidth)
                        .then(glassMod)
                        .padding(vertical = 6.dp),
                ) {
                    latestItems.forEachIndexed { idx, item ->
                        if (item.divider && idx > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp, horizontal = 14.dp)
                                    .height(0.5.dp)
                                    .background(cs.outlineVariant),
                            )
                        }
                        val itemInteraction = remember { MutableInteractionSource() }
                        val itemPressed by itemInteraction.collectIsPressedAsState()
                        val itemBg by animateColorAsState(
                            if (itemPressed) {
                                if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
                            } else Color.Transparent,
                            tween(if (itemPressed) 40 else 140),
                            label = "menuItemBg",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(itemBg)
                                .clickable(interactionSource = itemInteraction, indication = null) {
                                    latestOnDismiss()
                                    latestOnItemClick(idx)
                                }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                        ) {
                            item.icon?.invoke(if (item.checked) cs.primary else cs.onSurfaceVariant)
                            OchaText(
                                text = item.label,
                                style = OchaTheme.textStyles.subhead.copy(
                                    fontWeight = if (item.checked) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (item.checked) cs.primary else cs.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (item.checked) {
                                OchaIcon("check", tint = cs.primary, size = 15.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Stable
class OchaToastState {
    var message by mutableStateOf<String?>(null)
        private set
    var token by mutableStateOf(0)
        private set

    fun show(text: String) {
        message = text
        token++
    }

    fun clear() {
        message = null
    }
}

@Composable
fun rememberOchaToastState(): OchaToastState = remember { OchaToastState() }

@Composable
fun OchaToastHost(state: OchaToastState) {
    val msg = state.message
    LaunchedEffect(state.token) {
        if (state.message != null) {
            delay(2200)
            state.clear()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 12.dp, start = 24.dp, end = 24.dp)
            .zIndex(90f),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = msg != null,
            enter = slideInVertically(spring(dampingRatio = 0.78f, stiffness = 480f)) { -it } +
                scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f)) +
                fadeIn(tween(150)),
            exit = slideOutVertically(tween(160)) { -it } +
                scaleOut(targetScale = 0.92f, animationSpec = tween(140)) +
                fadeOut(tween(140)),
        ) {
            val cs = OchaTheme.colorScheme
            val isDark = cs.isDark
            val glassOn = OchaTheme.glass.glassEnabled
            val rootBackdrop = LocalOchaRootBackdrop.current
            val toastTint = if (isDark) Color(0x881A1C26) else Color(0x96FAFAFC)
            val toastMod = if (glassOn && rootBackdrop != null) {
                Modifier.drawBackdrop(
                    backdrop = rootBackdrop,
                    shape = { OchaCapsule },
                    effects = {
                        vibrancy()
                        blur(14f.dp.toPx())
                        lens(10f.dp.toPx(), 18f.dp.toPx(), depthEffect = true, chromaticAberration = true)
                    },
                    highlight = { Highlight.Default },
                    shadow = { Shadow(radius = 16.dp, color = Color.Black.copy(alpha = if (isDark) 0.36f else 0.12f)) },
                    onDrawSurface = { drawRect(toastTint) },
                )
            } else {
                val bg = if (isDark) Color(0xEB22242E) else Color(0xF2FFFFFF)
                Modifier
                    .shadow(12.dp, OchaCapsule, ambientColor = Color.Black.copy(0.18f), spotColor = Color.Black.copy(0.18f))
                    .clip(OchaCapsule)
                    .background(bg, OchaCapsule)
                    .border(0.75.dp, if (isDark) Color.White.copy(0.14f) else Color.Black.copy(0.06f), OchaCapsule)
            }
            Box(
                modifier = toastMod.padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                OchaText(
                    text = msg.orEmpty(),
                    style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                    color = cs.onSurface,
                    maxLines = 2,
                )
            }
        }
    }
}
