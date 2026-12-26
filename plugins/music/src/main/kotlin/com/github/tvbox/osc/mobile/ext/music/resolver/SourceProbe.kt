package com.github.tvbox.osc.mobile.ext.music.resolver

import com.github.tvbox.osc.mobile.ext.music.data.Http
import com.github.tvbox.osc.mobile.ext.music.model.MusicSource
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.store.ResolverConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 设置页「检测」按钮的单音源检测结果。 */
internal data class SourceProbeResult(
    val sourceId: String,
    val sourceName: String,
    val ok: Boolean,
    val durationMs: Long,
    val platform: Platform? = null,
    val songLabel: String = "",
    val provider: String = "",
    val message: String = "",
    val url: String = "",
) {
    /** 音源行下方展示的一句话结果。 */
    val displayText: String
        get() = if (ok) {
            "检测通过 · ${provider} · ${durationMs}ms · ${songLabel}"
        } else {
            "检测失败 · $message"
        }
}

/**
 * 单独检测一个音源是否有效：
 * 1. 优先用当前播放歌曲（若该音源支持其平台），否则从支持平台实时搜索一首公开曲目；
 * 2. 只构造这一个音源的取链器，调用其取链并用 [Http.probeAudio] 校验直链可用性；
 * 3. 即使该音源当前处于关闭状态，也可检测（检测时临时放行该音源，不改用户配置）。
 */
internal object SourceProbe {
    const val TEST_KEYWORD = "晴天"

    suspend fun probe(
        sourceId: String,
        sourceName: String,
        config: ResolverConfig,
        resolver: UrlResolver,
        sourceLookup: (Platform) -> MusicSource,
        currentSong: Song?,
        quality: Quality,
        probeAudio: (String) -> String? = { Http.probeAudio(it, timeoutSec = 8) },
    ): SourceProbeResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        fun result(ok: Boolean, platform: Platform? = null, songLabel: String = "", provider: String = "", message: String = "", url: String = "") =
            SourceProbeResult(
                sourceId = sourceId,
                sourceName = sourceName,
                ok = ok,
                durationMs = System.currentTimeMillis() - start,
                platform = platform,
                songLabel = songLabel,
                provider = provider,
                message = message,
                url = url,
            )

        val def = config.sources.firstOrNull { it.id == sourceId }
            ?: return@withContext result(ok = false, message = "未找到该音源")
        val platform = currentSong?.platform?.takeIf { def.supports(it) }
            ?: def.platforms.firstOrNull()
            ?: return@withContext result(ok = false, message = "不支持任何平台")
        val provider = try {
            resolver.sourceProvider(sourceId, platform, config.copy(enabledSources = config.enabledSources + sourceId))
        } catch (e: Throwable) {
            return@withContext result(ok = false, platform = platform, message = "音源初始化失败：${e.message ?: e.javaClass.simpleName}")
        } ?: return@withContext result(ok = false, platform = platform, message = "不支持 ${platform.label} 或脚本未就绪")

        val song = if (currentSong != null && currentSong.platform == platform) {
            currentSong
        } else {
            val candidates = runCatching { sourceLookup(platform).searchSongs(TEST_KEYWORD, 0) }.getOrNull().orEmpty()
            candidates.firstOrNull { !it.vip && it.id.isNotBlank() }
                ?: candidates.firstOrNull { it.id.isNotBlank() }
                ?: return@withContext result(ok = false, platform = platform, message = "无法获取测试曲目（${platform.label} 搜索异常）")
        }
        val songLabel = "${song.name} - ${song.artistLine()}".take(40)
        try {
            val audio = provider.resolve(song, quality)
                ?: return@withContext result(ok = false, platform = platform, songLabel = songLabel, message = "未返回直链（可能无版权/已失效）")
            val finalUrl = probeAudio(audio.url)
                ?: return@withContext result(ok = false, platform = platform, songLabel = songLabel, provider = audio.provider, message = "直链探测不可用（地址失效或需要鉴权）")
            result(ok = true, platform = platform, songLabel = songLabel, provider = audio.provider, message = "直链可用", url = finalUrl)
        } catch (e: Throwable) {
            result(ok = false, platform = platform, songLabel = songLabel, message = e.message?.take(120) ?: e.javaClass.simpleName)
        }
    }
}
