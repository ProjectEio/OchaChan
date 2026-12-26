package dev.ocha.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

val OchaCapsule: Shape = CircleShape
fun OchaRoundedRectangle(radius: Dp): Shape = RoundedCornerShape(radius)

@Immutable
data class OchaColorScheme(
    val isDark: Boolean,
    val primary: Color,
    val onPrimary: Color,
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val surfaceContainerLow: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val tertiaryContainer: Color,
    val outlineVariant: Color,
    val error: Color,
    val green: Color,
)

@Immutable
data class OchaTextStyles(
    val displaySmall: TextStyle = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    val headlineMedium: TextStyle = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    val titleLarge: TextStyle = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    val titleMedium: TextStyle = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    val body: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    val subhead: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    val footnote: TextStyle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    val labelLarge: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    val labelSmall: TextStyle = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

@Immutable
data class OchaGlassConfig(
    val glassEnabled: Boolean = true,
    val blurEnabled: Boolean = true,
    val hasWallpaper: Boolean = false,
)

val LocalOchaColorScheme = staticCompositionLocalOf {
    OchaColorScheme(
        isDark = false,
        primary = Color(0xFF4F748C),
        onPrimary = Color.White,
        background = Color(0xFFF3F3F5),
        surface = Color(0xFFFCFCFD),
        onSurface = Color(0xFF1D1E26),
        onSurfaceVariant = Color(0xFF6B6E78),
        surfaceContainerLow = Color(0xFFF7F7F9),
        surfaceContainerHigh = Color(0xFFECEDF0),
        surfaceContainerHighest = Color(0xFFE3E4E8),
        tertiaryContainer = Color(0xFFE5E6EB),
        outlineVariant = Color(0x1621222A),
        error = Color(0xFFA94D57),
        green = Color(0xFF4F8270),
    )
}

val LocalOchaTextStyles = staticCompositionLocalOf { OchaTextStyles() }
val LocalOchaGlass = staticCompositionLocalOf { OchaGlassConfig() }
val LocalOchaBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalOchaRootBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalOchaBottomInset = compositionLocalOf { 0.dp }
val LocalInGlassOverlay = compositionLocalOf { false }

object OchaTheme {
    val colorScheme: OchaColorScheme
        @Composable @ReadOnlyComposable get() = LocalOchaColorScheme.current

    val textStyles: OchaTextStyles
        @Composable @ReadOnlyComposable get() = LocalOchaTextStyles.current

    val glass: OchaGlassConfig
        @Composable @ReadOnlyComposable get() = LocalOchaGlass.current
}

@Composable
fun animateOchaColorScheme(target: OchaColorScheme): OchaColorScheme {
    val spec = tween<Color>(durationMillis = 220)
    val primary by animateColorAsState(target.primary, spec, label = "cs_p")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "cs_op")
    val background by animateColorAsState(target.background, spec, label = "cs_bg")
    val surface by animateColorAsState(target.surface, spec, label = "cs_sf")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "cs_osf")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "cs_osfv")
    val low by animateColorAsState(target.surfaceContainerLow, spec, label = "cs_low")
    val high by animateColorAsState(target.surfaceContainerHigh, spec, label = "cs_high")
    val highest by animateColorAsState(target.surfaceContainerHighest, spec, label = "cs_highest")
    val tertiary by animateColorAsState(target.tertiaryContainer, spec, label = "cs_tert")
    val outline by animateColorAsState(target.outlineVariant, spec, label = "cs_out")
    val error by animateColorAsState(target.error, spec, label = "cs_err")
    val green by animateColorAsState(target.green, spec, label = "cs_grn")
    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        background = background,
        surface = surface,
        onSurface = onSurface,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLow = low,
        surfaceContainerHigh = high,
        surfaceContainerHighest = highest,
        tertiaryContainer = tertiary,
        outlineVariant = outline,
        error = error,
        green = green,
    )
}

/**
 * Applies authentic iOS 26 optical liquid glass (vibrancy + crisp low blur + deep curved lens
 * refraction + rim highlight + delicate shadow) against the live backdrop.
 */
@Composable
fun Modifier.ochaLiquidGlass(
    shape: Shape,
    backdrop: Backdrop? = LocalOchaBackdrop.current,
    blurRadius: Dp = 4.dp,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 24.dp,
    tint: Color = Color.Unspecified,
    elevation: Dp = 8.dp,
    interactiveHighlight: OchaInteractiveHighlight? = null,
): Modifier {
    val cs = OchaTheme.colorScheme
    val glass = OchaTheme.glass
    val effectiveTint = if (tint != Color.Unspecified) {
        tint
    } else if (cs.isDark) {
        Color(0x52161822)
    } else {
        Color(0x66FAFAFA)
    }
    if (glass.glassEnabled && backdrop != null) {
        return this
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    if (blurRadius > 0.dp) blur(blurRadius.toPx())
                    lens(
                        refractionHeight = refractionHeight.toPx(),
                        refractionAmount = refractionAmount.toPx(),
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                },
                highlight = { Highlight.Default },
                shadow = {
                    Shadow(
                        radius = elevation,
                        color = Color.Black.copy(alpha = if (cs.isDark) 0.24f else 0.08f),
                    )
                },
                innerShadow = {
                    InnerShadow(
                        radius = 4.dp,
                        alpha = if (cs.isDark) 0.35f else 0.16f,
                    )
                },
                layerBlock = interactiveHighlight?.let { hl ->
                    {
                        val p = hl.pressProgress
                        val s = 1f + (4.dp.toPx() / size.height.coerceAtLeast(1f)) * p
                        val maxOff = size.minDimension.coerceAtLeast(1f)
                        val off = hl.offset
                        translationX = maxOff * kotlin.math.tanh(0.05f * off.x / maxOff)
                        translationY = maxOff * kotlin.math.tanh(0.05f * off.y / maxOff)
                        scaleX = s
                        scaleY = s
                    }
                },
                onDrawSurface = { drawRect(effectiveTint) },
            )
            .then(
                if (interactiveHighlight != null) {
                    Modifier
                        .then(interactiveHighlight.modifier)
                        .then(interactiveHighlight.gestureModifier)
                } else Modifier,
            )
    }
    val fallbackBg = if (cs.isDark) Color(0xE81C1E26) else Color(0xF2FFFFFF)
    val rim = if (cs.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (cs.isDark) 0.35f else 0.10f),
            spotColor = Color.Black.copy(alpha = if (cs.isDark) 0.35f else 0.10f),
        )
        .clip(shape)
        .background(fallbackBg, shape)
        .border(0.75.dp, rim, shape)
}

/**
 * Crisp iOS-style spring micro-press feedback shared across buttons, chips, and icon controls.
 */
@Composable
fun Modifier.ochaPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 560f),
        label = "ochaPressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
