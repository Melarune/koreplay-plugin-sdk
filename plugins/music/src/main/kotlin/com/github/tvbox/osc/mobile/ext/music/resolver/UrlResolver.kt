package com.github.tvbox.osc.mobile.ext.music.resolver

import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.ResolvedAudio
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.SourceException
import com.github.tvbox.osc.mobile.ext.music.store.ResolverConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** LX 脚本取链入口，由 lx 层实现并注入，便于解析层单测。 */
internal fun interface LxUrlFetcher {
    /** 成功返回可播放直链，失败或无结果返回 null（不抛异常）。 */
    suspend fun fetch(platform: Platform, song: Song, quality: String): String?
}

/**
 * 多源并行竞速取链（与参考网页一致）：所有已启用且支持当前平台的音源同时发起请求，
 * 首个拿到有效直链的结果立即返回，其余请求在后台自行结束，不再阻塞播放。
 *
 * 音源包括可开关的内置 7 源（鱼声浮波 / 松间听雨 / 淡月疏星 / 星海听涛 / 杰岸听风 / 溯川听雪 / 栖弦晚风）与每个导入的自定义 LX 脚本，
 * 外加默认关闭的直连兜底（HYW、vkeys、收集聚合、酷我 mobi、网易官方、咪咕官方，可在高级取链配置开启）。
 * 全部失败时抛出「暂无可用音源」。
 */
