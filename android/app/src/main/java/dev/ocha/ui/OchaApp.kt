package dev.ocha.ui

import android.app.Activity
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaStore
import dev.ocha.ui.screens.StageMode
import dev.ocha.ui.theme.OchaWallpaperLayer
import dev.ocha.ui.screens.BackgroundSettingsScreen
import dev.ocha.ui.screens.ContainerSettingsScreen
import dev.ocha.ui.screens.ContainerStorageScreen
import dev.ocha.ui.screens.CoverSettingsScreen
import dev.ocha.ui.screens.GlobalPresetScreen
import dev.ocha.ui.screens.ImporterSheet
import dev.ocha.ui.screens.LibraryScreen
import dev.ocha.ui.screens.PluginSettingsScreen
import dev.ocha.ui.screens.PluginsScreen
import dev.ocha.ui.screens.RuntimeScreen
import dev.ocha.ui.screens.SettingsScreen
import dev.ocha.ui.screens.WorkshopScreen
import dev.ocha.ui.screens.AppUpdateDialog
import dev.ocha.ui.theme.OchaIosTheme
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

    fun openRuntime(item: OchaContainer, mode: StageMode = StageMode.PLAY) {
        if (mode == StageMode.PLAY) store.markOpened(item)
        nav.push("runtime/${item.id}/${mode.name}")
    }

    OchaIosTheme(store = store) {
        val isDark = ui.feice.mochi.theme.MochiTheme.colorScheme.isDark
        val hasWallpaper = store.backgroundPath != null && store.backgroundType != null
        val pageBg = if (hasWallpaper) Color.Transparent else ui.feice.mochi.theme.MochiDefaults.groupedBackground()
        Box(Modifier.fillMaxSize()) {
            OchaWallpaperLayer(
                backgroundPath = store.backgroundPath,
                backgroundType = store.backgroundType,
                opacity = store.backgroundOpacity,
                accent = store.accent.primary,
                isDark = isDark,
            )
            MochiNavHost(nav) { route ->
                when {
                    route == "home" -> MochiTabScaffold(
                        items = tabs,
                        state = tabState,
                        background = if (hasWallpaper) ui.feice.mochi.theme.MochiTheme.colorScheme.background.copy(alpha = 0.01f) else pageBg,
                        collapseOnScroll = true,
                        swipeBetweenTabs = true,
                    ) { index ->
                        when (index) {
                            0 -> LibraryScreen(
                                store = store,
                                pickers = pickers,
                                toast = toast,
                                onImport = { importerSheet.show() },
                                onOpen = { openRuntime(it, StageMode.PLAY) },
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
                                onOpenPreset = { nav.push("settings/preset") },
                                onShowUpdate = { showUpdateDialog = true },
                            )
                        }
                    }

                    route.startsWith("container/") -> {
                        val id = route.removePrefix("container/")
                        val item = store.containers.firstOrNull { it.id == id }
                        if (item != null) {
                            ContainerSettingsScreen(
                                store = store,
                                initialItem = item,
                                pickers = pickers,
                                toast = toast,
                                onBack = { nav.pop() },
                                onOpenStorage = { nav.push("storage/$id") },
                                onPreview = { updated, mode -> openRuntime(updated, mode) },
                            )
                        } else {
                            LaunchedEffect(Unit) { nav.pop() }
                        }
                    }

                    route.startsWith("storage/") -> {
                        val id = route.removePrefix("storage/")
                        ContainerStorageScreen(
                            store = store,
                            containerId = id,
                            toast = toast,
                            onBack = { nav.pop() },
                        )
                    }

                    route.startsWith("plugin/") -> {
                        val id = route.removePrefix("plugin/")
                        val plugin = store.available.firstOrNull { it.id == id }
                        if (plugin != null) {
                            PluginSettingsScreen(
                                store = store,
                                plugin = plugin,
                                toast = toast,
                                onBack = { nav.pop() },
                                onPreviewContainer = { item -> openRuntime(item, StageMode.PREVIEW) },
                            )
                        } else {
                            LaunchedEffect(Unit) { nav.pop() }
                        }
                    }

                    route == "settings/background" -> BackgroundSettingsScreen(
                        store = store,
                        pickers = pickers,
                        toast = toast,
                        onBack = { nav.pop() },
                    )

                    route == "settings/cover" -> CoverSettingsScreen(
                        store = store,
                        toast = toast,
                        onBack = { nav.pop() },
                    )

                    route == "settings/preset" -> GlobalPresetScreen(
                        store = store,
                        toast = toast,
                        onBack = { nav.pop() },
                    )

                    route.startsWith("runtime/") -> {
                        val parts = route.removePrefix("runtime/").split('/')
                        val id = parts.getOrNull(0).orEmpty()
                        val mode = runCatching { StageMode.valueOf(parts.getOrNull(1).orEmpty()) }.getOrDefault(StageMode.PLAY)
                        val item = store.containers.firstOrNull { it.id == id }
                        if (item != null) {
                            RuntimeScreen(
                                store = store,
                                container = item,
                                mode = mode,
                                toast = toast,
                                onExit = { nav.pop() },
                            )
                        } else {
                            LaunchedEffect(Unit) { nav.pop() }
                        }
                    }
                }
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
