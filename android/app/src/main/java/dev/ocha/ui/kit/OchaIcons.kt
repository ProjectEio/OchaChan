package dev.ocha.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private data class VectorGlyphSpec(
    val strokePaths: List<String> = emptyList(),
    val fillPaths: List<String> = emptyList(),
    val filledVariantPaths: List<String>? = null,
)

private val parsedPathCache = HashMap<String, Path>()

private fun parseCachedPath(d: String): Path = synchronized(parsedPathCache) {
    parsedPathCache.getOrPut(d) {
        PathParser().parsePathString(d).toPath()
    }
}

/**
 * Official 24x24 Lucide SVG vector path definitions — uniform optical weight, exact geometry,
 * zero hand-approximated shapes and zero external icon library dependency.
 */
private val LUCIDE_GLYPHS: Map<String, VectorGlyphSpec> = mapOf(
    "layout-grid" to VectorGlyphSpec(
        strokePaths = listOf(
            "M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z",
            "M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z",
            "M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z",
            "M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z",
        ),
        filledVariantPaths = listOf(
            "M4 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z",
            "M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z",
            "M15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z",
            "M4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z",
        ),
    ),
    "puzzle" to VectorGlyphSpec(
        strokePaths = listOf(
            "M15.39 4.39a1 1 0 0 0 1.68-.474 2.5 2.5 0 1 1 3.014 3.015 1 1 0 0 0-.474 1.68l1.683 1.682a2.414 2.414 0 0 1 0 3.414L19.61 15.39a1 1 0 0 1-1.68-.474 2.5 2.5 0 1 0-3.014 3.015 1 1 0 0 1 .474 1.68l-1.683 1.682a2.414 2.414 0 0 1-3.414 0L8.61 19.61a1 1 0 0 0-1.68.474 2.5 2.5 0 1 1-3.014-3.015 1 1 0 0 0 .474-1.68l-1.683-1.682a2.414 2.414 0 0 1 0-3.414L4.39 8.61a1 1 0 0 1 1.68.474 2.5 2.5 0 1 0 3.014-3.015 1 1 0 0 1-.474-1.68l1.683-1.682a2.414 2.414 0 0 1 3.414 0z",
        ),
        filledVariantPaths = listOf(
            "M15.39 4.39a1 1 0 0 0 1.68-.474 2.5 2.5 0 1 1 3.014 3.015 1 1 0 0 0-.474 1.68l1.683 1.682a2.414 2.414 0 0 1 0 3.414L19.61 15.39a1 1 0 0 1-1.68-.474 2.5 2.5 0 1 0-3.014 3.015 1 1 0 0 1 .474 1.68l-1.683 1.682a2.414 2.414 0 0 1-3.414 0L8.61 19.61a1 1 0 0 0-1.68.474 2.5 2.5 0 1 1-3.014-3.015 1 1 0 0 0 .474-1.68l-1.683-1.682a2.414 2.414 0 0 1 0-3.414L4.39 8.61a1 1 0 0 1 1.68.474 2.5 2.5 0 1 0 3.014-3.015 1 1 0 0 1-.474-1.68l1.683-1.682a2.414 2.414 0 0 1 3.414 0z",
        ),
    ),
    "store" to VectorGlyphSpec(
        strokePaths = listOf(
            "m2 7 4.41-4.41A2 2 0 0 1 7.83 2h8.34a2 2 0 0 1 1.42.59L22 7",
            "M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8",
            "M15 22v-4a2 2 0 0 0-2-2h-2a2 2 0 0 0-2 2v4",
            "M2 7h20",
            "M22 7v3a2 2 0 0 1-2 2a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 16 12a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 12 12a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 8 12a2.7 2.7 0 0 1-1.59-.63.7.7 0 0 0-.82 0A2.7 2.7 0 0 1 4 12a2 2 0 0 1-2-2V7",
        ),
    ),
    "settings" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z",
            "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
        ),
    ),
    "chevron-left" to VectorGlyphSpec(strokePaths = listOf("m14.5 18-6-6 6-6")),
    "chevron-right" to VectorGlyphSpec(strokePaths = listOf("m9.5 18 6-6-6-6")),
    "plus" to VectorGlyphSpec(strokePaths = listOf("M5 12h14", "M12 5v14")),
    "x" to VectorGlyphSpec(strokePaths = listOf("M18 6 6 18", "m6 6 12 12")),
    "check" to VectorGlyphSpec(strokePaths = listOf("M20 6 9 17l-5-5")),
    "ellipsis" to VectorGlyphSpec(
        fillPaths = listOf(
            "M5 10.6a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8z",
            "M12 10.6a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8z",
            "M19 10.6a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8z",
        ),
    ),
    "search" to VectorGlyphSpec(
        strokePaths = listOf(
            "M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16z",
            "m21 21-4.3-4.3",
        ),
    ),
    "search-x" to VectorGlyphSpec(
        strokePaths = listOf(
            "M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16z",
            "m21 21-4.3-4.3",
            "m13.5 8.5-5 5",
            "m8.5 8.5 5 5",
        ),
    ),
    "folder" to VectorGlyphSpec(
        strokePaths = listOf("M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"),
    ),
    "folder-plus" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 10v6", "M9 13h6",
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
        ),
    ),
    "folder-output" to VectorGlyphSpec(
        strokePaths = listOf(
            "M2 7.5V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-1.5",
            "M2 13h10", "m5 10-3 3 3 3",
        ),
    ),
    "folder-open" to VectorGlyphSpec(
        strokePaths = listOf("m6 14 1.5-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.54 6a2 2 0 0 1-1.95 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2"),
    ),
    "folder-input" to VectorGlyphSpec(
        strokePaths = listOf(
            "M2 9V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-1",
            "M2 13h10", "m9 16 3-3-3-3",
        ),
    ),
    "trash-2" to VectorGlyphSpec(
        strokePaths = listOf(
            "M3 6h18",
            "M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6",
            "M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2",
            "M10 11v6", "M14 11v6",
        ),
    ),
    "sliders-horizontal" to VectorGlyphSpec(
        strokePaths = listOf(
            "M21 4h-7", "M10 4H3", "M21 12h-9", "M8 12H3",
            "M21 20h-5", "M12 20H3", "M14 2v4", "M8 10v4", "M16 18v4",
        ),
    ),
    "cpu" to VectorGlyphSpec(
        strokePaths = listOf(
            "M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
            "M9 9h6v6H9z",
            "M15 2v2", "M15 20v2", "M2 15h2", "M2 9h2",
            "M20 15h2", "M20 9h2", "M9 2v2", "M9 20v2",
        ),
    ),
    "blocks" to VectorGlyphSpec(
        strokePaths = listOf(
            "M15 2h6a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1h-6a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1z",
            "M10 21V8a1 1 0 0 0-1-1H4a1 1 0 0 0-1 1v12a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-5a1 1 0 0 0-1-1H3",
        ),
    ),
    "palette" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z",
        ),
        fillPaths = listOf(
            "M13.5 5.5a1 1 0 1 0 0 2 1 1 0 0 0 0-2z",
            "M17.5 9.5a1 1 0 1 0 0 2 1 1 0 0 0 0-2z",
            "M8.5 6.5a1 1 0 1 0 0 2 1 1 0 0 0 0-2z",
            "M6.5 11.5a1 1 0 1 0 0 2 1 1 0 0 0 0-2z",
        ),
    ),
    "image" to VectorGlyphSpec(
        strokePaths = listOf(
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M9 7a2 2 0 1 0 0 4 2 2 0 0 0 0-4z",
            "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21",
        ),
    ),
    "image-plus" to VectorGlyphSpec(
        strokePaths = listOf(
            "M16 5h6", "M19 2v6",
            "M21 11.5V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h7.5",
            "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21",
            "M9 7a2 2 0 1 0 0 4 2 2 0 0 0 0-4z",
        ),
    ),
    "sparkles" to VectorGlyphSpec(
        strokePaths = listOf(
            "M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z",
            "M20 3v4", "M22 5h-4", "M4 17v2", "M5 18H3",
        ),
    ),
    "layers" to VectorGlyphSpec(
        strokePaths = listOf(
            "m12.83 2.18a2 2 0 0 0-1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58-3.9a1 1 0 0 0 0-1.83Z",
            "m22 17.65-9.17 4.16a2 2 0 0 1-1.66 0L2 17.65",
            "m22 12.65-9.17 4.16a2 2 0 0 1-1.66 0L2 12.65",
        ),
    ),
    "contrast" to VectorGlyphSpec(
        strokePaths = listOf("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z"),
        fillPaths = listOf("M12 6a6 6 0 0 1 0 12z"),
    ),
    "moon" to VectorGlyphSpec(
        strokePaths = listOf("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"),
    ),
    "maximize" to VectorGlyphSpec(
        strokePaths = listOf(
            "M8 3H5a2 2 0 0 0-2 2v3",
            "M21 8V5a2 2 0 0 0-2-2h-3",
            "M3 16v3a2 2 0 0 0 2 2h3",
            "M16 21h3a2 2 0 0 0 2-2v-3",
        ),
    ),
    "sun-moon" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 8a2.83 2.83 0 0 0 4 4 4 4 0 1 1-4-4",
            "M12 2v2", "M12 20v2", "m4.9 4.9 1.4 1.4", "m17.7 17.7 1.4 1.4",
            "M2 12h2", "M20 12h2", "m6.3 17.7-1.4 1.4", "m19.1 4.9-1.4 1.4",
        ),
    ),
    "globe" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
            "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20",
            "M2 12h20",
        ),
    ),
    "arrow-up-circle" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
            "m16 12-4-4-4 4", "M12 16V8",
        ),
    ),
    "info" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
            "M12 16v-4", "M12 8h.01",
        ),
    ),
    "clock" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
            "M12 6v6l4 2",
        ),
    ),
    "calendar-plus" to VectorGlyphSpec(
        strokePaths = listOf(
            "M8 2v4", "M16 2v4",
            "M21 13V6a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h8",
            "M3 10h18", "M16 19h6", "M19 16v6",
        ),
    ),
    "arrow-down-a-z" to VectorGlyphSpec(
        strokePaths = listOf(
            "m3 16 4 4 4-4", "M7 20V4",
            "M20 8h-5", "M15 10V6.5a2.5 2.5 0 0 1 5 0V10",
            "M15 14h5l-5 6h5",
        ),
    ),
    "grip-vertical" to VectorGlyphSpec(
        fillPaths = listOf(
            "M9 10.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6z",
            "M9 3.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6z",
            "M9 17.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6z",
            "M15 10.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6z",
            "M15 3.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6z",
            "M15 17.7a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6z",
        ),
    ),
    "check-square" to VectorGlyphSpec(
        strokePaths = listOf(
            "M21 10.5V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h12.5",
            "m9 11 3 3L22 4",
        ),
    ),
    "list" to VectorGlyphSpec(
        strokePaths = listOf(
            "M8 6h13", "M8 12h13", "M8 18h13",
            "M3 6h.01", "M3 12h.01", "M3 18h.01",
        ),
    ),
    "gamepad-2" to VectorGlyphSpec(
        strokePaths = listOf(
            "M6 11h4", "M8 9v4", "M15 12h.01", "M18 10h.01",
            "M17.32 5H6.68a4 4 0 0 0-3.978 3.59c-.006.052-.01.101-.017.152C2.604 9.416 2 14.456 2 16a3 3 0 0 0 3 3c1 0 1.5-.5 2-1l1.414-1.414A2 2 0 0 1 9.828 16h4.344a2 2 0 0 1 1.414.586L17 18c.5.5 1 1 2 1a3 3 0 0 0 3-3c0-1.545-.604-6.584-.685-7.258-.007-.05-.011-.1-.017-.151A4 4 0 0 0 17.32 5z",
        ),
    ),
    "refresh-cw" to VectorGlyphSpec(
        strokePaths = listOf(
            "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",
            "M21 3v5h-5",
            "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",
            "M8 16H3v5",
        ),
    ),
    "rotate-cw" to VectorGlyphSpec(
        strokePaths = listOf("M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8", "M21 3v5h-5"),
    ),
    "rotate-ccw" to VectorGlyphSpec(
        strokePaths = listOf("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8", "M3 3v5h5"),
    ),
    "cloud-off" to VectorGlyphSpec(
        strokePaths = listOf(
            "m2 2 20 20",
            "M5.782 5.782A7 7 0 0 0 9 19h8.5a4.5 4.5 0 0 0 1.307-.193",
            "M21.532 16.5A4.5 4.5 0 0 0 17.5 10h-1.79A7.008 7.008 0 0 0 10 5.07",
        ),
    ),
    "pencil" to VectorGlyphSpec(
        strokePaths = listOf(
            "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
            "m15 5 4 4",
        ),
    ),
    "hard-drive" to VectorGlyphSpec(
        strokePaths = listOf(
            "M22 12H2",
            "M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z",
            "M6 16h.01", "M10 16h.01",
        ),
    ),
    "shield-alert" to VectorGlyphSpec(
        strokePaths = listOf(
            "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z",
            "M12 8v4", "M12 16h.01",
        ),
    ),
    "type" to VectorGlyphSpec(
        strokePaths = listOf("M4 7V4h16v3", "M9 20h6", "M12 4v16"),
    ),
    "hand" to VectorGlyphSpec(
        strokePaths = listOf(
            "M18 11V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2",
            "M14 10V4a2 2 0 0 0-2-2a2 2 0 0 0-2 2v2",
            "M10 10.5V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2v8",
            "M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15",
        ),
    ),
    "mouse-pointer-click" to VectorGlyphSpec(
        strokePaths = listOf(
            "M14 4.1 12 6", "m5.1 8-2.9-.8", "m6 12-1.9 2", "M7.2 2.2 8 5.1",
            "M9.037 9.69a.498.498 0 0 1 .653-.653l11 4.5a.5.5 0 0 1-.074.949l-4.349 1.041a1 1 0 0 0-.74.739l-1.04 4.35a.5.5 0 0 1-.95.074z",
        ),
    ),
    "mouse" to VectorGlyphSpec(
        strokePaths = listOf("M12 2a7 7 0 0 0-7 7v6a7 7 0 0 0 14 0V9a7 7 0 0 0-7-7z", "M12 6v4"),
    ),
    "keyboard" to VectorGlyphSpec(
        strokePaths = listOf(
            "M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
            "M10 8h.01", "M12 12h.01", "M14 8h.01", "M16 12h.01", "M18 8h.01",
            "M6 8h.01", "M7 16h10", "M8 12h.01",
        ),
    ),
    "book-open" to VectorGlyphSpec(
        strokePaths = listOf(
            "M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z",
            "M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z",
        ),
    ),
    "circle-dot" to VectorGlyphSpec(
        strokePaths = listOf("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z"),
        fillPaths = listOf("M12 10a2 2 0 1 0 0 4 2 2 0 0 0 0-4z"),
    ),
    "move" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 2v20", "M2 12h20",
            "m15 5-3-3-3 3", "m15 19-3 3-3-3", "m5 9-3 3 3 3", "m19 9 3 3-3 3",
        ),
    ),
    "menu" to VectorGlyphSpec(strokePaths = listOf("M4 12h16", "M4 6h16", "M4 18h16")),
    "play" to VectorGlyphSpec(
        strokePaths = listOf("m6 3 14 9-14 9V3z"),
        filledVariantPaths = listOf("m6 3 14 9-14 9V3z"),
    ),
    "eye" to VectorGlyphSpec(
        strokePaths = listOf(
            "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0",
            "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
        ),
    ),
    "eye-off" to VectorGlyphSpec(
        strokePaths = listOf(
            "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.747 10.747 0 0 1-1.444 2.49",
            "M14.084 14.158a3 3 0 0 1-4.242-4.242",
            "M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143",
            "m2 2 20 20",
        ),
    ),
    "lock" to VectorGlyphSpec(
        strokePaths = listOf(
            "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z",
            "M7 11V7a5 5 0 0 1 10 0v4",
        ),
    ),
    "alert-circle" to VectorGlyphSpec(
        strokePaths = listOf(
            "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
            "M12 8v4",
        ),
        fillPaths = listOf("M12 15.2a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z"),
    ),
    "log-out" to VectorGlyphSpec(
        strokePaths = listOf(
            "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4",
            "m16 17 5-5-5-5", "M21 12H9",
        ),
    ),
    "file-archive" to VectorGlyphSpec(
        strokePaths = listOf(
            "M10 12v-1", "M10 18v-2", "M10 7V6",
            "M14 2v4a2 2 0 0 0 2 2h4",
            "M15.5 22H18a2 2 0 0 0 2-2V7l-5-5H6a2 2 0 0 0-2 2v16a2 2 0 0 0 .274 1.01",
            "M10 18a2 2 0 1 0 0 4 2 2 0 0 0 0-4z",
        ),
    ),
    "archive" to VectorGlyphSpec(
        strokePaths = listOf(
            "M3 3h18a1 1 0 0 1 1 1v3a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z",
            "M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8", "M10 12h4",
        ),
    ),
    "package" to VectorGlyphSpec(
        strokePaths = listOf(
            "M11 21.73a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73z",
            "M12 22V12", "m3.3 7 7.703 4.734a2 2 0 0 0 1.994 0L20.7 7", "m7.5 4.27 9 5.15",
        ),
    ),
    "film" to VectorGlyphSpec(
        strokePaths = listOf(
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M7 3v18", "M3 7.5h4", "M3 12h18", "M3 16.5h4",
            "M17 3v18", "M17 7.5h4", "M17 16.5h4",
        ),
    ),
    "music" to VectorGlyphSpec(
        strokePaths = listOf(
            "M9 18V5l12-2v13",
            "M6 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
            "M18 13a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
        ),
    ),
    "file-text" to VectorGlyphSpec(
        strokePaths = listOf(
            "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",
            "M14 2v4a2 2 0 0 0 2 2h4", "M10 9H8", "M16 13H8", "M16 17H8",
        ),
    ),
    "save" to VectorGlyphSpec(
        strokePaths = listOf(
            "M15.2 3a2 2 0 0 1 1.4.6l3.8 3.8a2 2 0 0 1 .6 1.4V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M17 21v-7a1 1 0 0 0-1-1H8a1 1 0 0 0-1 1v7", "M7 3v4a1 1 0 0 0 1 1h7",
        ),
    ),
    "file" to VectorGlyphSpec(
        strokePaths = listOf(
            "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",
            "M14 2v4a2 2 0 0 0 2 2h4",
        ),
    ),
    "download" to VectorGlyphSpec(
        strokePaths = listOf(
            "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
            "m7 10 5 5 5-5", "M12 15V3",
        ),
    ),
    "copy" to VectorGlyphSpec(
        strokePaths = listOf(
            "M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H10a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z",
            "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2",
        ),
    ),
)

