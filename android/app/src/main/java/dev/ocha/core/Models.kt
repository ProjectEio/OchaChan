package dev.ocha.core

import androidx.compose.ui.graphics.Color
import dev.ocha.BuildConfig
import dev.ocha.NativeBridge
import org.json.JSONArray
import org.json.JSONObject

object AppInfo {
    val isPreview: Boolean get() = BuildConfig.IS_PREVIEW
    val appName: String get() = if (isPreview) "Ocha 预览" else "Ocha Chan"
    val appVersion: String = BuildConfig.VERSION_NAME.removeSuffix("-preview")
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
    val globalConfigIds: Set<Int> = emptySet(),
    val containerConfigIds: Set<Int> = emptySet(),
    val declaredControls: List<NativeBridge.PluginControl> = emptyList(),
) {
    companion object {
        fun fromCatalogRow(row: String): OchaPlugin {
            val fields = row.split('\t')
            require(fields.size >= 6) { "插件目录行无效" }
            val pluginId = fields[1]
            val globalIds = LinkedHashSet<Int>()
            val containerIds = LinkedHashSet<Int>()
            val controls = mutableListOf<NativeBridge.PluginControl>()

            val col6 = fields.getOrNull(6)?.trim().orEmpty()
            if (col6.startsWith("[")) {
                runCatching {
                    val arr = JSONArray(col6)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optInt("id", 0)
                        val kindIdx = obj.optInt("kind", 0) - 1
                        val kind = NativeBridge.ControlKind.entries.getOrNull(kindIdx)
                        val label = obj.optString("label", "")
                        if (id <= 0 || kind == null || kind == NativeBridge.ControlKind.BUTTON || label.isEmpty()) continue
                        val scope = obj.optInt("scope", 0)
                        if (scope and 1 != 0) globalIds.add(id)
                        if (scope and 2 != 0) containerIds.add(id)
                        val slot = when (obj.optInt("slot", 0)) {
                            1 -> "basic"
                            2 -> "display"
                            3 -> "controls"
                            else -> "engine"
                        }
                        val opts = mutableListOf<String>()
                        obj.optJSONArray("options")?.let { oa ->
                            for (j in 0 until oa.length()) opts.add(oa.optString(j, ""))
                        }
                        controls.add(
                            NativeBridge.PluginControl(
                                plugin = pluginId,
                                id = id,
                                kind = kind,
                                label = label,
                                value = obj.optInt("value", 0),
                                min = obj.optInt("min", 0),
                                max = obj.optInt("max", 1),
                                step = obj.optInt("step", 1).coerceAtLeast(1),
                                options = opts,
                                slot = slot,
                            ),
                        )
                    }
                }
            } else {
                fun parseIds(raw: String?): Set<Int> = raw.orEmpty()
                    .split(',')
                    .mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n > 0 } }
                    .toSet()
                globalIds.addAll(parseIds(col6))
                if (fields.size > 7) containerIds.addAll(parseIds(fields[7]))
            }

            return OchaPlugin(
                id = pluginId,
                label = fields[2],
                description = fields[3],
                version = fields[4],
                kind = PluginKind.fromPref(fields[0]),
                path = fields[5],
                globalConfigIds = globalIds,
                containerConfigIds = containerIds,
                declaredControls = controls,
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
    STRIP("快捷键栏"),
    LAYOUT("自定义布局"),
    PRESET("预设按键");

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): InputMode = when (name) {
            "keyboard" -> STRIP
            else -> entries.firstOrNull { it.prefName == name } ?: DIRECT
        }
    }
}

enum class SurfaceMode(val label: String, val iconName: String) {
    TOUCH("原生触摸", "hand"),
    MOUSE("点击定位", "mouse-pointer-click"),
    TRACKPAD("触控板", "mouse");

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): SurfaceMode =
            entries.firstOrNull { it.prefName == name } ?: TOUCH
    }
}

enum class PadDirection(val label: String, val arrow: String, val wasd: String) {
    UP("上", "ArrowUp", "KeyW"),
    RIGHT("右", "ArrowRight", "KeyD"),
    DOWN("下", "ArrowDown", "KeyS"),
    LEFT("左", "ArrowLeft", "KeyA");

