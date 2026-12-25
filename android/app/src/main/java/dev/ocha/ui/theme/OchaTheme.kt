package dev.ocha.ui.theme

import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.ThemeMode
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.icons.MochiLucide
import ui.feice.mochi.ios.IosPalette
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.ios.iosColorScheme
import ui.feice.mochi.ios.iosControlPalette
import ui.feice.mochi.ios.iosMaterials
import ui.feice.mochi.theme.LocalMochiControlPalette
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ProvideMochiIcons
import ui.feice.mochi.theme.animateMochiColorScheme
import java.io.File

val LocalHasWallpaper = staticCompositionLocalOf { false }

/**
 * Returns a 99%-transparent theme-tinted canvas color when a custom wallpaper is active.
 * Passing Color.Transparent (RGB 0,0,0, A=0) causes mochi-compose's AGSL glass shader to treat
 * uSolidBg as pure black and skip backdrop base fill, turning top-bar glass pills dark gray.
 */
@Composable
fun ochaScaffoldBackground(): Color =
    if (LocalHasWallpaper.current) {
        MochiTheme.colorScheme.background.copy(alpha = 0.01f)
    } else {
        MochiDefaults.groupedBackground()
    }

fun ochaWallpaperVeilAlpha(opacity: Float): Float =
    ((1f - opacity.coerceIn(0.1f, 1f)) * 0.62f + 0.16f).coerceIn(0.16f, 0.84f)

/**
 * Bespoke Ocha Chan design system built on mochi-compose's AGSL liquid glass engine
 * and G2 continuous corners — keeping the serene glass physics & tab bar while replacing
 * generic iOS blue/neon-green chrome with Ocha's calm mist-slate & washi palette.
 */
@Composable
fun OchaIosTheme(
    store: OchaStore,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (store.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val accent = store.accent.primary
    val effectiveAccent = if (isDark) lerp(accent, Color.White, 0.24f) else accent

    // Soft washi-pearl light canvas & deep plum-obsidian dark canvas matching ocha_app_icon
    val hasWallpaper = store.backgroundPath != null && store.backgroundType != null
    val lightCanvas = Color(0xFFF3F3F5)
    val lightCard = if (hasWallpaper) Color(0xCCFFFFFF) else Color(0xFFFCFCFD)
    val darkCanvas = if (store.pureBlackDark) Color(0xFF0A0A0D) else Color(0xFF141418)
    val darkCard = when {
        hasWallpaper && store.pureBlackDark -> Color(0xC2131419)
        hasWallpaper -> Color(0xC21A1C24)
        store.pureBlackDark -> Color(0xFF17171B)
        else -> Color(0xFF1E1E24)
    }

    val basePalette = remember(isDark, store.pureBlackDark, effectiveAccent) {
        IosPalette.of(isDark = isDark, highContrast = false, elevated = false, pureBlackDark = store.pureBlackDark)
            .copy(
                tint = effectiveAccent,
                green = Color(0xFF4F8270), // Calm botanical sage instead of neon iOS lime
            )
    }

    val scheme = remember(isDark, store.pureBlackDark, effectiveAccent, hasWallpaper) {
        val base = iosColorScheme(isDark = isDark, highContrast = false, pureBlackDark = store.pureBlackDark)
        val ink = if (isDark) Color(0xFFF2F2F5) else Color(0xFF1D1E26)
        val secondaryInk = when {
            isDark && hasWallpaper -> Color(0xFFB5B8C6)
            isDark -> Color(0xFF9A9CA6)
            hasWallpaper -> Color(0xFF4D515E)
            else -> Color(0xFF6B6E78)
        }
        base.copy(
            primary = effectiveAccent,
            onPrimary = if (isDark) Color(0xFF121317) else Color.White,
            inversePrimary = effectiveAccent,
            secondaryContainer = if (isDark) Color(0xFF26272E) else Color(0xFFE7E9EC),
            onSecondaryContainer = ink,
            background = if (isDark) darkCanvas else lightCanvas,
            surface = if (isDark) darkCard else lightCard,
            onSurface = ink,
            onSurfaceVariant = secondaryInk,
            surfaceContainerLowest = if (isDark) darkCanvas else lightCard,
            surfaceContainer = if (isDark) darkCard else lightCanvas,
            surfaceContainerLow = if (isDark) darkCard else Color(0xFFF7F7F9),
            surfaceContainerHigh = if (isDark) Color(0xFF22232A) else Color(0xFFECEDF0),
            surfaceContainerHighest = if (isDark) Color(0xFF2B2D36) else Color(0xFFE3E4E8),
            outlineVariant = if (isDark) Color(0x28FFFFFF) else Color(0x1621222A),
            error = if (isDark) Color(0xFFD97D84) else Color(0xFFA94D57),
        )
    }

    // Override control palette so switches use calm Ocha accent (NOT neon green!)
    val controlPalette = remember(isDark, effectiveAccent) {
        iosControlPalette(isDark = isDark, highContrast = false).copy(
            switchTrack = effectiveAccent,
            inactiveTrack = if (isDark) Color(0xFF2D2E35) else Color(0xFFE2E3E7),
            listDivider = if (isDark) Color(0x1FFFFFFF) else Color(0x1221222A),
            listChevron = if (isDark) Color(0x48FFFFFF) else Color(0x4021222A),
            tabSelected = effectiveAccent,
        )
    }

    val materials = remember(store.glassEnabled, store.blurEnabled, hasWallpaper, isDark) {
        if (!hasWallpaper) {
            iosMaterials(glass = store.glassEnabled, blur = store.blurEnabled)
        } else {
            val edge = if (store.blurEnabled) MochiScrollEdge.Default else null
            if (!store.glassEnabled) {
                MochiMaterials(scrollEdge = edge)
            } else {
                val regular = MochiGlassDefaults.Regular.copy(
                    adaptive = false,
                    tint = if (isDark) Color(0x281A1C26) else Color(0x38FFFFFF),
                )
                val thick = MochiGlassDefaults.Thick.copy(
                    adaptive = false,
                    tint = if (isDark) Color(0x3C171922) else Color(0x48FFFFFF),
                )
                MochiMaterials(
                    bar = regular,
                    scrollEdge = edge,
                    control = regular,
                    menu = thick,
                    alert = thick,
                    sheet = regular,
                )
            }
        }
    }

    CompositionLocalProvider(
        LocalMochiControlPalette provides controlPalette,
        LocalIosPalette provides basePalette,
        LocalHasWallpaper provides hasWallpaper,
    ) {
        MochiTheme(
            colors = animateMochiColorScheme(scheme),
            materials = materials,
        ) {
            ProvideMochiIcons(MochiLucide.Provider) {
                ProvideMochiOverscroll {
                    content()
                }
            }
        }
    }
}

@Composable
fun OchaAmbientCanvas(
    accent: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val base = MochiTheme.colorScheme.background
    Canvas(modifier.fillMaxSize()) {
        drawRect(base)
        val w = size.width
        val h = size.height
        val alpha = if (isDark) 0.12f else 0.065f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = alpha), Color.Transparent),
                center = Offset(w * 0.86f, h * 0.08f),
                radius = w * 0.72f,
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.86f, h * 0.08f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFC88A92).copy(alpha = if (isDark) 0.08f else 0.045f), Color.Transparent),
                center = Offset(w * 0.12f, h * 0.88f),
                radius = w * 0.70f,
            ),
            radius = w * 0.70f,
            center = Offset(w * 0.12f, h * 0.88f),
        )
    }
}

