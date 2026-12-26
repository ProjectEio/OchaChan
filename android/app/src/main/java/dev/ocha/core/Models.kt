package dev.ocha.core

import androidx.compose.ui.graphics.Color
import dev.ocha.BuildConfig
import dev.ocha.NativeBridge
import org.json.JSONArray
import org.json.JSONObject

object AppInfo {
    val isPreview: Boolean get() = BuildConfig.IS_PREVIEW
    val appName: String get() = if (isPreview) "Ocha 预览" else "Ocha Chan"
    val appBuild: Int = BuildConfig.VERSION_CODE
    val displayVersion: String get() = BuildConfig.VERSION_NAME
}

enum class OchaAccentPreset(val label: String, val primary: Color, val deep: Color) {
    MIST("雾蓝", Color(0xFF4F748C), Color(0xFF39566A)),
    MATCHA("青茶", Color(0xFF447A68), Color(0xFF305B4D)),
    PLUM("藤紫", Color(0xFF6E6396), Color(0xFF534975)),
    CLAY("琥珀", Color(0xFFB07452), Color(0xFF8A583C)),
    SAKURA("绯樱", Color(0xFFB86B7D), Color(0xFF8F5060));

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): OchaAccentPreset = when (name) {
            "mist", "blue" -> MIST
            "matcha", "glacier" -> MATCHA
            "plum" -> PLUM
            "clay", "amber" -> CLAY
            "sakura" -> SAKURA
            else -> MIST
        }
    }
}

enum class BootSceneTheme(val id: String, val label: String) {
    MATCHA_WAVE("matcha_wave", "茶雾波纹"),
    NEON_PULSE("neon_pulse", "赛博脉动"),
    CRT_TERMINAL("crt_terminal", "复古终端"),
    SAKURA_DRIFT("sakura_drift", "樱落轻雾");

    companion object {
        fun fromId(id: String?): BootSceneTheme =
            entries.firstOrNull { it.id == id } ?: MATCHA_WAVE
    }
}

enum class ShelfSort(val label: String) {
    RECENT("最近打开"),
    ADDED("最近添加"),
    NAME("按名称"),
    CUSTOM("手动排序");

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): ShelfSort =
            entries.firstOrNull { it.prefName == name } ?: RECENT
    }
}

enum class CoverOrigin(val label: String) {
    MANUAL("手动选择"),
    GAME("游戏封面"),
    ONLINE("随机插画"),
    ILLUSTRATION("默认封面");

    val prefName: String get() = name.lowercase()
}

data class CoverArt(val path: String?, val origin: CoverOrigin) {
    companion object {
        val DEFAULT = CoverArt(null, CoverOrigin.ILLUSTRATION)
        fun manual(path: String) = CoverArt(path, CoverOrigin.MANUAL)
    }
}

enum class CoverApi(val label: String, val url: String? = null) {
    PORTRAIT("栗次元竖屏", "https://t.alcy.cc/mp?w=720"),
    MOE("栗次元萌系", "https://t.alcy.cc/moemp?w=720"),
    LANDSCAPE("栗次元风景", "https://t.alcy.cc/fj?w=960"),
    SAKURA("樱花二次元", "https://www.dmoe.cc/random.php"),
    CUSTOM("自定义接口"),
    DISABLED("仅使用本地图片");

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): CoverApi =
            entries.firstOrNull { it.prefName == name } ?: PORTRAIT
    }
}

enum class OchaBackgroundType(val prefName: String) {
    IMAGE("image"),
    VIDEO("video");

    companion object {
        fun fromName(name: String?): OchaBackgroundType =
            if (name == "video") VIDEO else IMAGE
    }
}

enum class ThemeMode(val prefName: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.prefName == name } ?: SYSTEM
    }
}

enum class PluginKind(val id: String, val label: String, val prefName: String) {
    ENGINES("engine", "引擎插件", "engines"),
    PLUGINS("plugin", "功能插件", "plugins");

    companion object {
        fun fromPref(name: String): PluginKind =
            entries.firstOrNull { it.prefName == name || it.id == name } ?: PLUGINS
    }
}