    val prefName: String get() = name.lowercase()
    fun code(mapping: String): String = if (mapping == "wasd") wasd else arrow
}

data class PointNorm(val x: Float, val y: Float)

object ButtonId {
    private val localRegex = Regex("^[A-Za-z0-9_.:-]{1,64}$")
    private val qualifiedRegex = Regex("^(action|button):[a-z][a-z0-9_-]{0,59}:([1-9][0-9]{0,9})$")

    fun validLocal(id: String?): Boolean = id != null && localRegex.matches(id)
    fun isButton(id: String): Boolean = matchQualified(id, "button")
    fun isTarget(id: String): Boolean = matchQualified(id, "action")

    private fun matchQualified(value: String, kind: String): Boolean {
        val m = qualifiedRegex.matchEntire(value) ?: return false
        return m.groupValues[1] == kind && (m.groupValues[2].toLongOrNull() ?: Long.MAX_VALUE) <= Int.MAX_VALUE
    }
}

object InputSpec {
    val defaultShortcuts = listOf("Escape", "Tab", "ControlLeft", "AltLeft", "ShiftLeft", "Enter")
    const val MAX_CHORD = 8
    const val MAX_LABEL = 24
    const val MAX_BUTTONS = 48
    const val MAX_BINDINGS = 128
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
    val landscape: PointNorm? = null,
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
        if (landscape != null) put("landscape", JSONArray().put(landscape.x.toDouble()).put(landscape.y.toDouble()))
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

        fun fromJson(obj: JSONObject): OverlayKey? {
            val id = obj.optString("id", "")
            if (!ButtonId.validLocal(id)) return null
            val label = obj.optString("label", "").trim()
            if (label.isEmpty() || label.length > InputSpec.MAX_LABEL) return null
            val pad = if (obj.has("pad") && !obj.isNull("pad")) obj.optString("pad") else null
            if (pad != null && pad != "arrows" && pad != "wasd") return null
            val shape = obj.optString("shape", "rect")
            val x = obj.optDouble("x", Double.NaN).toFloat()
            val y = obj.optDouble("y", Double.NaN).toFloat()
            if (!x.isFinite() || !y.isFinite() || x !in 0f..1f || y !in 0f..1f) return null
            val minW = if (pad == null) 28f else 92f
            val defW = if (pad == null) 60f else 132f
            val w = obj.optDouble("width", defW.toDouble()).toFloat().coerceIn(minW, 200f)
            val h = obj.optDouble("height", 48.0).toFloat().coerceIn(28f, 160f)
            val landscape = obj.optJSONArray("landscape")?.let { arr ->
                if (arr.length() == 2) {
                    val lx = arr.optDouble(0).toFloat()
                    val ly = arr.optDouble(1).toFloat()
                    if (lx.isFinite() && ly.isFinite() && lx in 0f..1f && ly in 0f..1f) PointNorm(lx, ly) else null
                } else null
            }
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
                landscape = landscape,
                width = w,
                height = h,
                circle = pad != null || shape == "circle",
                pad = pad,
                directions = directions,
            )
        }
    }
}

data class ButtonEdit(
    val label: String? = null,
    val keys: List<String>? = null,
    val hidden: Boolean = false,
) {
    val isDefault: Boolean get() = label == null && keys == null && !hidden

    fun toJson(): JSONObject = JSONObject().apply {
        if (label != null) put("label", label)
        if (keys != null) put("keys", JSONArray(keys))
        if (hidden) put("hidden", true)
    }

    companion object {
        fun fromJson(obj: JSONObject): ButtonEdit {
            val label = if (obj.has("label") && !obj.isNull("label")) obj.optString("label") else null
            val keys = if (obj.has("keys")) InputSpec.tryChord(obj.optJSONArray("keys")) else null
            return ButtonEdit(label, keys, obj.optBoolean("hidden", false))
        }
    }
}

