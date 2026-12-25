package dev.ocha.core

import org.json.JSONObject
import java.io.File
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Base64

fun verifyPluginFile(
    file: File,
    channel: Channel?,
    listing: StorePlugin? = null,
    anchor: String = RELEASE_PUBLIC_KEY,
    requireChannel: Boolean = true,
): Pair<PackageProof, Long> {
    if (listing != null) {
        requireTrust(file.length() == listing.size && sha256File(file) == listing.hash, "下载文件校验失败")
    }
    val (header, offset) = if (listing != null && listing.detached) {
        listing.header to 0L
    } else {
        PackageProof.splitFile(file)
    }
    val proof = PackageProof.verify(header, channel, anchor, requireChannel)
    if (listing != null) {
        proof.checkManifest(listing.manifest)
        requireTrust(
            proof.info.getJSONObject("files").getString("ocha.ini") == listing.manifestHash &&
                (listing.detached || sha256Hex(header) == sha256Hex(listing.header)),
            "下载的插件与工坊清单不符",
        )
    }
    proof.verifyPayloadFile(file, offset)
    return proof to offset
}

class StorePlugin private constructor(
    val url: URI,
    val header: ByteArray,
    val manifestHash: String,
    val manifest: PluginManifest,
    row: JSONObject,
) : ReleaseAsset(row) {
    val id: String get() = manifest.id
    val kind: String get() = manifest.kind
    val name: String get() = manifest.name
    val description: String get() = manifest.description
    val detached: Boolean get() = url.path.endsWith(".zip")

    fun newerThan(installed: String): Boolean {
        val other = releaseVersion(installed) ?: return false
        val current = releaseVersion(version) ?: return false
        for (i in current.indices) {
            if (current[i] != other[i]) return current[i] > other[i]
        }
        return false
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is StorePlugin && id == other.id && version == other.version && hash == other.hash)

    override fun hashCode(): Int = id.hashCode() * 31 + hash.hashCode()

    companion object {
        private val ALLOWED_HOSTS = setOf("github.com", "gitee.com", "codeberg.org")

        private fun readRow(row: JSONObject, policy: Channel): StorePlugin? {
            val location = row.getString("url")
            val uri = URI(location)
            val segments = uri.path.orEmpty().trimStart('/').split('/')
            requireTrust(
                location.length <= 500 &&
                    location == uri.toString() &&
                    uri.scheme == "https" &&
                    uri.authority in ALLOWED_HOSTS &&
                    uri.query == null &&
                    uri.fragment == null &&
                    segments.size == 6 &&
                    segments.all { it.isNotEmpty() } &&
                    segments[2] == "releases" &&
                    segments[3] == "download" &&
                    (uri.path.endsWith(".ocha") || uri.path.endsWith(".zip")),
                "插件下载链接无效",
            )
            val envelope = row.getJSONObject("proof")
            val header = canonicalJson(envelope).toByteArray(StandardCharsets.UTF_8)
            requireTrust(header.size <= PackageProof.MAX_HEADER, "插件头过大")
            val pkg = envelope.getJSONObject("package")
            val info = JSONObject(String(Base64.getDecoder().decode(pkg.getString("data")), StandardCharsets.UTF_8))
            if (info.getString("serial") in policy.revoked) return null

            val iniText = row.getString("ini")
            val iniBytes = iniText.toByteArray(StandardCharsets.UTF_8)
            requireTrust(iniBytes.size <= 16384, "插件清单过大")
            val manifestHash = sha256Hex(iniBytes)
            requireTrust(manifestHash == info.getJSONObject("files").getString("ocha.ini"), "插件介绍与签名不符")
            val ini = PluginManifest.parse(iniText)
            val plugin = StorePlugin(uri, header, manifestHash, ini, row)
            requireTrust(
                plugin.id == row.getString("id") &&
                    plugin.id == info.getString("id") &&
                    plugin.kind == info.getString("kind") &&
                    plugin.version == info.getString("version") &&
                    ini.entry == "${ini.id}.so" &&
                    plugin.version == ini.version &&
                    releaseVersion(plugin.version) != null,
                "插件标识或版本与签名不符",
            )
            val archive = ReleaseAsset(info)
            val overhead = if (plugin.detached) 0L else 12L + header.size
            requireTrust(
                plugin.size == archive.size + overhead &&
                    (!plugin.detached || plugin.hash == archive.hash),
                "插件包与签名不符",
            )
            return plugin
        }

        fun decodeIndex(bytes: ByteArray, policy: Channel): List<StorePlugin> {
            requireTrust(policy.current, "更新清单已过期，请刷新")
            val index = JSONObject(String(bytes, StandardCharsets.UTF_8))
            val rows = index.getJSONArray("plugins")
            requireTrust(index.getInt("schema") == 1 && rows.length() in 1..2000, "不支持的插件索引")
            val ids = mutableSetOf<String>()
            val entries = mutableListOf<StorePlugin>()
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                requireTrust(ids.add(row.getString("id")), "插件索引中有重复的 ID")
                readRow(row, policy)?.let { entries.add(it) }
            }
            return entries
        }

        /**
         * Canonical compact JSON matching Python's `json.dumps(obj, separators=(',', ':'), sort_keys=True)`.
         * Avoids Android `org.json.JSONObject.toString()` escaping `/` as `\/` in base64 signatures,
         * which corrupts both header byte length and SHA-256 verification against `.ocha` archives.
         */
        private fun canonicalJson(value: Any?): String = when (value) {
            null, JSONObject.NULL -> "null"
            is Boolean, is Number -> value.toString()
            is String -> buildString(value.length + 2) {
                append('"')
                for (ch in value) {
                    when (ch) {
                        '\\' -> append("\\\\")
                        '"' -> append("\\\"")
                        '\b' -> append("\\b")
                        '\u000C' -> append("\\f")
                        '\n' -> append("\\n")
                        '\r' -> append("\\r")
                        '\t' -> append("\\t")
                        else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
                    }
                }
                append('"')
            }
            is org.json.JSONArray -> buildString {
                append('[')
                for (i in 0 until value.length()) {
                    if (i > 0) append(',')
                    append(canonicalJson(value.get(i)))
                }
                append(']')
            }
            is JSONObject -> {
                val keys = mutableListOf<String>()
                val it = value.keys()
                while (it.hasNext()) keys.add(it.next())
                keys.sort()
                buildString {
                    append('{')
                    keys.forEachIndexed { idx, k ->
                        if (idx > 0) append(',')
                        append(canonicalJson(k))
                        append(':')
                        append(canonicalJson(value.get(k)))
                    }
                    append('}')
                }
            }
            else -> canonicalJson(value.toString())
        }
    }
}
