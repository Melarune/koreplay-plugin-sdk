package com.github.tvbox.osc.mobile.ext.music.lx

import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.resolver.LxUrlFetcher
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * LX 运行时生命周期管理：按设置决定是否启用、使用内置还是自定义脚本，
 * 脚本内容变化时自动重建运行时实例。
 */
internal class LxRuntimeManager(private val settings: MusicSettings) {
    private val lock = Any()
    private var runtime: LxRuntime? = null
    private var signature: String = ""
    private var lastInitError: String? = null

    /** 返回当前可用的运行时；未启用、无脚本或初始化失败时返回 null。 */
    fun current(): LxRuntime? {
        if (!settings.lxEnabled) return null
        val code = activeScript() ?: return null
        synchronized(lock) {
            val sig = code.length.toString() + ":" + code.hashCode()
            runtime?.let { existing ->
                if (signature == sig && !existing.isClosed) return existing
            }
            runtime?.close()
            runtime = null
            signature = ""
            val meta = LxScript.parseMeta(code)
            val created = LxRuntime(code, meta)
            if (!created.initialize()) {
                lastInitError = created.lastError
                created.close()
                return null
            }
            lastInitError = null
            runtime = created
            signature = sig
            return created
        }
    }

    fun statusText(): String {
        if (!settings.lxEnabled) return "未启用"
        val code = activeScript() ?: return "未导入自定义脚本"
        val meta = LxScript.parseMeta(code)
        val current = synchronized(lock) { runtime }
        return when {
            current != null -> "运行中 · ${meta.displayName()}"
            lastInitError != null -> "初始化失败：${lastInitError}"
            else -> "已加载 · ${meta.displayName()}"
        }
    }

    fun lastError(): String? = lastInitError

    /** 读取当前运行时的最近日志，不触发运行时初始化。 */
    fun logsSnapshot(): List<String> = synchronized(lock) {
        runtime?.logs()?.takeLast(8)?.reversed()
    }.orEmpty()

    fun close() {
        synchronized(lock) {
            runtime?.close()
            runtime = null
            signature = ""
        }
    }

    fun activeScript(): String? {
        return if (settings.lxUseCustom) {
            settings.lxCustomScript.trim().takeIf { it.isNotEmpty() }
        } else {
            runCatching { LxScript.decodeBuiltin() }.getOrNull()
        }
    }

    fun asFetcher(): LxUrlFetcher = LxUrlFetcher { platform, song, quality ->
        fetch(platform, song, quality)
    }

    private suspend fun fetch(platform: Platform, song: Song, quality: String): String? {
        val rt = withContext(Dispatchers.IO) { current() } ?: return null
        return rt.musicUrl(platform.lxCode, song, quality)
    }
}