internal class UrlResolver(
    private val configProvider: () -> ResolverConfig,
    private val lxFetcherLookup: (String) -> LxUrlFetcher? = { null },
) {
    suspend fun resolve(song: Song, quality: Quality): ResolvedAudio {
        val providers = providersFor(song.platform, configProvider())
        if (providers.isEmpty()) throw SourceException("暂无可用音源")
        return withContext(Dispatchers.IO) {
            val results = Channel<Result<ResolvedAudio?>>(Channel.UNLIMITED)
            val raceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            providers.forEach { provider ->
                raceScope.launch {
                    val result = try {
                        Result.success(provider.resolve(song, quality))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Result.failure(e)
                    }
                    results.trySend(result)
                }
            }
            var winner: ResolvedAudio? = null
            var lastError: Throwable? = null
            var remaining = providers.size
            try {
                while (remaining > 0 && winner == null) {
                    val result = results.receive()
                    remaining--
                    val audio = result.getOrNull()
                    if (audio != null && audio.url.isNotBlank()) {
                        winner = audio
                    } else {
                        result.exceptionOrNull()?.let { lastError = it }
                    }
                }
            } finally {
                raceScope.cancel()
                results.close()
            }
            winner ?: throw SourceException("暂无可用音源", lastError)
        }
    }

    /** 当前配置下各平台实际参与竞速的音源名称（用于界面提示与单测断言）。 */
    fun providerNames(platform: Platform, config: ResolverConfig = configProvider()): List<String> =
        providersFor(platform, config).map { it.name }

    /**
     * 打开一个候选结果流：各音源并行取链，谁先完成就先产出一条结果（成功直链或失败原因）。
     * 播放器可以按到达顺序逐个尝试，首个直链不可用时继续用后面的候选，不必等全部音源结束。
     */
    fun openCandidates(song: Song, quality: Quality, scope: CoroutineScope, sourceId: String? = null): ResolveSession {
        val channel = Channel<ResolveOutcome>(Channel.UNLIMITED)
        val config = configProvider()
        val providers = if (sourceId != null) {
            listOfNotNull(sourceProvider(sourceId, song.platform, config))
        } else {
            providersFor(song.platform, config)
        }
        val job = scope.launch {
            try {
                if (providers.isEmpty()) {
                    channel.send(ResolveOutcome("", null, SourceException("暂无可用音源")))
                    return@launch
                }
                supervisorScope {
                    providers.forEach { provider ->
                        launch {
                            val outcome = try {
                                val audio = provider.resolve(song, quality)?.takeIf { it.url.isNotBlank() }
                                ResolveOutcome(
                                    provider = provider.name,
                                    audio = audio,
                                    error = if (audio == null) SourceException("无可用结果") else null,
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                ResolveOutcome(provider.name, null, e)
                            }
                            channel.send(outcome)
                        }
                    }
                }
            } finally {
                channel.close()
            }
        }
        return ResolveSession(channel, job)
    }

    private fun providersFor(platform: Platform, config: ResolverConfig): List<AudioProvider> {
        val list = mutableListOf<AudioProvider>()

        // 1. 可开关音源：内置 7 源 + 每个导入脚本，同时参与竞速
        config.sources.forEach { def ->
            if (def.id !in config.enabledSources) return@forEach
            if (!def.supports(platform)) return@forEach
            buildSourceProvider(def.id, def.name, platform, config)?.let { list += it }
        }

        // 2. 内置直连兜底（高级取链配置可改地址/密钥，也可整体关闭），与音源并行参与竞速
        list += directProviders(platform, config)
        return list
    }

    /** 构造单个可开关音源的取链器，供设置页「单独检测该音源」复用。 */
    fun sourceProvider(sourceId: String, platform: Platform, config: ResolverConfig): AudioProvider? {
        val def = config.sources.firstOrNull { it.id == sourceId } ?: return null
        if (!def.supports(platform)) return null
        return buildSourceProvider(def.id, def.name, platform, config)
    }

    private fun buildSourceProvider(
        sourceId: String,
        name: String,
        platform: Platform,
        config: ResolverConfig,
    ): AudioProvider? = when {
        sourceId == BuiltinUrlSources.NIANXIN -> NianxinProvider()
        else -> lxFetcherLookup(sourceId)?.let { LxProvider(name, platform, it) }
    }

    private fun directProviders(platform: Platform, config: ResolverConfig): List<AudioProvider> {
        if (!config.directEnabled) return emptyList()
        val hyw = HywProvider(config.hywApi, config.hywKey)
        return when (platform) {
            Platform.QQ -> listOf(hyw, VkeysProvider(config.vkeysApi), CyapiProvider(config.cyapiApi))
            Platform.KUWO -> listOf(KuwoMobiProvider(config.kwMobiApi), hyw)
            Platform.NETEASE -> if (config.wyOfficial) listOf(NeteaseOfficialProvider()) else emptyList()
            Platform.KUGOU -> listOf(hyw)
            Platform.MIGU -> listOf(MiguOfficialProvider())
        }
    }
}

/** 把 LX 脚本结果包装成普通 AudioProvider，provider 名称即音源名称。 */
internal class LxProvider(
    override val name: String,
    private val platform: Platform,
    private val fetcher: LxUrlFetcher,
) : AudioProvider {
    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? {
        // 与参考网页一致：Hi-Res 统一按 flac24bit 向脚本请求，母带透传 master
        val requestQuality = when (quality) {
            Quality.HIRES -> "flac24bit"
            else -> quality.key
        }
        val url = fetcher.fetch(platform, song, requestQuality)?.trim().orEmpty()
        if (url.isBlank()) return null
        return ResolvedAudio(url = url, quality = quality.key, provider = name)
    }
}

/** 单个音源的取链结果：成功时 [audio] 非空；失败或无结果时 [error] 说明原因。 */
internal data class ResolveOutcome(
    val provider: String,
    val audio: ResolvedAudio?,
    val error: Throwable?,
)

/** 并行取链的候选结果流：每个音源完成一条就产出一条结果，结束时 [next] 返回 null。 */
internal class ResolveSession internal constructor(
    private val channel: ReceiveChannel<ResolveOutcome>,
    private val job: Job,
) {
    suspend fun next(): ResolveOutcome? = try {
        channel.receive()
    } catch (_: ClosedReceiveChannelException) {
        null
    }

    fun cancel() {
        job.cancel()
        channel.cancel()
    }
}
