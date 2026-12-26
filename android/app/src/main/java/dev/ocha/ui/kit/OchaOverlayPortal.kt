package dev.ocha.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex

internal class OchaOverlayEntry(
    val id: Any,
    val zOrder: Float,
    val contentState: MutableState<@Composable () -> Unit>,
)

@Stable
class OchaOverlayRegistry {
    internal val entries = mutableStateListOf<OchaOverlayEntry>()

    internal fun register(entry: OchaOverlayEntry) {
        if (entries.none { it.id === entry.id }) {
            entries.add(entry)
        }
    }

    internal fun unregister(id: Any) {
        entries.removeAll { it.id === id }
    }
}

val LocalOchaOverlayRegistry = compositionLocalOf<OchaOverlayRegistry?> { null }

@Composable
fun OchaOverlayHost(
    registry: OchaOverlayRegistry,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().zIndex(60f)) {
        val sorted = registry.entries.sortedBy { it.zOrder }
        for (entry in sorted) {
            key(entry.id) {
                OchaOverlaySlot(entry)
            }
        }
    }
}

@Composable
private fun OchaOverlaySlot(entry: OchaOverlayEntry) {
    Box(Modifier.fillMaxSize().zIndex(entry.zOrder)) {
        entry.contentState.value.invoke()
    }
}

/**
 * Renders [content] inside the root-level [OchaOverlayHost] above tab bars and navigation bars
 * so liquid-glass sheets, dialogs, and dropdown menus render full-screen and sample the live root backdrop.
 */
@Composable
internal fun OchaOverlayPortal(
    zOrder: Float = 0f,
    content: @Composable () -> Unit,
) {
    val registry = LocalOchaOverlayRegistry.current
    if (registry == null) {
        content()
        return
    }
    val id = remember { Any() }
    // Use neverEqualPolicy() because Compose's ComposableLambdaImpl mutates its internal block in place
    // while keeping the exact same object identity across recompositions.
    val contentState = remember { mutableStateOf(content, neverEqualPolicy()) }
    contentState.value = content
    DisposableEffect(registry, id) {
        val entry = OchaOverlayEntry(id, zOrder, contentState)
        registry.register(entry)
        onDispose { registry.unregister(id) }
    }
}
