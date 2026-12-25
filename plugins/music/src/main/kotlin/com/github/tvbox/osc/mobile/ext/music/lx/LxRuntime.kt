package com.github.tvbox.osc.mobile.ext.music.lx

import com.github.tvbox.osc.mobile.ext.music.data.Http
import com.github.tvbox.osc.mobile.ext.music.data.RawResponse
import com.github.tvbox.osc.mobile.ext.music.data.arr
import com.github.tvbox.osc.mobile.ext.music.data.lng
import com.github.tvbox.osc.mobile.ext.music.data.obj
import com.github.tvbox.osc.mobile.ext.music.data.parseObject
import com.github.tvbox.osc.mobile.ext.music.data.str
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.SourceException
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal data class LxSourceInfo(
    val name: String,
    val type: String = "music",
    val qualitys: List<String> = emptyList(),
    val actions: List<String> = emptyList(),
)

/**
 * 基于宿主 quickjs 的 LX 音源脚本运行时。
 *
 * 所有 QuickJS 上下文访问都串行在单线程执行器上；脚本中的网络请求通过 JS 前导层的
 * `__host_request` 同步桥接到 OkHttp，定时器与 Promise 微任务通过反复调用 `__jlx.tick()`
 * 驱动执行，直至取链 Promise 结束或超时。
 */
