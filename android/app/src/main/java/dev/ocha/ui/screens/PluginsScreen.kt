package dev.ocha.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ocha.core.OchaPlugin
import dev.ocha.core.OchaStore
import dev.ocha.core.PluginKind
import dev.ocha.core.searchPlugins
import dev.ocha.ui.OchaPickers
import dev.ocha.ui.components.EmptyStateView
import dev.ocha.ui.components.OchaGlyph
import dev.ocha.ui.kit.OchaBarIconButton
import dev.ocha.ui.kit.OchaChip
import dev.ocha.ui.kit.OchaIcon
import dev.ocha.ui.kit.OchaLargeTitleScaffold
import dev.ocha.ui.kit.OchaListDivider
import dev.ocha.ui.kit.OchaListRow
import dev.ocha.ui.kit.OchaListSection
import dev.ocha.ui.kit.OchaSearchBar
import dev.ocha.ui.kit.OchaSegmentedControl
import dev.ocha.ui.kit.OchaTheme
import dev.ocha.ui.kit.OchaToastState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class EngineCategory(val label: String) {
    ALL("全部"),
    ACTIVE("已启用"),
    VISUAL_NOVEL("视觉小说"),
    RPG("RPG / 策略"),
    GENERAL("通用引擎"),
    DEDICATED("专用适配"),
    OTHER("其他"),
}

internal fun classifyEngine(plugin: OchaPlugin): EngineCategory {
    val id = plugin.id.lowercase()
    val text = "${plugin.id} ${plugin.label} ${plugin.description}".lowercase()

    val dedicatedKeys = listOf(
        "pvz", "brotato", "balatro", "celeste", "undertale", "deltarune", "omori",
        "stardew", "terraria", "touhou", "osu", "vampire", "hades", "isaac",
        "植物大战僵尸", "土豆兄弟", "专用",
    )
    if (dedicatedKeys.any { it in id || it in text }) return EngineCategory.DEDICATED

    val rpgKeys = listOf(
        "rpg", "rmmv", "rmmz", "rmvx", "rmxp", "rm2k", "easyrpg", "wolf", "woditor",
        "srpg", "tactics", "maker", "战棋", "角色扮演", "像素rpg",
    )
    if (rpgKeys.any { it in id || it in text }) return EngineCategory.RPG

    val generalKeys = listOf(
        "unity", "godot", "love", "gamemaker", "gms", "construct", "html", "web",
        "flash", "ruffle", "pico", "tic80", "wasm", "sdl", "dos", "scumm",
        "nes", "snes", "gba", "nds", "psp", "psx", "ps1", "n64", "arcade", "mame",
        "chip8", "j2me", "java", "pygame", "mono", "haxe", "heaps", "defold",
        "cocos", "laya", "egret", "phaser", "pixi", "unreal", "raylib", "bevy",
        "clickteam", "gdevelop", "retro", "模拟器", "网页", "跨平台",
    )
    if (generalKeys.any { it in id || it in text }) return EngineCategory.GENERAL

    val vnKeys = listOf(
        "kiri", "krkr", "renpy", "webgal", "artemis", "bgi", "buriko", "cat", "cs2",
        "yuris", "yu-ris", "siglus", "reallive", "tyrano", "ons", "nscripter", "majiro",
        "qlie", "ethornell", "malie", "neko", "kag", "escude", "softpal", "cmvs",
        "advhd", "will", "rugp", "alice", "sys4", "system4", "entis", "lucifen",
        "yuka", "shiina", "circus", "nitro", "livemaker", "gal", "avg", "vn", "adv",
        "fvp", "silky", "ai6", "ai5", "elf", "emote", "cotopha", "nexas", "minori",
        "favorite", "propeller", "azsystem", "activesoft", "a98sys", "hgo", "qlie",
        "视觉小说", "文字冒险", "galgame", "立绘", "剧本", "脚本",
    )
    if (vnKeys.any { it in id || it in text }) return EngineCategory.VISUAL_NOVEL

    return EngineCategory.OTHER
}