data class OchaPlugin(
    val id: String,
    val label: String,
    val description: String,
    val version: String,
    val kind: PluginKind,
    val path: String,
    val configs: List<NativeBridge.PluginControl> = emptyList(),
) {
    val globalConfigs: List<NativeBridge.PluginControl>
        get() = configs.filter { it.scope and NativeBridge.UI_SCOPE_GLOBAL != 0 }

    val containerConfigs: List<NativeBridge.PluginControl>
        get() = configs.filter { it.scope and NativeBridge.UI_SCOPE_CONTAINER != 0 }

    companion object {
        fun fromCatalogRow(row: String): OchaPlugin {
            val fields = row.split('\t')
            require(fields.size >= 6) { "插件目录行无效" }
            return OchaPlugin(
                id = fields[1],
                label = fields[2],
                description = fields[3],
                version = fields[4],
                kind = PluginKind.fromPref(fields[0]),
                path = fields[5],
            )
        }
    }
}

enum class ScreenDirection(val label: String) {
    AUTO("跟随系统"),
    LANDSCAPE("横屏"),
    PORTRAIT("竖屏");

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): ScreenDirection =
            entries.firstOrNull { it.prefName == name } ?: AUTO
    }
}

enum class InputMode(val label: String) {
    DIRECT("无屏幕按键"),
    LAYOUT("自定义布局");

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): InputMode =
            entries.firstOrNull { it.prefName == name } ?: DIRECT
    }
}

enum class SurfaceMode(val label: String) {
    TOUCH("原生触摸"),
    MOUSE("点击定位"),
    TRACKPAD("触控板");

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): SurfaceMode =
            entries.firstOrNull { it.prefName == name } ?: TOUCH
    }
}

enum class PadDirection(val label: String, val arrow: String, val wasd: String, val gamepad: String) {
    UP("上", "ArrowUp", "KeyW", "GamepadUp"),
    RIGHT("右", "ArrowRight", "KeyD", "GamepadRight"),
    DOWN("下", "ArrowDown", "KeyS", "GamepadDown"),
    LEFT("左", "ArrowLeft", "KeyA", "GamepadLeft");

    val prefName: String get() = name.lowercase()
    fun code(mapping: String): String = when (mapping) {
        "wasd" -> wasd
        "gamepad" -> gamepad
        else -> arrow
    }
}

object ButtonId {
    private val localRegex = Regex("^[A-Za-z0-9_.:-]{1,64}$")
    private val qualifiedRegex = Regex("^(action|button):[a-z][a-z0-9_-]{0,59}:([1-9][0-9]{0,9})$")

    fun validLocal(id: String?): Boolean = id != null && localRegex.matches(id)
    fun isTarget(id: String): Boolean = matchQualified(id, "action")

    private fun matchQualified(value: String, kind: String): Boolean {
        val m = qualifiedRegex.matchEntire(value) ?: return false
        return m.groupValues[1] == kind && (m.groupValues[2].toLongOrNull() ?: Long.MAX_VALUE) <= Int.MAX_VALUE
    }
}

object InputSpec {
    const val MAX_CHORD = 8
    const val MAX_LABEL = 24
    const val MAX_BUTTONS = 48
    private val keyRegex = Regex("^(?:[A-Za-z0-9_.-]{1,64}|HID:[0-9]{1,10})$")

    fun validKey(value: String?): Boolean = value != null && keyRegex.matches(value)
    fun validTarget(value: String?): Boolean = validKey(value) || (value != null && ButtonId.isTarget(value))

    fun tryChord(array: JSONArray?): List<String>? {
        if (array == null || array.length() == 0 || array.length() > MAX_CHORD) return null
        val keys = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            val v = array.opt(i) as? String ?: return null
            if (!validTarget(v) || !keys.add(v)) return null
        }
        return keys.toList()
    }
}

