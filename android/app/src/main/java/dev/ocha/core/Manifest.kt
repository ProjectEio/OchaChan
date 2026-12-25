package dev.ocha.core

import java.io.File
import java.nio.charset.StandardCharsets

const val PLUGIN_ABI = 8
val PLUGIN_KINDS = setOf("engine", "plugin")
private val PLUGIN_ID_REGEX = Regex("^[a-z][a-z0-9_-]{0,59}$")

fun validPluginId(id: String): Boolean = id != "auto" && id != "direct" && PLUGIN_ID_REGEX.matches(id)

fun requirePluginId(value: String): String {
    require(validPluginId(value)) { "插件 ID 无效" }
    return value
}

fun validArchivePath(path: String): Boolean {
    if (path.isEmpty() || path.toByteArray(StandardCharsets.UTF_8).size > 1024) return false
    if (path.any { it.code < 32 || it == '\\' || it == ':' }) return false
    for (part in path.split('/')) {
        if (part.isEmpty() || part == "." || part == "..") return false
    }
    return true
}

class PluginManifest private constructor(val fields: Map<String, String>) {
    val id: String = requirePluginId(fields["id"].orEmpty())
    val name: String = fields["name"].orEmpty()
    val description: String = fields["description"].orEmpty()
    val kind: String = fields["kind"].orEmpty()
    val version: String = fields["version"].orEmpty()
    val entry: String = fields["entry"].orEmpty()

    init {
        if (fields["abi"] != PLUGIN_ABI.toString()) throw IllegalArgumentException("插件需要 ABI $PLUGIN_ABI")
        if (kind !in PLUGIN_KINDS || version.isBlank() || name.isBlank()) {
            throw IllegalArgumentException("请检查插件类型、名称和版本")
        }
    }

    private fun controlIds(key: String): Set<Int> {
        val raw = fields[key]?.trim().orEmpty()
        if (raw.isEmpty()) return emptySet()
        return raw.split(',').map { token ->
            val id = token.trim().toIntOrNull()
            if (id == null || id <= 0) throw IllegalArgumentException("插件配置 ID 无效 $token")
            id
        }.toSet()
    }

    val globalConfigIds: Set<Int> get() = controlIds("ui_global")
    val containerConfigIds: Set<Int> get() = controlIds("ui_container")

    companion object {
        fun read(directory: File, allowPath: Boolean = false): PluginManifest {
            val file = File(directory, "ocha.ini")
            if (!file.isFile) throw IllegalArgumentException("插件包根目录缺少 ocha.ini")
            return parse(file.readText(StandardCharsets.UTF_8), allowPath)
        }

        fun parse(text: String, allowPath: Boolean = false): PluginManifest {
            val fields = LinkedHashMap<String, String>()
            for (rawLine in text.lineSequence()) {
                val line = rawLine.trimEnd('\r')
                if (line.isEmpty()) continue
                val split = line.indexOf('=')
                if (split <= 0) throw IllegalArgumentException("插件清单格式错误")
                val key = line.substring(0, split)
                if (key.trim() != key || key in fields) {
                    throw IllegalArgumentException("插件清单含有重复或不允许的字段 $key")
                }
                fields[key] = line.substring(split + 1)
            }
            val path = fields["path"]
            if (path == null) {
                if (!validArchivePath(fields["entry"].orEmpty())) {
                    throw IllegalArgumentException("插件入口路径无效")
                }
            } else if (!allowPath || "entry" in fields || !File(path).isAbsolute) {
                throw IllegalArgumentException("插件不能指定外部入口")
            }
            return PluginManifest(fields)
        }
    }
}
