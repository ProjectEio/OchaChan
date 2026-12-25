package dev.ocha.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.math.roundToInt

data class MirrorSource(val id: String, val name: String, val prefixUrl: String? = null) {
    val isOfficial: Boolean get() = prefixUrl == null
    fun buildUri(target: URI): URI = if (prefixUrl == null) target else URI("$prefixUrl$target")
}

val MIRROR_SOURCES: List<MirrorSource> = listOf(
    MirrorSource("official", "GitHub 官方直连"),
    MirrorSource("gh-proxy", "gh-proxy.com", "https://gh-proxy.com/"),
    MirrorSource("edgeone-gh-proxy", "edgeone.gh-proxy.com", "https://edgeone.gh-proxy.com/"),
    MirrorSource("cdn-gh-proxy", "cdn.gh-proxy.com", "https://cdn.gh-proxy.com/"),
    MirrorSource("hk-gh-proxy-com", "hk.gh-proxy.com", "https://hk.gh-proxy.com/"),
    MirrorSource("gh-proxy-org", "gh-proxy.org", "https://gh-proxy.org/"),
    MirrorSource("hk-gh-proxy-org", "hk.gh-proxy.org", "https://hk.gh-proxy.org/"),
    MirrorSource("edgeone-gh-proxy-org", "edgeone.gh-proxy.org", "https://edgeone.gh-proxy.org/"),
    MirrorSource("cdn-gh-proxy-org", "cdn.gh-proxy.org", "https://cdn.gh-proxy.org/"),
    MirrorSource("ghproxy-monkeyray", "ghproxy.monkeyray.net", "https://ghproxy.monkeyray.net/"),
    MirrorSource("ghproxy-cfd", "ghproxy.cfd", "https://ghproxy.cfd/"),
    MirrorSource("ghproxy-cc", "ghproxy.cc", "https://ghproxy.cc/"),
    MirrorSource("github-chenc", "github.chenc.dev", "https://github.chenc.dev/"),
    MirrorSource("gh-inkchills", "gh.inkchills.cn", "https://gh.inkchills.cn/"),
    MirrorSource("gh-sixyin", "gh.sixyin.com", "https://gh.sixyin.com/"),
    MirrorSource("tvv-tw", "tvv.tw", "https://tvv.tw/"),
    MirrorSource("fastfile-asfd", "fastfile.asfd.cn", "https://fastfile.asfd.cn/"),
    MirrorSource("ghproxy-icu", "ghproxy.icu", "https://ghproxy.icu/"),
    MirrorSource("hub-glowp", "hub.glowp.xyz", "https://hub.glowp.xyz/"),
    MirrorSource("gitproxy-mrhjx", "gitproxy.mrhjx.cn", "https://gitproxy.mrhjx.cn/"),
)

fun findMirror(id: String?): MirrorSource? =
    if (id.isNullOrEmpty()) null else MIRROR_SOURCES.firstOrNull { it.id == id }

data class MirrorStatus(
    val id: String,
    val name: String,
    val ok: Boolean,
    val latencyMs: Int,
    val speedBytesPerSec: Long = 0L,
    val error: String? = null,
    val recommended: Boolean = false,
) {
    fun estimatedSeconds(fileSize: Long): Double {
        if (!ok) return Double.POSITIVE_INFINITY
        if (speedBytesPerSec <= 0L) return latencyMs / 1000.0
        return (latencyMs / 1000.0) + (fileSize.toDouble() / speedBytesPerSec.toDouble())
    }

    val summary: String
        get() = when {
            !ok -> error ?: "不可用"
            speedBytesPerSec > 0 -> "$latencyMs ms · ${formatSpeed(speedBytesPerSec)}"
            else -> "$latencyMs ms"
        }

    private fun formatSpeed(bps: Long): String = when {
        bps >= 1024L * 1024L -> "%.1f MB/s".format(bps / (1024.0 * 1024.0))
        bps >= 1024L -> "${(bps / 1024.0).roundToInt()} KB/s"
        else -> "$bps B/s"
    }
}

