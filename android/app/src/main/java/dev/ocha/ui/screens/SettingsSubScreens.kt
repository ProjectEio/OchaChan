package dev.ocha.ui.screens

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.ocha.core.AppInfo
import dev.ocha.core.CoverApi
import dev.ocha.core.GlobalPreset
import dev.ocha.core.OchaBackgroundType
import dev.ocha.core.OchaStore
import dev.ocha.core.Updates
import dev.ocha.core.parseCoverUrl
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.IosIconTile
import dev.ocha.ui.components.formatBytes
import dev.ocha.ui.components.rememberFileBitmap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListSliderRow
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

@Composable
fun BackgroundSettingsScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: MochiToastState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme
    val bgBmp = rememberFileBitmap(if (store.backgroundType == OchaBackgroundType.IMAGE) store.backgroundPath else null)

    MochiCompactTitleScaffold(
        title = "界面背景",
        navigationIcon = { MochiBackButton(onClick = onBack) },
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(MochiRoundedRectangle(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(store.accent.primary.copy(alpha = 0.65f), store.accent.deep.copy(alpha = 0.9f)),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (bgBmp != null) {
                androidx.compose.foundation.Image(
                    bitmap = bgBmp,
                    contentDescription = "背景预览",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            } else if (store.backgroundType == OchaBackgroundType.VIDEO) {
                MochiLucideIcon("play-circle", tint = Color.White, size = 48.dp)
            } else {
                Text("默认渐变", color = Color.White.copy(alpha = 0.85f), style = MochiTheme.textStyles.titleMedium)
            }
        }

        MochiListSection(header = "背景素材") {
            MochiListRow(
                title = "导入图片或视频",
                subtitle = "图片 ≤ 24 MB · 视频 ≤ 256 MB",
                leading = { MochiLucideIcon("image-plus", tint = cs.primary) },
                chevron = true,
                onClick = {
                    pickers.pickBackground { uri ->
                        scope.launch {
                            runCatching {
                                val name = store.storage.queryDisplayName(uri)
                                val (path, type) = store.backgrounds.importFromUri(uri, name)
                                store.setGlobalBg(path, type)
                                toast.show("已应用背景")
                            }.onFailure { toast.show(it.message ?: "导入背景失败") }
                        }
                    }
                },
            )
            if (store.backgroundPath != null) {
                MochiListRow(
                    title = "恢复默认渐变",
                    destructive = true,
                    onClick = {
                        store.setGlobalBg(null, null)
                        toast.show("已恢复默认渐变")
                    },
                )
            }
        }

        MochiListSection(header = "玻璃透明度") {
            MochiListSliderRow(
                value = store.backgroundOpacity,
                onValueChange = { store.setGlobalBgOpacity(it) },
                valueRange = 0.08f..0.9f,
                steps = 16,
                title = "背景可见度",
                valueText = "${(store.backgroundOpacity * 100).roundToInt()}%",
            )
        }
    }
}

@Composable
fun CoverSettingsScreen(
    store: OchaStore,
    toast: MochiToastState,
    onBack: () -> Unit,
) {
    var showCustomDialog by remember { mutableStateOf(false) }
    var draftUrl by remember { mutableStateOf(store.customCoverUrl) }

    MochiCompactTitleScaffold(
        title = "游戏封面",
        navigationIcon = { MochiBackButton(onClick = onBack) },
    ) {
        MochiListSection(footer = "自动拉取仅请求所选地址本身，不会附加游戏 ID 或名称。") {
            for (api in CoverApi.entries) {
                MochiListRow(
                    title = api.label,
                    subtitle = if (api == CoverApi.CUSTOM && store.customCoverUrl.isNotEmpty()) store.customCoverUrl else null,
                    checked = store.coverApi == api,
                    onClick = {
                        if (api == CoverApi.CUSTOM) {
                            draftUrl = store.customCoverUrl
                            showCustomDialog = true
                        } else {
                            store.setCoverSettings(api)
                        }
                    },
                )
            }
        }
    }

    val urlValid = draftUrl.isNotBlank() && parseCoverUrl(draftUrl.trim()) != null
    MochiDialog(
        visible = showCustomDialog,
        onDismissRequest = { showCustomDialog = false },
        title = "自定义封面接口",
        message = "直链返回 PNG / JPEG / WebP（≤ 8 MB），仅支持 HTTPS。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("保存", MochiDialogActionRole.Primary, enabled = urlValid) {
                store.setCoverSettings(CoverApi.CUSTOM, draftUrl.trim())
                toast.show("已保存自定义接口")
            },
        ),
        content = {
            MochiTextField(
                value = draftUrl,
                onValueChange = { draftUrl = it },
                placeholder = "https://example.com/random.php",
                error = if (draftUrl.isNotEmpty() && !urlValid) "请输入有效的 HTTPS 地址" else null,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

@Composable
fun GlobalPresetScreen(
    store: OchaStore,
    toast: MochiToastState,
    onBack: () -> Unit,
) {
    var selected by remember { mutableStateOf(store.globalPreset) }
    var applyExisting by remember { mutableStateOf(false) }

    MochiCompactTitleScaffold(
        title = "全局预设",
        navigationIcon = { MochiBackButton(onClick = onBack) },
    ) {
        MochiListSection {
            for (preset in GlobalPreset.entries) {
                val p = remember(preset) { preset.create() }
                MochiListRow(
                    title = preset.label,
                    subtitle = "${preset.summary} · ${p.direction.label} · ${p.ratio.label}",
                    checked = selected == preset,
                    leadingStyle = MochiListLeadingStyle.Tile,
                    leading = { IosIconTile(preset.iconName, store.accent.primary) },
                    onClick = { selected = preset },
                )
            }
        }

        MochiListSection(header = "应用范围") {
            MochiListRow(
                title = "替换已有容器设置",
                subtitle = "关闭时只影响新建容器",
                trailing = { MochiSwitch(checked = applyExisting, onCheckedChange = { applyExisting = it }) },
            )
        }

        MochiButton(
            onClick = {
                store.applyGlobalPreset(selected, applyExisting)
                toast.show("已应用全局预设")
                onBack()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("应用预设")
        }
    }
}

@Composable
fun AppUpdateDialog(
    visible: Boolean,
    updates: Updates,
    activity: Activity,
    toast: MochiToastState,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val ch = updates.channel ?: return
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }

    MochiDialog(
        visible = visible,
        onDismissRequest = { if (!downloading) onDismiss() },
        title = "发现新版本 ${ch.app.version}",
        message = "当前版本 ${AppInfo.displayVersion} · ${formatBytes(ch.app.size)}",
        actions = persistentListOf(
            MochiDialogAction("稍后", MochiDialogActionRole.Cancel, enabled = !downloading),
            MochiDialogAction(
                label = if (error != null) "重试" else "下载更新",
                role = MochiDialogActionRole.Primary,
                enabled = !downloading,
            ) {
                downloading = true
                error = null
                scope.launch {
                    runCatching {
                        val started = updates.installUpdate(activity) { progress = it }
                        if (!started) toast.show("请允许安装未知来源应用后重试")
                        else onDismiss()
                    }.onFailure { error = it.message ?: "下载失败" }
                    downloading = false
                }
            },
        ),
        content = if (downloading || error != null) {
            {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (downloading) MochiProgressBar(progress = progress)
                    error?.let {
                        Text(it, style = MochiTheme.textStyles.footnote, color = MochiTheme.colorScheme.error)
                    }
                }
            }
        } else null,
    )
}
