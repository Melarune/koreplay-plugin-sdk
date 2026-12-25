package com.github.tvbox.osc.mobile.ext.music.lx

import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.resolver.LxUrlFetcher
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 多音源 LX 运行时生命周期管理：每个 LX 音源（内置 3 个 LX 脚本 + 自定义脚本）各自持有独立的 QuickJS 运行时，
 * 按需初始化、按音源分别开关；脚本内容变化时自动重建对应运行时。
 */
internal class LxRuntimeManager(private val settings: MusicSettings) {
    private data class Entry(val runtime: LxRuntime, val signature: String)

    private val lock = Any()
    private val entries = HashMap<String, Entry>()
    private val errors = HashMap<String, String>()

    /** 所有 LX 音源的取链入口，键为音源 id（changqing / yuxi / cx / custom）。 */
    fun fetchers(): Map<String, LxUrlFetcher> =
        LX_SOURCE_IDS.associateWith { sourceId -> fetcherFor(sourceId) }

    fun fetcherFor(sourceId: String): LxUrlFetcher = LxUrlFetcher { platform, song, quality ->
        fetch(sourceId, platform, song, quality)
    }

    /** 返回指定音源当前可用的运行时；未启用、无脚本或初始化失败时返回 null。 */
    fun runtimeFor(sourceId: String): LxRuntime? {
        if (!settings.isSourceEnabled(sourceId)) return null
        val code = scriptFor(sourceId) ?: return null
        val sig = code.length.toString() + ":" + code.hashCode()
        synchronized(lock) {
            entries[sourceId]?.let { existing ->
                if (existing.signature == sig && !existing.runtime.isClosed) return existing.runtime
            }
        }
        val meta = LxScript.parseMeta(code)
        val created = LxRuntime(code, meta)
        if (!created.initialize()) {
            synchronized(lock) {
                errors[sourceId] = created.lastError ?: "初始化失败"
            }
            created.close()
            return null
        }
        synchronized(lock) {
            val existing = entries[sourceId]
            if (existing != null && existing.signature == sig && !existing.runtime.isClosed) {
                created.close()
                return existing.runtime
            }
            existing?.runtime?.close()
            entries[sourceId] = Entry(created, sig)
            errors.remove(sourceId)
        }
        return created
    }

    fun statusText(sourceId: String): String {
        if (!settings.isSourceEnabled(sourceId)) return "未启用"
        if (scriptFor(sourceId) == null) return "未导入脚本"
        synchronized(lock) {
            val entry = entries[sourceId]
            if (entry != null && !entry.runtime.isClosed) return "运行中"
            errors[sourceId]?.let { return "初始化失败：$it" }
        }
        return "已启用 · 首次取链时加载"
    }

    fun scriptDisplayName(sourceId: String): String {
        val code = scriptFor(sourceId)?.takeIf { it.isNotBlank() } ?: return ""
        return LxScript.parseMeta(code).displayName()
    }

    fun lastError(): String? = synchronized(lock) {
        errors.entries.joinToString("；") { "${it.key}：${it.value}" }.takeIf { it.isNotBlank() }
    }

    /** 读取所有已创建运行时的最近日志，不触发运行时初始化。 */
    fun logsSnapshot(limit: Int = 8): List<String> = synchronized(lock) {
        val lines = ArrayList<String>()
        entries.values.forEach { entry -> lines.addAll(entry.runtime.logs()) }
        lines.takeLast(limit).reversed()
    }

    fun close(sourceId: String) {
        synchronized(lock) {
            entries.remove(sourceId)?.runtime?.close()
            errors.remove(sourceId)
        }
    }

    fun closeAll() {
        synchronized(lock) {
            entries.values.forEach { it.runtime.close() }
            entries.clear()
            errors.clear()
        }
    }

    fun close() = closeAll()

    /** 指定音源当前使用的脚本源码；未启用（自定义）或未导入时返回 null。 */
    fun scriptFor(sourceId: String): String? {
        if (sourceId == BuiltinUrlSources.CUSTOM) {
            return settings.lxCustomScript.trim().takeIf { it.isNotEmpty() }
        }
        return runCatching { LxScript.decodeBuiltin(sourceId) }.getOrNull()
    }

    private suspend fun fetch(sourceId: String, platform: Platform, song: Song, quality: String): String? {
        if (!settings.isSourceEnabled(sourceId)) return null
        val rt = withContext(Dispatchers.IO) { runtimeFor(sourceId) } ?: return null
        return rt.musicUrl(platform.lxCode, song, quality)
    }

    companion object {
        val LX_SOURCE_IDS: List<String> = listOf(
            BuiltinUrlSources.CHANGQING,
            BuiltinUrlSources.YUXI,
            BuiltinUrlSources.CX,
            BuiltinUrlSources.CUSTOM,
        )
    }
}
