package com.github.tvbox.osc.mobile.ext.music.resolver

import com.github.tvbox.osc.mobile.ext.music.data.Http
import com.github.tvbox.osc.mobile.ext.music.data.arr
import com.github.tvbox.osc.mobile.ext.music.data.lng
import com.github.tvbox.osc.mobile.ext.music.data.obj
import com.github.tvbox.osc.mobile.ext.music.data.parseObject
import com.github.tvbox.osc.mobile.ext.music.data.str
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.ResolvedAudio
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.SourceException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 单个取链来源。返回 null 视为该来源无可用结果，交由下一个来源继续尝试。 */
internal interface AudioProvider {
    val name: String

    suspend fun resolve(song: Song, quality: Quality): ResolvedAudio?
}

/** HYW 公益接口：全平台，卡密同时通过 query 与 X-Card-Key 头传递。 */
internal class HywProvider(
    private val api: String,
    private val key: String,
) : AudioProvider {
    override val name: String = "HYW公益"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? = withContext(Dispatchers.IO) {
        val requestQuality = when (quality) {
            Quality.HIRES, Quality.MASTER -> "flac24bit"
            else -> quality.key
        }
        val url = Http.url(
            api,
            listOf(
                "source" to song.platform.lxCode,
                "songId" to song.id,
                "quality" to requestQuality,
                "key" to key,
            ),
        )
        val body = Http.get(url, mapOf("X-Card-Key" to key, "User-Agent" to "Mozilla/5.0"), timeoutSec = 6)
        parse(body, quality)
    }

    fun parse(body: String, requested: Quality): ResolvedAudio? = parseResponse(body, requested, name)

    companion object {
        fun parseResponse(body: String, requested: Quality, providerName: String): ResolvedAudio? {
            val root = runCatching { parseObject(body) }.getOrNull() ?: return null
            val url = root.str("url").ifBlank { root.obj("data")?.str("url").orEmpty() }
            if (url.isBlank()) return null
            val returned = root.obj("data")?.str("actualQuality").orEmpty()
                .ifBlank { root.str("actualQuality") }
                .ifBlank { root.str("quality") }
                .ifBlank { requested.key }
            return ResolvedAudio(url = url, quality = normalizeQualityKey(returned, requested), provider = providerName)
        }
    }
}

/** vkeys 腾讯直链（默认返回无损，忽略档位参数）。 */
internal class VkeysProvider(private val api: String) : AudioProvider {
    override val name: String = "vkeys"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? = withContext(Dispatchers.IO) {
        val url = Http.url(api, listOf("mid" to song.id))
        val body = Http.get(url, timeoutSec = 8)
        parse(body, quality)
    }

    fun parse(body: String, requested: Quality): ResolvedAudio? {
        val root = runCatching { parseObject(body) }.getOrNull() ?: return null
        if (root.lng("code", -1L) != 0L) return null
        val data = root.obj("data") ?: return null
        val link = data.str("url")
        if (link.isBlank()) return null
        val kbps = data.str("kbps")
        return ResolvedAudio(link, qualityFromKbps(kbps, requested), name)
    }
}

/** 收集聚合 cyapi（QQ 直链）。 */
internal class CyapiProvider(private val api: String) : AudioProvider {
    override val name: String = "收集聚合"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? = withContext(Dispatchers.IO) {
        val url = Http.url(api, listOf("mid" to song.id))
        val body = Http.get(url, timeoutSec = 8)
        parse(body, quality)
    }

    fun parse(body: String, requested: Quality): ResolvedAudio? {
        val root = runCatching { parseObject(body) }.getOrNull() ?: return null
        val link = root.str("url").ifBlank { root.obj("data")?.str("url").orEmpty() }
        if (link.isBlank()) return null
        val returned = root.str("quality").ifBlank { requested.key }
        return ResolvedAudio(link, normalizeQualityKey(returned, requested), name)
    }
}

/** 酷我官方 mobi 接口（320k mp3）。 */
internal class KuwoMobiProvider(private val api: String) : AudioProvider {
    override val name: String = "酷我官方"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? = withContext(Dispatchers.IO) {
        val br = if (quality == Quality.STANDARD) "128kmp3" else "320kmp3"
        val url = Http.url(api, listOf("rid" to song.id, "br" to br))
        val body = Http.get(url, mapOf("Referer" to "https://www.kuwo.cn/"), timeoutSec = 8)
        parse(body)
    }

