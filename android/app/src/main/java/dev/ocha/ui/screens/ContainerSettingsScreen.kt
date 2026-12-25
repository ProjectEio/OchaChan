package dev.ocha.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListSliderRow
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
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
        title = "容器设置",
        navigationIcon = {
            MochiBackButton(onClick = { if (isDirty) showSavePrompt = true else onBack() })
        },
        actions = {
            MochiBarButton(
                text = "保存",
                enabled = isDirty,
                onClick = {
                    store.updateContainer(draft)
                    toast.show("已保存设置")
                    onBack()
                },
                navId = "container.save",
            )
        },
        contentSpacing = 18.dp,
    ) {
        MochiSegmentedControl(
            selectedIndex = tabIndex,
            onSelect = { tabIndex = it },
            items = persistentListOf("通用", "画面", "操控", "插件", "数据"),
            modifier = Modifier.fillMaxWidth(),
        )

        when (tabIndex) {
            0 -> {
                MochiListSection {
                    MochiListRow(
                        title = draft.name,
                        subtitle = "${draft.profile.direction.label} · ${draft.profile.ratio.label}",
                        leadingStyle = MochiListLeadingStyle.Tile,
                        leadingSize = 52.dp,
                        leading = { CoverArtwork(draft, Modifier.size(52.dp), cornerRadius = 12.dp) },
                        chevron = true,
                        onClick = { nameSheet.show() },
                    )
                    MochiListRow(
                        title = "封面来源",
                        value = draft.cover.origin.label,
                        chevron = true,
                        onClick = { coverSheet.show() },
                    )
                    MochiListRow(
                        title = "分组",
                        value = draft.group ?: OchaStore.UNGROUPED,
                        chevron = true,
                        onClick = { groupSheet.show() },
                    )
                }
                MochiListSection {
                    MochiListRow(
                        title = "记录打开时间",
                        trailing = { MochiSwitch(draft.profile.recordHistory, { v -> updateProfile { it.copy(recordHistory = v) } }) },
                    )
                    MochiListRow(
                        title = "菜单显示标题",
                        trailing = { MochiSwitch(draft.profile.showTitle, { v -> updateProfile { it.copy(showTitle = v) } }) },
                    )
                    MochiListRow(
                        title = "退出前确认",
                        trailing = { MochiSwitch(draft.profile.confirmExit, { v -> updateProfile { it.copy(confirmExit = v) } }) },
                    )
                }
            }

            1 -> {
                MochiListSection(header = "屏幕方向") {
                    for (dir in ScreenDirection.entries) {
                        MochiListRow(
                            title = dir.label,
                            checked = draft.profile.direction == dir,
                            onClick = { updateProfile { it.copy(direction = dir) } },
                        )
                    }
                }
                MochiListSection(header = "画面比例") {
                    for (ratio in ViewRatio.entries) {
                        MochiListRow(
                            title = ratio.label,
                            checked = draft.profile.ratio == ratio,
                            onClick = { updateProfile { it.copy(ratio = ratio) } },
                        )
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
                MochiListSection(header = "触控模式") {
                    for (m in SurfaceMode.entries) {
                        MochiListRow(
                            title = m.label,
                            leading = { OchaGlyph(m.iconName, tint = if (draft.profile.pointer == m) cs.primary else cs.onSurfaceVariant, size = 19.dp) },
                            checked = draft.profile.pointer == m,
                            onClick = { updateProfile { it.copy(pointer = m) } },
                        )
                    }
                    if (draft.profile.pointer == SurfaceMode.TRACKPAD) {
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
                    MochiListSection(header = "按键预设") {
                        for (tp in TouchPreset.entries) {
                            val active = (draft.profile.layout?.preset ?: store.touchLayout.preset) == tp
                            MochiListRow(
                                title = tp.label,
                                leading = { OchaGlyph(tp.iconName, tint = if (active) cs.primary else cs.onSurfaceVariant, size = 19.dp) },
                                checked = active,
                                onClick = { updateProfile { it.copy(layout = (it.layout ?: store.touchLayout).select(tp)) } },
                            )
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

            3 -> {
                val curEngine = store.engineFor(draft.id)
                MochiListSection(header = "运行引擎") {
                    MochiListRow(
                        title = "引擎",
                        value = curEngine?.label ?: "不使用",
                        chevron = true,
                        onClick = { engineSheet.show() },
                    )
                }
                val featurePlugins = store.available.filter { it.kind == PluginKind.PLUGINS }
                MochiListSection(header = "功能插件 (${featurePlugins.size})") {
                    if (featurePlugins.isEmpty()) {
                        MochiListRow(title = "暂无功能插件", enabled = false)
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

            else -> {
                val snap = storageSnap
                MochiListSection(header = "容器存储") {
                    MochiListRow(
                        title = if (snap == null) "读取中…" else "${snap.files} 个文件 · ${formatBytes(snap.bytes)}",
                        subtitle = snap?.let { "${it.directories} 个文件夹" },
                        loading = snap == null,
                    )
                }
                MochiListSection(header = "数据管理") {
                    MochiListRow(
                        title = "查看文件",
                        chevron = true,
                        onClick = onOpenStorage,
                    )
                }
            }
        }

        OchaActionButton(
            text = "预览效果",
            icon = "eye",
            primary = false,
            onClick = {
                store.updateContainer(draft)
                onPreview(draft, StageMode.PREVIEW)
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // Name edit sheet
    MochiSheet(state = nameSheet) {
        var text by remember(draft.name) { mutableStateOf(draft.name) }
        MochiSheetHeader(title = "容器名称")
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
        MochiSheetHeader(title = "封面来源")
        MochiSheetContent {
            MochiListSection {
                MochiListRow(
                    title = "更换封面",
                    chevron = true,
                    onClick = {
                        coverSheet.hide()
                        pickers.pickCover { uri ->
                            scope.launch {
                                runCatching {
                                    val path = store.covers.importFromUri(uri)
                                    draft = draft.copy(chosenCover = CoverArt.manual(path))
                                    toast.show("已选择新封面")
                                }.onFailure { toast.show(it.message ?: "更换封面失败") }
                            }
                        }
                    },
                )
                MochiListRow(
                    title = "恢复自动封面",
                    onClick = {
                        draft = draft.copy(chosenCover = null)
                        coverSheet.hide()
                    },
                )
                MochiListRow(
                    title = "使用默认封面",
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
            MochiDialogAction("放弃更改", MochiDialogActionRole.Destructive) { onBack() },
            MochiDialogAction("继续编辑", MochiDialogActionRole.Cancel),
            MochiDialogAction("保存", MochiDialogActionRole.Primary) {
                store.updateContainer(draft)
                onBack()
            },
        ),
    )
}