class ReleaseClient {
    companion object {
        const val MAX_CHANNEL_SIZE = 2 shl 20
        const val MAX_INDEX_SIZE = 4 shl 20
        private const val SAMPLE = 16384
        private const val SPEED_SAMPLE = 65536
        private const val TEST_TIMEOUT_MS = 4000
        private const val TTL_MS = 30L * 60L * 1000L

        @Volatile var cachedResults: List<MirrorStatus> = emptyList()
            private set
        @Volatile private var updatedAtMs: Long = 0L

        private val fresh: Boolean
            get() = updatedAtMs > 0L && cachedResults.isNotEmpty() && (System.currentTimeMillis() - updatedAtMs) < TTL_MS

        fun matches(file: File, asset: ReleaseAsset): Boolean =
            file.isFile && file.length() == asset.size && sha256File(file) == asset.hash
    }

    val lastResults: List<MirrorStatus> get() = cachedResults

    private fun supportsMirror(uri: URI): Boolean {
        if (uri.scheme != "https" || uri.query != null || uri.fragment != null) return false
        val segs = uri.path.orEmpty().trimStart('/').split('/')
        if (uri.authority == "github.com") {
            return segs.size == 6 && segs[2] == "releases" &&
                (segs[3] == "download" || (segs[3] == "latest" && segs[4] == "download"))
        }
        if (uri.authority == "raw.githubusercontent.com") return segs.size >= 4
        return false
    }

