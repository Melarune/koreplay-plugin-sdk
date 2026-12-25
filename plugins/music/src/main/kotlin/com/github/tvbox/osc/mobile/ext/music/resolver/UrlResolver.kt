package com.github.tvbox.osc.mobile.ext.music.resolver

import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.ResolvedAudio
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.SourceException
import com.github.tvbox.osc.mobile.ext.music.store.ResolverConfig
import kotlin.coroutines.cancellation.CancellationException

/** LX 脚本取链入口，由 lx 层实现并注入，便于解析层单测。 */
internal fun interface LxUrlFetcher {
    /** 成功返回可播放直链，失败或无结果返回 null（不抛异常）。 */
    suspend fun fetch(platform: Platform, song: Song, quality: String): String?
}

/**
 * 按音源顺序回退取链：先依次尝试已启用的音源（松间听雨 / 淡月疏星 / 雾隐青山 / 星河入梦 / 自定义脚本），
 * 再回退到内置直连接口（HYW、vkeys、收集聚合、酷我 mobi、网易官方、咪咕官方）。
 * 任一来源成功即返回，全部失败抛出「暂无可用音源」。
 */
internal class UrlResolver(
    private val configProvider: () -> ResolverConfig,
    private val lxFetchers: Map<String, LxUrlFetcher> = emptyMap(),
) {
    suspend fun resolve(song: Song, quality: Quality): ResolvedAudio {
        val providers = providersFor(song.platform, configProvider())
        var lastError: Throwable? = null
        for (provider in providers) {
            try {
                val resolved = provider.resolve(song, quality)
                if (resolved != null && resolved.url.isNotBlank()) return resolved
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw SourceException("暂无可用音源", lastError)
    }

    /** 当前配置下各平台实际的取链顺序（用于界面提示与单测断言）。 */
    fun providerNames(platform: Platform, config: ResolverConfig = configProvider()): List<String> =
        providersFor(platform, config).map { it.name }

    private fun providersFor(platform: Platform, config: ResolverConfig): List<AudioProvider> {
        val list = mutableListOf<AudioProvider>()

        // 1. 可开关音源：参考网页内置的 4 个音源 + 自定义导入脚本，按固定顺序尝试
        BuiltinUrlSources.all.forEach { def ->
            if (def.id !in config.enabledSources) return@forEach
            if (!def.supports(platform)) return@forEach
            if (def.id == BuiltinUrlSources.NIANXIN) {
                list += NianxinProvider()
            } else {
                lxFetchers[def.id]?.let { list += LxProvider(def.name, platform, it) }
            }
        }

        // 2. 内置直连兜底（高级取链配置可改地址/密钥）
        val hyw = HywProvider(config.hywApi, config.hywKey)
        when (platform) {
            Platform.QQ -> {
                list += hyw
                list += VkeysProvider(config.vkeysApi)
                list += CyapiProvider(config.cyapiApi)
            }
            Platform.KUWO -> {
                list += KuwoMobiProvider(config.kwMobiApi)
                list += hyw
            }
            Platform.NETEASE -> {
                if (config.wyOfficial) list += NeteaseOfficialProvider()
            }
            Platform.KUGOU -> {
                list += hyw
            }
            Platform.MIGU -> {
                list += MiguOfficialProvider()
            }
        }
        return list
    }
}

/** 把 LX 脚本结果包装成普通 AudioProvider，provider 名称即音源名称。 */
internal class LxProvider(
    override val name: String,
    private val platform: Platform,
    private val fetcher: LxUrlFetcher,
) : AudioProvider {
    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? {
        val url = fetcher.fetch(platform, song, quality.key)?.trim().orEmpty()
        if (url.isBlank()) return null
        return ResolvedAudio(url = url, quality = quality.key, provider = name)
    }
}