    fun parse(body: String): ResolvedAudio? {
        val root = runCatching { parseObject(body) }.getOrNull() ?: return null
        if (root.lng("code", -1L) != 200L) return null
        val data = root.obj("data") ?: return null
        val link = data.str("url")
        if (link.isBlank()) return null
        val bitrate = data.lng("bitrate", 320L)
        val quality = when {
            bitrate >= 1000L -> "flac"
            bitrate >= 256L -> "320k"
            else -> "128k"
        }
        return ResolvedAudio(link, quality, name)
    }
}

/** 网易云官方取链：仅免费曲目返回地址，会员/版权曲目 url 为空。 */
internal class NeteaseOfficialProvider : AudioProvider {
    override val name: String = "网易官方"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? = withContext(Dispatchers.IO) {
        val br = when (quality) {
            Quality.STANDARD -> 128000L
            Quality.HIGH -> 320000L
            Quality.LOSSLESS, Quality.HIRES, Quality.MASTER -> 999000L
        }
        val level = when (quality) {
            Quality.STANDARD -> "standard"
            Quality.HIGH -> "exhigh"
            Quality.LOSSLESS -> "lossless"
            Quality.HIRES -> "hires"
            Quality.MASTER -> "jymaster"
        }
        val url = Http.url(
            "https://music.163.com/api/song/enhance/player/url",
            listOf("id" to song.id, "ids" to "[${song.id}]", "br" to br.toString(), "level" to level),
        )
        val body = Http.get(
            url,
            mapOf("Referer" to "https://music.163.com/", "Cookie" to "os=pc"),
            timeoutSec = 8,
        )
        parse(body, quality)
    }

    fun parse(body: String, requested: Quality): ResolvedAudio? {
        val root = runCatching { parseObject(body) }.getOrNull() ?: return null
        val item = root.arr("data")?.firstOrNull { it.isJsonObject }?.asJsonObject ?: return null
        val link = item.str("url")
        if (link.isBlank()) return null
        val returnedLevel = item.str("level").lowercase()
        val returnedBr = item.lng("br", 0L)
        val quality = when {
            returnedLevel.contains("master") || returnedLevel.contains("jyeffect") -> "master"
            returnedLevel.contains("hires") -> "hires"
            returnedBr >= 900000L -> "flac"
            returnedBr >= 300000L -> "320k"
            returnedBr > 0L -> "128k"
            else -> requested.key
        }
        return ResolvedAudio(link, quality, name)
    }
}

/**
 * 松间听雨（念心）多平台接口：`/share/ceshi/{tx,wy,kw,kg,mg}.php` 按歌曲 id 与音质档位取链，
 * 接口直接返回 302 音频流地址或纯文本直链（不是 JSON，也不读取响应体）。
 */
internal class NianxinProvider(
    private val baseUrl: String = DEFAULT_BASE,
) : AudioProvider {
    override val name: String = "松间听雨"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? = withContext(Dispatchers.IO) {
        val level = when (quality) {
            Quality.STANDARD -> "standard"
            Quality.HIGH -> "exhigh"
            Quality.LOSSLESS -> "lossless"
            Quality.HIRES -> "hires"
            Quality.MASTER -> "master"
        }
        for (id in idCandidates(song)) {
            val url = Http.url(
                "${baseUrl.trimEnd('/')}/share/ceshi/${fileFor(song.platform)}",
                listOf("id" to id, "level" to level, "type" to "mp3"),
            )
            val location = Http.fetchLocation(
                url,
                mapOf("Referer" to "https://mcp.nianxinxz.com/", "User-Agent" to Http.UA),
                timeoutSec = 8,
            )
            val resolved = parse(location, quality)
            if (resolved != null) return@withContext resolved
        }
        null
    }

    fun parse(location: String?, requested: Quality): ResolvedAudio? {
        val link = location?.trim().orEmpty()
        if (!link.startsWith("http")) return null
        return ResolvedAudio(link, qualityFromAudioUrl(link, requested), name)
    }

    internal fun idCandidates(song: Song): List<String> {
        return when (song.platform) {
            Platform.KUGOU -> listOf(song.id.trim().lowercase()).filter { it.isNotEmpty() }
            Platform.MIGU -> listOf(song.contentId.trim(), song.id.trim()).filter { it.isNotEmpty() }.distinct()
            else -> listOf(song.id.trim()).filter { it.isNotEmpty() }
        }
    }

    private fun fileFor(platform: Platform): String = when (platform) {
        Platform.QQ -> "tx.php"
        Platform.NETEASE -> "wy.php"
        Platform.KUWO -> "kw.php"
        Platform.KUGOU -> "kg.php"
        Platform.MIGU -> "mg.php"
    }

    companion object {
        const val DEFAULT_BASE = "https://mcp.nianxinxz.com"
    }
}

