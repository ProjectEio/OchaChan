package dev.ocha.core

import android.content.Context
import android.content.SharedPreferences
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

private class PluginScope(val exceptions: MutableSet<String>, val includeNew: Boolean) {
    fun includes(id: String): Boolean = includeNew != (id in exceptions)
    fun set(id: String, selected: Boolean) {
        if (selected == includeNew) exceptions.remove(id) else exceptions.add(id)
    }
    fun selectedIds(items: List<OchaContainer>): List<String> =
        if (includeNew) items.map { it.id }.filter { includes(it) } else exceptions.toList()
}

class OchaStore(val context: Context) {
    companion object {
        const val PREFS_NAME = "ocha.prefs"
        private const val LEGACY_PREFS = "FlutterSharedPreferences"
        private const val KEY_UI = "ocha.ui.v1"
        private const val KEY_DEV = "ocha.developer"
        private const val KEY_MIRROR = "ocha.mirror"
        private const val KEY_BUILTIN = "ocha.builtin.installed"
        private const val KEY_THEME_MODE = "ocha.theme.mode"
        private const val KEY_GLASS = "ocha.glass"
        private const val KEY_BLUR = "ocha.blur"
        private const val KEY_PURE_BLACK = "ocha.pureBlackDark"

        const val ALL = "全部"
        const val FOLDERS = "分组"
        const val UNGROUPED = "未分组"
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val baseDir: File = context.filesDir.canonicalFile
    val updates = Updates(context, baseDir)
    val covers: CoverFiles get() = CoverFiles(context, storage)
    val backgrounds = BackgroundFiles(context, baseDir)

    val containers = mutableStateListOf<OchaContainer>()
    val groups = mutableStateListOf<String>()
    var available by mutableStateOf<List<OchaPlugin>>(emptyList())
        private set

    var section by mutableStateOf(ALL)
        private set
    var currentGroup by mutableStateOf<String?>(null)
        private set
    var sort by mutableStateOf(ShelfSort.RECENT)
        private set
    var listMode by mutableStateOf(false)
        private set
    var accent by mutableStateOf(OchaAccentPreset.MIST)
        private set
    var themeMode by mutableStateOf(ThemeMode.SYSTEM)
        private set
    var glassEnabled by mutableStateOf(true)
        private set
    var blurEnabled by mutableStateOf(true)
        private set
    var pureBlackDark by mutableStateOf(true)
        private set
    var haptics by mutableStateOf(true)
        private set
    var developerMode by mutableStateOf(false)
        private set
    var preferredMirror by mutableStateOf<String?>(null)
        private set
    var coverApi by mutableStateOf(CoverApi.PORTRAIT)
        private set
    var customCoverUrl by mutableStateOf("")
        private set
    var globalPreset by mutableStateOf(GlobalPreset.TOUCH)
        private set
    var touchLayout by mutableStateOf(PresetLayout())
        private set
    var touchOpacity by mutableFloatStateOf(0.72f)
        private set
    var backgroundPath by mutableStateOf<String?>(null)
        private set
    var backgroundType by mutableStateOf<OchaBackgroundType?>(null)
        private set
    var backgroundOpacity by mutableFloatStateOf(0.34f)
        private set

    var version by mutableStateOf(0)
        private set

    private val pluginScopes = mutableMapOf<String, PluginScope>()
    private val globalPluginConfig = mutableMapOf<String, MutableMap<Int, Int>>()

    val storage: Storage
        get() = Storage(
            context = context,
            baseDir = baseDir,
            developerMode = developerMode,
            channel = updates.channel,
            revoked = updates.revoked,
        )

    init {
        migrateLegacyPrefsIfNeeded()
        developerMode = prefs.getBoolean(KEY_DEV, false)
        preferredMirror = prefs.getString(KEY_MIRROR, null)?.takeIf { it.isNotEmpty() }
        updates.preferredMirror = preferredMirror
        themeMode = ThemeMode.fromName(prefs.getString(KEY_THEME_MODE, null))
        glassEnabled = prefs.getBoolean(KEY_GLASS, true)
        blurEnabled = prefs.getBoolean(KEY_BLUR, true)
        pureBlackDark = prefs.getBoolean(KEY_PURE_BLACK, true)

        prefs.getString(KEY_UI, null)?.let { raw ->
            runCatching { restore(JSONObject(raw)) }
        }
    }

    private fun migrateLegacyPrefsIfNeeded() {
        if (prefs.contains(KEY_UI) || prefs.contains(KEY_DEV) || prefs.contains(KEY_BUILTIN)) return
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        if (legacy.all.isEmpty()) return
        val edit = prefs.edit()
        legacy.getString("flutter.$KEY_UI", null)?.let { edit.putString(KEY_UI, it) }
        if (legacy.contains("flutter.$KEY_DEV")) edit.putBoolean(KEY_DEV, legacy.getBoolean("flutter.$KEY_DEV", false))
        legacy.getString("flutter.$KEY_MIRROR", null)?.let { edit.putString(KEY_MIRROR, it) }
        if (legacy.contains("flutter.$KEY_BUILTIN")) edit.putBoolean(KEY_BUILTIN, legacy.getBoolean("flutter.$KEY_BUILTIN", false))
        edit.apply()
    }

    private fun restore(state: JSONObject) {
        state.optJSONArray("groups")?.let { arr ->
            for (i in 0 until arr.length()) {
                val g = arr.optString(i, "")
                if (g.isNotEmpty() && g !in groups) groups.add(g)
            }
        }
        val groupSet = groups.toSet()
        val ids = mutableSetOf<String>()
        state.optJSONArray("items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val c = OchaContainer.fromJson(obj) ?: continue
                if (!ids.add(c.id)) continue
                containers.add(if (c.group in groupSet) c else c.copy(group = null))
            }
        }
        state.optString("scope", "").takeIf { it.isNotEmpty() }?.let { scope ->
            when {
                scope == FOLDERS -> { section = FOLDERS; currentGroup = null }
                scope == UNGROUPED -> { section = if (state.optBoolean("fromFolders")) FOLDERS else ALL; currentGroup = UNGROUPED }
                scope in groupSet -> { section = if (state.optBoolean("fromFolders")) FOLDERS else ALL; currentGroup = scope }
                else -> { section = ALL; currentGroup = null }
            }
        }
        state.optString("sort", "").takeIf { it.isNotEmpty() }?.let { sort = ShelfSort.fromName(it) }
        listMode = state.optBoolean("list", false)
        if (state.has("haptics")) haptics = state.optBoolean("haptics", true)
        accent = OchaAccentPreset.fromName(state.optString("accent", ""))
        coverApi = CoverApi.fromName(state.optString("coverApi", ""))
        customCoverUrl = state.optString("customCoverUrl", "")
        globalPreset = GlobalPreset.fromName(state.optString("globalPreset", ""))
        state.optString("backgroundPath", "").takeIf { it.isNotEmpty() }?.let { p ->
            backgroundPath = p
            backgroundType = OchaBackgroundType.fromName(state.optString("backgroundType", ""))
        }
        val bgOp = state.optDouble("backgroundOpacity", Double.NaN)
        if (bgOp.isFinite()) backgroundOpacity = bgOp.toFloat().coerceIn(0.08f, 0.9f)
        val preset = TouchPreset.fromName(state.optString("preset", ""))
        touchLayout = PresetLayout.fromJson(preset, state.optJSONObject("positions"))
        val tOp = state.optDouble("opacity", Double.NaN)
        if (tOp.isFinite()) touchOpacity = tOp.toFloat().coerceIn(0.25f, 1f)

        state.optJSONObject("globalPluginConfig")?.let { cfg ->
            val pKeys = cfg.keys()
            while (pKeys.hasNext()) {
                val p = pKeys.next()
                val vObj = cfg.optJSONObject(p) ?: continue
                val map = mutableMapOf<Int, Int>()
                val iKeys = vObj.keys()
                while (iKeys.hasNext()) {
                    val k = iKeys.next()
                    val id = k.toIntOrNull() ?: continue
                    val raw = vObj.opt(k)
                    if (id > 0 && raw is Number) map[id] = raw.toInt()
                }
                if (map.isNotEmpty()) globalPluginConfig[p] = map
            }
        }

        state.optJSONObject("pluginScopes")?.let { scopes ->
            val autoSet = mutableSetOf<String>()
            state.optJSONArray("includeNew")?.let { arr ->
                for (i in 0 until arr.length()) autoSet.add(arr.optString(i))
            }
            val keys = scopes.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                if (!validPluginId(name)) continue
                val arr = scopes.optJSONArray(name) ?: continue
                val sel = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i)
                    if (id in ids) sel.add(id)
                }
                pluginScopes[name] = if (name !in autoSet) {
                    PluginScope(sel, includeNew = false)
                } else {
                    PluginScope(ids.minus(sel).toMutableSet(), includeNew = true)
                }
            }
        }
    }

    private fun save() {
        val state = JSONObject().apply {
            put("items", JSONArray().apply { containers.forEach { put(it.toJson()) } })
            if (groups.isNotEmpty()) put("groups", JSONArray(groups))
            val scope = currentGroup ?: section
            put("scope", scope)
            if (currentGroup != null && section == FOLDERS) put("fromFolders", true)

            val autoList = mutableListOf<String>()
            val scopesObj = JSONObject()
            val toPrune = mutableListOf<String>()
            for ((name, ps) in pluginScopes) {
                if (!ps.includeNew && ps.exceptions.isEmpty()) { toPrune.add(name); continue }
                if (ps.includeNew) autoList.add(name)
                scopesObj.put(name, JSONArray(ps.selectedIds(containers)))
            }
            toPrune.forEach { pluginScopes.remove(it) }
            if (scopesObj.length() > 0) {
                put("pluginScopes", scopesObj)
                if (autoList.isNotEmpty()) put("includeNew", JSONArray(autoList))
            }

            if (globalPluginConfig.isNotEmpty()) {
                val gObj = JSONObject()
                for ((p, map) in globalPluginConfig) {
                    if (map.isNotEmpty()) {
                        gObj.put(p, JSONObject().apply { map.forEach { (k, v) -> put(k.toString(), v) } })
                    }
                }
                if (gObj.length() > 0) put("globalPluginConfig", gObj)
            }

            put("sort", sort.prefName)
            put("list", listMode)
            put("accent", accent.prefName)
            put("coverApi", coverApi.prefName)
            put("customCoverUrl", customCoverUrl)
            put("haptics", haptics)
            put("globalPreset", globalPreset.prefName)
            if (backgroundPath != null) {
                put("backgroundPath", backgroundPath)
                put("backgroundType", (backgroundType ?: OchaBackgroundType.IMAGE).prefName)
            }
            put("backgroundOpacity", backgroundOpacity.toDouble())
            touchLayout.writeTo(this)
            put("opacity", touchOpacity.toDouble())
        }
        prefs.edit().putString(KEY_UI, state.toString()).apply()
        version++
    }

    suspend fun startup() = withContext(Dispatchers.IO) {
        runCatching { storage.cleanupTempDirs() }
            .onFailure { android.util.Log.w("Ocha", "cleanupTempDirs failed", it) }
        updates.restore()
        val loaded = runCatching { storage.catalog() }
            .onFailure { android.util.Log.e("Ocha", "catalog load failed at startup", it) }
            .getOrDefault(emptyList())
        android.util.Log.i("Ocha", "startup loaded ${loaded.size} plugins from ${baseDir.absolutePath}")
        withContext(Dispatchers.Main) {
            available = loaded
            version++
        }
    }

    suspend fun installBuiltinPluginsIfNeeded(): Int = withContext(Dispatchers.IO) {
        val already = prefs.getBoolean(KEY_BUILTIN, false)
        val hasPlugins = File(storage.pluginsDir, "active.txt").isFile
        if (already && hasPlugins) return@withContext 0
        val temp = File(context.cacheDir, "builtin_plugins.zip")
        try {
            try {
                context.assets.open("builtin_plugins.zip").use { input ->
                    FileOutputStream(temp).use { out -> input.copyTo(out, 256 * 1024) }
                }
            } catch (_: java.io.FileNotFoundException) {
                android.util.Log.w("Ocha", "builtin_plugins.zip not found in assets")
                return@withContext 0
            }
            val count = storage.installBuiltinBundle(temp) { id, err ->
                android.util.Log.w("Ocha", "Builtin plugin $id skipped: ${err.message}")
            }
            android.util.Log.i("Ocha", "installed $count builtin plugins")
            prefs.edit().putBoolean(KEY_BUILTIN, true).apply()
            if (count > 0 || !hasPlugins) reloadPlugins()
            count
        } finally {
            temp.delete()
        }
    }

    suspend fun reloadPlugins() = withContext(Dispatchers.IO) {
        val loaded = runCatching { storage.catalog() }.getOrDefault(available)
        withContext(Dispatchers.Main) {
            available = loaded
            version++
        }
    }

    suspend fun checkUpdates() {
        val prev = updates.revoked
        updates.refresh()
        if (prev != updates.revoked) reloadPlugins() else version++
    }

    fun selectSection(s: String) { section = s; currentGroup = null; save() }
    fun openGroup(name: String) { currentGroup = name; save() }
    fun exitGroup() { currentGroup = null; save() }
    fun setShelfSort(s: ShelfSort) { sort = s; save() }
    fun setIsListMode(v: Boolean) { listMode = v; save() }
    fun setAccentPreset(p: OchaAccentPreset) { accent = p; save() }
    fun setAppThemeMode(m: ThemeMode) {
        themeMode = m
        prefs.edit().putString(KEY_THEME_MODE, m.prefName).apply()
    }
    fun setLiquidGlass(enabled: Boolean) {
        glassEnabled = enabled
        prefs.edit().putBoolean(KEY_GLASS, enabled).apply()
    }
    fun setScrollEdgeBlur(enabled: Boolean) {
        blurEnabled = enabled
        prefs.edit().putBoolean(KEY_BLUR, enabled).apply()
    }
    fun setPureBlack(enabled: Boolean) {
        pureBlackDark = enabled
        prefs.edit().putBoolean(KEY_PURE_BLACK, enabled).apply()
    }
    fun setHapticsEnabled(v: Boolean) { haptics = v; save() }
    fun setCoverSettings(api: CoverApi, customUrl: String = customCoverUrl) {
        coverApi = api
        customCoverUrl = customUrl
        save()
    }
    fun setGlobalBg(path: String?, type: OchaBackgroundType?) {
        val old = backgroundPath
        backgroundPath = path
        backgroundType = type
        save()
        if (old != null && old != path) backgrounds.discard(old)
    }
    fun setGlobalBgOpacity(value: Float) {
        backgroundOpacity = value.coerceIn(0.08f, 0.9f)
        save()
    }
    fun setGlobalTouchOpacity(value: Float) {
        touchOpacity = value.coerceIn(0.25f, 1f)
        save()
    }
    fun setGlobalTouchLayout(layout: PresetLayout) { touchLayout = layout; save() }
    fun applyGlobalPreset(preset: GlobalPreset, applyExisting: Boolean) {
        globalPreset = preset
        if (applyExisting) {
            val baseProfile = preset.create()
            for (i in containers.indices) {
                val c = containers[i]
                containers[i] = c.copy(profile = baseProfile.copy(pluginConfig = c.profile.pluginConfig))
            }
        }
        save()
    }

    suspend fun setDevMode(enabled: Boolean) {
        if (developerMode == enabled) return
        prefs.edit().putBoolean(KEY_DEV, enabled).apply()
        developerMode = enabled
        reloadPlugins()
    }

    fun setMirror(id: String?) {
        val norm = id?.takeIf { it.isNotEmpty() }
        preferredMirror = norm
        updates.preferredMirror = norm
        val e = prefs.edit()
        if (norm == null) e.remove(KEY_MIRROR) else e.putString(KEY_MIRROR, norm)
        e.apply()
        version++
    }

    fun haptic(view: View, strong: Boolean = false) {
        if (!haptics) return
        view.performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK)
    }

    // Group management
    fun addGroup(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > 16 || trimmed in listOf(ALL, FOLDERS, UNGROUPED)) return false
        if (groups.any { it.equals(trimmed, ignoreCase = true) }) return false
        groups.add(trimmed)
        save()
        return true
    }

    fun renameGroup(oldName: String, newName: String): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.length > 16 || trimmed in listOf(ALL, FOLDERS, UNGROUPED)) return false
        if (groups.any { it != oldName && it.equals(trimmed, ignoreCase = true) }) return false
        val idx = groups.indexOf(oldName)
        if (idx < 0) return false
        groups[idx] = trimmed
        for (i in containers.indices) {
            if (containers[i].group == oldName) containers[i] = containers[i].copy(group = trimmed)
        }
        if (currentGroup == oldName) currentGroup = trimmed
        save()
        return true
    }

    fun deleteGroup(name: String) {
        groups.remove(name)
        for (i in containers.indices) {
            if (containers[i].group == name) containers[i] = containers[i].copy(group = null)
        }
        if (currentGroup == name) currentGroup = null
        save()
    }

    private fun pruneEmptyGroups(candidates: Set<String>) {
        if (candidates.isEmpty()) return
        for (grp in candidates) {
            if (grp in groups && containers.none { it.group == grp }) {
                groups.remove(grp)
                if (currentGroup == grp) currentGroup = null
            }
        }
    }

    fun moveContainersToGroup(ids: Set<String>, group: String?) {
        val target = group?.takeIf { it != UNGROUPED && it in groups }
        val touched = mutableSetOf<String>()
        for (i in containers.indices) {
            if (containers[i].id in ids) {
                containers[i].group?.let { if (it != target) touched.add(it) }
                containers[i] = containers[i].copy(group = target)
            }
        }
        pruneEmptyGroups(touched)
        save()
    }

    fun reorderContainer(draggedId: String, targetId: String) {
        if (draggedId == targetId) return
        val fromIdx = containers.indexOfFirst { it.id == draggedId }
        val toIdx = containers.indexOfFirst { it.id == targetId }
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return
        val moved = containers.removeAt(fromIdx)
        containers.add(toIdx, moved)
        sort = ShelfSort.CUSTOM
        save()
    }

    fun createGroupWith(itemIds: Set<String>, preferredName: String = "新分组"): String {
        var name = preferredName.trim().ifEmpty { "新分组" }
        var n = 2
        while (name in listOf(ALL, FOLDERS, UNGROUPED) || groups.any { it.equals(name, ignoreCase = true) }) {
            name = "$preferredName $n"
            n++
        }
        val touched = mutableSetOf<String>()
        groups.add(name)
        for (i in containers.indices) {
            if (containers[i].id in itemIds) {
                containers[i].group?.let { touched.add(it) }
                containers[i] = containers[i].copy(group = name)
            }
        }
        pruneEmptyGroups(touched)
        save()
        return name
    }

    // Container management
    fun addContainer(game: Map<String, String>, coverPath: String? = null): OchaContainer {
        val id = game.getValue("id")
        val existingIdx = containers.indexOfFirst { it.id == id }
        val item = if (existingIdx >= 0) {
            val prev = containers[existingIdx]
            prev.copy(
                name = game["title"] ?: prev.name,
                entry = game["entry"] ?: prev.entry,
                recognition = OchaContainer.fromImport(game, accent.primary, coverPath).recognition,
                chosenCover = coverPath?.let { CoverArt.manual(it) } ?: prev.chosenCover,
            ).also { containers[existingIdx] = it }
        } else {
            val grp = currentGroup?.takeIf { it != UNGROUPED && it in groups }
            OchaContainer.fromImport(game, accent.primary, coverPath, globalPreset.create())
                .copy(group = grp)
                .also { containers.add(0, it) }
        }
        val matchedEngine = game["engine_id"]
        if (!matchedEngine.isNullOrEmpty() && available.any { it.id == matchedEngine && it.kind == PluginKind.ENGINES }) {
            setContainerEngine(item.id, matchedEngine)
        }
        save()
        return item
    }

    suspend fun fillCoverIfNeeded(item: OchaContainer) {
        if (!item.needsCover) return
        val fetched = covers.automatic(item, coverApi.endpoint(customCoverUrl)) ?: return
        val idx = containers.indexOfFirst { it.id == item.id }
        if (idx >= 0 && containers[idx].needsCover) {
            containers[idx] = containers[idx].copy(automaticCover = fetched)
            save()
        }
    }

    fun updateContainer(updated: OchaContainer) {
        val idx = containers.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            containers[idx] = updated
            save()
        }
    }

    fun markOpened(item: OchaContainer) {
        if (!item.profile.recordHistory) return
        val idx = containers.indexOfFirst { it.id == item.id }
        if (idx >= 0) {
            containers[idx] = containers[idx].copy(lastOpened = System.currentTimeMillis())
            save()
        }
    }

    suspend fun removeContainers(ids: Set<String>) = withContext(Dispatchers.IO) {
        for (id in ids) {
            runCatching { storage.gameDir(id).deleteRecursively() }
        }
        withContext(Dispatchers.Main) {
            val toDiscard = containers.filter { it.id in ids }
            val touched = toDiscard.mapNotNull { it.group }.toSet()
            toDiscard.forEach {
                covers.discard(it.chosenCover?.path)
                covers.discard(it.automaticCover?.path)
            }
            containers.removeAll { it.id in ids }
            pluginScopes.values.forEach { it.exceptions.removeAll(ids) }
            pruneEmptyGroups(touched)
            save()
        }
    }

    // Plugin scopes & configs
    fun pluginEnabled(pluginId: String, containerId: String): Boolean {
        val ps = pluginScopes[pluginId] ?: return false
        return ps.includes(containerId)
    }

    fun enabledCount(pluginId: String): Int =
        containers.count { pluginEnabled(pluginId, it.id) }

    fun enabledPluginsFor(containerId: String): List<String> =
        available.filter { pluginEnabled(it.id, containerId) }.map { it.id }

    fun engineFor(containerId: String): OchaPlugin? =
        available.firstOrNull { it.kind == PluginKind.ENGINES && pluginEnabled(it.id, containerId) }

    fun setPluginEnabled(pluginId: String, containerId: String, enabled: Boolean) {
        val plugin = available.firstOrNull { it.id == pluginId }
        if (enabled && plugin?.kind == PluginKind.ENGINES) {
            for (other in available) {
                if (other.kind == PluginKind.ENGINES && other.id != pluginId) {
                    pluginScopes[other.id]?.set(containerId, false)
                }
            }
        }
        val ps = pluginScopes.getOrPut(pluginId) { PluginScope(mutableSetOf(), includeNew = false) }
        ps.set(containerId, enabled)
        save()
    }

    fun setContainerEngine(containerId: String, engineId: String?) {
        for (p in available) {
            if (p.kind == PluginKind.ENGINES) {
                val ps = pluginScopes.getOrPut(p.id) { PluginScope(mutableSetOf(), includeNew = false) }
                ps.set(containerId, p.id == engineId)
            }
        }
        save()
    }

    suspend fun uninstallPlugin(id: String) = withContext(Dispatchers.IO) {
        storage.removePlugin(id)
        withContext(Dispatchers.Main) {
            available = available.filterNot { it.id == id }
            pluginScopes.remove(id)
            save()
        }
    }

    suspend fun moveEngine(id: String, delta: Int) = withContext(Dispatchers.IO) {
        val next = storage.moveEngine(id, delta)
        withContext(Dispatchers.Main) {
            available = next
            version++
        }
    }

    fun globalPluginConfig(pluginId: String): Map<Int, Int> =
        globalPluginConfig[pluginId]?.toMap() ?: emptyMap()

    fun setGlobalPluginConfig(pluginId: String, id: Int, value: Int) {
        globalPluginConfig.getOrPut(pluginId) { mutableMapOf() }[id] = value
        save()
    }

    fun clearGlobalPluginConfig(pluginId: String) {
        if (globalPluginConfig.remove(pluginId) != null) save()
    }

    fun containerPluginConfig(item: OchaContainer, pluginId: String): Map<Int, Int> =
        item.profile.pluginConfig[pluginId]?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }?.toMap() ?: emptyMap()

    fun setContainerPluginConfig(item: OchaContainer, pluginId: String, id: Int, value: Int) {
        val idx = containers.indexOfFirst { it.id == item.id }
        if (idx < 0) return
        val cur = containers[idx]
        val nextPluginCfg = cur.profile.pluginConfig.toMutableMap()
        val inner = (nextPluginCfg[pluginId] ?: emptyMap()).toMutableMap()
        inner[id.toString()] = value
        nextPluginCfg[pluginId] = inner
        containers[idx] = cur.copy(profile = cur.profile.copy(pluginConfig = nextPluginCfg))
        save()
    }

    fun clearContainerPluginConfig(item: OchaContainer, pluginId: String) {
        val idx = containers.indexOfFirst { it.id == item.id }
        if (idx < 0) return
        val cur = containers[idx]
        val nextPluginCfg = cur.profile.pluginConfig.toMutableMap()
        if (nextPluginCfg.remove(pluginId) != null) {
            containers[idx] = cur.copy(profile = cur.profile.copy(pluginConfig = nextPluginCfg))
            save()
        }
    }

    fun sortedContainers(filterGroup: String? = currentGroup, query: String = ""): List<OchaContainer> {
        val q = query.trim().lowercase()
        val filtered = containers.filter { item ->
            if (q.isNotEmpty()) {
                item.name.lowercase().contains(q) || item.recognition["engine"].orEmpty().lowercase().contains(q)
            } else {
                when (filterGroup) {
                    null -> true
                    UNGROUPED -> item.group == null
                    else -> item.group == filterGroup
                }
            }
        }
        return when (sort) {
            ShelfSort.RECENT -> filtered.sortedWith(compareByDescending<OchaContainer> { it.lastOpened }.thenBy { it.name })
            ShelfSort.ADDED -> filtered
            ShelfSort.NAME -> filtered.sortedBy { it.name.lowercase() }
            ShelfSort.CUSTOM -> filtered
        }
    }
}
