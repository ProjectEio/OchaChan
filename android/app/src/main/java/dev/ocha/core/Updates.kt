package dev.ocha.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URI

class Updates(private val context: Context, val baseDir: File, val client: ReleaseClient = ReleaseClient()) {
    companion object {
        const val REPOSITORY = "ProjectEio/OchaChan-Plugin"
        val INDEX_URI: URI = URI("https://github.com/$REPOSITORY/releases/latest/download/manifest.json")
        private val ORIGIN_URI: URI = URI("https://raw.githubusercontent.com/$REPOSITORY/main/channel.json")
        private val MIRROR_URI: URI = URI("https://cdn.jsdelivr.net/gh/$REPOSITORY@main/channel.json")
    }

    @Volatile var channel: Channel? = null
        private set
    @Volatile private var lastVerified: Channel? = null
    @Volatile var error: String? = null
        private set
    var plugins by mutableStateOf<List<StorePlugin>>(emptyList())
        private set
    var lastSyncedAt by mutableLongStateOf(0L)
        private set
    @Volatile var preferredMirror: String? = null

    private val refreshMutex = Mutex()
    private val storeMutex = Mutex()

    val revoked: Set<String> get() = (channel ?: lastVerified)?.revoked ?: emptySet()
    val mirrorStatuses: List<MirrorStatus> get() = client.lastResults
    val available: Boolean
        get() {
            if (AppInfo.isPreview) return false
            val latest = channel ?: return false
            return latest.current && latest.build > AppInfo.appBuild
        }

    private val cacheFile: File get() = File(baseDir, "channel.json")
    private val indexCacheFile: File get() = File(baseDir, "manifest.json")

    suspend fun restore() = withContext(Dispatchers.IO) {
        val cached = readCache()
        lastVerified = cached
        channel = if (usableOffline(cached)) cached else null
        val policy = channel
        if (policy != null && indexCacheFile.isFile && indexCacheFile.length() <= ReleaseClient.MAX_INDEX_SIZE) {
            runCatching {
                val decoded = StorePlugin.decodeIndex(indexCacheFile.readBytes(), policy)
                val ts = indexCacheFile.lastModified()
                withContext(Dispatchers.Main) {
                    plugins = decoded
                    lastSyncedAt = ts
                }
                android.util.Log.i("Ocha", "Restored ${decoded.size} cached workshop plugins")
            }.onFailure {
                android.util.Log.w("Ocha", "Cached workshop index invalid: ${it.message}")
            }
        }
    }

    private fun readCache(): Channel? = try {
        if (!cacheFile.isFile || cacheFile.length() > ReleaseClient.MAX_CHANNEL_SIZE) null
        else Channel.decode(cacheFile.readBytes())
    } catch (_: Exception) {
        null
    }

    private fun usableOffline(previous: Channel?): Boolean {
        if (previous == null || !previous.current) return false
        if (!cacheFile.isFile) return false
        val ageMs = System.currentTimeMillis() - cacheFile.lastModified()
        return ageMs in 0L until (7L * 86400L * 1000L)
    }

    suspend fun testMirrors(force: Boolean = true): List<MirrorStatus> {
        val current = channel
        val target = if (current != null && available) {
            URI("https://github.com/ProjectEio/OchaChan/releases/download/v${current.app.version}/Ocha.apk")
        } else INDEX_URI
        val size = if (current != null && available) current.app.size else null
        return client.testMirrors(target, size, force)
    }

