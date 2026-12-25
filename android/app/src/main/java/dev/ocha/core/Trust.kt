package dev.ocha.core

import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64

const val RELEASE_PUBLIC_KEY = "dIAwBb5esWzxvdAqkLEhyhQ3P8BH3XsWwwp3W2FPO7c="

fun epochSeconds(): Long = System.currentTimeMillis() / 1000L

fun releaseVersion(version: String): List<Int>? {
    val fields = version.split('.')
    if (fields.size != 3) return null
    val parts = mutableListOf<Int>()
    for (f in fields) {
        val n = f.toIntOrNull() ?: return null
        if (n < 0 || n > 999999999 || n.toString() != f) return null
        parts.add(n)
    }
    return parts
}

private val SERIAL_REGEX = Regex("^[0-9a-f]{32}$")
private val HASH_REGEX = Regex("^[0-9a-f]{64}$")

fun requireTrust(ok: Boolean, reason: String) {
    if (!ok) throw IllegalArgumentException(reason)
}

fun sha256Hex(bytes: ByteArray): String {
    val md = MessageDigest.getInstance("SHA-256")
    return md.digest(bytes).toHex()
}

fun sha256File(file: File, offset: Long = 0L): String {
    val md = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(64 * 1024)
    RandomAccessFile(file, "r").use { raf ->
        if (offset > 0) raf.seek(offset)
        while (true) {
            val n = raf.read(buf)
            if (n <= 0) break
            md.update(buf, 0, n)
        }
    }
    return md.digest().toHex()
}

private fun ByteArray.toHex(): String {
    val chars = CharArray(size * 2)
    val hex = "0123456789abcdef"
    for (i in indices) {
        val v = this[i].toInt() and 0xFF
        chars[i * 2] = hex[v ushr 4]
        chars[i * 2 + 1] = hex[v and 0x0F]
    }
    return String(chars)
}

private fun openEnvelope(role: String, envelope: JSONObject?, anchorB64: String): ByteArray {
    requireTrust(envelope != null, "缺少签名或数据")
    val dataB64 = envelope!!.optString("data", "")
    val sigB64 = envelope.optString("signature", "")
    requireTrust(dataB64.isNotEmpty() && sigB64.isNotEmpty(), "缺少签名或数据")
    val decoder = Base64.getDecoder()
    val data = decoder.decode(dataB64)
    val sig = decoder.decode(sigB64)
    val pub = decoder.decode(anchorB64)
    requireTrust(sig.size == 64 && pub.size == 32, "签名格式错误")
    val prefix = "OchaChan/v1/$role\u0000".toByteArray(StandardCharsets.UTF_8)
    val msg = ByteArray(prefix.size + data.size)
    System.arraycopy(prefix, 0, msg, 0, prefix.size)
    System.arraycopy(data, 0, msg, prefix.size, data.size)
    requireTrust(Ed25519.verify(pub, msg, sig), "签名无效")
    return data
}

open class ReleaseAsset(data: JSONObject, limit: Long? = null) {
    val version: String = data.getString("version")
    val size: Long = data.getLong("size")
    val hash: String = data.getString("sha256")

    init {
        requireTrust(
            version.isNotEmpty() && size > 0 && (limit == null || size <= limit) && HASH_REGEX.matches(hash),
            "文件清单无效",
        )
    }

    fun check(bytes: ByteArray) {
        requireTrust(bytes.size.toLong() == size && sha256Hex(bytes) == hash, "下载文件校验失败")
    }
}

class Channel private constructor(data: JSONObject, val fingerprint: String) {
    val issued: Long = data.getLong("issued")
    val expires: Long = data.getLong("expires")
    val revoked: Set<String> = buildSet {
        val arr = data.getJSONArray("revoked")
        for (i in 0 until arr.length()) add(arr.getString(i))
    }
    val app: ReleaseAsset = ReleaseAsset(data.getJSONObject("app"), 256L shl 20)
    val build: Int = data.getJSONObject("app").getInt("build")

    init {
        requireTrust(
            data.getJSONObject("app").getString("id") == "dev.ocha" &&
                releaseVersion(app.version) != null &&
                build > 0 &&
                revoked.all { SERIAL_REGEX.matches(it) } &&
                expires > issued &&
                expires - issued <= 366L * 86400L,
            "更新清单无效",
        )
    }

    val current: Boolean
        get() {
            val now = epochSeconds()
            return now >= issued - 300 && now < expires
        }

    fun validate(previous: Channel?) {
        requireTrust(current, "清单已过期")
        if (previous == null) return
        requireTrust(
            issued >= previous.issued &&
                build >= previous.build &&
                (issued != previous.issued || fingerprint == previous.fingerprint) &&
                revoked.containsAll(previous.revoked),
            "清单版本过旧",
        )
    }

    companion object {
        fun decode(bytes: ByteArray, anchor: String = RELEASE_PUBLIC_KEY): Channel {
            val envelope = JSONObject(String(bytes, StandardCharsets.UTF_8))
            val data = openEnvelope("channel", envelope, anchor)
            return try {
                Channel(JSONObject(String(data, StandardCharsets.UTF_8)), sha256Hex(data))
            } catch (e: Exception) {
                throw IllegalArgumentException("更新清单字段无效", e)
            }
        }
    }
}

class InactiveCertificate : IllegalArgumentException("开发者证书已吊销或不在有效期内")

