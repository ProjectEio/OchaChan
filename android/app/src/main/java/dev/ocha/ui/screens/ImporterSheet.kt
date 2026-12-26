package dev.ocha.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ocha.core.GamePreview
import dev.ocha.core.OchaStore
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.components.StatusPill
import dev.ocha.ui.components.formatBytes
import dev.ocha.ui.components.rememberFileBitmap
import dev.ocha.ui.kit.OchaActivityIndicator
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaIconButton
import dev.ocha.ui.kit.OchaListCard
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaProgressBar
import dev.ocha.ui.kit.OchaRoundedRectangle
import dev.ocha.ui.kit.OchaSheet
import dev.ocha.ui.kit.OchaSheetContent
import dev.ocha.ui.kit.OchaSheetHeader
import dev.ocha.ui.kit.OchaSheetState
import dev.ocha.ui.kit.OchaText
import dev.ocha.ui.kit.OchaTextField
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import dev.ocha.ui.kit.ochaPressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ImporterSheet(
    state: OchaSheetState,
    store: OchaStore,
    pickers: OchaPickers,
    toast: OchaToastState,
) {
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme

    var preview by remember { mutableStateOf<GamePreview?>(null) }
    var draftName by remember { mutableStateOf("") }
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
        draftName = ""
        coverPath?.let { store.covers.discard(it) }
        coverPath = null
        errorText = null
        progress = 0f
        progressText = ""
        importing = false
        loading = false
    }

    OchaSheet(
        state = state,
        onDismiss = { if (!importing) reset() },
    ) {
        OchaSheetHeader(
            title = "导入容器",
            actions = {
                OchaIconButton(
                    onClick = { if (!importing) { state.hide(); reset() } },
                    enabled = !importing,
                    size = 32.dp,
                ) {
                    OchaIcon("x", tint = cs.onSurfaceVariant, size = 16.dp, contentDescription = "关闭")
                }
            },
        )
        OchaSheetContent {
            val current = preview
            if (current == null) {
                OchaListSection {
                    OchaListRow(
                        title = "选择文件",
                        leading = { OchaGlyph("file-archive", cs.primary) },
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
                                        draftName = stem
                                    } catch (e: Exception) {
                                        cleanupTemp()
                                        errorText = e.message ?: "无法读取文件"
                                    } finally {
                                        loading = false
                                    }
                                }
                            }
                        },
                    )
                    OchaListDivider(startIndent = 50.dp)
                    OchaListRow(
                        title = "从本地路径导入",
                        leading = { OchaGlyph("folder-input") },
                        chevron = true,
                        enabled = !loading,
                        onClick = { showPathInput = !showPathInput },
                    )
                }

                AnimatedVisibility(visible = showPathInput) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OchaTextField(
                            value = manualPath,
                            onValueChange = { manualPath = it },
                            placeholder = "/sdcard/Download/...",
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
                                        draftName = p.name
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
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OchaActivityIndicator(size = 18.dp)
                        Spacer(Modifier.size(10.dp))
                        OchaText("解析中…", style = OchaTheme.textStyles.subhead, color = cs.onSurfaceVariant)
                    }
                }
            } else {
                val coverBmp = rememberFileBitmap(coverPath)
                OchaListCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Tappable vertical poster cover slot
                        val coverShape = OchaRoundedRectangle(12.dp)
                        Box(
                            modifier = Modifier
                                .size(width = 68.dp, height = 94.dp)
                                .clip(coverShape)
                                .background(cs.surfaceContainerHigh, coverShape)
                                .border(0.6.dp, cs.outlineVariant, coverShape)
                                .clickable(enabled = !importing) {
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
                            contentAlignment = Alignment.Center,
                        ) {
                            if (coverBmp != null) {
                                Image(
                                    bitmap = coverBmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (!importing) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(0.55f), CircleShape)
                                            .clickable {
                                                store.covers.discard(coverPath)
                                                coverPath = null
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        OchaIcon("x", tint = Color.White, size = 11.dp)
                                    }
                                }
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    OchaIcon("image-plus", tint = cs.onSurfaceVariant, size = 18.dp)
                                    OchaText("封面", style = OchaTheme.textStyles.labelSmall, color = cs.onSurfaceVariant)
                                }
                            }
                        }

                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OchaTextField(
                                value = draftName,
                                onValueChange = { if (it.length <= 80) draftName = it },
                                placeholder = "容器名称",
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OchaText(
                                    "${current.fileCount} 文件 · ${formatBytes(current.totalBytes)}",
                                    style = OchaTheme.textStyles.footnote,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                )
                                current.engine?.let { eng ->
                                    StatusPill(text = eng.name, color = cs.primary)
                                }
                            }
                        }
                    }
                }

                if (importing) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OchaProgressBar(progress = progress)
                        OchaText(
                            progressText.ifEmpty { "正在导入…" },
                            style = OchaTheme.textStyles.footnote,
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
                        text = if (importing) "导入中…" else "导入",
                        onClick = {
                            val finalPreview = current.copy(name = draftName.trim().ifEmpty { current.name })
                            errorText = null
                            importing = true
                            progress = 0f
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        store.storage.importGame(finalPreview) { prog ->
                                            val pct = if (prog.total > 0) (prog.bytes.toDouble() / prog.total.toDouble()).toFloat() else 0f
                                            progress = pct.coerceIn(0f, 1f)
                                            progressText = "${(pct * 100).toInt()}% · ${formatBytes(prog.bytes)} / ${formatBytes(prog.total)}"
                                        }
                                    }
                                    val item = store.addContainer(result, coverPath)
                                    coverPath = null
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
                Spacer(Modifier.height(2.dp))
                OchaText(err, style = OchaTheme.textStyles.footnote, color = cs.error)
            }
        }
    }
}