data class OverlayKey(
    val id: String,
    val label: String,
    val x: Float,
    val y: Float,
    val keys: List<String> = emptyList(),
    val hidden: Boolean = false,
    val width: Float = 60f,
    val height: Float = 48f,
    val circle: Boolean = false,
    val pad: String? = null,
    val directions: Map<String, List<String>> = emptyMap(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        if (hidden) put("hidden", true)
        put("label", label)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("width", width.toDouble())
        put("height", height.toDouble())
        put("shape", if (circle) "circle" else "rect")
        if (pad != null) put("pad", pad)
        if (directions.isNotEmpty()) {
            put("directions", JSONObject().apply {
                directions.forEach { (k, v) -> put(k, JSONArray(v)) }
            })
        }
        if (pad == null) put("keys", JSONArray(keys))
    }

    companion object {
        fun round(id: String, keys: List<String>, label: String, x: Float, y: Float, diameter: Float = 48f) =
            OverlayKey(id = id, label = label, keys = keys, x = x, y = y, width = diameter, height = diameter, circle = true)

        fun bar(id: String, keys: List<String>, label: String, x: Float, y: Float, width: Float = 68f) =
            OverlayKey(id = id, label = label, keys = keys, x = x, y = y, width = width, height = 40f)

        fun stick(
            id: String,
            pad: String,
            label: String,
            x: Float,
            y: Float,
            diameter: Float = 124f,
            directions: Map<String, List<String>> = emptyMap(),
        ) = OverlayKey(
            id = id,
            label = label,
            x = x,
            y = y,
            width = diameter,
            height = diameter,
            circle = true,
            pad = pad,
            directions = directions,
        )

        fun fromJson(obj: JSONObject): OverlayKey? {
            val id = obj.optString("id", "")
            if (!ButtonId.validLocal(id)) return null
            val label = obj.optString("label", "").trim()
            if (label.isEmpty() || label.length > InputSpec.MAX_LABEL) return null
            val pad = if (obj.has("pad") && !obj.isNull("pad")) obj.optString("pad") else null
            if (pad != null && pad != "arrows" && pad != "wasd" && pad != "gamepad" && pad != "custom") return null
            val shape = obj.optString("shape", "rect")
            val x = obj.optDouble("x", Double.NaN).toFloat()
            val y = obj.optDouble("y", Double.NaN).toFloat()
            if (!x.isFinite() || !y.isFinite() || x !in 0f..1f || y !in 0f..1f) return null
            val minW = if (pad == null) 28f else 92f
            val defW = if (pad == null) 60f else 132f
            val w = obj.optDouble("width", defW.toDouble()).toFloat().coerceIn(minW, 200f)
            val h = obj.optDouble("height", 48.0).toFloat().coerceIn(28f, 160f)
            val directions = mutableMapOf<String, List<String>>()
            obj.optJSONObject("directions")?.let { dObj ->
                val it = dObj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val chord = InputSpec.tryChord(dObj.optJSONArray(k)) ?: continue
                    if (PadDirection.entries.any { d -> d.prefName == k }) directions[k] = chord
                }
            }
            val keys = if (pad == null) InputSpec.tryChord(obj.optJSONArray("keys")) ?: return null else emptyList()
            return OverlayKey(
                id = id,
                label = label,
                x = x,
                y = y,
                keys = keys,
                hidden = obj.optBoolean("hidden", false),
                width = w,
                height = h,
                circle = pad != null || shape == "circle",
                pad = pad,
                directions = directions,
            )
        }
    }
}

