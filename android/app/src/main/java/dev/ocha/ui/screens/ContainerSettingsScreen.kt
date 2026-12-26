package dev.ocha.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.ocha.NativeBridge
import dev.ocha.core.ContainerProfile
import dev.ocha.core.ContainerStorageSnapshot
import dev.ocha.core.CoverArt
import dev.ocha.core.InputMode
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaPlugin
import dev.ocha.core.OchaStore
import dev.ocha.core.OverlayKey
import dev.ocha.core.PluginKind
import dev.ocha.core.ScreenDirection
import dev.ocha.core.SurfaceMode
import dev.ocha.core.TouchPreset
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
import dev.ocha.ui.kit.OchaGlassSliderRow
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaListButton
import dev.ocha.ui.kit.OchaListCard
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
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ContainerSettingsScreen(
    store: OchaStore,
    initialItem: OchaContainer,
    pickers: OchaPickers,
    toast: OchaToastState,
    onBack: () -> Unit,
    onOpenStorage: () -> Unit,
    onEditControls: (ContainerProfile, (ContainerProfile) -> Unit) -> Unit,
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

    fun containerControlsFor(plugin: OchaPlugin): List<NativeBridge.PluginControl> {
        val schema = store.pluginSchema(plugin.id)
        return if (plugin.containerConfigIds.isNotEmpty()) {
            schema.filter { it.id in plugin.containerConfigIds }
        } else {
            schema
        }
    }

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
            items = listOf("基础", "画面", "操控", "扩展"),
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
                            OchaListDivider(startIndent = 50.dp)
                            OchaListRow(
                                title = "菜单显示标题",
                                leading = { OchaGlyph("type") },
                                trailing = { OchaSwitch(draft.profile.showTitle, { v -> updateProfile { it.copy(showTitle = v) } }) },
                            )
                        }
                    }

                    2 -> {
                        val curMode = draft.profile.inputMode
                        val hasCustom = draft.profile.customKeys.isNotEmpty()
                        val isButtonsMode = curMode == InputMode.PRESET || curMode == InputMode.LAYOUT
                        val segIndex = when (curMode) {
                            InputMode.STRIP -> 1
                            InputMode.PRESET, InputMode.LAYOUT -> 2
                            else -> 0
                        }
                        val activeLayout = draft.profile.layout ?: store.touchLayout
                        val hasCustomPos = curMode == InputMode.PRESET && activeLayout.positions[activeLayout.preset]?.isNotEmpty() == true

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionCaption("触控模式")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (m in SurfaceMode.entries) {
                                    OptionTile(
                                        icon = m.iconName,
                                        label = m.label,
                                        selected = draft.profile.pointer == m,
                                        onClick = { updateProfile { it.copy(pointer = m) } },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = draft.profile.pointer == SurfaceMode.TRACKPAD) {
                            OchaListSection {
                                OchaGlassSliderRow(
                                    value = draft.profile.pointerSpeed,
                                    onValueChange = { v -> updateProfile { it.copy(pointerSpeed = v) } },
                                    valueRange = 0.5f..2.5f,
                                    title = "指针速度",
                                    valueText = "${(draft.profile.pointerSpeed * 100).roundToInt()}%",
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionCaption("屏幕按键")
                            OchaSegmentedControl(
                                selectedIndex = segIndex,
                                onSelect = { idx ->
                                    val next = when (idx) {
                                        1 -> InputMode.STRIP
                                        2 -> if (hasCustom && curMode == InputMode.LAYOUT) InputMode.LAYOUT else InputMode.PRESET
                                        else -> InputMode.DIRECT
                                    }
                                    updateProfile {
                                        it.copy(
                                            inputMode = next,
                                            layout = if (next == InputMode.PRESET && it.layout == null) store.touchLayout else it.layout,
                                        )
                                    }
                                },
                                items = listOf("关闭", "快捷栏", "虚拟按键"),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        AnimatedVisibility(visible = segIndex != 0) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                val keysForPreview = when (curMode) {
                                    InputMode.LAYOUT -> draft.profile.customKeys
                                    else -> activeLayout.buttons
                                }
                                OverlaySchematicCard(
                                    mode = curMode,
                                    direction = draft.profile.direction,
                                    keys = keysForPreview,
                                    shortcuts = draft.profile.shortcuts,
                                    opacity = draft.profile.opacity,
                                    scale = draft.profile.buttonScale,
                                    onOpenEditor = if (isButtonsMode) {
                                        {
                                            val snapshotProfile = draft.profile.copy(
                                                inputMode = curMode,
                                                layout = activeLayout,
                                            )
                                            onEditControls(snapshotProfile) { updated ->
                                                draft = draft.copy(profile = updated)
                                            }
                                        }
                                    } else null,
                                )

                                if (isButtonsMode) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            OchaText(
                                                "按键布局",
                                                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                                                color = cs.onSurfaceVariant,
                                            )
                                            if (hasCustomPos) {
                                                OchaText(
                                                    "恢复默认位置",
                                                    style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                                                    color = cs.primary,
                                                    modifier = Modifier.clickable {
                                                        updateProfile { it.copy(layout = activeLayout.reset()) }
                                                    },
                                                )
                                            }
                                        }
                                        val activePreset = activeLayout.preset
                                        for (pair in TouchPreset.entries.chunked(2)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                for (tp in pair) {
                                                    OptionTile(
                                                        icon = tp.iconName,
                                                        label = tp.label,
                                                        selected = curMode == InputMode.PRESET && activePreset == tp,
                                                        onClick = {
                                                            updateProfile {
                                                                it.copy(
                                                                    inputMode = InputMode.PRESET,
                                                                    layout = (it.layout ?: store.touchLayout).select(tp),
                                                                )
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }
                                        if (hasCustom) {
                                            OptionTile(
                                                icon = "sliders-horizontal",
                                                label = "自定义布局",
                                                selected = curMode == InputMode.LAYOUT,
                                                onClick = { updateProfile { it.copy(inputMode = InputMode.LAYOUT) } },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                }

                                if (curMode == InputMode.STRIP) {
                                    ShortcutPickerCard(
                                        selected = draft.profile.shortcuts,
                                        onToggle = { code ->
                                            val cur = draft.profile.shortcuts.toMutableList()
                                            if (code in cur) {
                                                if (cur.size > 1) cur.remove(code)
                                            } else if (cur.size < 8) {
                                                cur.add(code)
                                            }
                                            updateProfile { it.copy(shortcuts = cur) }
                                        },
                                    )
                                }

                                OchaListSection(header = "外观") {
                                    OchaGlassSliderRow(
                                        value = draft.profile.opacity,
                                        onValueChange = { v -> updateProfile { it.copy(opacity = v) } },
                                        valueRange = 0.25f..1f,
                                        title = "透明度",
                                        valueText = "${(draft.profile.opacity * 100).roundToInt()}%",
                                    )
                                    if (isButtonsMode) {
                                        OchaListDivider()
                                        OchaGlassSliderRow(
                                            value = draft.profile.buttonScale,
                                            onValueChange = { v -> updateProfile { it.copy(buttonScale = v) } },
                                            valueRange = 0.65f..1.4f,
                                            title = "按键大小",
                                            valueText = "${(draft.profile.buttonScale * 100).roundToInt()}%",
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SectionCaption("闲置淡化")
                                    OchaListCard(Modifier.fillMaxWidth()) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            for (delay in ContainerProfile.fadeDelays) {
                                                val selected = draft.profile.fadeDelay == delay
                                                val bg by animateColorAsState(
                                                    if (selected) cs.primary.copy(alpha = if (isDark) 0.25f else 0.13f) else Color.Transparent,
                                                    label = "fadeBg",
                                                )
                                                val fg by animateColorAsState(
                                                    if (selected) cs.primary else cs.onSurfaceVariant,
                                                    label = "fadeFg",
                                                )
                                                Box(
                                                    Modifier
                                                        .weight(1f)
                                                        .height(36.dp)
                                                        .clip(OchaRoundedRectangle(10.dp))
                                                        .background(bg, OchaRoundedRectangle(10.dp))
                                                        .clickable { updateProfile { it.copy(fadeDelay = delay) } },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    OchaText(
                                                        if (delay == 0) "关闭" else "${delay}s",
                                                        style = OchaTheme.textStyles.footnote.copy(
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                        ),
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

@Composable
private fun OptionTile(
    icon: String,
    label: String,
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
        label = "optBg",
    )
    val fg by animateColorAsState(
        if (selected) cs.primary else cs.onSurfaceVariant,
        label = "optFg",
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
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        OchaIcon(icon, tint = fg, size = 20.dp)
        OchaText(
            label,
            style = OchaTheme.textStyles.footnote.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) cs.onSurface else cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val availableShortcuts = listOf(
    "Escape" to "Esc",
    "Tab" to "Tab",
    "ControlLeft" to "Ctrl",
    "AltLeft" to "Alt",
    "ShiftLeft" to "Shift",
    "Enter" to "Enter",
    "Space" to "Space",
    "KeyZ" to "Z",
    "KeyX" to "X",
    "PageUp" to "PgUp",
    "PageDown" to "PgDn",
    "F1" to "F1",
    "F5" to "F5",
)

private fun shortcutLabel(code: String): String =
    availableShortcuts.firstOrNull { it.first == code }?.second
        ?: code.removePrefix("Key").removePrefix("ControlLeft").ifEmpty { code }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutPickerCard(
    selected: List<String>,
    onToggle: (String) -> Unit,
) {
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OchaText(
                "快捷键位",
                style = OchaTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurfaceVariant,
            )
            OchaText(
                "已选 ${selected.size} / 8",
                style = OchaTheme.textStyles.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
        OchaListCard(Modifier.fillMaxWidth()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((code, label) in availableShortcuts) {
                    val active = code in selected
                    val bg by animateColorAsState(
                        if (active) cs.primary.copy(alpha = if (isDark) 0.28f else 0.14f)
                        else cs.surfaceContainerHigh,
                        label = "chipBg",
                    )
                    val fg by animateColorAsState(
                        if (active) cs.primary else cs.onSurfaceVariant,
                        label = "chipFg",
                    )
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(OchaCapsule)
                            .background(bg, OchaCapsule)
                            .clickable { onToggle(code) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        OchaText(
                            label,
                            style = OchaTheme.textStyles.footnote.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = fg,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlaySchematicCard(
    mode: InputMode,
    direction: ScreenDirection,
    keys: List<OverlayKey>,
    shortcuts: List<String>,
    opacity: Float,
    scale: Float,
    onOpenEditor: (() -> Unit)?,
) {
    val density = LocalDensity.current
    val cs = OchaTheme.colorScheme
    val isDark = cs.isDark
    val canvasBg = if (isDark) Color(0xFF14161D) else Color(0xFF1E212B)
    val shape = OchaRoundedRectangle(18.dp)
    val isPortrait = direction == ScreenDirection.PORTRAIT
    val cardAspect = if (isPortrait) 3f / 4f else 16f / 9f

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            modifier = Modifier
                .then(if (isPortrait) Modifier.width(210.dp) else Modifier.fillMaxWidth())
                .aspectRatio(cardAspect)
                .clip(shape)
                .background(canvasBg, shape)
                .then(if (onOpenEditor != null) Modifier.clickable(onClick = onOpenEditor) else Modifier),
        ) {
            val wPx = with(density) { maxWidth.toPx() }
            val hPx = with(density) { maxHeight.toPx() }
            val refWidth = if (isPortrait) 390f else 820f
            val miniFactor = (maxWidth.value / refWidth).coerceIn(0.30f, 0.62f) * scale

            if (mode == InputMode.STRIP) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp, start = 10.dp, end = 10.dp)
                        .alpha(opacity.coerceIn(0.25f, 1f)),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (code in shortcuts) {
                        Box(
                            modifier = Modifier
                                .height(22.dp)
                                .clip(OchaCapsule)
                                .background(Color.White.copy(alpha = 0.16f), OchaCapsule)
                                .border(0.5.dp, Color.White.copy(alpha = 0.28f), OchaCapsule)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            OchaText(
                                shortcutLabel(code),
                                style = OchaTheme.textStyles.labelSmall,
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            } else {
                for (k in keys) {
                    if (k.hidden) continue
                    val kwDp = (k.width * miniFactor).dp
                    val khDp = (k.height * miniFactor).dp
                    val kwPx = with(density) { kwDp.toPx() }
                    val khPx = with(density) { khDp.toPx() }
                    val x = ((wPx - kwPx) * k.x).roundToInt()
                    val y = ((hPx - khPx) * k.y).roundToInt()
                    val keyShape = if (k.circle) CircleShape else OchaRoundedRectangle(6.dp)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x, y) }
                            .size(kwDp, khDp)
                            .alpha(opacity.coerceIn(0.25f, 1f))
                            .clip(keyShape)
                            .background(Color.White.copy(alpha = 0.16f), keyShape)
                            .border(0.6.dp, Color.White.copy(alpha = 0.30f), keyShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (k.pad != null) {
                            Canvas(Modifier.fillMaxSize(0.55f)) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val r = min(size.width, size.height) * 0.42f
                                val sw = 1.6.dp.toPx()
                                drawLine(Color.White.copy(0.85f), Offset(cx, cy - r), Offset(cx, cy + r), sw, StrokeCap.Round)
                                drawLine(Color.White.copy(0.85f), Offset(cx - r, cy), Offset(cx + r, cy), sw, StrokeCap.Round)
                            }
                        } else {
                            OchaText(
                                k.label,
                                style = OchaTheme.textStyles.labelSmall,
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (onOpenEditor != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .height(28.dp)
                        .clip(OchaCapsule)
                        .background(Color(0x99FFFFFF), OchaCapsule)
                        .clickable(onClick = onOpenEditor)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OchaIcon("move", tint = Color(0xFF181A22), size = 12.dp)
                    OchaText(
                        "拖动调整",
                        style = OchaTheme.textStyles.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFF181A22),
                    )
                }
            }
        }
    }
}
