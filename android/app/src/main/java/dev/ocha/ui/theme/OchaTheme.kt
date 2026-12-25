package dev.ocha.ui.theme

import android.graphics.BitmapFactory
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.icons.MochiLucide
import ui.feice.mochi.ios.IosPalette
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.ios.iosColorScheme
import ui.feice.mochi.ios.iosControlPalette
import ui.feice.mochi.ios.iosMaterials
import ui.feice.mochi.theme.LocalMochiControlPalette
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ProvideMochiIcons
import ui.feice.mochi.theme.animateMochiColorScheme
import java.io.File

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
    val lightCanvas = Color(0xFFF3F3F5)
    val lightCard = Color(0xFFFCFCFD)
    val darkCanvas = if (store.pureBlackDark) Color(0xFF0A0A0D) else Color(0xFF141418)
    val darkCard = if (store.pureBlackDark) Color(0xFF17171B) else Color(0xFF1E1E24)

    val basePalette = remember(isDark, store.pureBlackDark, effectiveAccent) {
        IosPalette.of(isDark = isDark, highContrast = false, elevated = false, pureBlackDark = store.pureBlackDark)
            .copy(
                tint = effectiveAccent,
                green = Color(0xFF4F8270), // Calm botanical sage instead of neon iOS lime
            )
    }

    val scheme = remember(isDark, store.pureBlackDark, effectiveAccent) {
        val base = iosColorScheme(isDark = isDark, highContrast = false, pureBlackDark = store.pureBlackDark)
        val ink = if (isDark) Color(0xFFF2F2F5) else Color(0xFF21222A)
        val secondaryInk = if (isDark) Color(0xFF9A9CA6) else Color(0xFF6B6E78)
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
            outlineVariant = if (isDark) Color(0x28FFFFFF) else Color(0x1421222A),
            error = if (isDark) Color(0xFFD97D84) else Color(0xFFA94D57),
        )
    }

    // Override control palette so switches use calm Ocha accent (NOT neon green!)
    val controlPalette = remember(isDark, effectiveAccent) {
        iosControlPalette(isDark = isDark, highContrast = false).copy(
            switchTrack = effectiveAccent,
            inactiveTrack = if (isDark) Color(0xFF2D2E35) else Color(0xFFE2E3E7),
            listDivider = if (isDark) Color(0x1FFFFFFF) else Color(0x1021222A),
            listChevron = if (isDark) Color(0x48FFFFFF) else Color(0x4021222A),
            tabSelected = effectiveAccent,
        )
    }

    val materials = remember(store.glassEnabled, store.blurEnabled) {
        iosMaterials(
            glass = store.glassEnabled,
            blur = store.blurEnabled,
            glassMaterial = MochiGlassDefaults.Regular,
        )
    }

    CompositionLocalProvider(
        LocalMochiControlPalette provides controlPalette,
        LocalIosPalette provides basePalette,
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
    blurDp: Float = 18f,
    accent: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val clampedOpacity = opacity.coerceIn(0.1f, 1f)
    val clampedBlur = blurDp.coerceIn(0f, 40f)
    Box(modifier.fillMaxSize()) {
        OchaAmbientCanvas(accent = accent, isDark = isDark)
        if (backgroundPath != null && backgroundType != null) {
            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && clampedBlur > 0.5f) {
                Modifier.blur(clampedBlur.dp)
            } else {
                Modifier
            }
            if (backgroundType == OchaBackgroundType.IMAGE) {
                var bitmap by remember(backgroundPath) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(backgroundPath) {
                    bitmap = withContext(Dispatchers.IO) {
                        runCatching {
                            val file = File(backgroundPath)
                            if (file.isFile) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
                        }.getOrNull()
                    }
                }
                bitmap?.let {
                    Image(
                        bitmap = it,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = clampedOpacity,
                        modifier = Modifier.fillMaxSize().then(blurMod),
                    )
                }
            } else {
                VideoBackground(path = backgroundPath, opacity = clampedOpacity, blurDp = clampedBlur)
            }
            // Adaptive soft veil ensures crisp typography regardless of wallpaper brightness
            val veilColor = if (isDark) Color(0xFF0E0F14) else Color(0xFFF6F6F9)
            val veilAlpha = ((1f - clampedOpacity) * 0.55f + 0.16f).coerceIn(0.12f, 0.72f)
            Box(Modifier.fillMaxSize().background(veilColor.copy(alpha = veilAlpha)))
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
        modifier = Modifier.fillMaxSize(),
    )
}
