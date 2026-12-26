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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.ThemeMode
import dev.ocha.ui.kit.LocalOchaColorScheme
import dev.ocha.ui.kit.LocalOchaGlass
import dev.ocha.ui.kit.LocalOchaTextStyles
import dev.ocha.ui.kit.OchaColorScheme
import dev.ocha.ui.kit.OchaGlassConfig
import dev.ocha.ui.kit.OchaTextStyles
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.animateOchaColorScheme
import java.io.File

fun ochaWallpaperVeilAlpha(opacity: Float): Float =
    ((1f - opacity.coerceIn(0.1f, 1f)) * 0.68f + 0.10f).coerceIn(0.10f, 0.84f)

/**
 * Self-contained Ocha Chan design system backed directly by kyant0 backdrop liquid-glass optics,
 * with calm washi/obsidian surfaces and 5 mineral accent tones.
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

    val hasWallpaper = store.backgroundPath != null && store.backgroundType != null
    val lightCanvas = Color(0xFFF3F3F5)
    val lightCard = if (hasWallpaper) Color(0xA6FFFFFF) else Color(0xFFFCFCFD)
    val darkCanvas = if (store.pureBlackDark) Color(0xFF0A0A0D) else Color(0xFF141418)
    val darkCard = when {
        hasWallpaper && store.pureBlackDark -> Color(0xA0101116)
        hasWallpaper -> Color(0xA0161822)
        store.pureBlackDark -> Color(0xFF17171B)
        else -> Color(0xFF1E1E24)
    }

    val targetScheme = remember(isDark, store.pureBlackDark, effectiveAccent, hasWallpaper) {
        val ink = if (isDark) Color(0xFFF2F2F5) else Color(0xFF1D1E26)
        val secondaryInk = when {
            isDark && hasWallpaper -> Color(0xFFB5B8C6)
            isDark -> Color(0xFF9A9CA6)
            hasWallpaper -> Color(0xFF4D515E)
            else -> Color(0xFF6B6E78)
        }
        OchaColorScheme(
            isDark = isDark,
            primary = effectiveAccent,
            onPrimary = if (isDark) Color(0xFF121317) else Color.White,
            background = if (isDark) darkCanvas else lightCanvas,
            surface = if (isDark) darkCard else lightCard,
            onSurface = ink,
            onSurfaceVariant = secondaryInk,
            surfaceContainerLow = if (isDark) darkCard else Color(0xFFF7F7F9),
            surfaceContainerHigh = if (isDark) Color(0xFF22232A) else Color(0xFFECEDF0),
            surfaceContainerHighest = if (isDark) Color(0xFF2B2D36) else Color(0xFFE3E4E8),
            tertiaryContainer = if (isDark) Color(0xFF26272E) else Color(0xFFE7E9EC),
            outlineVariant = if (isDark) Color(0x28FFFFFF) else Color(0x1621222A),
            error = if (isDark) Color(0xFFD97D84) else Color(0xFFA94D57),
            green = Color(0xFF4F8270),
        )
    }

    val glassConfig = remember(store.glassEnabled, store.blurEnabled, hasWallpaper) {
        OchaGlassConfig(
            glassEnabled = store.glassEnabled,
            blurEnabled = store.blurEnabled,
            hasWallpaper = hasWallpaper,
        )
    }

    val animated = animateOchaColorScheme(targetScheme)
    val styles = remember { OchaTextStyles() }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(
        LocalOchaColorScheme provides animated,
        LocalOchaTextStyles provides styles,
        LocalOchaGlass provides glassConfig,
        content = content,
    )
}

@Composable
fun OchaAmbientCanvas(
    accent: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val base = OchaTheme.colorScheme.background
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
                val bitmap = dev.ocha.ui.components.rememberBlurredFileBitmap(backgroundPath, clampedBlur)
                bitmap?.let {
                    Image(
                        bitmap = it,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(Modifier.fillMaxSize().background(veilColor.copy(alpha = ochaWallpaperVeilAlpha(opacity))))
            } else if (allowVideo) {
                OchaAmbientCanvas(accent = accent, isDark = isDark)
                VideoBackground(path = backgroundPath, opacity = 1f, blurDp = clampedBlur)
                Box(Modifier.fillMaxSize().background(veilColor.copy(alpha = ochaWallpaperVeilAlpha(opacity))))
            } else {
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