    private fun openConnection(start: URI, timeoutMs: Int, range: String? = null): HttpURLConnection {
        var uri = start
        for (hop in 0..5) {
            requireTrust(uri.scheme == "https" && uri.userInfo == null, "下载地址不安全")
            val conn = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("User-Agent", "OchaChan/2.0")
                if (range != null) setRequestProperty("Range", range)
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_OK || (range != null && code == HttpURLConnection.HTTP_PARTIAL)) {
                return conn
            }
            val location = conn.getHeaderField("Location")
            conn.disconnect()
            if (code !in 300..399 || location.isNullOrEmpty()) {
                throw IOException("HTTP $code")
            }
            uri = uri.resolve(location)
        }
        throw IOException("重定向次数过多")
    }

    private fun orderedSources(preferredId: String?): List<MirrorSource> {
        val ranked = mutableListOf<MirrorSource>()
        val seen = mutableSetOf<String>()
        findMirror(preferredId)?.let { if (seen.add(it.id)) ranked.add(it) }
        if (fresh) {
            for (r in cachedResults) {
                if (!r.ok) continue
                findMirror(r.id)?.let { if (seen.add(it.id)) ranked.add(it) }
            }
        }
        for (s in MIRROR_SOURCES) if (seen.add(s.id)) ranked.add(s)
        return ranked
    }

    private fun testSource(source: MirrorSource, target: URI, size: Long?, sampleBytes: Int): MirrorStatus {
        val route = source.buildUri(target)
        val t0 = System.nanoTime()
        return try {
            val end = if (size != null && size in 1 until sampleBytes.toLong()) size - 1 else (sampleBytes - 1).toLong()
            val conn = openConnection(route, TEST_TIMEOUT_MS, "bytes=0-$end")
            try {
                val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L).toInt()
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_PARTIAL) {
                    val cr = conn.getHeaderField("Content-Range")
                    if (cr == null || !cr.startsWith("bytes 0-") || (size != null && !cr.endsWith("/$size"))) {
                        return MirrorStatus(source.id, source.name, false, latencyMs, error = "大小不符")
                    }
                } else if (size != null && conn.contentLengthLong >= 0 && conn.contentLengthLong != size) {
                    return MirrorStatus(source.id, source.name, false, latencyMs, error = "大小不符")
                }
                val prefix = when {
                    route.path.endsWith(".json") -> byteArrayOf('{'.code.toByte())
                    route.path.endsWith(".ocha") -> PackageProof.MAGIC
                    else -> byteArrayOf(80, 75, 3, 4)
                }
                val startRead = System.nanoTime()
                var received = 0
                val buf = ByteArray(8192)
                var valid = true
                conn.inputStream.use { input ->
                    while (received < sampleBytes) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        for (i in 0 until n) {
                            val idx = received + i
                            if (idx < prefix.size && buf[i] != prefix[idx]) { valid = false; break }
                        }
                        if (!valid) break
                        received += n
                    }
                }
                if (!valid || received < prefix.size) {
                    return MirrorStatus(source.id, source.name, false, latencyMs, error = "响应异常")
                }
                val sec = (System.nanoTime() - startRead) / 1_000_000_000.0
                val speed = if (sec > 0.001) (received / sec).toLong() else 0L
                MirrorStatus(source.id, source.name, true, latencyMs, speedBytesPerSec = speed)
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt()
            val msg = if (e is java.net.SocketTimeoutException) "超时" else e.message ?: "失败"
            MirrorStatus(source.id, source.name, false, ms, error = msg)
        } catch (_: Exception) {
            val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt()
            MirrorStatus(source.id, source.name, false, ms, error = "失败")
        }
    }

    suspend fun testMirrors(target: URI, size: Long? = null, force: Boolean = false): List<MirrorStatus> =
        withContext(Dispatchers.IO) {
            if (!force && fresh) return@withContext cachedResults
            val sample = if (size != null && size > SPEED_SAMPLE) SPEED_SAMPLE else SAMPLE
            val results = coroutineScope {
                MIRROR_SOURCES.map { src ->
                    async { testSource(src, target, size, sample) }
                }.awaitAll()
            }
            val refSize = size ?: SPEED_SAMPLE.toLong()
            val sorted = results.sortedWith { a, b ->
                if (a.ok != b.ok) return@sortedWith if (a.ok) -1 else 1
                if (!a.ok) return@sortedWith a.latencyMs.compareTo(b.latencyMs)
                val cmp = a.estimatedSeconds(refSize).compareTo(b.estimatedSeconds(refSize))
                if (cmp != 0) cmp else a.latencyMs.compareTo(b.latencyMs)
            }
            val bestId = sorted.firstOrNull { it.ok }?.id
            val marked = sorted.map { it.copy(recommended = bestId != null && it.id == bestId) }
            cachedResults = marked
            updatedAtMs = System.currentTimeMillis()
            marked
        }

    private fun readDocument(uri: URI, timeoutMs: Int, maxSize: Int): ByteArray {
        val conn = openConnection(uri, timeoutMs)
        return try {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16384)
            conn.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    requireTrust(out.size() + n <= maxSize, "清单过大")
                    out.write(buf, 0, n)
                }
            }
            out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    suspend fun readChannel(uri: URI, timeoutMs: Int): ByteArray = withContext(Dispatchers.IO) {
        readDocument(uri, timeoutMs, MAX_CHANNEL_SIZE)
    }

    suspend fun readChannelMirrored(uri: URI, timeoutMs: Int, preferredMirrorId: String? = null): ByteArray =
        withContext(Dispatchers.IO) {
            if (!supportsMirror(uri)) return@withContext readDocument(uri, timeoutMs, MAX_CHANNEL_SIZE)
            val candidates = orderedSources(preferredMirrorId).take(5)
            raceFirstSuccess(candidates, timeoutMs) { src ->
                readDocument(src.buildUri(uri), timeoutMs, MAX_CHANNEL_SIZE)
            }
        }

    suspend fun readIndexRaw(uri: URI, policy: Channel, preferredMirrorId: String? = null): Pair<ByteArray, List<StorePlugin>> =
        withContext(Dispatchers.IO) {
            val candidates = orderedSources(preferredMirrorId).take(8)
            val timeoutMs = 8_000
            if (!supportsMirror(uri)) {
                val bytes = readDocument(uri, timeoutMs, MAX_INDEX_SIZE)
                return@withContext bytes to StorePlugin.decodeIndex(bytes, policy)
            }
            // Race mirrors in fast parallel batches so Workshop never stalls on dead mirrors!
            var lastError: Exception? = null
            for (batch in candidates.chunked(4)) {
                try {
                    return@withContext raceFirstSuccess(batch, timeoutMs) { src ->
                        val bytes = readDocument(src.buildUri(uri), timeoutMs, MAX_INDEX_SIZE)
                        bytes to StorePlugin.decodeIndex(bytes, policy)
                    }
                } catch (e: IllegalArgumentException) {
                    // Schema / signature failure won't differ on another mirror; fail immediately
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    android.util.Log.w("Ocha", "Workshop index batch failed: ${e.message}")
                }
            }
            throw lastError ?: IOException("无法同步工坊索引")
        }

    suspend fun readIndex(uri: URI, policy: Channel, preferredMirrorId: String? = null): List<StorePlugin> =
        readIndexRaw(uri, policy, preferredMirrorId).second

    private suspend fun <T> raceFirstSuccess(
        sources: List<MirrorSource>,
        timeoutMs: Int,
        block: suspend (MirrorSource) -> T,
    ): T = kotlinx.coroutines.supervisorScope {
        val result = kotlinx.coroutines.CompletableDeferred<T>()
        var remaining = sources.size
        val lock = Any()
        val jobs = sources.map { src ->
            launch(Dispatchers.IO) {
                try {
                    val value = block(src)
                    result.complete(value)
                } catch (e: Exception) {
                    android.util.Log.w("Ocha", "Mirror ${src.id} failed (${timeoutMs}ms): ${e.message}")
                    synchronized(lock) {
                        remaining--
                        if (remaining == 0 && !result.isCompleted) {
                            result.completeExceptionally(e)
                        }
                    }
                }
            }
        }
        try {
            result.await()
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    suspend fun download(
        uri: URI,
        asset: ReleaseAsset,
        destination: File,
        onProgress: (Float) -> Unit,
        preferredMirrorId: String? = null,
    ): File = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        transfer(uri, preferredMirrorId) { route ->
            downloadSingle(route, asset, destination, onProgress)
        }
    }

    private fun <T> transfer(uri: URI, preferredMirrorId: String?, block: (URI) -> T): T {
        if (!supportsMirror(uri)) return block(uri)
        var lastError: Exception? = null
        var triedOrigin = false
        for (source in orderedSources(preferredMirrorId)) {
            if (source.isOfficial) triedOrigin = true
            try {
                return block(source.buildUri(uri))
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (!triedOrigin) return block(uri)
        throw lastError ?: IOException("下载失败")
    }

    private fun downloadSingle(uri: URI, asset: ReleaseAsset, destination: File, onProgress: (Float) -> Unit): File {
        val part = File("${destination.path}.${asset.hash}.part")
        val offset = if (part.isFile) part.length() else 0L
        val range = if (offset in 1 until asset.size) "bytes=$offset-" else null
        val conn = openConnection(uri, 25_000, range)
        try {
            val partial = conn.responseCode == HttpURLConnection.HTTP_PARTIAL
            var size = if (partial) offset else 0L
            if (partial) {
                requireTrust(
                    conn.getHeaderField("Content-Range") == "bytes $offset-${asset.size - 1}/${asset.size}",
                    "下载续传位置不符",
                )
            }
            val len = conn.contentLengthLong
            requireTrust(len < 0 || size + len == asset.size, "下载文件大小与清单不符")
            FileOutputStream(part, partial).use { out ->
                conn.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        size += n
                        requireTrust(size <= asset.size, "下载文件超过清单大小")
                        out.write(buf, 0, n)
                        onProgress((size.toDouble() / asset.size.toDouble()).toFloat().coerceIn(0f, 1f))
                    }
                }
            }
            if (size < asset.size) throw IOException("下载中断")
            if (!matches(part, asset)) {
                part.delete()
                throw IllegalArgumentException("下载文件校验失败，请重新下载")
            }
            if (destination.exists()) destination.delete()
            if (!part.renameTo(destination)) throw IOException("无法保存下载文件")
            return destination
        } finally {
            conn.disconnect()
        }
    }
}
