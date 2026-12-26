package com.github.tvbox.osc.mobile.ext.music.data

import okhttp3.HttpUrl
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import com.github.tvbox.osc.mobile.ext.music.model.SourceException

/** LX 桥接请求的响应。 */
internal data class RawResponse(
    val statusCode: Int,
    val headers: Map<String, String>,
    val body: String,
)

/** 插件内共享的 OkHttp 访问层：统一 UA、超时与错误包装，连接池复用避免反复 TLS 握手。 */
internal object Http {
    const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    private val JSON = MediaType.parse("application/json; charset=utf-8")
    private val FORM = MediaType.parse("application/x-www-form-urlencoded; charset=utf-8")

    /** 基础客户端只负责共享连接池与线程池，具体超时/重定向策略由派生客户端覆写。 */
    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(true)
        .build()

    private val clientCache = ConcurrentHashMap<String, OkHttpClient>()

    private fun client(timeoutMs: Long, followRedirects: Boolean): OkHttpClient {
        val key = "$timeoutMs:$followRedirects"
        return clientCache.getOrPut(key) {
            baseClient.newBuilder()
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .build()
        }
    }

    private fun client(timeoutSec: Int): OkHttpClient =
        client(timeoutSec.coerceIn(1, 20) * 1000L, true)

    fun url(base: String, params: List<Pair<String, String>>): String {
        val builder = HttpUrl.parse(base)?.newBuilder() ?: throw SourceException("地址无效：$base")
        for ((name, value) in params) builder.addQueryParameter(name, value)
        return builder.build().toString()
    }

    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Int = 12,
    ): String = execute(Request.Builder().url(url).applyHeaders(headers).get().build(), timeoutSec)

    fun postJson(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Int = 12,
    ): String = execute(
        Request.Builder().url(url).applyHeaders(headers).post(RequestBody.create(JSON, body)).build(),
        timeoutSec,
    )

    fun postForm(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Int = 12,
    ): String = execute(
        Request.Builder().url(url).applyHeaders(headers).post(RequestBody.create(FORM, body)).build(),
        timeoutSec,
    )

    /**
     * 发起不跟随重定向的 GET：返回 3xx 的 Location，或 2xx 响应体中的直链（纯文本或 JSON 的 url / data.url）。
     * 无有效直链返回 null；网络错误抛 SourceException。
     */
    fun fetchLocation(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Int = 8,
    ): String? {
        val timeout = timeoutSec.coerceIn(1, 20).toLong()
        try {
            client(timeout * 1000L, false).newCall(Request.Builder().url(url).applyHeaders(headers).get().build()).execute().use { response ->
                val location = response.header("Location")?.trim().orEmpty()
                if (location.startsWith("http")) return location
                val body = response.body()?.string()?.trim().orEmpty()
                if (!response.isSuccessful) return null
                val direct = body.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("http") }
                if (!direct.isNullOrEmpty()) return direct
                val json = runCatching { parseObject(body) }.getOrNull() ?: return null
                val nested = json.str("url").ifBlank { json.obj("data")?.str("url").orEmpty() }.trim()
                return nested.takeIf { it.startsWith("http") }
            }
        } catch (e: IOException) {
            throw SourceException(e.message ?: "网络异常", e)
        } catch (e: RuntimeException) {
            throw SourceException(e.message ?: "请求失败", e)
        }
    }

    /**
     * 探测音频直链是否可直接播放：跟随重定向并只请求 1 字节（Range: bytes=0-1），
     * 确认不是网页/JSON/错误页。可用时返回跟随重定向后的最终地址（交给 MediaPlayer 更稳），
     * 否则返回 null（由调用方改试其他音源）。
     */
    fun probeAudio(url: String, timeoutSec: Int = 8): String? {
        val timeout = timeoutSec.coerceIn(1, 20).toLong() * 1000L
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Range", "bytes=0-1")
                .get()
                .build()
            client(timeout, true).newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val type = response.header("Content-Type").orEmpty().lowercase()
                if (type.startsWith("text/") || type.contains("json") || type.contains("html")) return null
                response.request().url().toString()
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** 流式下载音频到目标文件。返回是否成功；取消或响应非音频时删除半成品。 */
    fun downloadToFile(
        url: String,
        target: java.io.File,
        onProgress: (bytes: Long, total: Long?) -> Unit,
        shouldCancel: () -> Boolean,
        timeoutSec: Int = 30,
    ): Boolean {
        val partial = java.io.File(target.parentFile, target.name + ".part")
        try {
            val ok = downloadToStream(url, java.io.FileOutputStream(partial), onProgress, shouldCancel, timeoutSec)
            if (!ok) return false
            if (!partial.renameTo(target)) return false
            return true
        } catch (_: Throwable) {
            return false
        } finally {
            if (partial.exists()) runCatching { partial.delete() }
        }
    }

    /** 将音频流直接写入调用方提供的 OutputStream（如 MediaStore 的公开下载流），返回是否下载成功。 */
    fun downloadToStream(
        url: String,
        output: java.io.OutputStream,
        onProgress: (bytes: Long, total: Long?) -> Unit,
        shouldCancel: () -> Boolean,
        timeoutSec: Int = 30,
    ): Boolean {
        val timeout = timeoutSec.coerceIn(5, 120).toLong() * 1000L
        return try {
            val request = Request.Builder().url(url).header("User-Agent", UA).get().build()
            client(timeout, true).newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val type = response.header("Content-Type").orEmpty().lowercase()
                if (type.startsWith("text/") || type.contains("json") || type.contains("html")) return false
                val body = response.body() ?: return false
                val total = body.contentLength().takeIf { it > 0L }
                var written = 0L
                var lastReport = 0L
                body.byteStream().use { input ->
                    output.use { out ->
                        val chunk = ByteArray(8 * 1024)
                        while (true) {
                            if (shouldCancel()) return false
                            val read = input.read(chunk)
                            if (read <= 0) break
                            out.write(chunk, 0, read)
                            written += read
                            if (written - lastReport >= 64 * 1024L) {
                                lastReport = written
                                onProgress(written, total)
                            }
                        }
                        out.flush()
                    }
                }
                if (shouldCancel() || written <= 0L) return false
                onProgress(written, total)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    /** 下载二进制内容（封面海报等），失败返回 null；不抛异常以免阻塞海报墙绘制。 */
    fun getBytes(url: String, headers: Map<String, String> = emptyMap(), timeoutSec: Int = 10): ByteArray? {
        if (url.isBlank()) return null
        return try {
            client(timeoutSec.coerceIn(1, 20)).newCall(Request.Builder().url(url).applyHeaders(headers).get().build()).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body()?.bytes()
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** 供 LX 脚本桥使用的原始请求：不抛 HTTP 异常，非 2xx 也返回状态码与响应体。 */
    fun requestRaw(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Long,
    ): RawResponse {
        val timeout = timeoutMs.coerceIn(1_000L, 15_000L)
        val builder = Request.Builder().url(url).applyHeaders(headers)
        if (method.equals("POST", ignoreCase = true) || method.equals("PUT", ignoreCase = true)) {
            val contentType = headers.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
                ?.let { MediaType.parse(it) }
                ?: FORM
            builder.method(method.uppercase(), RequestBody.create(contentType, body.orEmpty()))
        } else {
            builder.get()
        }
        try {
            client(timeout, true).newCall(builder.build()).execute().use { response ->
                val responseHeaders = linkedMapOf<String, String>()
                val names = response.headers().names()
                for (name in names) {
                    response.headers().values(name).forEach { value ->
                        responseHeaders[name.lowercase()] = value
                    }
                }
                return RawResponse(
                    statusCode = response.code(),
                    headers = responseHeaders,
                    body = response.body()?.string().orEmpty(),
                )
            }
        } catch (e: IOException) {
            throw SourceException(e.message ?: "网络异常", e)
        } catch (e: RuntimeException) {
            throw SourceException(e.message ?: "请求失败", e)
        }
    }

    private fun Request.Builder.applyHeaders(headers: Map<String, String>): Request.Builder {
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) header("User-Agent", UA)
        for ((name, value) in headers) header(name, value)
        return this
    }

    private fun execute(request: Request, timeoutSec: Int): String {
        try {
            client(timeoutSec).newCall(request).execute().use { response ->
                val body = response.body()?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw SourceException("HTTP ${response.code()}")
                }
                return body
            }
        } catch (e: SourceException) {
            throw e
        } catch (e: IOException) {
            throw SourceException(e.message ?: "网络异常", e)
        } catch (e: RuntimeException) {
            throw SourceException(e.message ?: "请求失败", e)
        }
    }
}