class PackageProof private constructor(val header: ByteArray, val info: JSONObject) {
    val id: String get() = info.getString("id")

    fun writeReceipt(folder: File) {
        val record = JSONObject().apply {
            for (k in listOf("id", "kind", "version", "serial")) put(k, info.get(k))
        }
        File(folder, RECEIPT).writeText(record.toString(), StandardCharsets.UTF_8)
    }

    fun verifyPayloadFile(file: File, offset: Long) {
        val asset = ReleaseAsset(info)
        requireTrust(file.length() - offset == asset.size, "下载文件校验失败")
        requireTrust(sha256File(file, offset) == asset.hash, "下载文件校验失败")
    }

    fun verifyDirectory(folder: File): PluginManifest {
        val filesObj = info.getJSONObject("files")
        val expected = mutableMapOf<String, String>()
        val keys = filesObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            expected[k] = filesObj.getString(k)
        }
        requireTrust("ocha.ini" in expected && "$id.so" in expected && RECEIPT !in expected, "签名文件列表不完整")
        val basePath = folder.toPath()
        Files.walk(basePath).use { stream ->
            for (p in stream) {
                if (p == basePath) continue
                if (Files.isSymbolicLink(p)) throw IllegalArgumentException("插件包含链接")
                if (Files.isDirectory(p)) continue
                val rel = basePath.relativize(p).toString().replace('\\', '/')
                requireTrust(rel != RECEIPT, "插件包包含安装记录")
                requireTrust(expected.remove(rel) == sha256File(p.toFile()), "插件文件已被更改")
            }
        }
        requireTrust(expected.isEmpty(), "插件缺少文件")
        val ini = PluginManifest.read(folder)
        checkManifest(ini)
        return ini
    }

    fun checkManifest(ini: PluginManifest) {
        requireTrust(
            ini.id == id &&
                ini.kind == info.getString("kind") &&
                ini.version == info.getString("version") &&
                ini.entry == "$id.so",
            "插件信息与签名不符",
        )
    }

    companion object {
        const val RECEIPT = ".ocha-proof"
        val MAGIC = byteArrayOf(79, 67, 72, 65, 1, 13, 10, 26)
        const val MAX_HEADER = 256 shl 10

        fun installedSerial(file: File, ini: PluginManifest): String {
            requireTrust(file.length() <= MAX_HEADER, "安装记录过大")
            val record = JSONObject(file.readText(StandardCharsets.UTF_8))
            val pkg = record.optJSONObject("package")
            val fields = if (pkg != null && pkg.has("data")) {
                JSONObject(String(Base64.getDecoder().decode(pkg.getString("data")), StandardCharsets.UTF_8))
            } else record
            val serial = fields.optString("serial", "")
            requireTrust(
                SERIAL_REGEX.matches(serial) &&
                    fields.optString("id") == ini.id &&
                    fields.optString("kind") == ini.kind &&
                    fields.optString("version") == ini.version &&
                    ini.entry == "${ini.id}.so",
                "插件安装记录无效",
            )
            return serial
        }

        fun splitFile(file: File): Pair<ByteArray, Long> {
            val total = file.length()
            requireTrust(total >= 12L, "插件包不完整")
            RandomAccessFile(file, "r").use { raf ->
                val prefix = ByteArray(12)
                raf.readFully(prefix)
                for (i in MAGIC.indices) requireTrust(prefix[i] == MAGIC[i], "请选择 .ocha 插件包")
                val len = ByteBuffer.wrap(prefix, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                requireTrust(len in 1..MAX_HEADER.toLong() && len + 12 < total, "插件头或大小无效")
                val header = ByteArray(len.toInt())
                raf.readFully(header)
                return header to (12L + len)
            }
        }

        fun verify(
            header: ByteArray,
            channel: Channel?,
            anchor: String = RELEASE_PUBLIC_KEY,
            requireChannel: Boolean = true,
        ): PackageProof {
            if (requireChannel && (channel == null || !channel.current)) {
                throw IllegalArgumentException("需联网更新校验信息")
            }
            requireTrust(header.size <= MAX_HEADER, "插件头过大")
            val envelope = JSONObject(String(header, StandardCharsets.UTF_8))
            val cert = JSONObject(String(openEnvelope("certificate", envelope.optJSONObject("certificate"), anchor), StandardCharsets.UTF_8))
            val serial = cert.getString("serial")
            val certKey = cert.getString("key")
            requireTrust(SERIAL_REGEX.matches(serial) && certKey != anchor, "开发者证书无效")
            val now = epochSeconds()
            if ((channel != null && serial in channel.revoked) || now < cert.getLong("notBefore") || now >= cert.getLong("expires")) {
                throw InactiveCertificate()
            }
            val info = JSONObject(String(openEnvelope("package", envelope.optJSONObject("package"), certKey), StandardCharsets.UTF_8))
            val id = requirePluginId(info.getString("id"))
            val kind = info.getString("kind")
            val ids = cert.getJSONArray("ids").let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() }
            val kinds = cert.getJSONArray("kinds").let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() }
            requireTrust(
                info.getString("serial") == serial &&
                    info.getInt("abi") == PLUGIN_ABI &&
                    kind in PLUGIN_KINDS &&
                    id in ids && kind in kinds,
                "插件不在证书授权范围内",
            )
            return PackageProof(header, info)
        }
    }
}
