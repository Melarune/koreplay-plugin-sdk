package com.github.tvbox.osc.mobile.ext.music.store

import android.content.Context
import com.github.tvbox.osc.mobile.ext.music.lx.ImportedLxScript
import com.github.tvbox.osc.mobile.ext.music.lx.ImportedLxScripts
import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.UrlSourceDef
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** 取链所需的配置快照，由设置页写入，可单独在单测中构造。 */
internal data class ResolverConfig(
    val hywApi: String = MusicSettings.DEFAULT_HYW_API,
    val hywKey: String = MusicSettings.DEFAULT_HYW_KEY,
    val vkeysApi: String = MusicSettings.DEFAULT_VKEYS_API,
    val cyapiApi: String = MusicSettings.DEFAULT_CYAPI_API,
    val kwMobiApi: String = MusicSettings.DEFAULT_KW_MOBI_API,
    val wyOfficial: Boolean = true,
    /** 是否启用内置直连兜底（HYW / vkeys / 收集聚合 / 酷我官方 / 网易官方 / 咪咕官方）；默认关闭。 */
    val directEnabled: Boolean = false,
    /** 当前启用的音源 id 集合（内置 7 源 + 导入脚本），默认全部内置音源启用。 */
    val enabledSources: Set<String> = BuiltinUrlSources.defaultEnabledIds,
    /** 参与取链的音源定义列表（内置 7 源 + 每个导入脚本各一条）。 */
    val sources: List<UrlSourceDef> = BuiltinUrlSources.builtin,
)

/** 用户在音源管理中编辑的名称与支持平台覆盖（按音源 id 保存）。 */
internal data class SourceOverride(
    val name: String? = null,
    val platforms: List<Platform>? = null,
)

