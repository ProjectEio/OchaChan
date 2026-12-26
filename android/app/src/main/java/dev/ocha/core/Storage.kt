package dev.ocha.core

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import dev.ocha.NativeBridge
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.SecureRandom
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.ZipFile

data class ImportProgress(val bytes: Long, val total: Long, val file: String)
data class EngineHint(val id: String, val name: String)

data class GamePreview(
    val name: String,
    val path: String,
    val fileCount: Int,
    val totalBytes: Long,
    val stamp: Long,
    val engineIds: List<String>,
    val engine: EngineHint?,
    val uriString: String? = null,
    val encrypted: Boolean = false,
)

data class ContainerStorageEntry(
    val path: String,
    val isDirectory: Boolean,
    val bytes: Long,
    val modifiedMs: Long,
)

data class ContainerStorageSnapshot(
    val id: String,
    val bytes: Long,
    val files: Int,
    val directories: Int,
    val entries: List<ContainerStorageEntry>,
) {
    val exists: Boolean get() = entries.isNotEmpty()
}

private val GAME_ID_REGEX = Regex("^g-[0-9a-f-]{1,60}$")
private val EXT_REGEX = Regex("^[a-z0-9]{1,16}(\\.[a-z0-9]{1,12})?$")
private val BUILTIN_ENTRY_REGEX = Regex("^[a-z][a-z0-9_-]{0,59}\\.ocha$")
private val COVER_EXTS = listOf(".png", ".jpg", ".jpeg", ".webp")
private val GBK_CHARSET: Charset = runCatching { Charset.forName("GBK") }.getOrDefault(StandardCharsets.ISO_8859_1)
private val SHIFT_JIS_CHARSET: Charset = runCatching { Charset.forName("Shift_JIS") }.getOrDefault(StandardCharsets.ISO_8859_1)