/** 咪咕官方 listenSong：免费曲目返回 302 直链，VIP/版权曲目返回「暂不提供试听地址」JSON。 */
internal class MiguOfficialProvider : AudioProvider {
    override val name: String = "咪咕官方"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? = withContext(Dispatchers.IO) {
        val contentId = song.contentId.trim().ifBlank { song.id.takeIf { it.length == 18 }.orEmpty() }
        if (contentId.isBlank()) return@withContext null
        val tone = when (quality) {
            Quality.STANDARD -> "PQ"
            Quality.HIGH -> "HQ"
            Quality.LOSSLESS -> "SQ"
            Quality.HIRES -> "SQ24"
            Quality.MASTER -> "ZQ24"
        }
        val url = Http.url(
            "https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/sub/listenSong.do",
            listOf(
                "toneFlag" to tone,
                "contentId" to contentId,
                "copyrightId" to song.id,
                "netType" to "01",
                "resourceType" to "2",
                "formatType" to tone,
                "channel" to "014000D",
            ),
        )
        val location = Http.fetchLocation(
            url,
            mapOf("Referer" to "https://app.c.nf.migu.cn/", "User-Agent" to Http.UA),
            timeoutSec = 8,
        )
        parse(location, quality)
    }

    fun parse(location: String?, requested: Quality): ResolvedAudio? {
        val link = location?.trim().orEmpty()
        if (!link.startsWith("http")) return null
        return ResolvedAudio(link, qualityFromAudioUrl(link, requested), name)
    }
}

/** 归一化各接口返回的质量标识到 128k / 320k / flac / hires / master。 */
internal fun normalizeQualityKey(raw: String, fallback: Quality): String {
    val value = raw.trim().lowercase()
    return when {
        value.contains("master") || value.contains("jymaster") || value.contains("atmos") ||
            value.contains("臻品") || value.contains("zq") -> "master"
        value.contains("hires") || value.contains("hi-res") || value.contains("24bit") ||
            value.contains("flac24") || value.contains("flac32") || value.contains("sq24") -> "hires"
        value.contains("flac") || value.contains("lossless") || value == "sq" -> "flac"
        value.contains("320") || value.contains("exhigh") || value.contains("hq") -> "320k"
        value.contains("128") || value.contains("standard") || value.contains("mp3") -> "128k"
        else -> fallback.key
    }
}

/** 从直链特征推断实际质量（酷我 M800=320k / M500=128k，咪咕 MP3_128，flac 后缀，母带/24bit 标记）。 */
internal fun qualityFromAudioUrl(url: String, fallback: Quality): String {
    val lower = url.lowercase()
    val fileName = lower.substringBefore('?').substringAfterLast('/')
    return when {
        lower.contains("jymaster") || lower.contains("master") || lower.contains("atmos") -> "master"
        lower.contains("hires") || lower.contains("flac24") || lower.contains("24bit") || lower.contains(".mflac") -> "hires"
        lower.contains(".flac") -> "flac"
        lower.contains("mp3_320") || fileName.startsWith("m800") -> "320k"
        lower.contains("mp3_128") || fileName.startsWith("m500") -> "128k"
        else -> fallback.key
    }
}

/** 从 vkeys 的 kbps 文案（如 "5549kbps"）推断质量档位。 */
internal fun qualityFromKbps(kbps: String, fallback: Quality): String {
    val number = Regex("\\d+").find(kbps)?.value?.toLongOrNull() ?: return fallback.key
    return when {
        number >= 1000L -> "flac"
        number >= 256L -> "320k"
        number > 0L -> "128k"
        else -> fallback.key
    }
}
