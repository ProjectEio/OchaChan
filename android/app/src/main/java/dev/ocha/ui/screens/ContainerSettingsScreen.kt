package dev.ocha.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import dev.ocha.core.ContainerProfile
import dev.ocha.core.ContainerStorageSnapshot
import dev.ocha.core.CoverArt
import dev.ocha.core.InputMode
import dev.ocha.core.OchaContainer
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.core.ScreenDirection
import dev.ocha.core.SurfaceMode
import dev.ocha.core.TouchPreset
import dev.ocha.core.ViewRatio
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.CoverArtwork
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.formatBytes
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetContent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListSliderRow
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

@Composable
fun ContainerSettingsScreen(
    store: OchaStore,
    initialItem: OchaContainer,
    pickers: OchaPickers,
    toast: MochiToastState,
    onBack: () -> Unit,
    onOpenStorage: () -> Unit,
    onPreview: (OchaContainer, StageMode) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    var draft by remember(initialItem.id) { mutableStateOf(initialItem) }
    var tabIndex by remember { mutableIntStateOf(0) }
    var storageSnap by remember { mutableStateOf<ContainerStorageSnapshot?>(null) }
    var showSavePrompt by remember { mutableStateOf(false) }

    val nameSheet = rememberMochiSheetState()
    val coverSheet = rememberMochiSheetState()
    val groupSheet = rememberMochiSheetState()
    val engineSheet = rememberMochiSheetState()

    val isDirty = remember(draft, initialItem) { draft.toJson().toString() != initialItem.toJson().toString() }

    LaunchedEffect(initialItem.id) {
        storageSnap = withContext(Dispatchers.IO) {
            runCatching { store.storage.inspectContainer(initialItem.id) }.getOrNull()
        }
    }

    fun updateProfile(transform: (ContainerProfile) -> ContainerProfile) {
        draft = draft.copy(profile = transform(draft.profile))
    }

    MochiCompactTitleScaffold(
        title = "游戏设置",
        navigationIcon = {
            MochiBackButton(onClick = { if (isDirty) showSavePrompt = true else onBack() })
        },
        actions = {
            if (isDirty) {
                MochiBarButton(
                    text = "保存",
                    onClick = {
                        store.updateContainer(draft)
                        toast.show("已保存")
                        onBack()
                    },
                    navId = "container.save",
                )
            }
        },
        contentSpacing = 18.dp,
    ) {
        // Editorial Game Identity Hero Card (vertical poster + title + quiet pill actions)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val posterShape = MochiRoundedRectangle(14.dp)
            Box(
                modifier = Modifier
                    .width(78.dp)
                    .aspectRatio(0.72f)
                    .shadow(
                        elevation = if (isDark) 8.dp else 8.dp,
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
                Text(
                    draft.name,
                    style = MochiTheme.textStyles.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { nameSheet.show() },
                )
                Text(
                    "${draft.profile.direction.label} · ${draft.profile.ratio.label} · ${draft.group ?: OchaStore.UNGROUPED}",
                    style = MochiTheme.textStyles.footnote,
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
                        label = "封面",
                        onClick = { coverSheet.show() },
                    )
                    HeroMiniPill(
                        icon = "eye",
                        label = "预览",
                        onClick = {
                            store.updateContainer(draft)
                            onPreview(draft, StageMode.PREVIEW)
                        },
                    )
                }
            }
        }

        // Spacious 4-segment bar
        MochiSegmentedControl(
            selectedIndex = tabIndex,
            onSelect = { tabIndex = it },
            items = persistentListOf("基础", "画面", "操控", "引擎"),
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
                        MochiListSection {
                            MochiListRow(
                                title = "名称",
                                value = draft.name,
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                leading = { OchaGlyph("pencil") },
                                chevron = true,
                                onClick = { nameSheet.show() },
                            )
                            MochiListRow(
                                title = "分组",
                                value = draft.group ?: OchaStore.UNGROUPED,
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                leading = { OchaGlyph("folder") },
                                chevron = true,
                                onClick = { groupSheet.show() },
                            )
                            MochiListRow(
                                title = "存储文件",
                                value = if (snap == null) "读取中…" else formatBytes(snap.bytes),
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                leading = { OchaGlyph("hard-drive") },
                                loading = snap == null,
                                chevron = snap != null,
                                onClick = onOpenStorage,
                            )
                        }
                        MochiListSection {
                            MochiListRow(
                                title = "记录打开时间",
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                leading = { OchaGlyph("clock") },
                                trailing = { MochiSwitch(draft.profile.recordHistory, { v -> updateProfile { it.copy(recordHistory = v) } }) },
                            )
                            MochiListRow(
                                title = "菜单显示标题",
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                leading = { OchaGlyph("type") },
                                trailing = { MochiSwitch(draft.profile.showTitle, { v -> updateProfile { it.copy(showTitle = v) } }) },
                            )
                            MochiListRow(
                                title = "退出前确认",
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                leading = { OchaGlyph("shield-alert") },
                                trailing = { MochiSwitch(draft.profile.confirmExit, { v -> updateProfile { it.copy(confirmExit = v) } }) },
                            )
                        }
                    }

                    1 -> {
                        // Visual Screen Direction Selector Cards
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

                        // Visual Aspect Ratio Selector Chips
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionCaption("画面比例")
                            MochiListCard(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    for (ratio in ViewRatio.entries) {
                                        val selected = draft.profile.ratio == ratio
                                        val bg by animateColorAsState(
                                            if (selected) cs.primary.copy(alpha = if (isDark) 0.25f else 0.13f) else Color.Transparent,
                                            label = "ratioBg",
                                        )
                                        val fg by animateColorAsState(
                                            if (selected) cs.primary else cs.onSurfaceVariant,
                                            label = "ratioFg",
                                        )
                                        Box(
                                            Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                                .clip(MochiRoundedRectangle(11.dp))
                                                .background(bg, MochiRoundedRectangle(11.dp))
                                                .clickable { updateProfile { it.copy(ratio = ratio) } },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                ratio.label,
                                                style = MochiTheme.textStyles.footnote.copy(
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

                        MochiListSection {
                            MochiListSliderRow(
                                value = draft.profile.dim,
                                onValueChange = { v -> updateProfile { it.copy(dim = v) } },
                                valueRange = 0f..0.7f,
                                steps = 14,
                                title = "画面调暗",
                                valueText = "${(draft.profile.dim * 100).roundToInt()}%",
                            )
                        }
                    }

                    2 -> {
                        // Visual Touch Mode Grid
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

                        if (draft.profile.pointer == SurfaceMode.TRACKPAD) {
                            MochiListSection {
                                MochiListSliderRow(
                                    value = draft.profile.pointerSpeed,
                                    onValueChange = { v -> updateProfile { it.copy(pointerSpeed = v) } },
                                    valueRange = 0.5f..2.5f,
                                    title = "指针速度",
                                    valueText = "${(draft.profile.pointerSpeed * 100).roundToInt()}%",
                                )
                            }
                        }

                        MochiListSection(header = "屏幕按键") {
                            for (im in InputMode.entries) {
                                MochiListRow(
                                    title = im.label,
                                    checked = draft.profile.inputMode == im,
                                    onClick = { updateProfile { it.copy(inputMode = im) } },
                                )
                            }
                        }

                        if (draft.profile.inputMode == InputMode.PRESET) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SectionCaption("按键预设")
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    for (tp in TouchPreset.entries) {
                                        val active = (draft.profile.layout?.preset ?: store.touchLayout.preset) == tp
                                        OptionTile(
                                            icon = tp.iconName,
                                            label = tp.label,
                                            selected = active,
                                            onClick = { updateProfile { it.copy(layout = (it.layout ?: store.touchLayout).select(tp)) } },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }

                        MochiListSection {
                            MochiListSliderRow(
                                value = draft.profile.opacity,
                                onValueChange = { v -> updateProfile { it.copy(opacity = v) } },
                                valueRange = 0.25f..1f,
                                title = "按键透明度",
                                valueText = "${(draft.profile.opacity * 100).roundToInt()}%",
                            )
                            MochiListSliderRow(
                                value = draft.profile.buttonScale,
                                onValueChange = { v -> updateProfile { it.copy(buttonScale = v) } },
                                valueRange = 0.65f..1.4f,
                                title = "按键大小",
                                valueText = "${(draft.profile.buttonScale * 100).roundToInt()}%",
                            )
                            val curDelay = draft.profile.fadeDelay
                            MochiListRow(
                                title = "闲置淡化",
                                value = if (curDelay == 0) "始终显示" else "$curDelay 秒后",
                                onClick = {
                                    val list = ContainerProfile.fadeDelays
                                    val next = list[(list.indexOf(curDelay) + 1) % list.size]
                                    updateProfile { it.copy(fadeDelay = next) }
                                },
                            )
                        }
                    }

                    else -> {
                        val curEngine = store.engineFor(draft.id)
                        MochiListSection(header = "运行引擎") {
                            MochiListRow(
                                title = curEngine?.label ?: "未选择",
                                subtitle = curEngine?.let { "v${it.version}" } ?: "点击选择运行引擎",
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                leading = { OchaGlyph("cpu", tint = if (curEngine != null) cs.primary else cs.onSurfaceVariant) },
                                chevron = true,
                                onClick = { engineSheet.show() },
                            )
                        }
                        val featurePlugins = store.available.filter { it.kind == PluginKind.PLUGINS }
                        MochiListSection(header = "扩展插件") {
                            if (featurePlugins.isEmpty()) {
                                MochiListRow(title = "暂无扩展插件", enabled = false)
                            } else {
                                for (p in featurePlugins) {
                                    val on = store.pluginEnabled(p.id, draft.id)
                                    MochiListRow(
                                        title = p.label,
                                        subtitle = "v${p.version}",
                                        trailing = {
                                            MochiSwitch(on, { store.setPluginEnabled(p.id, draft.id, it) })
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

    // Name edit sheet
    MochiSheet(state = nameSheet) {
        var text by remember(draft.name) { mutableStateOf(draft.name) }
        MochiSheetHeader(title = "名称")
        MochiSheetContent {
            MochiTextField(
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

    // Cover sheet
    MochiSheet(state = coverSheet) {
        MochiSheetHeader(title = "封面")
        MochiSheetContent {
            MochiListSection {
                MochiListRow(
                    title = "从相册选择",
                    leadingStyle = MochiListLeadingStyle.Symbol,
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
                MochiListRow(
                    title = "自动匹配封面",
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    leading = { OchaGlyph("sparkles") },
                    onClick = {
                        draft = draft.copy(chosenCover = null)
                        coverSheet.hide()
                    },
                )
                MochiListRow(
                    title = "使用默认插画",
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    leading = { OchaGlyph("palette") },
                    onClick = {
                        draft = draft.copy(chosenCover = CoverArt.DEFAULT)
                        coverSheet.hide()
                    },
                )
            }
        }
    }

    // Group picker sheet
    MochiSheet(state = groupSheet) {
        MochiSheetHeader(title = "分组")
        MochiSheetContent {
            MochiListSection {
                MochiListRow(
                    title = OchaStore.UNGROUPED,
                    checked = draft.group == null,
                    onClick = { draft = draft.copy(group = null); groupSheet.hide() },
                )
                for (g in store.groups) {
                    MochiListRow(
                        title = g,
                        checked = draft.group == g,
                        onClick = { draft = draft.copy(group = g); groupSheet.hide() },
                    )
                }
            }
        }
    }

    // Engine picker sheet
    MochiSheet(state = engineSheet) {
        val engines = store.available.filter { it.kind == PluginKind.ENGINES }
        val currentId = store.engineFor(draft.id)?.id
        MochiSheetHeader(title = "选择引擎")
        MochiSheetContent {
            MochiListSection {
                MochiListRow(
                    title = "不使用",
                    checked = currentId == null,
                    onClick = { store.setContainerEngine(draft.id, null); engineSheet.hide() },
                )
                for (e in engines) {
                    MochiListRow(
                        title = e.label,
                        subtitle = "v${e.version}",
                        checked = currentId == e.id,
                        onClick = { store.setContainerEngine(draft.id, e.id); engineSheet.hide() },
                    )
                }
            }
        }
    }

    MochiDialog(
        visible = showSavePrompt,
        onDismissRequest = { showSavePrompt = false },
        title = "保存更改？",
        actions = persistentListOf(
            MochiDialogAction("放弃", MochiDialogActionRole.Destructive) { onBack() },
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("保存", MochiDialogActionRole.Primary) {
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
    val cs = MochiTheme.colorScheme
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(MochiCapsule)
            .background(
                if (cs.isDark) cs.surfaceContainerHigh else Color(0xFFE7E7EC),
                MochiCapsule,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        MochiLucideIcon(icon, style = MochiIconStyle.Outline, tint = cs.onSurface, size = 14.dp)
        Text(
            label,
            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
            color = cs.onSurface,
        )
    }
}

@Composable
private fun SectionCaption(text: String) {
    Text(
        text,
        style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
        color = MochiTheme.colorScheme.onSurfaceVariant,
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
    val cs = MochiTheme.colorScheme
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
    val shape = MochiRoundedRectangle(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Mini visual orientation diagram
        Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
            when (direction) {
                ScreenDirection.LANDSCAPE -> Box(
                    Modifier
                        .size(width = 34.dp, height = 22.dp)
                        .border(1.8.dp, fg, MochiRoundedRectangle(5.dp)),
                )
                ScreenDirection.PORTRAIT -> Box(
                    Modifier
                        .size(width = 18.dp, height = 26.dp)
                        .border(1.8.dp, fg, MochiRoundedRectangle(5.dp)),
                )
                ScreenDirection.AUTO -> MochiLucideIcon("rotate-cw", style = MochiIconStyle.Outline, tint = fg, size = 20.dp)
            }
        }
        Text(
            direction.label,
            style = MochiTheme.textStyles.footnote.copy(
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
    val cs = MochiTheme.colorScheme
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
    val shape = MochiRoundedRectangle(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        MochiLucideIcon(icon, style = MochiIconStyle.Outline, tint = fg, size = 20.dp)
        Text(
            label,
            style = MochiTheme.textStyles.footnote.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) cs.onSurface else cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
