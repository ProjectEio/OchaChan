package dev.ocha.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ocha.NativeBridge
import dev.ocha.core.ContainerProfile
import dev.ocha.core.ContainerStorageSnapshot
import dev.ocha.core.CoverArt
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaPlugin
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.core.ScreenDirection
import dev.ocha.core.searchPlugins
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.CoverArtwork
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.formatBytes
import dev.ocha.ui.kit.OchaBackButton
import dev.ocha.ui.kit.OchaBarButton
import dev.ocha.ui.kit.OchaCapsule
import dev.ocha.ui.kit.OchaCompactTitleScaffold
import dev.ocha.ui.kit.OchaDialog
import dev.ocha.ui.kit.OchaDialogAction
import dev.ocha.ui.kit.OchaDialogActionRole
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaListButton
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSearchBar
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaSheet
import dev.ocha.ui.kit.OchaSheetContent
import dev.ocha.ui.kit.OchaSheetHeader
import dev.ocha.ui.kit.OchaSwitch
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTextField
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.ochaPressScale
import dev.ocha.ui.kit.rememberOchaSheetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ContainerSettingsScreen(
    store: OchaStore,
    initialItem: OchaContainer,
    pickers: OchaPickers,
    toast: OchaToastState,
    onBack: () -> Unit,
    onOpenStorage: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    var draft by remember(initialItem.id) { mutableStateOf(initialItem) }
    var tabIndex by remember { mutableIntStateOf(0) }
    var activeConfigPlugin by remember { mutableStateOf<OchaPlugin?>(null) }
    var storageSnap by remember { mutableStateOf<ContainerStorageSnapshot?>(null) }
    var showSavePrompt by remember { mutableStateOf(false) }

    BackHandler(enabled = activeConfigPlugin != null) {
        activeConfigPlugin = null
    }

    BackHandler(enabled = activeConfigPlugin == null && draft != initialItem) {
        showSavePrompt = true
    }

    val nameSheet = rememberOchaSheetState()
    val coverSheet = rememberOchaSheetState()
    val groupSheet = rememberOchaSheetState()
    val engineSheet = rememberOchaSheetState()

    val isDirty = draft != initialItem

    LaunchedEffect(initialItem.id) {
        storageSnap = withContext(Dispatchers.IO) {
            runCatching { store.storage.inspectContainer(initialItem.id) }.getOrNull()
        }
    }

    fun updateProfile(transform: (ContainerProfile) -> ContainerProfile) {
        draft = draft.copy(profile = transform(draft.profile))
    }

    val curEngine = store.engineFor(draft.id)

    fun containerControlsFor(plugin: OchaPlugin): List<NativeBridge.PluginControl> = plugin.containerConfigs

    AnimatedContent(
        targetState = activeConfigPlugin,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 6 } + fadeOut(tween(150)))
            } else {
                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 6 } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(150)))
            }
        },
        label = "containerExtensionDetail",
    ) { configPlugin ->
    if (configPlugin != null) {
        val controls = containerControlsFor(configPlugin)
        val saved = draft.profile.pluginConfig[configPlugin.id]
            ?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }
            ?.toMap()
            .orEmpty()
        val ctrlIds = controls.map { it.id }.toSet()
        val hasOverride = saved.keys.any { it in ctrlIds }
        val globalFallback = store.globalPluginConfig(configPlugin.id)
        val kindLabel = if (configPlugin.kind == PluginKind.ENGINES) {
            classifyEngine(configPlugin).label
        } else {
            configPlugin.kind.label
        }

        OchaCompactTitleScaffold(
            title = configPlugin.label,
            navigationIcon = { OchaBackButton(onClick = { activeConfigPlugin = null }) },
            actions = {
                if (isDirty) {
                    OchaBarButton(
                        text = "保存",
                        onClick = {
                            store.updateContainer(draft)
                            toast.show("已保存")
                            activeConfigPlugin = null
                            onBack()
                        },
                    )
                }
            },
            contentSpacing = 20.dp,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val badgeShape = OchaRoundedRectangle(14.dp)
                    val accent = if (configPlugin.kind == PluginKind.ENGINES) cs.primary else cs.green
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(badgeShape)
                            .background(accent.copy(alpha = if (cs.isDark) 0.22f else 0.12f), badgeShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        OchaIcon(
                            if (configPlugin.kind == PluginKind.ENGINES) "cpu" else "blocks",
                            tint = accent,
                            size = 20.dp,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        OchaText(
                            configPlugin.label,
                            style = OchaTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface,
                        )
                        OchaText(
                            "$kindLabel  v${configPlugin.version}",
                            style = OchaTheme.textStyles.footnote,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                if (configPlugin.description.isNotBlank()) {
                    OchaText(
                        configPlugin.description,
                        style = OchaTheme.textStyles.subhead,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            if (controls.isEmpty()) {
                OchaListSection(header = "容器配置") {
                    OchaListRow(title = "无可调配置项", enabled = false)
                }
            } else {
                OchaListSection(header = "容器配置") {
                    PluginConfigControlRows(
                        controls = controls,
                        values = saved,
                        fallbackValues = globalFallback,
                        onChange = { ctrlId, value ->
                            updateProfile { p ->
                                val next = p.pluginConfig.toMutableMap()
                                val inner = (next[configPlugin.id] ?: emptyMap()).toMutableMap()
                                inner[ctrlId.toString()] = value
                                next[configPlugin.id] = inner
                                p.copy(pluginConfig = next)
                            }
                        },
                    )
                }
                if (hasOverride) {
                    OchaListSection {
                        OchaListButton(
                            text = "恢复全局默认",
                            centered = true,
                            onClick = {
                                updateProfile { p ->
                                    val cur = p.pluginConfig[configPlugin.id].orEmpty()
                                    val remaining = cur.filterKeys { k -> (k.toIntOrNull() ?: -1) !in ctrlIds }
                                    val next = p.pluginConfig.toMutableMap()
                                    if (remaining.isEmpty()) next.remove(configPlugin.id) else next[configPlugin.id] = remaining
                                    p.copy(pluginConfig = next)
                                }
                                toast.show("已恢复全局默认")
                            },
                        )
                    }
                }
            }
        }
    } else {
    OchaCompactTitleScaffold(
        title = "容器设置",
        navigationIcon = {
            OchaBackButton(onClick = { if (isDirty) showSavePrompt = true else onBack() })
        },
        actions = {
            if (isDirty) {
                OchaBarButton(
                    text = "保存",
                    onClick = {
                        store.updateContainer(draft)
                        toast.show("已保存")
                        onBack()
                    },
                )
            }
        },
        contentSpacing = 18.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val posterShape = OchaRoundedRectangle(14.dp)
            Box(
                modifier = Modifier
                    .width(78.dp)
                    .aspectRatio(0.72f)
                    .shadow(
                        elevation = 8.dp,
                        shape = posterShape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.4f else 0.10f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.4f else 0.10f),
                    )
                    .clip(posterShape)
                    .clickable { coverSheet.show() },
            ) {
                CoverArtwork(draft, Modifier.fillMaxSize(), cornerRadius = 14.dp)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OchaText(
                    draft.name,
                    style = OchaTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { nameSheet.show() },
                )
                OchaText(
                    "${draft.profile.direction.label}  ${draft.group ?: OchaStore.UNGROUPED}",
                    style = OchaTheme.textStyles.footnote,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HeroMiniPill(
                        icon = "image",
                        label = "更换封面",
                        onClick = { coverSheet.show() },
                    )
                }
            }
        }

        OchaSegmentedControl(
            selectedIndex = tabIndex,
            onSelect = { tabIndex = it },
            items = listOf("基础", "画面", "扩展"),
            modifier = Modifier.fillMaxWidth(),
        )

        AnimatedContent(
            targetState = tabIndex,
            transitionSpec = { fadeIn(tween(150, delayMillis = 60)) togetherWith fadeOut(tween(60)) },
            label = "containerSettingsTab",
        ) { page ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (page) {
                    0 -> {
                        val snap = storageSnap
                        OchaListSection {
                            OchaListRow(
                                title = "名称",
                                value = draft.name,
                                leading = { OchaGlyph("pencil") },
                                chevron = true,
                                onClick = { nameSheet.show() },
                            )
                            OchaListDivider(startIndent = 50.dp)
                            OchaListRow(
                                title = "分组",
                                value = draft.group ?: OchaStore.UNGROUPED,
                                leading = { OchaGlyph("folder") },
                                chevron = true,
                                onClick = { groupSheet.show() },
                            )
                            OchaListDivider(startIndent = 50.dp)
                            OchaListRow(
                                title = "存储文件",
                                value = if (snap == null) "读取中…" else formatBytes(snap.bytes),
                                leading = { OchaGlyph("hard-drive") },
                                loading = snap == null,
                                chevron = snap != null,
                                onClick = onOpenStorage,
                            )
                        }
                        OchaListSection {
                            OchaListRow(
                                title = "记录打开时间",
                                leading = { OchaGlyph("clock") },
                                trailing = { OchaSwitch(draft.profile.recordHistory, { v -> updateProfile { it.copy(recordHistory = v) } }) },
                            )
                            OchaListDivider(startIndent = 50.dp)
                            OchaListRow(
                                title = "退出前确认",
                                leading = { OchaGlyph("shield-alert") },
                                trailing = { OchaSwitch(draft.profile.confirmExit, { v -> updateProfile { it.copy(confirmExit = v) } }) },
                            )
                        }
                    }

                    1 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionCaption("屏幕方向")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (dir in ScreenDirection.entries) {
                                    DirectionTile(
                                        direction = dir,
                                        selected = draft.profile.direction == dir,
                                        onClick = { updateProfile { it.copy(direction = dir) } },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        OchaListSection {
                            OchaListRow(
                                title = "容器封面",
                                value = draft.cover.origin.label,
                                leading = { OchaGlyph("image") },
                                chevron = true,
                                onClick = { coverSheet.show() },
                            )
                        }
                    }

                    else -> {
                        val engControls = curEngine?.let { containerControlsFor(it) }.orEmpty()
                        OchaListSection(header = "运行引擎") {
                            OchaListRow(
                                title = curEngine?.label ?: "未选择",
                                subtitle = curEngine?.let { "v${it.version}" },
                                leading = { OchaGlyph("cpu", tint = if (curEngine != null) cs.primary else cs.onSurfaceVariant) },
                                chevron = true,
                                onClick = { engineSheet.show() },
                            )
                            if (curEngine != null && engControls.isNotEmpty()) {
                                OchaListDivider(startIndent = 50.dp)
                                OchaListRow(
                                    title = "引擎配置",
                                    leading = { OchaGlyph("sliders-horizontal") },
                                    chevron = true,
                                    onClick = { activeConfigPlugin = curEngine },
                                )
                            }
                        }

                        val featurePlugins = store.available.filter { it.kind == PluginKind.PLUGINS }
                        OchaListSection(header = "功能插件") {
                            if (featurePlugins.isEmpty()) {
                                OchaListRow(title = "暂无功能插件", enabled = false)
                            } else {
                                featurePlugins.forEachIndexed { idx, p ->
                                    if (idx > 0) OchaListDivider()
                                    val on = store.pluginEnabled(p.id, draft.id)
                                    val pControls = containerControlsFor(p)
                                    val canConfig = on && pControls.isNotEmpty()
                                    OchaListRow(
                                        title = p.label,
                                        subtitle = "v${p.version}",
                                        onClick = if (canConfig) ({ activeConfigPlugin = p }) else null,
                                        trailing = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                OchaSwitch(on, { store.setPluginEnabled(p.id, draft.id, it) })
                                                if (canConfig) {
                                                    OchaIcon(
                                                        "chevron-right",
                                                        tint = cs.onSurfaceVariant.copy(alpha = 0.45f),
                                                        size = 16.dp,
                                                    )
                                                }
                                            }
                                        },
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
    }

    OchaSheet(state = nameSheet) {
        var text by remember(draft.name) { mutableStateOf(draft.name) }
        OchaSheetHeader(title = "名称")
        OchaSheetContent {
            OchaTextField(
                value = text,
                onValueChange = { if (it.length <= 80) text = it },
                placeholder = "输入名称",
                modifier = Modifier.fillMaxWidth(),
            )
            OchaActionButton(
                text = "确定",
                onClick = { draft = draft.copy(name = text.trim()); nameSheet.hide() },
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    OchaSheet(state = coverSheet) {
        OchaSheetHeader(title = "封面")
        OchaSheetContent {
            OchaListSection {
                OchaListRow(
                    title = "从相册选择",
                    leading = { OchaGlyph("image-plus") },
                    chevron = true,
                    onClick = {
                        coverSheet.hide()
                        pickers.pickCover { uri ->
                            scope.launch {
                                runCatching {
                                    val path = store.covers.importFromUri(uri)
                                    draft = draft.copy(chosenCover = CoverArt.manual(path))
                                    toast.show("已更新封面")
                                }.onFailure { toast.show(it.message ?: "更换封面失败") }
                            }
                        }
                    },
                )
                OchaListDivider(startIndent = 50.dp)
                OchaListRow(
                    title = "自动匹配封面",
                    leading = { OchaGlyph("sparkles") },
                    onClick = {
                        draft = draft.copy(chosenCover = null)
                        coverSheet.hide()
                    },
                )
                OchaListDivider(startIndent = 50.dp)
                OchaListRow(
                    title = "使用默认插画",
                    leading = { OchaGlyph("palette") },
                    onClick = {
                        draft = draft.copy(chosenCover = CoverArt.DEFAULT)
                        coverSheet.hide()
                    },
                )
            }
        }
    }

    OchaSheet(state = groupSheet) {
        OchaSheetHeader(title = "分组")
        OchaSheetContent {
            OchaListSection {
                OchaListRow(
                    title = OchaStore.UNGROUPED,
                    checked = draft.group == null,
                    onClick = { draft = draft.copy(group = null); groupSheet.hide() },
                )
                for (g in store.groups) {
                    OchaListDivider()
                    OchaListRow(
                        title = g,
                        checked = draft.group == g,
                        onClick = { draft = draft.copy(group = g); groupSheet.hide() },
                    )
                }
            }
        }
    }

    // Searchable Engine Picker Sheet (handles 95+ engines smoothly and updates reactively!)
    OchaSheet(state = engineSheet) {
        var engineQuery by remember { mutableStateOf("") }
        val currentId = store.engineFor(draft.id)?.id
        val engines = remember(store.available, engineQuery, currentId) {
            val all = store.available.filter { it.kind == PluginKind.ENGINES }
            val filtered = searchPlugins(all, engineQuery) { Triple(it.id, it.label, it.description) }
            filtered.sortedWith(
                compareByDescending<dev.ocha.core.OchaPlugin> { it.id == currentId }
                    .thenBy { it.label.lowercase() },
            )
        }
        OchaSheetHeader(title = "选择引擎")
        OchaSheetContent {
            if (store.available.count { it.kind == PluginKind.ENGINES } > 6) {
                OchaSearchBar(
                    query = engineQuery,
                    onQueryChange = { engineQuery = it },
                    placeholder = "搜索引擎名称",
                )
            }
            OchaListSection {
                if (engineQuery.isBlank()) {
                    OchaListRow(
                        title = "不使用",
                        checked = currentId == null,
                        onClick = {
                            store.setContainerEngine(draft.id, null)
                            toast.show("已取消引擎")
                            engineSheet.hide()
                        },
                    )
                }
                engines.forEachIndexed { idx, e ->
                    if (engineQuery.isBlank() || idx > 0) OchaListDivider()
                    OchaListRow(
                        title = e.label,
                        subtitle = "v${e.version}",
                        checked = currentId == e.id,
                        onClick = {
                            store.setContainerEngine(draft.id, e.id)
                            toast.show("已切换至 ${e.label}")
                            engineSheet.hide()
                        },
                    )
                }
            }
        }
    }

    OchaDialog(
        visible = showSavePrompt,
        onDismissRequest = { showSavePrompt = false },
        title = "保存更改？",
        actions = listOf(
            OchaDialogAction("放弃", OchaDialogActionRole.Destructive) { onBack() },
            OchaDialogAction("取消", OchaDialogActionRole.Cancel),
            OchaDialogAction("保存", OchaDialogActionRole.Primary) {
                store.updateContainer(draft)
                onBack()
            },
        ),
    )
}

@Composable
private fun HeroMiniPill(
    icon: String,
    label: String,
    onClick: () -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val hasWallpaper = OchaTheme.glass.hasWallpaper
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = Modifier
            .height(34.dp)
            .ochaPressScale(interaction, pressedScale = 0.94f)
            .clip(OchaCapsule)
            .background(
                when {
                    hasWallpaper -> cs.surface
                    cs.isDark -> cs.surfaceContainerHigh
                    else -> Color(0xFFE7E7EC)
                },
                OchaCapsule,
            )
            .border(0.6.dp, cs.outlineVariant, OchaCapsule)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        OchaIcon(icon, tint = cs.onSurface, size = 14.dp)
        OchaText(
            label,
            style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
            color = cs.onSurface,
        )
    }
}

@Composable
private fun SectionCaption(text: String) {
    OchaText(
        text,
        style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
        color = OchaTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 6.dp),
    )
}

@Composable
private fun DirectionTile(
    direction: ScreenDirection,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val bg by animateColorAsState(
        when {
            selected -> cs.primary.copy(alpha = if (isDark) 0.22f else 0.11f)
            else -> cs.surface
        },
        label = "dirBg",
    )
    val fg by animateColorAsState(
        if (selected) cs.primary else cs.onSurfaceVariant,
        label = "dirFg",
    )
    val shape = OchaRoundedRectangle(18.dp)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier = modifier
            .ochaPressScale(interaction, pressedScale = 0.96f)
            .clip(shape)
            .background(bg, shape)
            .border(0.6.dp, if (selected) cs.primary.copy(0.35f) else cs.outlineVariant, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
            when (direction) {
                ScreenDirection.LANDSCAPE -> Box(
                    Modifier
                        .size(width = 34.dp, height = 22.dp)
                        .border(1.8.dp, fg, OchaRoundedRectangle(5.dp)),
                )
                ScreenDirection.PORTRAIT -> Box(
                    Modifier
                        .size(width = 18.dp, height = 26.dp)
                        .border(1.8.dp, fg, OchaRoundedRectangle(5.dp)),
                )
                ScreenDirection.AUTO -> OchaIcon("rotate-cw", tint = fg, size = 20.dp)
            }
        }
        OchaText(
            direction.label,
            style = OchaTheme.textStyles.footnote.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) cs.onSurface else cs.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
