package dev.ocha.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.ocha.core.GamePreview
import dev.ocha.core.OchaStore
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.formatBytes
import dev.ocha.ui.components.rememberFileBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetContent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import java.io.File

@Composable
fun ImporterSheet(
    state: MochiSheetState,
    store: OchaStore,
    pickers: OchaPickers,
    toast: MochiToastState,
) {
    val scope = rememberCoroutineScope()
    val cs = MochiTheme.colorScheme

    var preview by remember { mutableStateOf<GamePreview?>(null) }
    var tempFile by remember { mutableStateOf<File?>(null) }
    var coverPath by remember { mutableStateOf<String?>(null) }
    var showPathInput by remember { mutableStateOf(false) }
    var manualPath by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun cleanupTemp() {
        tempFile?.let { f ->
            runCatching {
                if (f.parentFile?.name?.startsWith("ocha-picked-") == true) f.parentFile?.deleteRecursively()
            }
        }
        tempFile = null
    }

    fun reset() {
        cleanupTemp()
        preview = null
        coverPath?.let { store.covers.discard(it) }
        coverPath = null
        errorText = null
        progress = 0f
        progressText = ""
        importing = false
        loading = false
    }

    MochiSheet(
        state = state,
        onDismiss = { if (!importing) reset() },
    ) {
        MochiSheetHeader(
            title = "导入容器",
            navigationIcon = {
                MochiBarIconButton(onClick = { if (!importing) state.hide() }) {
                    MochiLucideIcon("x", contentDescription = "关闭")
                }
            },
        )
        MochiSheetContent {
            val current = preview
            if (current == null) {
                MochiListSection(footer = "支持未加密的 ZIP 游戏包或已安装引擎声明的原始格式文件。") {
                    MochiListRow(
                        title = "选择文件",
                        subtitle = "从系统文件管理器选取",
                        leadingStyle = ui.feice.mochi.list.MochiListLeadingStyle.Symbol,
                        leading = { dev.ocha.ui.components.OchaGlyph("file-archive", cs.primary) },
                        chevron = true,
                        enabled = !loading,
                        onClick = {
                            errorText = null
                            pickers.pickGame { uri ->
                                loading = true
                                scope.launch {
                                    try {
                                        val (copied, displayName) = withContext(Dispatchers.IO) {
                                            store.storage.copyUriToTemp(uri)
                                        }
                                        tempFile = copied
                                        val p = withContext(Dispatchers.IO) {
                                            store.storage.inspectGame(copied.absolutePath)
                                        }
                                        val stem = displayName.substringBeforeLast('.').ifEmpty { p.name }
                                        preview = p.copy(name = stem)
                                    } catch (e: Exception) {
                                        cleanupTemp()
                                        errorText = e.message ?: "无法读取所选文件"
                                    } finally {
                                        loading = false
                                    }
                                }
                            }
                        },
                    )
                    MochiListRow(
                        title = "输入路径",
                        subtitle = "直接从本地路径读取",
                        leadingStyle = ui.feice.mochi.list.MochiListLeadingStyle.Symbol,
                        leading = { dev.ocha.ui.components.OchaGlyph("folder-input") },
                        chevron = true,
                        enabled = !loading,
                        onClick = { showPathInput = !showPathInput },
                    )
                }

                if (showPathInput) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MochiTextField(
                            value = manualPath,
                            onValueChange = { manualPath = it },
                            placeholder = "/sdcard/Download/game.zip",
                            modifier = Modifier.weight(1f),
                        )
                        OchaActionButton(
                            text = "读取",
                            onClick = {
                                errorText = null
                                loading = true
                                scope.launch {
                                    try {
                                        val p = withContext(Dispatchers.IO) {
                                            store.storage.inspectGame(manualPath.trim())
                                        }
                                        preview = p
                                    } catch (e: Exception) {
                                        errorText = e.message ?: "无法读取文件"
                                    } finally {
                                        loading = false
                                    }
                                }
                            },
                            enabled = manualPath.isNotBlank() && !loading,
                            minHeight = 44.dp,
                        )
                    }
                }

                if (loading) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MochiActivityIndicator()
                        Spacer(Modifier.size(10.dp))
                        Text("正在解析文件…", color = cs.onSurfaceVariant)
                    }
                }
            } else {
                MochiListSection {
                    MochiListRow(
                        title = current.name,
                        subtitle = "${current.fileCount} 个文件 · ${formatBytes(current.totalBytes)}" +
                            (current.engine?.let { " · ${it.name}" } ?: ""),
                        leading = { MochiLucideIcon("package", tint = cs.primary) },
                    )
                    val coverBmp = rememberFileBitmap(coverPath)
                    MochiListRow(
                        title = if (coverPath == null) "选择封面" else "更换封面",
                        subtitle = if (coverPath == null) "默认使用游戏封面或自动插画" else "手动选择",
                        leading = if (coverBmp != null) {
                            {
                                Image(
                                    bitmap = coverBmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(36.dp).clip(MochiRoundedRectangle(8.dp)),
                                )
                            }
                        } else {
                            { MochiLucideIcon("image-plus", tint = cs.primary) }
                        },
                        trailing = if (coverPath != null && !importing) {
                            {
                                MochiButton(
                                    onClick = { store.covers.discard(coverPath); coverPath = null },
                                    style = MochiButtonStyle.Text,
                                    minHeight = 32.dp,
                                ) { Text("恢复自动") }
                            }
                        } else null,
                        chevron = coverPath == null,
                        enabled = !importing,
                        onClick = {
                            pickers.pickCover { uri ->
                                scope.launch {
                                    runCatching {
                                        val next = store.covers.importFromUri(uri)
                                        store.covers.discard(coverPath)
                                        coverPath = next
                                    }.onFailure { errorText = it.message ?: "无法读取封面" }
                                }
                            }
                        },
                    )
                }

                if (importing) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochiProgressBar(progress = progress)
                        Text(
                            progressText.ifEmpty { "正在导入…" },
                            style = MochiTheme.textStyles.footnote,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OchaActionButton(
                        text = "重选",
                        primary = false,
                        onClick = { reset() },
                        enabled = !importing,
                        modifier = Modifier.weight(1f),
                    )
                    OchaActionButton(
                        text = if (importing) "导入中…" else "确认导入",
                        onClick = {
                            errorText = null
                            importing = true
                            progress = 0f
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        store.storage.importGame(current) { prog ->
                                            val pct = if (prog.total > 0) (prog.bytes.toDouble() / prog.total.toDouble()).toFloat() else 0f
                                            progress = pct.coerceIn(0f, 1f)
                                            progressText = "${(pct * 100).toInt()}% · ${formatBytes(prog.bytes)} / ${formatBytes(prog.total)} · ${prog.file}"
                                        }
                                    }
                                    val item = store.addContainer(result, coverPath)
                                    coverPath = null // owned by store now
                                    scope.launch { store.fillCoverIfNeeded(item) }
                                    cleanupTemp()
                                    toast.show("已导入 ${item.name}")
                                    importing = false
                                    state.hide()
                                    reset()
                                } catch (e: Exception) {
                                    importing = false
                                    errorText = e.message ?: "导入失败"
                                }
                            }
                        },
                        enabled = !importing,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            errorText?.let { err ->
                Spacer(Modifier.height(4.dp))
                Text(err, style = MochiTheme.textStyles.footnote, color = cs.error)
            }
        }
    }
}