enum class TouchPreset(val label: String, val iconName: String, val buttons: List<OverlayKey>) {
    GAMEPAD("标准手柄", "gamepad-2", listOf(
        OverlayKey.round("up", listOf("ArrowUp"), "上", 0.14f, 0.56f, 48f),
        OverlayKey.round("left", listOf("ArrowLeft"), "左", 0.06f, 0.72f, 48f),
        OverlayKey.round("right", listOf("ArrowRight"), "右", 0.22f, 0.72f, 48f),
        OverlayKey.round("down", listOf("ArrowDown"), "下", 0.14f, 0.88f, 48f),
        OverlayKey.round("y", listOf("GamepadY"), "Y", 0.86f, 0.56f, 48f),
        OverlayKey.round("x", listOf("GamepadX"), "X", 0.78f, 0.72f, 48f),
        OverlayKey.round("b", listOf("GamepadB"), "B", 0.94f, 0.72f, 48f),
        OverlayKey.round("a", listOf("GamepadA"), "A", 0.86f, 0.88f, 54f),
    )),
    DESKTOP("桌面键盘", "keyboard", listOf(
        OverlayKey.bar("key_Escape", listOf("Escape"), "Esc", 0.06f, 0.72f),
        OverlayKey.bar("key_Tab", listOf("Tab"), "Tab", 0.20f, 0.72f),
        OverlayKey.bar("key_ControlLeft", listOf("ControlLeft"), "Ctrl", 0.80f, 0.72f),
        OverlayKey.bar("key_AltLeft", listOf("AltLeft"), "Alt", 0.94f, 0.72f),
        OverlayKey.bar("key_ShiftLeft", listOf("ShiftLeft"), "Shift", 0.06f, 0.90f),
        OverlayKey.bar("key_Space", listOf("Space"), "Space", 0.20f, 0.90f, 76f),
        OverlayKey.bar("key_Enter", listOf("Enter"), "Enter", 0.80f, 0.90f, 72f),
        OverlayKey.bar("key_Delete", listOf("Delete"), "Del", 0.94f, 0.90f),
    )),
    NOVEL("阅读翻页", "book-open", listOf(
        OverlayKey.bar("auto", listOf("KeyA"), "自动", 0.06f, 0.86f, 64f),
        OverlayKey.bar("skip", listOf("ControlLeft"), "快进", 0.20f, 0.86f, 64f),
        OverlayKey.bar("log", listOf("PageUp"), "回看", 0.80f, 0.86f, 64f),
        OverlayKey.bar("menu", listOf("Escape"), "返回", 0.94f, 0.86f, 64f),
    )),
    MINIMAL("极简", "circle-dot", listOf(
        OverlayKey.round("b", listOf("GamepadB"), "B", 0.78f, 0.86f, 52f),
        OverlayKey.round("a", listOf("GamepadA"), "A", 0.92f, 0.78f, 60f),
    ));

    val prefName: String get() = name.lowercase()

    companion object {
        fun fromName(name: String?): TouchPreset =
            entries.firstOrNull { it.prefName == name } ?: GAMEPAD
    }
}