data class ContainerProfile(
    val inputMode: InputMode = InputMode.DIRECT,
    val pointer: SurfaceMode = SurfaceMode.TOUCH,
    val pointerSpeed: Float = 1.0f,
    val fadeDelay: Int = 5,
    val customKeys: List<OverlayKey> = emptyList(),
    val pluginConfig: Map<String, Map<String, Int>> = emptyMap(),
    val recordHistory: Boolean = true,
    val confirmExit: Boolean = false,
    val direction: ScreenDirection = ScreenDirection.AUTO,
    val mouseBarVisible: Boolean = true,
    val autoMapEngineButtons: Boolean = true,
    val opacity: Float = 0.72f,
    val buttonScale: Float = 1f,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("inputMode", inputMode.prefName)
        put("pointer", pointer.prefName)
        put("pointerSpeed", pointerSpeed.toDouble())
        put("fadeDelay", fadeDelay)
        if (customKeys.isNotEmpty()) put("customKeys", JSONArray().apply { customKeys.forEach { put(it.toJson()) } })
        if (pluginConfig.isNotEmpty()) put("pluginConfig", JSONObject().apply {
            pluginConfig.forEach { (p, map) ->
                if (map.isNotEmpty()) put(p, JSONObject().apply { map.forEach { (id, v) -> put(id, v) } })
            }
        })
        put("recordHistory", recordHistory)
        put("confirmExit", confirmExit)
        put("direction", direction.prefName)
        if (!mouseBarVisible) put("mouseBarVisible", false)
        if (!autoMapEngineButtons) put("autoMapEngineButtons", false)
        put("opacity", opacity.toDouble())
        put("buttonScale", buttonScale.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): ContainerProfile {
            if (obj == null) return ContainerProfile()
            fun num(key: String, def: Float, min: Float, max: Float): Float {
                val d = obj.optDouble(key, Double.NaN)
                return if (d.isFinite()) d.toFloat().coerceIn(min, max) else def
            }
            val delay = obj.optInt("fadeDelay", 5).coerceIn(0, 30)

            val customKeys = obj.optJSONArray("customKeys")?.let { arr ->
                val list = mutableListOf<OverlayKey>()
                val ids = mutableSetOf<String>()
                var ok = arr.length() <= InputSpec.MAX_BUTTONS
                if (ok) {
                    for (i in 0 until arr.length()) {
                        val parsed = arr.optJSONObject(i)?.let { OverlayKey.fromJson(it) }
                        if (parsed == null || !ids.add(parsed.id)) { ok = false; break }
                        list.add(parsed)
                    }
                }
                if (ok) list else emptyList()
            } ?: emptyList()

            val pluginConfig = mutableMapOf<String, Map<String, Int>>()
            obj.optJSONObject("pluginConfig")?.let { cObj ->
                val pKeys = cObj.keys()
                while (pKeys.hasNext()) {
                    val p = pKeys.next()
                    val vObj = cObj.optJSONObject(p) ?: continue
                    val values = mutableMapOf<String, Int>()
                    val iKeys = vObj.keys()
                    while (iKeys.hasNext()) {
                        val id = iKeys.next()
                        if (id.toIntOrNull() != null) {
                            val raw = vObj.opt(id)
                            if (raw is Int) values[id] = raw
                            else if (raw is Number && raw.toDouble() == raw.toInt().toDouble()) values[id] = raw.toInt()
                        }
                    }
                    if (values.isNotEmpty()) pluginConfig[p] = values
                }
            }

            return ContainerProfile(
                inputMode = InputMode.fromName(obj.optString("inputMode", "")),
                pointer = SurfaceMode.fromName(obj.optString("pointer", "")),
                pointerSpeed = num("pointerSpeed", 1f, 0.5f, 2.5f),
                fadeDelay = delay,
                customKeys = customKeys,
                pluginConfig = pluginConfig,
                recordHistory = if (obj.has("recordHistory")) obj.optBoolean("recordHistory", true) else true,
                confirmExit = obj.optBoolean("confirmExit", false),
                direction = ScreenDirection.fromName(obj.optString("direction", "")),
                mouseBarVisible = if (obj.has("mouseBarVisible")) obj.optBoolean("mouseBarVisible", true) else true,
                autoMapEngineButtons = if (obj.has("autoMapEngineButtons")) obj.optBoolean("autoMapEngineButtons", true) else true,
                opacity = num("opacity", 0.72f, 0.25f, 1f),
                buttonScale = num("buttonScale", 1f, 0.65f, 1.45f),
            )
        }
    }
}