class Storage(
    val context: Context,
    val baseDir: File,
    private val channelProvider: () -> Channel? = { null },
    private val revokedProvider: () -> Set<String> = { emptySet() },
) {
    private val channel: Channel? get() = channelProvider()
    private val revoked: Set<String> get() = revokedProvider()
    val codeDir: File get() = File(baseDir, "code")
    val pluginsDir: File get() = File(codeDir, "plugins")
    val activeFile: File get() = File(pluginsDir, "active.txt")
    val libraryDir: File get() = File(baseDir, "library")
    private val random = SecureRandom()

    fun gameDir(id: String): File {
        require(GAME_ID_REGEX.matches(id)) { "容器 ID 无效" }
        return File(libraryDir, id)
    }

    private fun readManifest(id: String): PluginManifest? = try {
        val m = PluginManifest.read(File(pluginsDir, id))
        if (m.id == id) m else null
    } catch (_: Exception) {
        null
    }

    private fun installed(id: String): PluginManifest? {
        if (!validPluginId(id)) return null
        val ini = readManifest(id) ?: return null
        val receipt = File(pluginsDir, "$id/${PackageProof.RECEIPT}")
        if (!receipt.isFile) return null
        return try {
            val serial = PackageProof.installedSerial(receipt, ini)
            if (serial in (channel?.revoked ?: revoked)) null else ini
        } catch (_: Exception) {
            null
        }
    }

    private fun selected(ids: Iterable<String>): LinkedHashMap<String, PluginManifest> {
        val out = LinkedHashMap<String, PluginManifest>()
        for (id in ids) {
            installed(id)?.let { out[id] = it }
        }
        return out
    }

    private fun activeIds(): MutableList<String> =
        if (!activeFile.isFile) mutableListOf()
        else activeFile.readLines(StandardCharsets.UTF_8).filter { validPluginId(it) }.distinct().toMutableList()

    private fun saveActiveIds(ids: List<String>) {
        pluginsDir.mkdirs()
        val tmp = File(pluginsDir, "active.next")
        tmp.writeText(ids.joinToString("\n"), StandardCharsets.UTF_8)
        if (activeFile.exists()) activeFile.delete()
        tmp.renameTo(activeFile)
    }

    fun catalog(): List<OchaPlugin> {
        val ids = selected(activeIds()).keys
        return catalogFor(ids)
    }

    private fun catalogFor(ids: Iterable<String>): List<OchaPlugin> {
        val enabled = ids.joinToString(",")
        if (enabled.isEmpty()) return emptyList()
        val raw = NativeBridge.callText("catalog_selected", code = codeDir.absolutePath, enabled = enabled)
        return raw.lineSequence()
            .filter { it.isNotEmpty() }
            .map { row ->
                val plugin = OchaPlugin.fromCatalogRow(row)
                if (plugin.path.isEmpty()) return@map plugin
                try {
                    val parent = File(plugin.path).parentFile ?: return@map plugin
                    val m = PluginManifest.read(parent)
                    plugin.copy(
                        globalConfigIds = plugin.globalConfigIds + m.globalConfigIds,
                        containerConfigIds = plugin.containerConfigIds + m.containerConfigIds,
                    )
                } catch (_: Exception) {
                    plugin
                }
            }.toList()
    }

    fun sessionPlugins(ids: List<String>): String {
        for (id in ids) {
            if (installed(id) == null) throw IllegalArgumentException("插件未安装或已停用「$id」")
        }
        return ids.joinToString(",")
    }

    fun removePlugin(id: String) {
        requirePluginId(id)
        val ids = activeIds()
        require(ids.remove(id)) { "插件未安装" }
        saveActiveIds(ids)
        File(pluginsDir, id).deleteRecursively()
    }

    fun installPluginFile(
        path: String,
        download: StorePlugin? = null,
        requireChannel: Boolean = true,
        replaceExisting: Boolean = false,
        refreshCatalog: Boolean = true,
    ): String {
        val source = File(path)
        val (proof, offset) = verifyPluginFile(source, channel, download, requireChannel = requireChannel && download != null)
        if (download != null) {
            val current = installed(download.id)
            requireTrust(current == null || replaceExisting || download.newerThan(current.version), "已安装相同或更新的版本")
        }
        return installStaged(replace = download != null || replaceExisting, refreshCatalog = refreshCatalog) { stage ->
            extractZipOffset(source, offset, stage, plugin = true)
            val ini = proof.verifyDirectory(stage)
            requireTrust(ini.entry.lowercase().endsWith(".so"), "插件不支持当前平台")
            proof.writeReceipt(stage)
            ini.id
        }
    }

    private fun installStaged(
        replace: Boolean = false,
        refreshCatalog: Boolean = true,
        prepare: (File) -> String,
    ): String {
        pluginsDir.mkdirs()
        val stage = Files.createTempDirectory(pluginsDir.toPath(), ".plugin-").toFile()
        try {
            val id = requirePluginId(prepare(stage))
            val ids = activeIds()
            val listed = id in ids
            if (!replace && listed && readManifest(id) != null) {
                throw IllegalArgumentException("插件已安装，请先卸载旧版本")
            }
            val dest = File(pluginsDir, id)
            val prev = if (dest.exists()) File("${stage.path}.previous").also { dest.renameTo(it) } else null
            try {
                if (!stage.renameTo(dest)) throw IOException("无法写入插件目录")
                if (!listed) saveActiveIds(ids + id)
                if (refreshCatalog) {
                    NativeBridge.callText("catalog_selected", code = codeDir.absolutePath, enabled = id)
                }
            } catch (e: Exception) {
                if (!stage.exists() && dest.exists()) dest.renameTo(stage)
                prev?.renameTo(dest)
                if (!listed) saveActiveIds(ids)
                throw e
            }
            prev?.deleteRecursively()
            return id
        } finally {
            if (stage.exists()) stage.deleteRecursively()
        }
    }

    fun installBuiltinBundle(
        zipPath: File,
        upgradeExisting: Boolean = false,
        onError: (String, Throwable) -> Unit = { _, _ -> },
    ): Int {
        if (!zipPath.isFile) return 0
        val stage = Files.createTempDirectory(baseDir.toPath(), ".builtin-").toFile()
        var installed = 0
        try {
            ZipFile(zipPath).use { zf ->
                val entries = zf.entries().toList()
                    .filter { !it.isDirectory && BUILTIN_ENTRY_REGEX.matches(it.name) }
                    .sortedBy { it.name }
                for (entry in entries) {
                    val id = entry.name.removeSuffix(".ocha")
                    if (!upgradeExisting && readManifest(id) != null) continue
                    val target = File(stage, entry.name)
                    try {
                        zf.getInputStream(entry).use { input ->
                            FileOutputStream(target).use { output -> input.copyTo(output, 128 * 1024) }
                        }
                        installPluginFile(
                            target.absolutePath,
                            requireChannel = false,
                            replaceExisting = upgradeExisting,
                            refreshCatalog = false,
                        )
                        installed++
                    } catch (e: Exception) {
                        onError(id, e)
                    } finally {
                        target.delete()
                    }
                }
            }
            if (installed > 0) {
                val ids = activeIds()
                if (ids.isNotEmpty()) {
                    NativeBridge.callText("catalog_selected", code = codeDir.absolutePath, enabled = ids.joinToString(","))
                }
            }
            return installed
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun rawExtensions(manifests: Iterable<PluginManifest>): Set<String> = buildSet {
        for (m in manifests) {
            val raw = m.fields["archives"] ?: continue
            for (part in raw.split(',')) {
                val ext = part.trim().lowercase()
                if (EXT_REGEX.matches(ext)) add(ext)
            }
        }
    }

    fun copyUriToTemp(uri: Uri): Pair<File, String> {
        val name = queryDisplayName(uri) ?: "archive.zip"
        val dir = Files.createTempDirectory(context.cacheDir.toPath(), "ocha-picked-").toFile()
        val dest = File(dir, name.replace('/', '_').replace('\\', '_').ifEmpty { "archive.zip" })
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out -> input.copyTo(out, 256 * 1024) }
        } ?: throw IOException("无法读取所选文件")
        return dest to name
    }

    fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun findRawExtension(name: String, rawExts: Set<String>): String? {
        val lower = name.lowercase()
        return rawExts.filter { lower.endsWith(".$it") }.maxByOrNull { it.length }
    }

    fun inspectGame(path: String, engines: List<String>? = null): GamePreview {
        val file = File(path)
        require(file.isFile) { "找不到文件：$path" }
        val sel = selected(engines ?: activeIds())
        val ids = sel.keys.toList()
        val rawExts = rawExtensions(sel.values)
        val ext = findRawExtension(file.name, rawExts)
        val suffix = ext ?: if (file.name.lowercase().endsWith(".zip")) "zip" else null
        val title = if (suffix != null && file.name.length > suffix.length + 1) file.name.dropLast(suffix.length + 1) else file.name
        val rules = if (ids.isEmpty()) emptyList() else NativeBridge.formats(codeDir.absolutePath, ids.joinToString(","))

        if (ext != null) {
            val len = file.length()
            require(len in 1..(32L shl 30)) { "文件大小无效" }
            val prefix = ByteArray(minOf(len, 64L).toInt()).also { buf ->
                RandomAccessFile(file, "r").use { it.readFully(buf) }
            }
            val hint = previewEngine(listOf(Triple(file.name, len, prefix)), rules)
            return GamePreview(title, path, 1, len, file.lastModified(), ids, hint)
        }

        val (zf, entries) = openContainerZip(file)
        return try {
            val encrypted = entries.any { it.first.isEncrypted }
            val total = entries.sumOf { it.first.uncompressedSize.coerceAtLeast(0L) }
            val hint = previewEngineFromZip4j(zf, entries, rules, encrypted)
            GamePreview(title, path, entries.size, total, file.lastModified(), ids, hint, encrypted = encrypted)
        } finally {
            runCatching { zf.close() }
        }
    }

    fun importGame(
        info: GamePreview,
        password: String? = null,
        onProgress: (ImportProgress) -> Unit,
    ): Map<String, String> {
        val sel = selected(info.engineIds)
        requireTrust(sel.size == info.engineIds.size, "引擎已变更，请重新选择文件")
        val file = File(info.path)
        require(file.isFile && file.lastModified() == info.stamp) { "文件已变更，请重新选择" }
        val rawExts = rawExtensions(sel.values)
        val ext = findRawExtension(file.name, rawExts)

        libraryDir.mkdirs()
        val stage = Files.createTempDirectory(libraryDir.toPath(), ".import-").toFile()
        try {
            val dataDir = File(stage, "data").apply { mkdirs() }
            val indexSb = StringBuilder()
            val filesForCover = mutableMapOf<String, String>()

            if (ext != null) {
                val len = file.length()
                require(len == info.totalBytes) { "文件已变更，请重新选择" }
                val dest = File(dataDir, file.name)
                var done = 0L
                file.inputStream().use { input ->
                    FileOutputStream(dest).use { output ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            done += n
                            onProgress(ImportProgress(done, len, file.name))
                        }
                    }
                }
                indexSb.append(len).append('\t').append(file.name).append('\n')
                if (COVER_EXTS.any { file.name.lowercase().endsWith(it) } && len in 1..(24L shl 20)) {
                    filesForCover[file.name.lowercase()] = file.name
                }
            } else {
                val extracted = extractContainerZip(
                    file = file,
                    destDir = dataDir,
                    password = password,
                    totalBytes = info.totalBytes,
                    onProgress = onProgress,
                )
                for ((name, written) in extracted) {
                    indexSb.append(written).append('\t').append(name).append('\n')
                    val lower = name.lowercase()
                    if (COVER_EXTS.any { lower.endsWith(it) } && written in 1..(24L shl 20)) {
                        filesForCover[lower] = name
                    }
                }
            }

            File(stage, "index.tsv").writeText(indexSb.toString(), StandardCharsets.UTF_8)
            File(stage, "title.txt").writeText(info.name, StandardCharsets.UTF_8)
            val raw = NativeBridge.callText(
                "index_selected",
                code = codeDir.absolutePath,
                game = stage.absolutePath,
                enabled = sel.keys.joinToString(","),
            )
            val summary = LinkedHashMap<String, String>()
            for (line in raw.lineSequence()) {
                val tab = line.indexOf('\t')
                if (tab > 0) summary[line.substring(0, tab)] = line.substring(tab + 1)
            }
            val cover = findGameCover(summary, filesForCover)
            if (cover == null) summary.remove("cover") else summary["cover"] = cover
            File(stage, "summary.tsv").writeText(raw, StandardCharsets.UTF_8)
            val id = "g-${System.currentTimeMillis() * 1000L}-${random.nextInt(Int.MAX_VALUE)}"
            val dest = gameDir(id)
            if (!stage.renameTo(dest)) throw IOException("无法保存容器")
            summary["id"] = id
            return summary
        } finally {
            if (stage.exists()) stage.deleteRecursively()
        }
    }

    private fun findGameCover(info: Map<String, String>, files: Map<String, String>): String? {
        val hint = info["cover"]?.lowercase()
        if (hint != null && COVER_EXTS.any { hint.endsWith(it) } && hint in files) return files[hint]
        val entry = info["entry"].orEmpty().lowercase()
        val roots = mutableListOf<String>()
        var parent = entry.substring(0, entry.lastIndexOf('/') + 1)
        while (parent.isNotEmpty()) {
            roots.add(parent)
            parent = parent.substring(0, parent.lastIndexOf('/', (parent.length - 2).coerceAtLeast(0)) + 1)
        }
        roots.add("")
        val names = buildList {
            add("cover")
            if (!info["engine_id"].isNullOrEmpty()) add("title")
        }
        for (n in names) {
            for (r in roots) {
                for (ext in COVER_EXTS) {
                    val key = "$r$n$ext"
                    if (key in files) return files[key]
                }
            }
        }
        return null
    }

    fun gameCover(id: String, relativePath: String): File? {
        if (!validArchivePath(relativePath) || COVER_EXTS.none { relativePath.lowercase().endsWith(it) }) return null
        val file = File(gameDir(id), "data/$relativePath")
        if (!file.isFile) return null
        val root = baseDir.canonicalFile
        val expected = File(root, "library/$id/data/$relativePath").canonicalFile
        return if (file.canonicalFile == expected) expected else null
    }

    private data class ZipEntryMeta(
        val name: String,
        val method: Int,
        val flags: Int,
        val crc: Long,
        val packed: Long,
        val unpacked: Long,
        val localOffset: Long,
    )

    private fun scanZipEntries(file: File, baseOffset: Long, plugin: Boolean): List<ZipEntryMeta> {
        RandomAccessFile(file, "r").use { raf ->
            val fileLen = raf.length() - baseOffset
            require(fileLen >= 22) { "ZIP 文件不完整" }
            val searchSize = minOf(fileLen, 65557L).toInt()
            val tail = ByteArray(searchSize)
            raf.seek(baseOffset + fileLen - searchSize)
            raf.readFully(tail)
            var eocdPos = -1
            for (i in searchSize - 22 downTo 0) {
                if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() &&
                    tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                ) {
                    eocdPos = i
                    break
                }
            }
            require(eocdPos >= 0) { "无效的 ZIP 目录" }
            val eocd = ByteBuffer.wrap(tail, eocdPos, searchSize - eocdPos).slice().order(ByteOrder.LITTLE_ENDIAN)
            val totalEntries = eocd.getShort(10).toInt() and 0xFFFF
            val cdSize = eocd.getInt(12).toLong() and 0xFFFFFFFFL
            val cdOffset = eocd.getInt(16).toLong() and 0xFFFFFFFFL
            require(plugin || totalEntries <= 100_000) { "ZIP 文件过多" }
            require(cdOffset + cdSize <= fileLen) { "ZIP 目录越界" }

            val cdBytes = ByteArray(cdSize.toInt())
            raf.seek(baseOffset + cdOffset)
            raf.readFully(cdBytes)
            val cd = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
            val result = ArrayList<ZipEntryMeta>(totalEntries)
            val seen = HashSet<String>()
            var pos = 0
            var totalUnpacked = 0L

            while (pos + 46 <= cdBytes.size) {
                val sig = cd.getInt(pos)
                if (sig != 0x02014B50) break
                val flags = cd.getShort(pos + 8).toInt() and 0xFFFF
                val method = cd.getShort(pos + 10).toInt() and 0xFFFF
                val crc = cd.getInt(pos + 16).toLong() and 0xFFFFFFFFL
                val packed = cd.getInt(pos + 20).toLong() and 0xFFFFFFFFL
                val unpacked = cd.getInt(pos + 24).toLong() and 0xFFFFFFFFL
                val nameLen = cd.getShort(pos + 28).toInt() and 0xFFFF
                val extraLen = cd.getShort(pos + 30).toInt() and 0xFFFF
                val commentLen = cd.getShort(pos + 32).toInt() and 0xFFFF
                val extAttr = cd.getInt(pos + 38)
                val localOffset = cd.getInt(pos + 42).toLong() and 0xFFFFFFFFL
                val nameBytes = cdBytes.copyOfRange(pos + 46, pos + 46 + nameLen)
                pos += 46 + nameLen + extraLen + commentLen

                val rawName = decodeZipName(nameBytes, flags, plugin)
                if (rawName.endsWith('/')) continue
                val isLink = ((extAttr ushr 16) and 0xF000) == 0xA000
                require(!isLink && validArchivePath(rawName) && seen.add(rawName.lowercase())) { "ZIP 路径无效或重复 $rawName" }
                if (plugin && rawName == PackageProof.RECEIPT) throw IllegalArgumentException("插件包包含安装记录")
                require((flags and 1) == 0 && (method == 0 || method == 8)) { "仅支持未加密的存储或 Deflate 压缩包" }
                totalUnpacked += unpacked
                require(unpacked >= 0 && (plugin || totalUnpacked <= (32L shl 30))) { "ZIP 展开过大" }
                result.add(ZipEntryMeta(rawName, method, flags, crc, packed, unpacked, localOffset))
            }
            require(result.isNotEmpty()) { "ZIP 没有可导入的文件" }
            return result
        }
    }

    private fun decodeZipName(bytes: ByteArray, flags: Int, plugin: Boolean): String {
        val utf8 = String(bytes, StandardCharsets.UTF_8)
        if (plugin || (flags and 0x800) != 0 || bytes.none { (it.toInt() and 0xFF) >= 0x80 }) return utf8
        val gbk = String(bytes, GBK_CHARSET)
        val hasCjk = gbk.any { it.code in 0x3400..0x9FFF }
        return if (hasCjk && !utf8.any { it.code in 0x3400..0x9FFF }) gbk else utf8
    }

    private fun previewEngine(entries: List<Triple<String, Long, ByteArray>>, rules: List<NativeBridge.FormatRule>): EngineHint? {
        for (rule in rules) {
            for ((name, size, prefix) in entries) {
                val leaf = name.substringAfterLast('/').lowercase()
                val matches = leaf == rule.file || leaf.endsWith(rule.file)
                if (!matches) continue
                if (rule.prefix.isNotEmpty()) {
                    if (size < rule.prefix.size || prefix.size < rule.prefix.size) continue
                    var ok = true
                    for (i in rule.prefix.indices) if (prefix[i] != rule.prefix[i]) { ok = false; break }
                    if (!ok) continue
                }
                return EngineHint(rule.id, rule.name)
            }
        }
        return null
    }

    private fun normalizeZipEntryName(raw: String): String {
        var s = raw.replace('\\', '/')
        while (s.contains("//")) s = s.replace("//", "/")
        while (s.startsWith("./")) s = s.removePrefix("./")
        s = s.trimStart('/')
        return s
    }

    private fun openContainerZip(
        file: File,
        password: String? = null,
    ): Pair<Zip4jFile, List<Pair<FileHeader, String>>> {
        fun readWithCharset(cs: Charset): Pair<Zip4jFile, List<FileHeader>> {
            val zf = if (password != null) Zip4jFile(file, password.toCharArray()) else Zip4jFile(file)
            zf.charset = cs
            return zf to zf.fileHeaders
        }

        val initial = try {
            readWithCharset(StandardCharsets.UTF_8)
        } catch (e: ZipException) {
            throw mapZipException(e, encrypted = !password.isNullOrEmpty())
        }
        var zf = initial.first
        var headers = initial.second

        val needsFallback = headers.any { !it.isFileNameUTF8Encoded && it.fileName.contains('\uFFFD') }
        if (needsFallback) {
            runCatching { zf.close() }
            val gbk = readWithCharset(GBK_CHARSET)
            val gbkBad = gbk.second.any { !it.isFileNameUTF8Encoded && it.fileName.contains('\uFFFD') }
            if (gbkBad) {
                runCatching { gbk.first.close() }
                val sjis = readWithCharset(SHIFT_JIS_CHARSET)
                zf = sjis.first
                headers = sjis.second
            } else {
                zf = gbk.first
                headers = gbk.second
            }
        }

        val entries = ArrayList<Pair<FileHeader, String>>(headers.size)
        val seen = HashSet<String>()
        var totalUnpacked = 0L
        try {
            for (fh in headers) {
                if (fh.isDirectory) continue
                val extAttr = fh.externalFileAttributes
                val isLink = if (extAttr != null && extAttr.size >= 4) {
                    val mode = ((extAttr[2].toInt() and 0xFF) or ((extAttr[3].toInt() and 0xFF) shl 8))
                    (mode and 0xF000) == 0xA000
                } else false
                if (isLink) continue

                val norm = normalizeZipEntryName(fh.fileName)
                if (norm.isEmpty() || norm.endsWith('/')) continue
                if (norm.startsWith("__MACOSX/") || norm == ".DS_Store" || norm.endsWith("/.DS_Store")) continue
                require(validArchivePath(norm)) { "ZIP 路径无效：$norm" }
                if (!seen.add(norm.lowercase())) continue
                val sz = fh.uncompressedSize.coerceAtLeast(0L)
                totalUnpacked += sz
                require(entries.size < 100_000) { "ZIP 文件过多" }
                require(totalUnpacked <= (32L shl 30)) { "ZIP 展开过大" }
                entries.add(fh to norm)
            }
            require(entries.isNotEmpty()) { "ZIP 没有可导入的文件" }
            return zf to entries
        } catch (e: Throwable) {
            runCatching { zf.close() }
            throw e
        }
    }

    private fun mapZipException(e: ZipException, encrypted: Boolean): Exception {
        return when (e.type) {
            ZipException.Type.WRONG_PASSWORD,
            ZipException.Type.CHECKSUM_MISMATCH,
            -> IllegalArgumentException("解压密码错误")
            ZipException.Type.UNKNOWN_COMPRESSION_METHOD -> IllegalArgumentException("不支持的压缩方式")
            else -> {
                val msg = e.message.orEmpty()
                if (encrypted && (
                        msg.contains("password", ignoreCase = true) ||
                            msg.contains("crc", ignoreCase = true) ||
                            msg.contains("mac", ignoreCase = true) ||
                            msg.contains("auth", ignoreCase = true)
                        )
                ) {
                    IllegalArgumentException("解压密码错误")
                } else {
                    IllegalArgumentException("无法读取压缩包")
                }
            }
        }
    }

    private fun previewEngineFromZip4j(
        zf: Zip4jFile,
        entries: List<Pair<FileHeader, String>>,
        rules: List<NativeBridge.FormatRule>,
        encrypted: Boolean,
    ): EngineHint? {
        if (rules.isEmpty()) return null
        val index = HashMap<String, MutableList<Pair<FileHeader, String>>>()
        for (r in rules) index.getOrPut(r.file) { mutableListOf() }
        for (pair in entries) {
            val leaf = pair.second.substringAfterLast('/').lowercase()
            index[leaf]?.add(pair)
            var dot = leaf.indexOf('.', 1)
            while (dot >= 0) {
                index[leaf.substring(dot)]?.add(pair)
                dot = leaf.indexOf('.', dot + 1)
            }
        }
        val cache = HashMap<String, ByteArray>()
        for (rule in rules) {
            val list = index[rule.file] ?: continue
            for ((fh, norm) in list) {
                if (rule.prefix.isNotEmpty()) {
                    if (encrypted || fh.isEncrypted) continue
                    if (fh.uncompressedSize < rule.prefix.size) continue
                    if (cache.size >= 64 && norm !in cache) continue
                    val prefix = cache.getOrPut(norm) {
                        runCatching {
                            zf.getInputStream(fh).use { input ->
                                val buf = ByteArray(64)
                                var off = 0
                                while (off < buf.size) {
                                    val n = input.read(buf, off, buf.size - off)
                                    if (n <= 0) break
                                    off += n
                                }
                                if (off == buf.size) buf else buf.copyOf(off)
                            }
                        }.getOrDefault(ByteArray(0))
                    }
                    if (prefix.size < rule.prefix.size) continue
                    var ok = true
                    for (i in rule.prefix.indices) if (prefix[i] != rule.prefix[i]) { ok = false; break }
                    if (!ok) continue
                }
                return EngineHint(rule.id, rule.name)
            }
        }
        return null
    }

    private fun extractContainerZip(
        file: File,
        destDir: File,
        password: String?,
        totalBytes: Long,
        onProgress: (ImportProgress) -> Unit,
    ): List<Pair<String, Long>> {
        val (zf, entries) = openContainerZip(file, password)
        val hasEncrypted = entries.any { it.first.isEncrypted }
        if (hasEncrypted && password.isNullOrEmpty()) {
            runCatching { zf.close() }
            throw IllegalArgumentException("请输入解压密码")
        }

        val canonicalRoot = destDir.canonicalPath + File.separator
        val extracted = ArrayList<Pair<String, Long>>(entries.size)
        val buf = ByteArray(256 * 1024)
        var done = 0L
        var lastEmit = 0L
        val total = if (totalBytes > 0) totalBytes else entries.sumOf { it.first.uncompressedSize.coerceAtLeast(0L) }

        try {
            for ((fh, norm) in entries) {
                val outFile = File(destDir, norm)
                require(outFile.canonicalPath.startsWith(canonicalRoot)) { "ZIP 路径越界：$norm" }
                outFile.parentFile?.mkdirs()

                var written = 0L
                val expected = fh.uncompressedSize
                try {
                    zf.getInputStream(fh).use { input ->
                        FileOutputStream(outFile).use { out ->
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                written += n
                                done += n
                                require(done <= (32L shl 30)) { "ZIP 展开过大" }
                                if (expected > 0L) {
                                    require(written <= expected) { "解压数据超过声明大小" }
                                }
                                out.write(buf, 0, n)
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 80 || done == total) {
                                    lastEmit = now
                                    onProgress(ImportProgress(done, total.coerceAtLeast(done), norm))
                                }
                            }
                        }
                    }
                } catch (e: ZipException) {
                    outFile.delete()
                    throw mapZipException(e, encrypted = hasEncrypted || fh.isEncrypted)
                } catch (e: IOException) {
                    outFile.delete()
                    val cause = e.cause
                    if (cause is ZipException) {
                        throw mapZipException(cause, encrypted = hasEncrypted || fh.isEncrypted)
                    }
                    if (fh.isEncrypted) {
                        throw IllegalArgumentException("解压密码错误")
                    }
                    throw IOException("解压失败：$norm", e)
                }
                extracted.add(norm to written)
            }
            onProgress(ImportProgress(done, total.coerceAtLeast(done), ""))
            return extracted
        } finally {
            runCatching { zf.close() }
        }
    }

    private fun extractZipOffset(
        file: File,
        baseOffset: Long,
        destDir: File,
        plugin: Boolean,
        totalBytes: Long = 0L,
        onProgress: ((ImportProgress) -> Unit)? = null,
    ): List<ZipEntryMeta> {
        val entries = scanZipEntries(file, baseOffset, plugin)
        var done = 0L
        var lastEmit = 0L
        val total = if (totalBytes > 0) totalBytes else entries.sumOf { it.unpacked }
        RandomAccessFile(file, "r").use { raf ->
            val pfd = if (baseOffset == 0L && !plugin) {
                runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull()
            } else null
            try {
                for (e in entries) {
                    val outFile = File(destDir, e.name)
                    outFile.parentFile?.mkdirs()
                    if (pfd != null && e.unpacked > 1024 * 1024) {
                        val rc = NativeBridge.nativeExtractEntry(
                            pfd.fd, e.localOffset, e.packed, e.unpacked, e.method, e.crc.toInt(), outFile.absolutePath,
                        )
                        if (rc != 0) throw IOException("解压失败 (${e.name}, code=$rc)")
                        done += e.unpacked
                    } else {
                        extractEntryJvm(raf, baseOffset, e, outFile) { delta ->
                            done += delta
                            val now = System.currentTimeMillis()
                            if (onProgress != null && (now - lastEmit >= 100 || done == total)) {
                                lastEmit = now
                                onProgress(ImportProgress(done, total, e.name))
                            }
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (onProgress != null && (now - lastEmit >= 100 || done == total)) {
                        lastEmit = now
                        onProgress(ImportProgress(done, total, e.name))
                    }
                }
            } finally {
                pfd?.close()
            }
        }
        return entries
    }

    private fun extractEntryJvm(
        raf: RandomAccessFile,
        baseOffset: Long,
        e: ZipEntryMeta,
        dest: File,
        onBytes: (Long) -> Unit,
    ) {
        val header = ByteArray(30)
        raf.seek(baseOffset + e.localOffset)
        raf.readFully(header)
        val nameLen = ByteBuffer.wrap(header, 26, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        val extraLen = ByteBuffer.wrap(header, 28, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        raf.seek(baseOffset + e.localOffset + 30 + nameLen + extraLen)

        val crc = CRC32()
        var remaining = e.packed
        var written = 0L
        val inBuf = ByteArray(64 * 1024)

        FileOutputStream(dest).use { out ->
            if (e.method == 0) {
                while (remaining > 0) {
                    val toRead = minOf(remaining, inBuf.size.toLong()).toInt()
                    val n = raf.read(inBuf, 0, toRead)
                    if (n <= 0) throw IOException("ZIP 数据截断 ${e.name}")
                    out.write(inBuf, 0, n)
                    crc.update(inBuf, 0, n)
                    remaining -= n
                    written += n
                    onBytes(n.toLong())
                }
            } else {
                val inflater = Inflater(true)
                val outBuf = ByteArray(64 * 1024)
                try {
                    while (!inflater.finished()) {
                        if (inflater.needsInput() && remaining > 0) {
                            val toRead = minOf(remaining, inBuf.size.toLong()).toInt()
                            val n = raf.read(inBuf, 0, toRead)
                            if (n <= 0) throw IOException("ZIP 数据截断 ${e.name}")
                            inflater.setInput(inBuf, 0, n)
                            remaining -= n
                        }
                        val n = inflater.inflate(outBuf)
                        if (n > 0) {
                            written += n
                            require(written <= e.unpacked) { "解压数据超过声明大小" }
                            out.write(outBuf, 0, n)
                            crc.update(outBuf, 0, n)
                            onBytes(n.toLong())
                        } else if (inflater.needsInput() && remaining == 0L) break
                    }
                } finally {
                    inflater.end()
                }
            }
        }
        if (written != e.unpacked || crc.value != e.crc) {
            dest.delete()
            throw IOException("文件完整性校验失败 ${e.name}")
        }
    }

    fun inspectContainer(id: String): ContainerStorageSnapshot {
        val root = gameDir(id)
        if (!ownedRoot(root, id)) return ContainerStorageSnapshot(id, 0L, 0, 0, emptyList())
        val entries = mutableListOf<ContainerStorageEntry>()
        var bytes = 0L
        var files = 0
        var dirs = 0
        val rootPath = root.toPath()
        Files.walk(rootPath).use { stream ->
            for (p in stream) {
                if (p == rootPath || Files.isSymbolicLink(p)) continue
                val rel = rootPath.relativize(p).toString().replace('\\', '/')
                val isDir = Files.isDirectory(p)
                val f = p.toFile()
                val sz = if (isDir) 0L else f.length()
                if (isDir) dirs++ else { files++; bytes += sz }
                entries.add(ContainerStorageEntry(rel, isDir, sz, f.lastModified()))
            }
        }
        entries.sortWith(compareBy({ it.path }, { if (it.isDirectory) 0 else 1 }))
        return ContainerStorageSnapshot(id, bytes, files, dirs, entries)
    }

    fun deleteContainerEntry(id: String, relativePath: String) {
        require(validArchivePath(relativePath)) { "存储路径无效" }
        val root = gameDir(id)
        if (!ownedRoot(root, id)) {
            if (!root.exists()) return
            throw IllegalArgumentException("容器存储路径无效")
        }
        var current = root
        for (part in relativePath.split('/')) {
            current = File(current, part)
            val p = current.toPath()
            if (!Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
            require(!Files.isSymbolicLink(p)) { "无法操作链接文件" }
        }
        if (current.isDirectory) current.deleteRecursively() else current.delete()
    }

    private fun ownedRoot(root: File, id: String): Boolean {
        if (!root.isDirectory || Files.isSymbolicLink(root.toPath())) return false
        return try {
            val expected = File(baseDir.canonicalFile, "library/$id").canonicalFile
            root.canonicalFile == expected
        } catch (_: Exception) {
            false
        }
    }

    fun cleanupTempDirs() {
        fun sweep(dir: File, match: (String, Boolean) -> Boolean) {
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { f ->
                val isDir = f.isDirectory
                if (!match(f.name, isDir)) return@forEach
                runCatching { if (isDir) f.deleteRecursively() else f.delete() }
            }
        }
        sweep(libraryDir) { name, isDir -> isDir && name.startsWith(".import-") }
        sweep(pluginsDir) { name, isDir ->
            if (isDir) name.startsWith(".verify-") || name.startsWith(".plugin-") else name == "active.next"
        }
    }
}