    suspend fun refresh() = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            val previous = channel ?: lastVerified ?: readCache()
            error = null
            val raw: ByteArray
            try {
                raw = try {
                    client.readChannelMirrored(ORIGIN_URI, 4000, preferredMirror)
                } catch (_: IOException) {
                    client.readChannel(MIRROR_URI, 3000)
                }
                val next = Channel.decode(raw)
                next.validate(previous)
                if (channel?.fingerprint != next.fingerprint) {
                    withContext(Dispatchers.Main) { plugins = emptyList() }
                }
                lastVerified = next
                channel = next
            } catch (e: Exception) {
                android.util.Log.e("Ocha", "Channel refresh failed", e)
                lastVerified = previous
                channel = if (usableOffline(previous)) previous else null
                if (channel == null) {
                    withContext(Dispatchers.Main) { plugins = emptyList() }
                }
                val detail = e.message?.takeIf { it.isNotBlank() }
                val reason = if (e is IllegalArgumentException) (detail ?: "更新清单无效") else "无法连接更新服务"
                error = if (channel == null) "$reason（离线模式）" else "$reason（离线缓存）"
                return@withContext
            }
            try {
                val tmp = File("${cacheFile.path}.next")
                tmp.writeBytes(raw)
                if (cacheFile.exists()) cacheFile.delete()
                tmp.renameTo(cacheFile)
            } catch (_: IOException) {
                error = "无法保存更新清单"
            }
        }
    }

    suspend fun refreshStore() = storeMutex.withLock {
        val policy = channel ?: throw IllegalArgumentException("需联网获取工坊索引")
        requireTrust(policy.current, "需联网获取工坊索引")
        val (bytes, verified) = client.readIndexRaw(INDEX_URI, policy, preferredMirror)
        requireTrust(policy.current && policy.fingerprint == channel?.fingerprint, "更新清单已变化，请刷新工坊")
        val now = System.currentTimeMillis()
        withContext(Dispatchers.Main) {
            plugins = verified
            lastSyncedAt = now
        }
        android.util.Log.i("Ocha", "Synced ${verified.size} workshop plugins")
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File("${indexCacheFile.path}.next")
                tmp.writeBytes(bytes)
                if (indexCacheFile.exists()) indexCacheFile.delete()
                tmp.renameTo(indexCacheFile)
            }
        }
    }

    fun requireListed(plugin: StorePlugin) {
        requireTrust(plugin in plugins, "工坊索引已更新，请刷新")
    }

    suspend fun downloadPlugin(plugin: StorePlugin, onProgress: (Float) -> Unit): File {
        requireListed(plugin)
        val ext = if (plugin.detached) "zip" else "ocha"
        val dest = File(context.cacheDir, "ocha-plugins/${plugin.id}.$ext")
        return client.download(plugin.url, plugin, dest, onProgress, preferredMirror)
    }

    suspend fun installUpdate(activity: Activity, onProgress: (Float) -> Unit): Boolean {
        val current = channel ?: throw IllegalArgumentException("没有可安装的更新")
        requireTrust(available, "没有可安装的更新")
        val apk = File(context.cacheDir, "ocha-updates/Ocha.apk")
        val app = current.app
        if (!ReleaseClient.matches(apk, app)) {
            client.download(
                URI("https://github.com/ProjectEio/OchaChan/releases/download/v${app.version}/Ocha.apk"),
                app, apk, onProgress, preferredMirror,
            )
        }
        requireTrust(channel == current && current.current, "更新清单已变化，请重试")
        return triggerSystemInstaller(activity, apk, current.build.toLong())
    }

    private fun triggerSystemInstaller(activity: Activity, apk: File, build: Long): Boolean {
        val id = activity.packageName
        val pm = activity.packageManager
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val installed = pm.getPackageInfo(id, flags)
        val update = pm.getPackageArchiveInfo(apk.absolutePath, flags)
        requireTrust(
            update != null && id == update.packageName &&
                update.longVersionCode == build &&
                update.longVersionCode > installed.longVersionCode &&
                update.signingInfo != null && installed.signingInfo != null &&
                installed.signingInfo!!.apkContentsSigners.contentEquals(update.signingInfo!!.apkContentsSigners),
            "安装包版本、包名或签名证书不匹配",
        )
        if (!pm.canRequestPackageInstalls()) {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$id")))
            return false
        }
        val uri = FileProvider.getUriForFile(activity, "$id.updates", apk)
        activity.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
        return true
    }
}