data class PresetLayout(
    val preset: TouchPreset = TouchPreset.GAMEPAD,
    val positions: Map<TouchPreset, Map<String, PointNorm>> = emptyMap(),
) {
    val buttons: List<OverlayKey>
        get() {
            val overrides = positions[preset] ?: return preset.buttons
            return preset.buttons.map { btn ->
                val p = overrides[btn.id]
                if (p == null) btn else btn.copy(x = p.x, y = p.y, landscape = null)
            }
        }

    fun select(next: TouchPreset): PresetLayout = if (next == preset) this else copy(preset = next)

    fun reset(): PresetLayout = if (preset in positions) copy(positions = positions - preset) else this

    fun move(id: String, dx: Float, dy: Float): PresetLayout {
        val base = preset.buttons.firstOrNull { it.id == id } ?: return this
        val current = positions[preset]?.get(id) ?: PointNorm(base.x, base.y)
        val next = PointNorm((current.x + dx).coerceIn(0f, 1f), (current.y + dy).coerceIn(0f, 1f))
        if (next == current) return this
        val updated = (positions[preset] ?: emptyMap()).toMutableMap()
        if (next.x == base.x && next.y == base.y) updated.remove(id) else updated[id] = next
        val all = positions.toMutableMap()
        if (updated.isEmpty()) all.remove(preset) else all[preset] = updated
        return copy(positions = all)
    }

    fun writeTo(obj: JSONObject) {
        obj.put("preset", preset.prefName)
        if (positions.isNotEmpty()) {
            val posObj = JSONObject()
            for ((p, map) in positions) {
                if (map.isEmpty()) continue
                val pObj = JSONObject()
                for ((id, pt) in map) {
                    pObj.put(id, JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()))
                }
                posObj.put(p.prefName, pObj)
            }
            if (posObj.length() > 0) obj.put("positions", posObj)
        }
    }

    companion object {
        fun fromJson(preset: TouchPreset, raw: JSONObject?): PresetLayout {
            if (raw == null) return PresetLayout(preset)
            val map = mutableMapOf<TouchPreset, Map<String, PointNorm>>()
            for (type in TouchPreset.entries) {
                val saved = raw.optJSONObject(type.prefName) ?: continue
                val entries = mutableMapOf<String, PointNorm>()
                for (btn in type.buttons) {
                    val arr = saved.optJSONArray(btn.id) ?: continue
                    if (arr.length() != 2) continue
                    val x = arr.optDouble(0).toFloat()
                    val y = arr.optDouble(1).toFloat()
                    if (x.isFinite() && y.isFinite()) {
                        val pt = PointNorm(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
                        if (pt.x != btn.x || pt.y != btn.y) entries[btn.id] = pt
                    }
                }
                if (entries.isNotEmpty()) map[type] = entries
            }
            return PresetLayout(preset, map)
        }
    }
}