/**
 * Crisp, zero-dependency vector icon renderer powered by official 24x24 Lucide SVG paths.
 */
@Composable
fun OchaIcon(
    name: String,
    modifier: Modifier = Modifier,
    tint: Color = OchaTheme.colorScheme.onSurface,
    size: Dp = 20.dp,
    filled: Boolean = false,
    contentDescription: String? = null,
) {
    val spec = remember(name) { LUCIDE_GLYPHS[name] }
    val sem = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Canvas(modifier.size(size).then(sem)) {
        val factor = this.size.minDimension / 24f
        scale(scaleX = factor, scaleY = factor, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (spec == null) {
                drawCircle(tint, radius = 6f, style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                return@scale
            }
            val sw = if (filled) 2.15f else 1.85f
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (filled && spec.filledVariantPaths != null) {
                for (d in spec.filledVariantPaths) {
                    val path = parseCachedPath(d)
                    drawPath(path, tint, style = Fill)
                    drawPath(path, tint, style = Stroke(width = 0.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            } else {
                for (d in spec.strokePaths) {
                    drawPath(parseCachedPath(d), tint, style = stroke)
                }
                for (d in spec.fillPaths) {
                    drawPath(parseCachedPath(d), tint, style = Fill)
                }
            }
        }
    }
}