data class OchaContainer(
    val id: String,
    val name: String,
    val entry: String,
    val bootTheme: BootSceneTheme,
    val accentColorArgb: Int,
    val group: String? = null,
    val chosenCover: CoverArt? = null,
    val automaticCover: CoverArt? = null,
    val lastOpened: Long = 0L,
    val recognition: Map<String, String> = emptyMap(),
    val profile: ContainerProfile = ContainerProfile(),
) {
    val accentColor: Color get() = Color(accentColorArgb)
    val needsCover: Boolean get() = chosenCover == null && automaticCover == null
    val cover: CoverArt get() = chosenCover ?: automaticCover ?: CoverArt.DEFAULT
    val coverPath: String? get() = cover.path

    fun toJson(): JSONObject = JSONObject().apply {
        if (recognition.isNotEmpty()) put("recognition", JSONObject(recognition))
        put("id", id)
        put("name", name)
        put("entry", entry)
        put("scene", bootTheme.id)
        put("color", accentColorArgb)
        if (group != null) put("group", group)
        chosenCover?.path?.let { put("coverPath", it) }
        if (chosenCover == CoverArt.DEFAULT) put("useDefaultCover", true)
        automaticCover?.let {
            put("automaticCover", it.path)
            put("coverOrigin", it.origin.prefName)
        }
        if (lastOpened != 0L) put("lastOpened", lastOpened)
        put("profile", profile.toJson())
    }

    companion object {
        private val recognitionKeys = listOf("engine_id", "engine", "format", "playable", "cover", "metadata", "reason")

        fun fromImport(game: Map<String, String>, accent: Color, cover: String? = null, profile: ContainerProfile = ContainerProfile()): OchaContainer {
            val argb = (accent.alpha * 255f).toInt().coerceIn(0, 255) shl 24 or
                ((accent.red * 255f).toInt().coerceIn(0, 255) shl 16) or
                ((accent.green * 255f).toInt().coerceIn(0, 255) shl 8) or
                (accent.blue * 255f).toInt().coerceIn(0, 255)
            val rec = recognitionKeys.mapNotNull { k ->
                game[k]?.takeIf { it.isNotEmpty() }?.let { k to it }
            }.toMap()
            return OchaContainer(
                id = game.getValue("id"),
                name = game.getValue("title"),
                entry = game.getValue("entry"),
                bootTheme = BootSceneTheme.MATCHA_WAVE,
                accentColorArgb = argb,
                chosenCover = cover?.let { CoverArt.manual(it) },
                recognition = rec,
                profile = profile.copy(direction = ScreenDirection.LANDSCAPE),
            )
        }

        fun fromJson(obj: JSONObject): OchaContainer? {
            val id = obj.optString("id", "")
            val name = obj.optString("name", "")
            val entry = obj.optString("entry", "")
            if (id.isEmpty() || !obj.has("color")) return null
            val color = obj.optLong("color", 0L).toInt()
            val group = if (obj.has("group") && !obj.isNull("group")) obj.optString("group").takeIf { it.isNotEmpty() } else null
            val chosenCover = when {
                obj.has("coverPath") && !obj.isNull("coverPath") && obj.optString("coverPath").isNotEmpty() ->
                    CoverArt.manual(obj.optString("coverPath"))
                obj.optBoolean("useDefaultCover", false) -> CoverArt.DEFAULT
                else -> null
            }
            val automaticCover = when (obj.optString("coverOrigin", "")) {
                "game" -> obj.optString("automaticCover", "").takeIf { it.isNotEmpty() }?.let { CoverArt(it, CoverOrigin.GAME) }
                "online" -> obj.optString("automaticCover", "").takeIf { it.isNotEmpty() }?.let { CoverArt(it, CoverOrigin.ONLINE) }
                else -> null
            }
            val rec = mutableMapOf<String, String>()
            obj.optJSONObject("recognition")?.let { rObj ->
                for (k in recognitionKeys) {
                    val v = rObj.optString(k, "")
                    if (v.isNotEmpty()) rec[k] = v
                }
            }
            return OchaContainer(
                id = id,
                name = name,
                entry = entry,
                bootTheme = BootSceneTheme.fromId(obj.optString("scene", "")),
                accentColorArgb = color,
                group = group,
                chosenCover = chosenCover,
                automaticCover = automaticCover,
                lastOpened = obj.optLong("lastOpened", 0L),
                recognition = rec,
                profile = ContainerProfile.fromJson(obj.optJSONObject("profile")),
            )
        }
    }
}

fun <T> searchPlugins(plugins: Iterable<T>, query: String, fields: (T) -> Triple<String, String, String>): List<T> {
    val text = query.trim().lowercase()
    if (text.isEmpty()) return plugins.toList()
    val exact = mutableListOf<T>()
    val prefixes = mutableListOf<T>()
    val matches = mutableListOf<T>()
    for (p in plugins) {
        val (id, label, desc) = fields(p)
        val name = label.lowercase()
        when {
            id.lowercase() == text || name == text -> exact.add(p)
            id.lowercase().startsWith(text) || name.startsWith(text) -> prefixes.add(p)
            id.lowercase().contains(text) || name.contains(text) || desc.lowercase().contains(text) -> matches.add(p)
        }
    }
    return exact + prefixes + matches
}