data class ContainerProfile(
    val inputMode: InputMode = InputMode.DIRECT,
    val pointer: SurfaceMode = SurfaceMode.TOUCH,
    val pointerSpeed: Float = 1.0f,
    val fadeDelay: Int = 5,
    val shortcuts: List<String> = InputSpec.defaultShortcuts,
    val customKeys: List<OverlayKey> = emptyList(),
    val bindings: Map<String, List<String>> = emptyMap(),
    val buttonEdits: Map<String, ButtonEdit> = emptyMap(),
    val pluginConfig: Map<String, Map<String, Int>> = emptyMap(),
    val recordHistory: Boolean = true,
    val confirmExit: Boolean = false,
    val showTitle: Boolean = true,
    val direction: ScreenDirection = ScreenDirection.AUTO,
    val pluginButtonsVisible: Boolean = false,
    val pluginButtonPositions: Map<String, PointNorm> = emptyMap(),
    val hiddenPluginButtons: Set<String> = emptySet(),
    val layout: PresetLayout? = null,
    val opacity: Float = 0.72f,
    val buttonScale: Float = 1f,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("inputMode", inputMode.prefName)
        put("pointer", pointer.prefName)
        put("pointerSpeed", pointerSpeed.toDouble())
        put("fadeDelay", fadeDelay)
        put("shortcuts", JSONArray(shortcuts))
        if (customKeys.isNotEmpty()) put("customKeys", JSONArray().apply { customKeys.forEach { put(it.toJson()) } })
        if (bindings.isNotEmpty()) put("bindings", JSONObject().apply { bindings.forEach { (k, v) -> put(k, JSONArray(v)) } })
        if (buttonEdits.isNotEmpty()) put("buttonEdits", JSONObject().apply { buttonEdits.forEach { (k, v) -> put(k, v.toJson()) } })
        if (pluginConfig.isNotEmpty()) put("pluginConfig", JSONObject().apply {
            pluginConfig.forEach { (p, map) ->
                if (map.isNotEmpty()) put(p, JSONObject().apply { map.forEach { (id, v) -> put(id, v) } })
            }
        })
        put("recordHistory", recordHistory)
        put("confirmExit", confirmExit)
        put("showTitle", showTitle)
        put("direction", direction.prefName)
        if (pluginButtonsVisible) put("pluginButtonsVisible", true)
        if (pluginButtonPositions.isNotEmpty()) {
            put("pluginButtonPositions", JSONObject().apply {
                pluginButtonPositions.forEach { (k, pt) ->
                    put(k, JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()))
                }
            })
        }
        if (hiddenPluginButtons.isNotEmpty()) put("hiddenPluginButtons", JSONArray(hiddenPluginButtons.toList()))
        layout?.writeTo(this)
        put("opacity", opacity.toDouble())
        put("buttonScale", buttonScale.toDouble())
    }

    companion object {
        val fadeDelays = listOf(0, 3, 5, 10)

        fun fromJson(obj: JSONObject?): ContainerProfile {
            if (obj == null) return ContainerProfile()
            fun num(key: String, def: Float, min: Float, max: Float): Float {
                val d = obj.optDouble(key, Double.NaN)
                return if (d.isFinite()) d.toFloat().coerceIn(min, max) else def
            }
            val delay = obj.optInt("fadeDelay", 5).let { if (it in fadeDelays) it else 5 }
            val preset = if (obj.has("preset")) {
                val tp = TouchPreset.entries.firstOrNull { it.prefName == obj.optString("preset") }
                tp?.let { PresetLayout.fromJson(it, obj.optJSONObject("positions")) }
            } else null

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

            val shortcuts = if (obj.has("shortcuts")) {
                InputSpec.tryChord(obj.optJSONArray("shortcuts")) ?: emptyList()
            } else InputSpec.defaultShortcuts

            val bindings = mutableMapOf<String, List<String>>()
            obj.optJSONObject("bindings")?.let { bObj ->
                val keys = bObj.keys()
                while (keys.hasNext() && bindings.size < InputSpec.MAX_BINDINGS) {
                    val k = keys.next()
                    if (!InputSpec.validKey(k)) continue
                    InputSpec.tryChord(bObj.optJSONArray(k))?.let { bindings[k] = it }
                }
            }

            val buttonEdits = mutableMapOf<String, ButtonEdit>()
            obj.optJSONObject("buttonEdits")?.let { eObj ->
                val keys = eObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (!ButtonId.isButton(k)) continue
                    val edit = eObj.optJSONObject(k)?.let { ButtonEdit.fromJson(it) } ?: continue
                    if (!edit.isDefault) buttonEdits[k] = edit
                }
            }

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

            val pluginButtonPositions = mutableMapOf<String, PointNorm>()
            obj.optJSONObject("pluginButtonPositions")?.let { posObj ->
                val pKeys = posObj.keys()
                while (pKeys.hasNext()) {
                    val k = pKeys.next()
                    val arr = posObj.optJSONArray(k) ?: continue
                    if (arr.length() != 2) continue
                    val x = arr.optDouble(0).toFloat()
                    val y = arr.optDouble(1).toFloat()
                    if (x.isFinite() && y.isFinite()) {
                        pluginButtonPositions[k] = PointNorm(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
                    }
                }
            }

            val hiddenPluginButtons = mutableSetOf<String>()
            obj.optJSONArray("hiddenPluginButtons")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotEmpty()) hiddenPluginButtons.add(s)
                }
            }

            return ContainerProfile(
                inputMode = InputMode.fromName(obj.optString("inputMode", "")),
                pointer = SurfaceMode.fromName(obj.optString("pointer", "")),
                pointerSpeed = num("pointerSpeed", 1f, 0.5f, 2.5f),
                fadeDelay = delay,
                shortcuts = shortcuts,
                customKeys = customKeys,
                bindings = bindings,
                buttonEdits = buttonEdits,
                pluginConfig = pluginConfig,
                recordHistory = if (obj.has("recordHistory")) obj.optBoolean("recordHistory", true) else true,
                confirmExit = obj.optBoolean("confirmExit", false),
                showTitle = if (obj.has("showTitle")) obj.optBoolean("showTitle", true) else true,
                direction = ScreenDirection.fromName(obj.optString("direction", "")),
                pluginButtonsVisible = obj.optBoolean("pluginButtonsVisible", false),
                pluginButtonPositions = pluginButtonPositions,
                hiddenPluginButtons = hiddenPluginButtons,
                layout = preset,
                opacity = num("opacity", 0.72f, 0.25f, 1f),
                buttonScale = num("buttonScale", 1f, 0.65f, 1.4f),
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
