package dev.ocha.core

import android.content.Context
import android.content.SharedPreferences
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ocha.NativeBridge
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
        private const val KEY_MIRROR = "ocha.mirror"
        private const val KEY_BUILTIN = "ocha.builtin.installed"
        private const val KEY_BUILTIN_DIGEST = "ocha.builtin.digest"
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
    val storage = Storage(
        context = context,
        baseDir = baseDir,
        channelProvider = { updates.channel },
        revokedProvider = { updates.revoked },
    )
    val covers = CoverFiles(context, storage)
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
    var preferredMirror by mutableStateOf<String?>(null)
        private set
    var coverApi by mutableStateOf(CoverApi.PORTRAIT)
        private set
    var customCoverUrl by mutableStateOf("")
        private set
    var touchLayout by mutableStateOf(PresetLayout())
        private set
    var backgroundPath by mutableStateOf<String?>(null)
        private set
    var backgroundType by mutableStateOf<OchaBackgroundType?>(null)
        private set
    var backgroundOpacity by mutableFloatStateOf(0.72f)
        private set
    var backgroundBlur by mutableFloatStateOf(10f)
        private set

    var version by mutableIntStateOf(0)
        private set
    var pluginRevision by mutableIntStateOf(0)
        private set

    private var pendingSave = false
    private val pluginScopes = mutableMapOf<String, PluginScope>()
    private val globalPluginConfig = mutableMapOf<String, MutableMap<Int, Int>>()
    private val pluginSchemas = mutableMapOf<String, List<NativeBridge.PluginControl>>()

    init {
        migrateLegacyPrefsIfNeeded()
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
        if (prefs.contains(KEY_UI) || prefs.contains(KEY_BUILTIN)) return
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        if (legacy.all.isEmpty()) return
        val edit = prefs.edit()
        legacy.getString("flutter.$KEY_UI", null)?.let { edit.putString(KEY_UI, it) }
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
        accent = OchaAccentPreset.fromName(state.optString("accent", ""))
        coverApi = CoverApi.fromName(state.optString("coverApi", ""))
        customCoverUrl = state.optString("customCoverUrl", "")
        state.optString("backgroundPath", "").takeIf { it.isNotEmpty() }?.let { p ->
            backgroundPath = p
            backgroundType = OchaBackgroundType.fromName(state.optString("backgroundType", ""))
        }
        val bgOp = state.optDouble("backgroundOpacity", Double.NaN)
        if (bgOp.isFinite()) backgroundOpacity = bgOp.toFloat().coerceIn(0.1f, 1f)
        val bgBlur = state.optDouble("backgroundBlur", Double.NaN)
        if (bgBlur.isFinite()) backgroundBlur = bgBlur.toFloat().coerceIn(0f, 40f)
        val preset = TouchPreset.fromName(state.optString("preset", ""))
        touchLayout = PresetLayout.fromJson(preset, state.optJSONObject("positions"))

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

        state.optJSONObject("pluginSchemas")?.let { schemas ->
            val pKeys = schemas.keys()
            while (pKeys.hasNext()) {
                val p = pKeys.next()
                if (!validPluginId(p)) continue
                val arr = schemas.optJSONArray(p) ?: continue
                val list = mutableListOf<NativeBridge.PluginControl>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optInt("id", 0)
                    val kindName = obj.optString("kind", "")
                    val kind = NativeBridge.ControlKind.entries.firstOrNull { it.name == kindName }
                    val label = obj.optString("label", "")
                    if (id <= 0 || kind == null || kind == NativeBridge.ControlKind.BUTTON || label.isEmpty()) continue
                    val opts = mutableListOf<String>()
                    obj.optJSONArray("options")?.let { oa ->
                        for (j in 0 until oa.length()) opts.add(oa.optString(j, ""))
                    }
                    list.add(
                        NativeBridge.PluginControl(
                            plugin = p,
                            id = id,
                            kind = kind,
                            label = label,
                            value = obj.optInt("value", 0),
                            min = obj.optInt("min", 0),
                            max = obj.optInt("max", 1),
                            step = obj.optInt("step", 1).coerceAtLeast(1),
                            options = opts,
                        ),
                    )
                }
                if (list.isNotEmpty()) pluginSchemas[p] = list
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

    private fun save(bumpVersion: Boolean = true) {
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

            if (pluginSchemas.isNotEmpty()) {
                val sObj = JSONObject()
                for ((p, controls) in pluginSchemas) {
                    if (controls.isEmpty()) continue
                    sObj.put(
                        p,
                        JSONArray().apply {
                            for (c in controls) {
                                put(
                                    JSONObject().apply {
                                        put("id", c.id)
                                        put("kind", c.kind.name)
                                        put("label", c.label)
                                        put("value", c.value)
                                        put("min", c.min)
                                        put("max", c.max)
                                        put("step", c.step)
                                        if (c.options.isNotEmpty()) put("options", JSONArray(c.options))
                                    },
                                )
                            }
                        },
                    )
                }
                if (sObj.length() > 0) put("pluginSchemas", sObj)
            }

            put("sort", sort.prefName)
            put("list", listMode)
            put("accent", accent.prefName)
            put("coverApi", coverApi.prefName)
            put("customCoverUrl", customCoverUrl)
            if (backgroundPath != null) {
                put("backgroundPath", backgroundPath)
                put("backgroundType", (backgroundType ?: OchaBackgroundType.IMAGE).prefName)
            }
            put("backgroundOpacity", backgroundOpacity.toDouble())
            put("backgroundBlur", backgroundBlur.toDouble())
            touchLayout.writeTo(this)
        }
        pendingSave = false
        prefs.edit().putString(KEY_UI, state.toString()).apply()
        if (bumpVersion) version++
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
        val hasPlugins = File(storage.pluginsDir, "active.txt").isFile
        val digest = try {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            context.assets.open("builtin_plugins.zip").use { input ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: java.io.FileNotFoundException) {
            android.util.Log.w("Ocha", "builtin_plugins.zip not found in assets")
            return@withContext 0
        }
        val prevDigest = prefs.getString(KEY_BUILTIN_DIGEST, null)
        if (hasPlugins && prevDigest == digest) return@withContext 0
        val temp = File(context.cacheDir, "builtin_plugins.zip")
        try {
            context.assets.open("builtin_plugins.zip").use { input ->
                FileOutputStream(temp).use { out -> input.copyTo(out, 256 * 1024) }
            }
            val count = storage.installBuiltinBundle(temp, upgradeExisting = true) { id, err ->
                android.util.Log.w("Ocha", "Builtin plugin $id skipped: ${err.message}")
            }
            android.util.Log.i("Ocha", "installed/updated $count builtin plugins (digest=${digest.take(12)})")
            prefs.edit()
                .putBoolean(KEY_BUILTIN, true)
                .putString(KEY_BUILTIN_DIGEST, digest)
                .apply()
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
    fun setGlobalBgOpacity(value: Float, persist: Boolean = true) {
        backgroundOpacity = value.coerceIn(0.1f, 1f)
        if (persist) save() else pendingSave = true
    }
    fun setGlobalBgBlur(value: Float, persist: Boolean = true) {
        backgroundBlur = value.coerceIn(0f, 40f)
        if (persist) save() else pendingSave = true
    }
    fun flushPendingSave() {
        if (pendingSave) save(bumpVersion = false)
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
            OchaContainer.fromImport(game, accent.primary, coverPath)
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
        @Suppress("UNUSED_EXPRESSION")
        pluginRevision
        val ps = pluginScopes[pluginId] ?: return false
        return ps.includes(containerId)
    }

    fun enabledCount(pluginId: String): Int {
        @Suppress("UNUSED_EXPRESSION")
        pluginRevision
        return containers.count { pluginEnabled(pluginId, it.id) }
    }

    fun enabledPluginsFor(containerId: String): List<String> {
        @Suppress("UNUSED_EXPRESSION")
        pluginRevision
        return available.filter { pluginEnabled(it.id, containerId) }.map { it.id }
    }

    fun engineFor(containerId: String): OchaPlugin? {
        @Suppress("UNUSED_EXPRESSION")
        pluginRevision
        return available.firstOrNull { it.kind == PluginKind.ENGINES && pluginEnabled(it.id, containerId) }
    }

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
        pluginRevision++
        save()
    }

    fun setContainerEngine(containerId: String, engineId: String?) {
        for (p in available) {
            if (p.kind == PluginKind.ENGINES) {
                val ps = pluginScopes.getOrPut(p.id) { PluginScope(mutableSetOf(), includeNew = false) }
                ps.set(containerId, p.id == engineId)
            }
        }
        pluginRevision++
        save()
    }

    suspend fun uninstallPlugin(id: String) = withContext(Dispatchers.IO) {
        storage.removePlugin(id)
        withContext(Dispatchers.Main) {
            available = available.filterNot { it.id == id }
            pluginScopes.remove(id)
            globalPluginConfig.remove(id)
            pluginSchemas.remove(id)
            pluginRevision++
            save()
        }
    }

    fun pluginSchema(pluginId: String): List<NativeBridge.PluginControl> {
        @Suppress("UNUSED_EXPRESSION")
        pluginRevision
        val declared = available.firstOrNull { it.id == pluginId }?.declaredControls.orEmpty()
        val runtime = pluginSchemas[pluginId].orEmpty()
        if (declared.isEmpty()) return runtime
        if (runtime.isEmpty()) return declared
        val merged = LinkedHashMap<Int, NativeBridge.PluginControl>()
        for (c in declared) merged[c.id] = c
        for (c in runtime) {
            val prev = merged[c.id]
            merged[c.id] = if (prev != null) c.copy(slot = prev.slot) else c
        }
        return merged.values.toList()
    }

    fun recordPluginSchema(pluginId: String, items: List<NativeBridge.PluginControl>) {
        if (!validPluginId(pluginId)) return
        val incoming = items.filter { it.kind != NativeBridge.ControlKind.BUTTON && it.id > 0 && it.label.isNotEmpty() }
        if (incoming.isEmpty()) return
        val existing = pluginSchemas[pluginId].orEmpty()
        val merged = LinkedHashMap<Int, NativeBridge.PluginControl>()
        for (c in existing) merged[c.id] = c
        for (c in incoming) {
            val prev = merged[c.id]
            merged[c.id] = if (prev != null) {
                c.copy(plugin = pluginId, value = prev.value)
            } else {
                c.copy(plugin = pluginId)
            }
        }
        val next = merged.values.toList()
        val same = existing.size == next.size && existing.zip(next).all { (a, b) ->
            a.id == b.id && a.kind == b.kind && a.label == b.label &&
                a.min == b.min && a.max == b.max && a.step == b.step && a.options == b.options
        }
        if (same) return
        pluginSchemas[pluginId] = next
        pluginRevision++
        save(bumpVersion = false)
    }

    fun globalPluginConfig(pluginId: String): Map<Int, Int> {
        @Suppress("UNUSED_EXPRESSION")
        pluginRevision
        return globalPluginConfig[pluginId]?.toMap() ?: emptyMap()
    }

    fun setGlobalPluginConfig(pluginId: String, id: Int, value: Int) {
        if (!validPluginId(pluginId) || id <= 0) return
        val map = globalPluginConfig.getOrPut(pluginId) { mutableMapOf() }
        if (map[id] == value) return
        map[id] = value
        pluginRevision++
        save(bumpVersion = false)
    }

    fun setGlobalPluginConfigBatch(pluginIds: Collection<String>, id: Int, value: Int) {
        if (id <= 0 || pluginIds.isEmpty()) return
        var changed = false
        for (pid in pluginIds) {
            if (!validPluginId(pid)) continue
            val map = globalPluginConfig.getOrPut(pid) { mutableMapOf() }
            if (map[id] != value) {
                map[id] = value
                changed = true
            }
        }
        if (changed) {
            pluginRevision++
            save(bumpVersion = false)
        }
    }

    fun clearGlobalPluginConfig(pluginId: String) {
        if (globalPluginConfig.remove(pluginId) != null) {
            pluginRevision++
            save()
        }
    }

    fun updateContainerProfile(containerId: String, transform: (ContainerProfile) -> ContainerProfile) {
        val idx = containers.indexOfFirst { it.id == containerId }
        if (idx < 0) return
        val cur = containers[idx]
        val next = transform(cur.profile)
        if (next == cur.profile) return
        containers[idx] = cur.copy(profile = next)
        save()
    }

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
