package com.github.tvbox.osc.mobile.ext.music.lx

import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.resolver.LxUrlFetcher
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 多音源 LX 运行时生命周期管理：每个 LX 音源（内置 3 个 LX 脚本 + 每个导入脚本）各自持有独立的
 * QuickJS 运行时，按需初始化、按音源分别开关；脚本内容变化时自动重建对应运行时。
 */
internal class LxRuntimeManager(private val settings: MusicSettings) {
    private data class Entry(val runtime: LxRuntime, val signature: String)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val errors = ConcurrentHashMap<String, String>()
    private val sourceLocks = ConcurrentHashMap<String, Any>()

    /** 动态查表入口：内置 LX 与导入脚本各自返回一个取链器，非 LX 音源（如松间听雨）返回 null。 */
    fun fetcherLookup(): (String) -> LxUrlFetcher? = { sourceId ->
        if (isLxSourceId(sourceId)) fetcherFor(sourceId) else null
    }

    fun fetcherFor(sourceId: String): LxUrlFetcher = LxUrlFetcher { platform, song, quality ->
        fetch(sourceId, platform, song, quality)
    }

    fun isLxSourceId(sourceId: String): Boolean =
        sourceId in BuiltinUrlSources.builtinLxIds ||
            settings.importedScripts().any { it.id == sourceId }

    /** 返回指定音源当前可用的运行时；未启用、无脚本或初始化失败时返回 null。 */
    fun runtimeFor(sourceId: String): LxRuntime? {
        if (!settings.isSourceEnabled(sourceId)) return null
        val code = scriptFor(sourceId) ?: return null
        val sig = code.length.toString() + ":" + code.hashCode()
        entries[sourceId]?.let { existing ->
            if (existing.signature == sig && !existing.runtime.isClosed) return existing.runtime
        }
        val sourceLock = sourceLocks.computeIfAbsent(sourceId) { Any() }
        synchronized(sourceLock) {
            entries[sourceId]?.let { existing ->
                if (existing.signature == sig && !existing.runtime.isClosed) return existing.runtime
            }
            val meta = LxScript.parseMeta(code)
            val created = LxRuntime(code, meta)
            if (!created.initialize()) {
                errors[sourceId] = created.lastError ?: "初始化失败"
                created.close()
                return null
            }
            val existing = entries[sourceId]
            if (existing != null && existing.signature == sig && !existing.runtime.isClosed) {
                created.close()
                return existing.runtime
            }
            existing?.runtime?.close()
            entries[sourceId] = Entry(created, sig)
            errors.remove(sourceId)
            return created
        }
    }

    /** 预热已启用的 LX 运行时，避免首次点播时才初始化脚本造成等待。 */
    fun prewarm() {
        val ids = ArrayList<String>()
        BuiltinUrlSources.builtinLxIds.forEach { if (settings.isSourceEnabled(it)) ids.add(it) }
        settings.importedScripts().forEach { script ->
            if (settings.isSourceEnabled(script.id)) ids.add(script.id)
        }
        ids.forEach { id -> runCatching { runtimeFor(id) } }
    }

    fun statusText(sourceId: String): String {
        if (!settings.isSourceEnabled(sourceId)) return "未启用"
        if (scriptFor(sourceId) == null) return "未导入脚本"
        entries[sourceId]?.let { entry -> if (!entry.runtime.isClosed) return "运行中" }
        errors[sourceId]?.let { return "初始化失败：$it" }
        return "已启用 · 首次取链时加载"
    }

    fun scriptDisplayName(sourceId: String): String {
        val code = scriptFor(sourceId)?.takeIf { it.isNotBlank() } ?: return ""
        return LxScript.parseMeta(code).displayName()
    }

    fun lastError(): String? =
        errors.entries.joinToString("；") { "${it.key}：${it.value}" }.takeIf { it.isNotBlank() }

    /** 读取所有已创建运行时的最近日志，不触发运行时初始化。 */
    fun logsSnapshot(limit: Int = 8): List<String> {
        val lines = ArrayList<String>()
        entries.values.forEach { entry -> lines.addAll(entry.runtime.logs()) }
        return lines.takeLast(limit).reversed()
    }

    fun close(sourceId: String) {
        entries.remove(sourceId)?.runtime?.close()
        errors.remove(sourceId)
    }

    fun closeAll() {
        entries.values.forEach { it.runtime.close() }
        entries.clear()
        errors.clear()
    }

    fun close() = closeAll()

    /** 指定音源当前使用的脚本源码；内置源解码内置脚本，导入源读取导入列表；不存在时返回 null。 */
    fun scriptFor(sourceId: String): String? {
        if (sourceId in BuiltinUrlSources.builtinLxIds) {
            return runCatching { LxScript.decodeBuiltin(sourceId) }.getOrNull()
        }
        if (ImportedLxScripts.isImportedId(sourceId)) {
            return settings.importedScripts().firstOrNull { it.id == sourceId }?.code?.trim()?.takeIf { it.isNotEmpty() }
        }
        return null
    }

    private suspend fun fetch(sourceId: String, platform: Platform, song: Song, quality: String): String? {
        if (!settings.isSourceEnabled(sourceId)) return null
        val rt = withContext(Dispatchers.IO) { runtimeFor(sourceId) } ?: return null
        return rt.musicUrl(platform.lxCode, song, quality)
    }
}
