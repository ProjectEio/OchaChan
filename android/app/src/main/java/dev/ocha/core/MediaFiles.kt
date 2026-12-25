package dev.ocha.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

fun parseCoverUrl(value: String): URI? {
    if (value.isEmpty() || value.length > 2048 || '\\' in value) return null
    if (value.any { it.code <= 0x20 || it.code == 0x7F }) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (uri.scheme != "https" || uri.host.isNullOrEmpty() || uri.userInfo != null ||
        uri.fragment != null || '%' in uri.host || uri.port == 0 || uri.port > 65535
    ) return null
    return uri
}

fun CoverApi.endpoint(customUrl: String): URI? = when (this) {
    CoverApi.DISABLED -> null
    CoverApi.CUSTOM -> parseCoverUrl(customUrl)
    else -> url?.let { URI(it) }
}

class CoverFiles(private val context: Context, private val storage: Storage) {
    private val dir: File get() = File(storage.baseDir, "covers")
    private val limit = 24L shl 20

    suspend fun importFromUri(uri: Uri): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                if (out.size().toLong() + n > limit) throw IllegalArgumentException("图片不能超过 24 MB")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: throw IOException("无法读取图片")
        saveNormalized(bytes)
    }

    suspend fun automatic(item: OchaContainer, api: URI?): CoverArt? = withContext(Dispatchers.IO) {
        if (!item.needsCover) return@withContext null
        item.recognition["cover"]?.let { rel ->
            runCatching {
                val file = storage.gameCover(item.id, rel)
                if (file != null && file.length() <= limit) {
                    return@withContext CoverArt(saveNormalized(file.readBytes()), CoverOrigin.GAME)
                }
            }
        }
        if (api == null) return@withContext null
        runCatching {
            val bytes = fetchCover(api)
            CoverArt(saveNormalized(bytes), CoverOrigin.ONLINE)
        }.getOrNull()
    }

    private fun fetchCover(start: URI): ByteArray {
        val formats = setOf("image/jpeg", "image/png", "image/webp")
        val maxBytes = 8 shl 20
        var uri = start
        for (hop in 0..3) {
            require(parseCoverUrl(uri.toString()) != null) { "请使用 HTTPS 图片地址" }
            val conn = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 5000
                readTimeout = 10_000
                setRequestProperty("Accept", formats.joinToString(", "))
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    uri = uri.resolve(loc)
                    continue
                }
                val mime = conn.contentType?.substringBefore(';')?.trim()?.lowercase()
                if (code != HttpURLConnection.HTTP_OK || mime !in formats) {
                    throw IllegalArgumentException("接口未返回图片")
                }
                if (conn.contentLengthLong > maxBytes) throw IllegalArgumentException("图片过大")
                val out = ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                conn.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (out.size() + n > maxBytes) throw IllegalArgumentException("图片过大")
                        out.write(buf, 0, n)
                    }
                }
                return out.toByteArray()
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalArgumentException("图片重定向异常")
    }

    private fun saveNormalized(bytes: ByteArray): String {
        require(bytes.isNotEmpty() && bytes.size <= limit) { "图片内容无效" }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val w = opts.outWidth
        val h = opts.outHeight
        require(w >= 1 && h >= 1 && w.toLong() * h.toLong() <= (32L shl 20)) { "图片尺寸过大或无效" }
        val sample = maxOf(1, maxOf(w, h) / 960)
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: throw IllegalArgumentException("无法读取图片")
        val maxSide = maxOf(decoded.width, decoded.height)
        val scaled = if (maxSide > 960) {
            val factor = 960f / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * factor).toInt().coerceAtLeast(1),
                (decoded.height * factor).toInt().coerceAtLeast(1),
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        } else decoded
        dir.mkdirs()
        val file = File(dir, "${System.currentTimeMillis() * 1000L + (System.nanoTime() % 1000L)}.png")
        try {
            FileOutputStream(file).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            return file.absolutePath
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            scaled.recycle()
        }
    }

    fun discard(path: String?) {
        if (path == null) return
        val prefix = "${dir.absolutePath}/"
        if (!path.startsWith(prefix) || !path.endsWith(".png")) return
        runCatching { File(path).delete() }
    }
}

class BackgroundFiles(private val context: Context, baseDir: File) {
    private val dir = File(baseDir, "backgrounds")
    private val imageLimit = 24L shl 20
    private val videoLimit = 256L shl 20

    suspend fun importFromUri(uri: Uri, displayName: String?): Pair<String, OchaBackgroundType> =
        withContext(Dispatchers.IO) {
            val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                .ifEmpty {
                    val mime = context.contentResolver.getType(uri).orEmpty()
                    when {
                        mime.startsWith("video/") -> "mp4"
                        mime.contains("png") -> "png"
                        mime.contains("webp") -> "webp"
                        else -> "jpg"
                    }
                }
            val type = when (ext) {
                "mp4", "mov", "m4v", "webm" -> OchaBackgroundType.VIDEO
                else -> OchaBackgroundType.IMAGE
            }
            val limit = if (type == OchaBackgroundType.VIDEO) videoLimit else imageLimit
            dir.mkdirs()
            val target = File(dir, "${System.currentTimeMillis() * 1000L}.$ext")
            try {
                var total = 0L
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(target).use { out ->
                        val buf = ByteArray(128 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > limit) {
                                throw IllegalArgumentException(
                                    if (type == OchaBackgroundType.VIDEO) "视频不能超过 256 MB" else "图片不能超过 24 MB",
                                )
                            }
                            out.write(buf, 0, n)
                        }
                    }
                } ?: throw IOException("无法读取文件")
                if (total == 0L) throw IllegalArgumentException("文件为空")
                target.absolutePath to type
            } catch (e: Exception) {
                target.delete()
                throw e
            }
        }

    fun discard(path: String?) {
        if (path == null) return
        val prefix = "${dir.absolutePath}/"
        if (!path.startsWith(prefix)) return
        runCatching { File(path).delete() }
    }
}
