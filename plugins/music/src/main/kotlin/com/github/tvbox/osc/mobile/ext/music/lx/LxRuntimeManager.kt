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
 * 多音源 LX 运行时生命周期管理：每个 LX 音源（内置 6 个 LX 脚本 + 每个导入脚本）各自持有独立的
 * QuickJS 运行时，按需初始化、按音源分别开关；脚本内容变化时自动重建对应运行时。
 */
internal class LxRuntimeManager(private val settings: MusicSettings) {
    private data class Entry(val runtime: LxRuntime, val signature: String)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val errors = ConcurrentHashMap<String, String>()
    private val failedLogs = ConcurrentHashMap<String, List<String>>()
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
                failedLogs[sourceId] = created.logs()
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
            failedLogs.remove(sourceId)
            return created
        }
    }

    /** 并行预热已启用的 LX 运行时；各脚本求值已改为非阻塞，慢网络不会再拖垮初始化。 */
    fun prewarm() {
        val ids = ArrayList<String>()
        BuiltinUrlSources.builtinLxIds.forEach { if (settings.isSourceEnabled(it)) ids.add(it) }
        settings.importedScripts().forEach { script ->
            if (settings.isSourceEnabled(script.id)) ids.add(script.id)
        }
        if (ids.isEmpty()) return
        val threads = ids.map { id ->
            Thread({ runCatching { runtimeFor(id) } }, "jingplay-lx-warm").apply {
                isDaemon = true
                start()
            }
        }
        val deadline = System.currentTimeMillis() + 8_000L
        threads.forEach { thread ->
            val left = deadline - System.currentTimeMillis()
            if (left > 0) runCatching { thread.join(left) }
        }
    }

    fun statusText(sourceId: String): String {
        if (!settings.isSourceEnabled(sourceId)) return "未启用"
        if (scriptFor(sourceId) == null) return "未导入脚本"
        entries[sourceId]?.let { entry ->
            val runtime = entry.runtime
            if (!runtime.isClosed) {
                if (runtime.initFailed) return "初始化失败：${runtime.lastError ?: "脚本异常"}"
                if (runtime.sources.isNotEmpty() || runtime.initSettled) return "运行中"
                return if (runtime.initSlow) "初始化较慢 · 仍在后台加载" else "初始化中"
            }
        }
        errors[sourceId]?.let { return "初始化失败：$it" }
        return "已启用 · 首次取链时加载"
    }

    fun scriptDisplayName(sourceId: String): String {
        val code = scriptFor(sourceId)?.takeIf { it.isNotBlank() } ?: return ""
        return LxScript.parseMeta(code).displayName()
    }

    private fun displayNameFor(sourceId: String): String =
        BuiltinUrlSources.find(sourceId)?.name
            ?: settings.importedScripts().firstOrNull { it.id == sourceId }?.displayName()
            ?: scriptDisplayName(sourceId).ifBlank { sourceId }

    fun lastError(): String? =
        errors.entries.joinToString("；") { "${displayNameFor(it.key)}：${it.value}" }.takeIf { it.isNotBlank() }

    /** 每个初始化失败音源的完整错误文案（不截断，供设置页专门展示）。 */
    fun errorMessages(): List<String> =
        errors.entries.sortedBy { it.key }.map { "${displayNameFor(it.key)}：${it.value}" }

    /** 读取所有已创建运行时的最近日志（包含初始化失败运行时的完整日志），不触发运行时初始化。 */
    fun logsSnapshot(limit: Int = 40): List<String> {
        val lines = ArrayList<String>()
        failedLogs.entries.sortedBy { it.key }.forEach { (sourceId, logs) ->
            lines.add("==== ${displayNameFor(sourceId)} ====")
            lines.addAll(logs)
        }
        entries.entries.sortedBy { it.key }.forEach { (sourceId, entry) ->
            val logs = entry.runtime.logs()
            if (logs.isNotEmpty()) {
                lines.add("==== ${displayNameFor(sourceId)} ====")
                lines.addAll(logs)
            }
        }
        return lines.takeLast(limit)
    }

    fun close(sourceId: String) {
        entries.remove(sourceId)?.runtime?.close()
        errors.remove(sourceId)
        failedLogs.remove(sourceId)
    }

    fun closeAll() {
        entries.values.forEach { it.runtime.close() }
        entries.clear()
        errors.clear()
        failedLogs.clear()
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
