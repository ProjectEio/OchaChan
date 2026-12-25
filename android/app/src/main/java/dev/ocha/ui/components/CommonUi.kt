package dev.ocha.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ocha.core.BootSceneTheme
import dev.ocha.core.OchaContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val bitmapCache = object : LinkedHashMap<String, ImageBitmap>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 48
}

@Composable
fun rememberFileBitmap(path: String?, maxDimPx: Int = 0): ImageBitmap? {
    val key = if (path == null) null else if (maxDimPx > 0) "$path@$maxDimPx" else path
    var bmp by remember(key) { mutableStateOf(key?.let { synchronized(bitmapCache) { bitmapCache[it] } }) }
    LaunchedEffect(key) {
        if (path == null || key == null) { bmp = null; return@LaunchedEffect }
        val cached = synchronized(bitmapCache) { bitmapCache[key] }
        if (cached != null) { bmp = cached; return@LaunchedEffect }
        val loaded = withContext(Dispatchers.IO) {
            decodeSampledBitmap(path, maxDimPx)?.asImageBitmap()
        }
        if (loaded != null) synchronized(bitmapCache) { bitmapCache[key] = loaded }
        bmp = loaded
    }
    return bmp
}

/**
 * Decodes and pre-blurs static image wallpapers off the main thread using a fast O(W*H)
 * 3-pass separable box blur (Gaussian approximation) and caches the result.
 * Eliminates expensive per-frame GPU RenderEffect blur passes and navigation FBO hitches.
 */
@Composable
fun rememberBlurredFileBitmap(path: String?, blurDp: Float): ImageBitmap? {
    val bucket = blurDp.coerceIn(0f, 40f).toInt()
    val key = if (path == null) null else "$path@blur=$bucket"
    var bmp by remember(path) {
        mutableStateOf(key?.let { synchronized(bitmapCache) { bitmapCache[it] } })
    }
    LaunchedEffect(key) {
        if (path == null || key == null) { bmp = null; return@LaunchedEffect }
        val cached = synchronized(bitmapCache) { bitmapCache[key] }
        if (cached != null) { bmp = cached; return@LaunchedEffect }
        val loaded = withContext(Dispatchers.Default) {
            runCatching {
                val maxDim = when {
                    bucket <= 0 -> 1440
                    bucket < 6 -> 540
                    else -> 360
                }
                val raw = decodeSampledBitmap(path, maxDim) ?: return@runCatching null
                if (bucket <= 0) return@runCatching raw.asImageBitmap()
                val radius = (bucket * (minOf(raw.width, raw.height) / 360f) * 0.78f).toInt().coerceIn(1, 36)
                val blurred = fastGaussianBlur(raw, radius)
                raw.recycle()
                blurred.asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            synchronized(bitmapCache) { bitmapCache[key] = loaded }
            bmp = loaded
        }
    }
    return bmp
}

private fun decodeSampledBitmap(path: String, maxDimPx: Int): android.graphics.Bitmap? = runCatching {
    val f = File(path)
    if (!f.isFile) return null
    if (maxDimPx <= 0) return BitmapFactory.decodeFile(f.absolutePath)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.absolutePath, bounds)
    var sample = 1
    val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxSide / (sample * 2) >= maxDimPx) sample *= 2
    val decoded = BitmapFactory.decodeFile(
        f.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: return null
    val curMax = maxOf(decoded.width, decoded.height)
    if (curMax > maxDimPx) {
        val factor = maxDimPx.toFloat() / curMax.toFloat()
        val scaled = android.graphics.Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * factor).toInt().coerceAtLeast(1),
            (decoded.height * factor).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== decoded) decoded.recycle()
        scaled
    } else {
        decoded
    }
}.getOrNull()