internal class LxRuntime(
    private val scriptCode: String,
    private val meta: LxScriptMeta,
    private val requestExecutor: (String, String, Map<String, String>, String?, Long) -> RawResponse =
        { url, method, headers, body, timeoutMs -> Http.requestRaw(url, method, headers, body, timeoutMs) },
) {
    private val gson = Gson()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "jingplay-lx").apply { isDaemon = true }
    }
    private val logLock = Any()
    private val logs = ArrayList<String>()
    private var context: QuickJSContext? = null

    @Volatile
    private var closed = false

    /** 单个运行时同一时刻只处理一次取链，避免上一首的慢请求阻塞后续曲目。 */
    private val busy = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    var sources: Map<String, LxSourceInfo> = emptyMap()
        private set

    @Volatile
    var alertMessage: String = ""
        private set

    @Volatile
    var lastError: String? = null
        private set

    val isClosed: Boolean get() = closed

    fun logs(): List<String> = synchronized(logLock) { logs.toList() }

    /** 初始化 QuickJS 并执行脚本。脚本抛出异常时返回 false，错误信息见 [lastError]。 */
    fun initialize(): Boolean {
        return try {
            runOnJs(INIT_TIMEOUT_MS) { initOnJsThread() }
        } catch (e: Throwable) {
            lastError = e.message ?: e.javaClass.simpleName
            appendLog("error", "脚本初始化失败: $lastError")
            false
        }
    }

    /**
     * 调用脚本的 musicUrl 动作。成功返回音频直链；无结果、失败或超时返回 null。
     */
    suspend fun musicUrl(platformCode: String, song: Song, quality: String): String? = withContext(Dispatchers.IO) {
        if (closed) return@withContext null
        if (!busy.compareAndSet(false, true)) return@withContext null
        try {
            val infoJson = gson.toJson(buildMusicInfo(song))
            runOnJs(CALL_TIMEOUT_MS + 5_000L) { callOnJsThread(platformCode, infoJson, quality) }
        } catch (e: Throwable) {
            appendLog("warn", "LX 取链异常: ${e.message ?: e.javaClass.simpleName}")
            null
        } finally {
            busy.set(false)
        }
    }

    fun close() {
        if (closed) return
        closed = true
        try {
            executor.submit(Callable {
                val ctx = context
                context = null
                if (ctx != null) {
                    runCatching { ctx.evaluate("globalThis.__jlx = null", "jlx-close.js") }
                    runCatching { ctx.destroy() }
                }
                null
            }).get(2, TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }
        executor.shutdownNow()
    }

    private fun initOnJsThread(): Boolean {
        return try {
            QuickJSLoader.init()
            val ctx = QuickJSContext.create()
            context = ctx
            runCatching { ctx.setMaxStackSize(512 * 1024) }
            runCatching { ctx.setMemoryLimit(64 * 1024 * 1024) }
            registerHost(ctx)
            ctx.evaluate(LxPrelude.JS, "jlx-prelude.js")
            val infoJson = gson.toJson(
                linkedMapOf(
                    "name" to meta.name,
                    "version" to meta.version,
                    "author" to meta.author,
                    "description" to meta.description,
                    "homepage" to meta.homepage,
                    "rawScript" to scriptCode,
                ),
            )
            ctx.evaluate("__jlx.setInfo(${jsString(infoJson)})", "jlx-info.js")
            ctx.evaluate(scriptCode, "lx-script.js")
            // 部分脚本（星海、沉音）初始化时会异步探测线路/换取令牌，之后才发送 inited；
            // 这里驱动定时器与 Promise 微任务直至就绪或超时。
            settleOnJsThread(ctx)
            lastError = null
            appendLog("info", "LX 脚本已执行：${meta.displayName()}")
            true
        } catch (e: Throwable) {
            lastError = e.message ?: e.javaClass.simpleName
            appendLog("error", "脚本初始化失败: $lastError")
            false
        }
    }

    private fun registerHost(ctx: QuickJSContext) {
        val global = ctx.getGlobalObject()
        global.setProperty("__host_log", JSCallFunction { args ->
            appendLog(argString(args, 0).ifBlank { "info" }, argString(args, 1))
            null
        })
        global.setProperty("__host_send", JSCallFunction { args ->
            onHostSend(argString(args, 0), argString(args, 1))
            null
        })
        global.setProperty("__host_md5", JSCallFunction { args ->
            md5Hex(argString(args, 0))
        })
        global.setProperty("__host_random_bytes", JSCallFunction { args ->
            val size = (argString(args, 0).toIntOrNull() ?: 16).coerceIn(1, 256)
            val bytes = ByteArray(size)
            SecureRandom().nextBytes(bytes)
            Base64.getEncoder().encodeToString(bytes)
        })
        global.setProperty("__host_request", JSCallFunction { args ->
            handleHostRequest(argString(args, 0), argString(args, 1))
        })
    }

    private fun handleHostRequest(url: String, optsJson: String): String {
        val result = JsonObject()
        try {
            if (url.isBlank()) throw SourceException("请求地址为空")
            val opts = runCatching { parseObject(optsJson) }.getOrNull()
            val method = opts?.str("method").orEmpty().ifBlank { "GET" }.uppercase()
            val headers = linkedMapOf<String, String>()
            opts?.obj("headers")?.entrySet()?.forEach { (key, value) ->
                if (value.isJsonPrimitive) headers[key] = value.asString
            }
            val body = opts?.get("body")?.takeIf { it.isJsonPrimitive }?.asString
            val timeoutMs = opts?.lng("timeout", 5_000L) ?: 5_000L
            val response = requestExecutor(url, method, headers, body, timeoutMs)
            result.addProperty("ok", true)
            result.addProperty("statusCode", response.statusCode)
            val headersOut = JsonObject()
            response.headers.forEach { (key, value) -> headersOut.addProperty(key, value) }
            result.add("headers", headersOut)
            result.addProperty("body", response.body)
        } catch (e: Throwable) {
            result.addProperty("ok", false)
            result.addProperty("error", e.message ?: e.javaClass.simpleName)
        }
        return result.toString()
    }

    private fun onHostSend(event: String, dataJson: String) {
        val data = runCatching { parseObject(dataJson) }.getOrNull()
        when (event) {
            "inited" -> {
                val parsed = linkedMapOf<String, LxSourceInfo>()
                data?.obj("sources")?.entrySet()?.forEach { (code, element) ->
                    if (!element.isJsonObject) return@forEach
                    val item = element.asJsonObject
                    parsed[code] = LxSourceInfo(
                        name = item.str("name").ifBlank { code },
                        type = item.str("type").ifBlank { "music" },
                        qualitys = item.arr("qualitys")?.mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.asString }.orEmpty(),
                        actions = item.arr("actions")?.mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.asString }.orEmpty(),
                    )
                }
                sources = parsed
                val summary = parsed.entries.joinToString { "${it.key}=${it.value.name}" }
                appendLog("info", "脚本已就绪（$summary）")
            }
            "updateAlert" -> {
                val log = data?.str("log").orEmpty()
                if (log.isNotBlank()) {
                    alertMessage = log
                    appendLog("info", "脚本提示: $log")
                }
            }
            else -> appendLog("info", "send($event)")
        }
    }

    /** 初始化后的收尾驱动：等待脚本异步完成 inited（拿到 sources）或超时。 */
    private fun settleOnJsThread(ctx: QuickJSContext) {
        if (sources.isNotEmpty()) return
        val deadline = System.currentTimeMillis() + INIT_SETTLE_MS
        while (sources.isEmpty() && !closed && System.currentTimeMillis() < deadline) {
            Thread.sleep(15L)
            safeEvaluate(ctx, "__jlx.tick()", "jlx-settle.js")
        }
        if (sources.isEmpty() && !closed) {
            appendLog("warn", "LX 脚本未在 ${INIT_SETTLE_MS}ms 内完成初始化")
        }
    }

    private fun callOnJsThread(platformCode: String, infoJson: String, quality: String): String? {
        val ctx = context ?: return null
        val call = "__jlx.callMusicUrl(${jsString(platformCode)}, ${jsString(infoJson)}, ${jsString(quality)})"
        var snap = parseSnap(safeEvaluate(ctx, call, "jlx-call.js"))
        val deadline = System.currentTimeMillis() + CALL_TIMEOUT_MS
        while (snap != null && !snap.done && !closed && System.currentTimeMillis() < deadline) {
            Thread.sleep(12L)
            val tick = safeEvaluate(ctx, "__jlx.tick()", "jlx-tick.js")
            if (tick != null || snap.done) {
                val next = parseSnap(tick)
                if (next != null) snap = next
            }
        }
        if (snap == null) return null
        if (!snap.done) {
            appendLog("warn", "LX 取链超时（${CALL_TIMEOUT_MS}ms）")
            return null
        }
        if (!snap.ok) {
            appendLog("warn", "LX 取链失败: ${snap.error}")
            return null
        }
        return snap.url.ifBlank { null }
    }

    private fun safeEvaluate(ctx: QuickJSContext, code: String, fileName: String): String? {
        return try {
            ctx.evaluate(code, fileName) as? String
        } catch (e: Throwable) {
            appendLog("warn", "LX 执行异常: ${e.message ?: e.javaClass.simpleName}")
            null
        }
    }

    private fun parseSnap(json: String?): Snap? {
        if (json.isNullOrBlank()) return null
        val obj = runCatching { parseObject(json) }.getOrNull() ?: return null
        return Snap(
            done = runCatching { obj.get("done")?.asBoolean ?: false }.getOrDefault(false),
            ok = runCatching { obj.get("ok")?.asBoolean ?: false }.getOrDefault(false),
            url = runCatching { obj.get("url")?.asString.orEmpty() }.getOrDefault(""),
            error = runCatching { obj.get("error")?.asString.orEmpty() }.getOrDefault(""),
        )
    }

    private fun buildMusicInfo(song: Song): Map<String, Any?> {
        val mediaMid = song.mediaMid.ifBlank { song.id }
        return linkedMapOf(
            "songmid" to song.id,
            "id" to song.id,
            "songId" to song.id,
            "rid" to song.id,
            "mid" to song.id,
            "hash" to song.id,
            "copyrightId" to song.id,
            "contentId" to song.contentId,
            "strMediaMid" to mediaMid,
            "mediaId" to mediaMid,
            "name" to song.name,
            "songName" to song.name,
            "singer" to song.artist,
            "artist" to song.artist,
            "albumName" to song.album,
            "albumId" to song.albumId,
        )
    }

    private fun <T> runOnJs(timeoutMs: Long, block: () -> T): T {
        val future = executor.submit(Callable { block() })
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            future.cancel(true)
            throw SourceException("LX 执行超时")
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw SourceException("LX 执行被中断")
        }
    }

    private fun appendLog(level: String, message: String) {
        val line = "[$level] $message"
        synchronized(logLock) {
            logs.add(line)
            if (logs.size > MAX_LOGS) logs.removeAt(0)
        }
    }

    private fun jsString(value: String): String = gson.toJson(value)

    private fun argString(args: Array<out Any?>, index: Int): String {
        if (index >= args.size) return ""
        val value = args[index] ?: return ""
        return when (value) {
            is String -> value
            is Number, is Boolean -> value.toString()
            else -> value.toString()
        }
    }

    private fun md5Hex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val value = byte.toInt() and 0xFF
            if (value < 0x10) out.append('0')
            out.append(Integer.toHexString(value))
        }
        return out.toString()
    }

    private data class Snap(val done: Boolean, val ok: Boolean, val url: String, val error: String)

    companion object {
        private const val INIT_TIMEOUT_MS = 15_000L
        private const val INIT_SETTLE_MS = 4_000L
        private const val CALL_TIMEOUT_MS = 20_000L
        private const val MAX_LOGS = 120
    }
}