@Composable
fun PluginsScreen(
    store: OchaStore,
    pickers: OchaPickers,
    toast: OchaToastState,
    onOpenPlugin: (OchaPlugin) -> Unit,
    onOpenWorkshop: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = OchaTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf(PluginKind.ENGINES) }
    var selectedCategory by remember { mutableStateOf(EngineCategory.ALL) }

    val allEngines = remember(store.available) { store.available.filter { it.kind == PluginKind.ENGINES } }
    val allFeatures = remember(store.available) { store.available.filter { it.kind == PluginKind.PLUGINS } }
    val total = store.available.size

    val activeEngineCount = allEngines.count { store.enabledCount(it.id) > 0 }
    val availableCategories = remember(allEngines, activeEngineCount) {
        buildList {
            add(EngineCategory.ALL)
            if (activeEngineCount > 0) add(EngineCategory.ACTIVE)
            val present = allEngines.mapTo(mutableSetOf()) { classifyEngine(it) }
            for (cat in listOf(
                EngineCategory.VISUAL_NOVEL,
                EngineCategory.RPG,
                EngineCategory.GENERAL,
                EngineCategory.DEDICATED,
                EngineCategory.OTHER,
            )) {
                if (cat in present) add(cat)
            }
        }
    }

    val effectiveCategory = if (selectedCategory in availableCategories) selectedCategory else EngineCategory.ALL

    val displayed = remember(store.available, selectedKind, effectiveCategory, query, store.version) {
        val base = if (selectedKind == PluginKind.ENGINES) {
            when (effectiveCategory) {
                EngineCategory.ALL -> allEngines
                EngineCategory.ACTIVE -> allEngines.filter { store.enabledCount(it.id) > 0 }
                else -> allEngines.filter { classifyEngine(it) == effectiveCategory }
            }
        } else {
            allFeatures
        }
        val searched = searchPlugins(base, query) { Triple(it.id, it.label, it.description) }
        // Sort enabled plugins first for instant reachability
        searched.sortedWith(
            compareByDescending<OchaPlugin> { store.enabledCount(it.id) > 0 }
                .thenBy { it.label.lowercase() },
        )
    }

    fun installFromPicker() {
        pickers.pickPlugin { uri ->
            scope.launch {
                var temp: java.io.File? = null
                try {
                    val (copied, _) = withContext(Dispatchers.IO) { store.storage.copyUriToTemp(uri) }
                    temp = copied
                    val id = withContext(Dispatchers.IO) {
                        store.storage.installPluginFile(copied.absolutePath, requireChannel = false, replaceExisting = true)
                    }
                    store.reloadPlugins()
                    toast.show("已导入 $id")
                } catch (e: Exception) {
                    toast.show(e.message ?: "安装插件失败")
                } finally {
                    temp?.parentFile?.takeIf { it.name.startsWith("ocha-picked-") }?.deleteRecursively()
                }
            }
        }
    }

    OchaLargeTitleScaffold(
        title = "插件",
        actions = {
            OchaBarIconButton(onClick = { installFromPicker() }) {
                OchaIcon("plus", tint = cs.onSurface, size = 21.dp, contentDescription = "安装插件")
            }
        },
        searchBar = if (total > 0) {
            {
                OchaSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = if (selectedKind == PluginKind.ENGINES) "搜索引擎" else "搜索功能插件",
                )
            }
        } else null,
        contentSpacing = 14.dp,
    ) {
        if (total == 0) {
            EmptyStateView(
                icon = "puzzle",
                title = "暂无已安装插件",
                actionLabel = "前往工坊",
                onAction = onOpenWorkshop,
            )
        } else {
            if (allFeatures.isNotEmpty()) {
                OchaSegmentedControl(
                    selectedIndex = if (selectedKind == PluginKind.ENGINES) 0 else 1,
                    onSelect = { idx ->
                        selectedKind = if (idx == 0) PluginKind.ENGINES else PluginKind.PLUGINS
                    },
                    items = listOf("引擎 ${allEngines.size}", "功能 ${allFeatures.size}"),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (selectedKind == PluginKind.ENGINES && availableCategories.size > 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (cat in availableCategories) {
                        OchaChip(
                            label = cat.label,
                            selected = effectiveCategory == cat,
                            onClick = { selectedCategory = cat },
                        )
                    }
                }
            }

            if (displayed.isEmpty()) {
                EmptyStateView(
                    icon = if (query.isNotBlank()) "search-x" else "blocks",
                    title = if (query.isNotBlank()) "无匹配插件" else "暂无插件",
                    actionLabel = if (query.isNotBlank()) "清除搜索" else "前往工坊",
                    onAction = { if (query.isNotBlank()) query = "" else onOpenWorkshop() },
                )
            } else {
                val sectionHeader = when {
                    query.isNotBlank() -> "搜索结果 · ${displayed.size}"
                    selectedKind == PluginKind.ENGINES && effectiveCategory != EngineCategory.ALL ->
                        "${effectiveCategory.label} · ${displayed.size}"
                    else -> null
                }
                OchaListSection(header = sectionHeader) {
                    displayed.forEachIndexed { idx, p ->
                        if (idx > 0) OchaListDivider(startIndent = 50.dp)
                        val count = store.enabledCount(p.id)
                        val sub = when {
                            count > 0 -> "已用于 $count 个容器"
                            p.description.isNotBlank() -> p.description
                            else -> null
                        }
                        OchaListRow(
                            title = p.label,
                            subtitle = sub,
                            value = "v${p.version}",
                            leading = {
                                OchaGlyph(
                                    icon = if (p.kind == PluginKind.ENGINES) "cpu" else "blocks",
                                    tint = when {
                                        count > 0 -> cs.primary
                                        p.kind == PluginKind.PLUGINS -> cs.green
                                        else -> cs.onSurfaceVariant
                                    },
                                )
                            },
                            chevron = true,
                            onClick = { onOpenPlugin(p) },
                        )
                    }
                }
            }
        }
    }
}