@Composable
fun OchaWallpaperLayer(
    backgroundPath: String?,
    backgroundType: OchaBackgroundType?,
    opacity: Float,
    blurDp: Float = 10f,
    accent: Color,
    isDark: Boolean,
    allowVideo: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val clampedBlur = blurDp.coerceIn(0f, 40f)
    val veilColor = if (isDark) Color(0xFF0C0D12) else Color(0xFFF4F4F7)
    Box(modifier.fillMaxSize().clipToBounds()) {
        if (backgroundPath != null && backgroundType != null) {
            if (backgroundType == OchaBackgroundType.IMAGE) {
                OchaAmbientCanvas(accent = accent, isDark = isDark)
                val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && clampedBlur > 0.5f) {
                    Modifier.blur(clampedBlur.dp)
                } else {
                    Modifier
                }
                val maxDim = if (clampedBlur >= 6f) 720 else 1440
                val bitmap = dev.ocha.ui.components.rememberFileBitmap(backgroundPath, maxDimPx = maxDim)
                bitmap?.let {
                    Image(
                        bitmap = it,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().then(blurMod),
                    )
                }
                Box(Modifier.fillMaxSize().background(veilColor.copy(alpha = ochaWallpaperVeilAlpha(opacity))))
            } else if (allowVideo) {
                OchaAmbientCanvas(accent = accent, isDark = isDark)
                VideoBackground(path = backgroundPath, opacity = 1f, blurDp = clampedBlur)
                Box(Modifier.fillMaxSize().background(veilColor.copy(alpha = ochaWallpaperVeilAlpha(opacity))))
            } else {
                // Sub-page over live root video: frosted veil prevents ghosting without duplicating MediaPlayer
                Box(Modifier.fillMaxSize().background(veilColor.copy(alpha = if (isDark) 0.78f else 0.84f)))
            }
        } else {
            OchaAmbientCanvas(accent = accent, isDark = isDark)
        }
    }
}

@Composable
private fun VideoBackground(path: String, opacity: Float, blurDp: Float = 0f) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(path) {
        onDispose {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
        }
    }
    AndroidView(
        factory = { ctx ->
            FrameLayout(ctx).apply {
                alpha = opacity
                val sv = SurfaceView(ctx)
                sv.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER,
                )
                sv.holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        runCatching {
                            val mp = MediaPlayer().apply {
                                setDataSource(ctx, Uri.fromFile(File(path)))
                                setSurface(holder.surface)
                                isLooping = true
                                setVolume(0f, 0f)
                                setOnPreparedListener { it.start() }
                                prepareAsync()
                            }
                            player = mp
                        }
                    }
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        runCatching { player?.stop() }
                        runCatching { player?.release() }
                        player = null
                    }
                })
                addView(sv)
            }
        },
        update = {
            it.alpha = opacity
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (blurDp > 0.5f) {
                    val px = blurDp * it.resources.displayMetrics.density
                    it.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(px, px, android.graphics.Shader.TileMode.CLAMP))
                } else {
                    it.setRenderEffect(null)
                }
            }
        },
        onRelease = {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
        },
        modifier = Modifier.fillMaxSize(),
    )
}