/** 音乐插件设置（SharedPreferences）。键名带前缀避免与宿主设置冲突。 */
internal class MusicSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val importedLock = Any()

    var quality: Quality
        get() = Quality.of(prefs.getString(KEY_QUALITY, null))
        set(value) = prefs.edit().putString(KEY_QUALITY, value.key).apply()

    var defaultPlatform: Platform
        get() = Platform.of(prefs.getString(KEY_PLATFORM, null))
        set(value) = prefs.edit().putString(KEY_PLATFORM, value.key).apply()

    /** 后台播放时是否展示媒体会话与常驻通知（锁屏/通知栏控制依赖它）。 */
    var mediaSessionEnabled: Boolean
        get() = prefs.getBoolean(KEY_MEDIA_SESSION, true)
        set(value) = prefs.edit().putBoolean(KEY_MEDIA_SESSION, value).apply()

    var hywApi: String
        get() = prefs.getString(KEY_HYW_API, DEFAULT_HYW_API).orEmpty().ifBlank { DEFAULT_HYW_API }
        set(value) = prefs.edit().putString(KEY_HYW_API, value.trim()).apply()

    var hywKey: String
        get() = prefs.getString(KEY_HYW_KEY, DEFAULT_HYW_KEY).orEmpty()
        set(value) = prefs.edit().putString(KEY_HYW_KEY, value.trim()).apply()

    var vkeysApi: String
        get() = prefs.getString(KEY_VKEYS_API, DEFAULT_VKEYS_API).orEmpty().ifBlank { DEFAULT_VKEYS_API }
        set(value) = prefs.edit().putString(KEY_VKEYS_API, value.trim()).apply()

    var cyapiApi: String
        get() = prefs.getString(KEY_CYAPI_API, DEFAULT_CYAPI_API).orEmpty().ifBlank { DEFAULT_CYAPI_API }
        set(value) = prefs.edit().putString(KEY_CYAPI_API, value.trim()).apply()

    var kwMobiApi: String
        get() = prefs.getString(KEY_KW_MOBI_API, DEFAULT_KW_MOBI_API).orEmpty().ifBlank { DEFAULT_KW_MOBI_API }
        set(value) = prefs.edit().putString(KEY_KW_MOBI_API, value.trim()).apply()

    var wyOfficial: Boolean
        get() = prefs.getBoolean(KEY_WY_OFFICIAL, true)
        set(value) = prefs.edit().putBoolean(KEY_WY_OFFICIAL, value).apply()

    /** 是否启用内置直连兜底接口；默认关闭，关闭后只用音源管理里启用的音源（LX/API）取链。 */
    var directEnabled: Boolean
        get() = prefs.getBoolean(KEY_DIRECT_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_DIRECT_ENABLED, value).apply()

    /** 导入的自定义 LX 脚本列表；支持导入多个，每个脚本独立成为一个音源。 */
    fun importedScripts(): List<ImportedLxScript> = synchronized(importedLock) {
        val raw = prefs.getString(KEY_LX_IMPORTED_SCRIPTS, null)
        if (raw != null) return ImportedLxScripts.decode(raw)
        // 从旧版单脚本键迁移：把原来的一份自定义脚本转成导入列表中的第一条
        val legacy = prefs.getString(KEY_LX_CUSTOM_SCRIPT, "").orEmpty().trim()
        if (legacy.isBlank()) return emptyList()
        val (_, item) = ImportedLxScripts.upsert(emptyList(), legacy, "旧版自定义脚本")
        prefs.edit()
            .putString(KEY_LX_IMPORTED_SCRIPTS, ImportedLxScripts.encode(listOf(item)))
            .remove(KEY_LX_CUSTOM_SCRIPT)
            .apply()
        listOf(item)
    }

    /** 新增或更新一个导入脚本；同内容脚本视为更新。返回写入后的条目。 */
    fun upsertImportedScript(code: String, origin: String, fallbackName: String = ""): ImportedLxScript =
        synchronized(importedLock) {
            val (next, item) = ImportedLxScripts.upsert(importedScripts(), code, origin, fallbackName)
            prefs.edit().putString(KEY_LX_IMPORTED_SCRIPTS, ImportedLxScripts.encode(next)).apply()
            item
        }

    /** 替换指定导入音源的脚本内容，保留其开关状态与平台选择。 */
    fun replaceImportedScript(oldId: String, code: String, origin: String, fallbackName: String = ""): ImportedLxScript? =
        synchronized(importedLock) {
            val current = importedScripts()
            val (upserted, item) = ImportedLxScripts.upsert(current, code, origin, fallbackName)
            val enabled = isSourceEnabled(oldId)
            val platforms = sourceOverride(oldId)?.platforms
            val next = if (item.id != oldId) upserted.filterNot { it.id == oldId } else upserted
            prefs.edit()
                .putString(KEY_LX_IMPORTED_SCRIPTS, ImportedLxScripts.encode(next))
                .remove(KEY_SOURCE_PREFIX + oldId)
                .apply()
            setSourceEnabled(item.id, enabled)
            if (platforms != null) setSourceOverride(item.id, null, platforms)
            item
        }

    /** 移除一个导入脚本，同时清理其开关记录。 */
    fun removeImportedScript(id: String): Boolean = synchronized(importedLock) {
        val current = importedScripts()
        val next = ImportedLxScripts.remove(current, id)
        if (next.size == current.size) return false
        prefs.edit()
            .putString(KEY_LX_IMPORTED_SCRIPTS, ImportedLxScripts.encode(next))
            .remove(KEY_SOURCE_PREFIX + id)
            .apply()
        true
    }

    /** 单个音源是否启用，未设置时默认启用（默认 4 个内置音源与导入脚本全部开启）。 */
    fun isSourceEnabled(sourceId: String): Boolean =
        prefs.getBoolean(KEY_SOURCE_PREFIX + sourceId, true)

    fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOURCE_PREFIX + sourceId, enabled).apply()
    }

    fun enabledSourceIds(): Set<String> {
        val ids = LinkedHashSet<String>()
        BuiltinUrlSources.builtinIds.forEach { if (isSourceEnabled(it)) ids.add(it) }
        importedScripts().forEach { script ->
            if (isSourceEnabled(script.id)) ids.add(script.id)
        }
        return ids
    }

    fun sourceOverride(sourceId: String): SourceOverride? {
        val raw = prefs.getString(KEY_SOURCE_OVERRIDES, null) ?: return null
        val obj = runCatching { JsonParser().parse(raw) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val entry = obj.get(sourceId)?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val name = entry.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
        val platforms = entry.get("platforms")?.takeIf { it.isJsonArray }?.asJsonArray
            ?.mapNotNull { element -> element.takeIf { it.isJsonPrimitive }?.asString?.let { Platform.of(it) } }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
        return if (name == null && platforms == null) null else SourceOverride(name, platforms)
    }

    fun setSourceOverride(sourceId: String, name: String?, platforms: List<Platform>?) {
        val raw = prefs.getString(KEY_SOURCE_OVERRIDES, null)
        val root = runCatching { JsonParser().parse(raw) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: JsonObject()
        val entry = JsonObject()
        if (!name.isNullOrBlank()) entry.addProperty("name", name.trim())
        if (!platforms.isNullOrEmpty()) {
            val array = com.google.gson.JsonArray()
            platforms.distinct().forEach { array.add(it.key) }
            entry.add("platforms", array)
        }
        root.add(sourceId, entry)
        prefs.edit().putString(KEY_SOURCE_OVERRIDES, root.toString()).apply()
    }

    /** 上移一个音源（按用户自定义顺序调整音源管理与竞速列表顺序）。 */
    fun moveSourceUp(sourceId: String): Boolean {
        val ids = orderedSourceDefs().map { it.id }.toMutableList()
        val index = ids.indexOf(sourceId)
        if (index <= 0) return false
        val previous = ids[index - 1]
        ids[index - 1] = sourceId
        ids[index] = previous
        prefs.edit().putString(KEY_SOURCE_ORDER, ids.joinToString(",")).apply()
        return true
    }

    /** 按用户顺序、名称与平台覆盖返回最终参与取链的音源定义。 */
    fun sourceDefs(): List<UrlSourceDef> = orderedSourceDefs().map { def ->
        val override = sourceOverride(def.id)
        if (override == null) def else def.copy(
            name = override.name ?: def.name,
            platforms = override.platforms ?: def.platforms,
        )
    }

    private fun orderedSourceDefs(): List<UrlSourceDef> {
        val base = BuiltinUrlSources.builtin + ImportedLxScripts.sourceDefs(importedScripts())
        val order = prefs.getString(KEY_SOURCE_ORDER, null)
            ?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        if (order.isEmpty()) return base
        val byId = base.associateBy { it.id }
        val out = ArrayList<UrlSourceDef>(base.size)
        order.forEach { id -> byId[id]?.let { out.add(it) } }
        base.forEach { if (it.id !in order) out.add(it) }
        return out
    }

    fun resolverConfig(): ResolverConfig = ResolverConfig(
        hywApi = hywApi,
        hywKey = hywKey,
        vkeysApi = vkeysApi,
        cyapiApi = cyapiApi,
        kwMobiApi = kwMobiApi,
        wyOfficial = wyOfficial,
        directEnabled = directEnabled,
        enabledSources = enabledSourceIds(),
        sources = sourceDefs(),
    )

    fun resetResolverDefaults() {
        prefs.edit()
            .remove(KEY_HYW_API).remove(KEY_HYW_KEY).remove(KEY_VKEYS_API)
            .remove(KEY_CYAPI_API).remove(KEY_KW_MOBI_API).remove(KEY_WY_OFFICIAL)
            .remove(KEY_DIRECT_ENABLED)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "jingplay_music"

        const val DEFAULT_HYW_API = "http://103.79.184.97/api/music/url"
        const val DEFAULT_HYW_KEY = "6C1F-53W0-GRKI-EVFG"
        const val DEFAULT_VKEYS_API = "https://api.vkeys.cn/music/tencent/song/link"
        const val DEFAULT_CYAPI_API =
            "https://cyapi.top/API/qq_music.php?apikey=1ffdf5733f5d538760e63d7e46ba17438d9f7b9dfc18c51be1109386fd74c3a1&type=json"
        const val DEFAULT_KW_MOBI_API =
            "http://nmobi.kuwo.cn/mobi.s?f=web&user=0&source=kwplayerhd_ar_6.6.6.6_tianbao_T1A_qirui.apk&type=convert_url_with_sign"

        private const val KEY_QUALITY = "music_quality"
        private const val KEY_PLATFORM = "music_default_platform"
        private const val KEY_LX_IMPORTED_SCRIPTS = "music_lx_imported_scripts"
        private const val KEY_LX_CUSTOM_SCRIPT = "music_lx_custom_script"
        private const val KEY_MEDIA_SESSION = "music_media_session"
        private const val KEY_HYW_API = "music_hyw_api"
        private const val KEY_HYW_KEY = "music_hyw_key"
        private const val KEY_VKEYS_API = "music_vkeys_api"
        private const val KEY_CYAPI_API = "music_cyapi_api"
        private const val KEY_KW_MOBI_API = "music_kw_mobi_api"
        private const val KEY_WY_OFFICIAL = "music_wy_official"
        private const val KEY_DIRECT_ENABLED = "music_direct_enabled"
        private const val KEY_SOURCE_PREFIX = "music_source_enabled_"
        private const val KEY_SOURCE_OVERRIDES = "music_source_overrides"
        private const val KEY_SOURCE_ORDER = "music_source_order"
    }
}