private fun fastGaussianBlur(src: android.graphics.Bitmap, radius: Int): android.graphics.Bitmap {
    val w = src.width
    val h = src.height
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)
    val div = radius * 2 + 1
    val rMax = w - 1
    val cMax = h - 1

    repeat(3) {
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -radius..radius) {
                val p = pixels[row + i.coerceIn(0, rMax)]
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = pixels[row + (x + radius + 1).coerceAtMost(rMax)]
                val sub = pixels[row + (x - radius).coerceAtLeast(0)]
                sr += ((add ushr 16) and 0xFF) - ((sub ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((sub ushr 8) and 0xFF)
                sb += (add and 0xFF) - (sub and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -radius..radius) {
                val p = tmp[i.coerceIn(0, cMax) * w + x]
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (y in 0 until h) {
                pixels[y * w + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = tmp[(y + radius + 1).coerceAtMost(cMax) * w + x]
                val sub = tmp[(y - radius).coerceAtLeast(0) * w + x]
                sr += ((add ushr 16) and 0xFF) - ((sub ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((sub ushr 8) and 0xFF)
                sb += (add and 0xFF) - (sub and 0xFF)
            }
        }
    }
    return android.graphics.Bitmap.createBitmap(pixels, w, h, android.graphics.Bitmap.Config.ARGB_8888)
}

@Composable
fun CoverArtwork(
    item: OchaContainer,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
) {
    val bmp = rememberFileBitmap(item.coverPath)
    Box(modifier.clip(MochiRoundedRectangle(cornerRadius))) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            DefaultCoverArt(
                theme = item.bootTheme,
                accent = item.accentColor,
                label = item.name,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun DefaultCoverArt(
    theme: BootSceneTheme,
    accent: Color,
    label: String = "",
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val topColors = when (theme) {
            BootSceneTheme.MATCHA_WAVE -> listOf(accent.copy(alpha = 0.85f), Color(0xFF1F4037))
            BootSceneTheme.NEON_PULSE -> listOf(Color(0xFF2B1055), Color(0xFF7597DE))
            BootSceneTheme.CRT_TERMINAL -> listOf(Color(0xFF0F2027), Color(0xFF2C5364))
            BootSceneTheme.SAKURA_DRIFT -> listOf(Color(0xFFFFAFBD), Color(0xFFFFC3A0))
        }
        drawRect(Brush.linearGradient(topColors, start = Offset.Zero, end = Offset(w, h)))
        drawCircle(
            color = Color.White.copy(alpha = 0.22f),
            radius = minOf(w, h) * 0.28f,
            center = Offset(w * 0.68f, h * 0.3f),
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.42f),
            radius = minOf(w, h) * 0.15f,
            center = Offset(w * 0.68f, h * 0.3f),
        )
        val backHill = Path().apply {
            moveTo(0f, h * 0.68f)
            cubicTo(w * 0.28f, h * 0.5f, w * 0.62f, h * 0.78f, w, h * 0.58f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(backHill, Color.Black.copy(alpha = 0.15f))
        val frontHill = Path().apply {
            moveTo(0f, h * 0.8f)
            cubicTo(w * 0.35f, h * 0.64f, w * 0.68f, h * 0.9f, w, h * 0.72f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(frontHill, Color.Black.copy(alpha = 0.25f))
    }
    if (label.isNotEmpty()) {
        Box(modifier.padding(10.dp), contentAlignment = Alignment.BottomStart) {
            Text(
                text = label.take(1).uppercase(),
                style = MochiTheme.textStyles.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
fun FolderMosaic(
    items: List<OchaContainer>,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
) {
    val cs = MochiTheme.colorScheme
    Box(
        modifier
            .clip(MochiRoundedRectangle(cornerRadius))
            .background(cs.surfaceContainerHigh)
            .padding(6.dp),
    ) {
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MochiLucideIcon("folder", tint = cs.onSurfaceVariant, size = 32.dp)
            }
        } else {
            val grid = items.take(4)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in 0..1) {
                        val item = grid.getOrNull(i)
                        if (item != null) {
                            CoverArtwork(item, Modifier.weight(1f).fillMaxHeight(), cornerRadius = 10.dp)
                        } else {
                            Spacer(
                                Modifier.weight(1f).fillMaxHeight()
                                    .background(cs.tertiaryContainer, MochiRoundedRectangle(10.dp)),
                            )
                        }
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in 2..3) {
                        val item = grid.getOrNull(i)
                        if (item != null) {
                            CoverArtwork(item, Modifier.weight(1f).fillMaxHeight(), cornerRadius = 10.dp)
                        } else {
                            Spacer(
                                Modifier.weight(1f).fillMaxHeight()
                                    .background(cs.tertiaryContainer, MochiRoundedRectangle(10.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bare delicate Outline glyph for ultra-clean monochrome grouped lists.
 */
@Composable
fun OchaGlyph(
    icon: String,
    tint: Color = MochiTheme.colorScheme.onSurfaceVariant,
    size: Dp = 19.dp,
) {
    MochiLucideIcon(name = icon, style = MochiIconStyle.Outline, tint = tint, size = size)
}

/**
 * Calm Ocha action button (13dp continuous corners, muted theme accent fill —
 * zero harsh black blocks or chunky generic pills).
 */
@Composable
fun OchaActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    minHeight: Dp = 42.dp,
) {
    val cs = MochiTheme.colorScheme
    val colors = if (primary) {
        ui.feice.mochi.basic.MochiButtonDefaults.colors(MochiButtonStyle.Filled).copy(
            container = cs.primary,
            content = Color.White,
        )
    } else {
        ui.feice.mochi.basic.MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
            container = cs.surfaceContainerHigh,
            content = cs.onSurface,
        )
    }
    MochiButton(
        onClick = onClick,
        enabled = enabled,
        style = if (primary) MochiButtonStyle.Filled else MochiButtonStyle.Tonal,
        colors = colors,
        cornerRadius = 13.dp,
        minHeight = minHeight,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        modifier = modifier,
    ) {
        if (icon != null) {
            MochiLucideIcon(icon, tint = if (primary) Color.White else cs.onSurface, size = 15.dp)
        }
        Text(text, style = MochiTheme.textStyles.labelLarge.copy(fontWeight = FontWeight.Medium))
    }
}

/**
 * Compact pill badge (e.g. "v2.0.0", engine kind).
 */
@Composable
fun StatusPill(
    text: String,
    color: Color = MochiTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val isDark = MochiTheme.colorScheme.isDark
    Box(
        modifier = modifier
            .background(color.copy(alpha = if (isDark) 0.22f else 0.11f), MochiCapsule)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MochiTheme.textStyles.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
            ),
            color = if (isDark) lerp(color, Color.White, 0.25f) else lerp(color, Color.Black, 0.12f),
            maxLines = 1,
        )
    }
}

/**
 * Fanned glass game-card hero illustration for the empty Library screen.
 * Gives Ocha Chan an unmistakable, refined visual centerpiece.
 */
@Composable
fun LibraryEmptyIllustration(accent: Color, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    Box(modifier.size(width = 210.dp, height = 148.dp), contentAlignment = Alignment.Center) {
        // Left tilted card
        Box(
            Modifier
                .offset(x = (-42).dp, y = 10.dp)
                .rotate(-14f)
                .size(width = 86.dp, height = 112.dp)
                .shadow(if (isDark) 0.dp else 10.dp, MochiRoundedRectangle(20.dp), ambientColor = Color.Black.copy(0.08f), spotColor = Color.Black.copy(0.08f))
                .background(
                    Brush.linearGradient(
                        if (isDark) listOf(Color(0xFF282838), Color(0xFF1A1A26))
                        else listOf(Color(0xFFEDF2FF), Color(0xFFDDE7FF)),
                    ),
                    MochiRoundedRectangle(20.dp),
                )
                .border(0.75.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.85f), MochiRoundedRectangle(20.dp)),
        ) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(width = 36.dp, height = 6.dp)
                    .background(Color.White.copy(alpha = if (isDark) 0.14f else 0.8f), MochiCapsule),
            )
        }
        // Right tilted card — dusty sakura rose from ocha_app_icon
        Box(
            Modifier
                .offset(x = 42.dp, y = 10.dp)
                .rotate(14f)
                .size(width = 86.dp, height = 112.dp)
                .shadow(if (isDark) 0.dp else 10.dp, MochiRoundedRectangle(20.dp), ambientColor = Color.Black.copy(0.06f), spotColor = Color.Black.copy(0.06f))
                .background(
                    Brush.linearGradient(
                        if (isDark) listOf(Color(0xFF2D252C), Color(0xFF1E191E))
                        else listOf(Color(0xFFF6ECED), Color(0xFFEBDCDE)),
                    ),
                    MochiRoundedRectangle(20.dp),
                )
                .border(0.75.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.85f), MochiRoundedRectangle(20.dp)),
        ) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(16.dp)
                    .background(Color.White.copy(alpha = if (isDark) 0.16f else 0.85f), CircleShape),
            )
        }
        // Center hero card
        Box(
            Modifier
                .offset(y = (-4).dp)
                .size(width = 98.dp, height = 128.dp)
                .shadow(if (isDark) 0.dp else 20.dp, MochiRoundedRectangle(24.dp), ambientColor = accent.copy(0.28f), spotColor = accent.copy(0.28f))
                .background(
                    Brush.linearGradient(
                        listOf(lerp(accent, Color.White, 0.22f), accent, lerp(accent, Color.Black, 0.14f)),
                        start = Offset.Zero,
                        end = Offset(100f, 340f),
                    ),
                    MochiRoundedRectangle(24.dp),
                )
                .border(1.dp, Color.White.copy(alpha = 0.42f), MochiRoundedRectangle(24.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .background(Color.White.copy(alpha = 0.22f), MochiRoundedRectangle(15.dp))
                    .border(0.5.dp, Color.White.copy(alpha = 0.35f), MochiRoundedRectangle(15.dp)),
                contentAlignment = Alignment.Center,
            ) {
                MochiLucideIcon("gamepad-2", tint = Color.White, size = 25.dp)
            }
        }
    }
}

/**
 * Unboxed, airy iOS 26 empty state — sits directly on the canvas with generous whitespace
 * rather than trapping content inside a heavy dead white card.
 */
@Composable
fun EmptyStateView(
    icon: String,
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    illustration: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (illustration != null) {
            illustration()
            Spacer(Modifier.height(10.dp))
        } else {
            Box(
                Modifier
                    .size(64.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                cs.primary.copy(alpha = if (isDark) 0.22f else 0.14f),
                                cs.primary.copy(alpha = if (isDark) 0.08f else 0.05f),
                            ),
                        ),
                        CircleShape,
                    )
                    .border(0.75.dp, cs.primary.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                MochiLucideIcon(icon, tint = cs.primary, size = 28.dp)
            }
            Spacer(Modifier.height(6.dp))
        }
        Text(
            title,
            style = MochiTheme.textStyles.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                textAlign = TextAlign.Center,
            ),
            color = cs.onSurface,
        )
        if (!subtitle.isNullOrEmpty()) {
            Text(
                subtitle,
                style = MochiTheme.textStyles.subhead.copy(textAlign = TextAlign.Center),
                color = cs.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 280.dp),
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            OchaActionButton(text = actionLabel, onClick = onAction, minHeight = 44.dp)
        }
        if (secondaryLabel != null && onSecondary != null) {
            MochiButton(
                onClick = onSecondary,
                style = MochiButtonStyle.Text,
                minHeight = 36.dp,
            ) {
                Text(secondaryLabel, color = cs.primary)
            }
        }
    }
}

@Composable
fun BootSceneBackdrop(accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        drawRect(
            Brush.verticalGradient(
                listOf(accent.copy(alpha = 0.42f), Color(0xFF0A0D12), Color(0xFF050608)),
            ),
        )
        drawCircle(
            brush = Brush.radialGradient(
                listOf(accent.copy(alpha = 0.25f), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.35f),
                radius = maxOf(size.width, size.height) * 0.65f,
            ),
            radius = maxOf(size.width, size.height) * 0.65f,
            center = Offset(size.width * 0.5f, size.height * 0.35f),
        )
    }
}

private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("M 月 d 日")

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.1f KB".format(bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}

fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "未打开"
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(timestampMs).atZone(zone)
    val today = LocalDate.now(zone)
    return when (dt.toLocalDate()) {
        today -> "今天 ${TIME_FMT.format(dt)}"
        today.minusDays(1) -> "昨天打开"
        else -> DATE_FMT.format(dt)
    }
}

fun formatSyncTime(timestampMs: Long): String =
    if (timestampMs <= 0L) "" else TIME_FMT.format(Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()))
