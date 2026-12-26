package dev.ocha.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ocha.core.GamePreview
import dev.ocha.core.OchaStore
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.OchaActionButton
import dev.ocha.ui.components.StatusPill
import dev.ocha.ui.components.formatBytes
import dev.ocha.ui.components.rememberFileBitmap
import dev.ocha.ui.kit.OchaActivityIndicator
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaIconButton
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class ImporterStage { Loading, Preview, Error }

@Composable
fun ImporterSheet(
    state: OchaSheetState,
    store: OchaStore,
    pickers: OchaPickers,
    toast: OchaToastState,
    pendingUri: Uri? = null,
    onUriConsumed: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme

    var preview by remember { mutableStateOf<GamePreview?>(null) }
    var draftName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var tempFile by remember { mutableStateOf<File?>(null) }
    var coverPath by remember { mutableStateOf<String?>(null) }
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
        password = ""
        passwordVisible = false
        coverPath?.let { store.covers.discard(it) }
        coverPath = null
        errorText = null
        progress = 0f
        progressText = ""
        importing = false
        loading = false
    }

    fun inspectUri(uri: Uri) {
        cleanupTemp()
        errorText = null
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
                password = ""
                passwordVisible = false
            } catch (e: Exception) {
                cleanupTemp()
                preview = null
                errorText = e.message ?: "无法读取文件"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(pendingUri) {
        if (pendingUri != null) {
            onUriConsumed()
            inspectUri(pendingUri)
        }
    }

    val stage = when {
        loading || pendingUri != null -> ImporterStage.Loading
        preview != null -> ImporterStage.Preview
        else -> ImporterStage.Error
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
                    size = 34.dp,
                ) {
                    OchaIcon("x", tint = cs.onSurfaceVariant, size = 18.dp, contentDescription = "关闭")
                }
            },
        )
        OchaSheetContent {
            AnimatedContent(
                targetState = stage,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(110)) },
                label = "importerStage",
            ) { currentStage ->
                when (currentStage) {
                    ImporterStage.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OchaActivityIndicator(size = 24.dp)
                            OchaText(
                                "正在读取…",
                                style = OchaTheme.textStyles.subhead,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }

                    ImporterStage.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(cs.error.copy(alpha = if (cs.isDark) 0.18f else 0.10f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                OchaIcon("alert-circle", tint = cs.error, size = 22.dp)
                            }
                            OchaText(
                                errorText ?: "无法读取文件",
                                style = OchaTheme.textStyles.subhead,
                                color = cs.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            OchaActionButton(
                                text = "重新选择",
                                onClick = { pickers.pickGame { uri -> inspectUri(uri) } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    ImporterStage.Preview -> {
                        val current = preview ?: return@AnimatedContent
                        val coverBmp = rememberFileBitmap(coverPath)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            val coverShape = OchaRoundedRectangle(18.dp)
                            val coverBg = if (cs.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
                            Box(
                                modifier = Modifier
                                    .size(width = 96.dp, height = 132.dp)
                                    .then(
                                        if (coverBmp != null) {
                                            Modifier.shadow(
                                                elevation = if (cs.isDark) 10.dp else 12.dp,
                                                shape = coverShape,
                                                ambientColor = Color.Black.copy(0.18f),
                                                spotColor = Color.Black.copy(0.18f),
                                            )
                                        } else Modifier,
                                    )
                                    .clip(coverShape)
                                    .background(coverBg, coverShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        enabled = !importing,
                                    ) {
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
                                                .padding(6.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(0.56f), CircleShape)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) {
                                                    store.covers.discard(coverPath)
                                                    coverPath = null
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            OchaIcon("x", tint = Color.White, size = 12.dp)
                                        }
                                    }
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        OchaIcon("image-plus", tint = cs.onSurfaceVariant, size = 20.dp)
                                        OchaText("封面", style = OchaTheme.textStyles.footnote, color = cs.onSurfaceVariant)
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                current.engine?.let { eng ->
                                    StatusPill(text = eng.name, color = cs.primary)
                                }
                                if (current.encrypted) {
                                    StatusPill(text = "加密", color = cs.primary)
                                }
                                OchaText(
                                    "${current.fileCount} 个文件  ${formatBytes(current.totalBytes)}",
                                    style = OchaTheme.textStyles.footnote.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }

                            OchaTextField(
                                value = draftName,
                                onValueChange = { if (it.length <= 80) draftName = it },
                                placeholder = "容器名称",
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (current.encrypted) {
                                OchaTextField(
                                    value = password,
                                    onValueChange = {
                                        password = it
                                        if (errorText != null) errorText = null
                                    },
                                    placeholder = "解压密码",
                                    visualTransformation = if (passwordVisible) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    leading = {
                                        OchaIcon("lock", tint = cs.onSurfaceVariant, size = 16.dp)
                                    },
                                    trailing = {
                                        OchaIconButton(
                                            onClick = { passwordVisible = !passwordVisible },
                                            size = 28.dp,
                                        ) {
                                            OchaIcon(
                                                if (passwordVisible) "eye-off" else "eye",
                                                tint = cs.onSurfaceVariant,
                                                size = 16.dp,
                                                contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            if (importing) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OchaProgressBar(progress = progress)
                                    OchaText(
                                        progressText.ifEmpty { "正在导入…" },
                                        style = OchaTheme.textStyles.footnote.copy(fontFeatureSettings = "tnum"),
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }

                            errorText?.let { err ->
                                OchaText(err, style = OchaTheme.textStyles.footnote, color = cs.error)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OchaActionButton(
                                    text = "重选",
                                    primary = false,
                                    onClick = { pickers.pickGame { uri -> inspectUri(uri) } },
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
                                                    store.storage.importGame(
                                                        info = finalPreview,
                                                        password = password.takeIf { current.encrypted },
                                                    ) { prog ->
                                                        val pct = if (prog.total > 0) (prog.bytes.toDouble() / prog.total.toDouble()).toFloat() else 0f
                                                        progress = pct.coerceIn(0f, 1f)
                                                        progressText = "${(pct * 100).toInt()}%  ${formatBytes(prog.bytes)} / ${formatBytes(prog.total)}"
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
                                    enabled = !importing && (!current.encrypted || password.isNotEmpty()),
                                    modifier = Modifier.weight(1.4f),
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
        }
    }
}
