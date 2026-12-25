package com.github.tvbox.osc.mobile.ext.music.resolver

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

/** 按平台顺序回退多个取链源；任一来源成功即返回，全部失败抛出「暂无可用音源」。 */
internal class UrlResolver(
    private val configProvider: () -> ResolverConfig,
    private val lxFetcher: LxUrlFetcher? = null,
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

    /** 当前配置下各平台的取链顺序（用于界面提示与单测断言）。 */
    fun providerNames(platform: Platform, config: ResolverConfig = configProvider()): List<String> {
        return buildList {
            when (platform) {
                Platform.QQ -> {
                    add("HYW公益")
                    add("vkeys")
                    add("收集聚合")
                    if (lxFetcher != null) add("LX脚本")
                }
                Platform.KUWO -> {
                    add("酷我官方")
                    add("HYW公益")
                    if (lxFetcher != null) add("LX脚本")
                }
                Platform.NETEASE -> {
                    if (config.wyOfficial) add("网易官方")
                    if (lxFetcher != null) add("LX脚本")
                }
                Platform.KUGOU -> {
                    add("酷狗直链")
                    add("HYW公益")
                    if (lxFetcher != null) add("LX脚本")
                }
                Platform.MIGU -> {
                    add("咪咕官方")
                    if (lxFetcher != null) add("LX脚本")
                }
            }
        }
    }

    private fun providersFor(platform: Platform, config: ResolverConfig): List<AudioProvider> {
        val hyw = HywProvider(config.hywApi, config.hywKey)
        val list = mutableListOf<AudioProvider>()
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
                list += KugouNianxinProvider()
                list += hyw
            }
            Platform.MIGU -> {
                list += MiguOfficialProvider()
            }
        }
        val fetcher = lxFetcher
        if (fetcher != null) {
            list += LxProvider(platform, fetcher)
        }
        return list
    }
}

/** 把 LX 脚本结果包装成普通 AudioProvider。 */
internal class LxProvider(
    private val platform: Platform,
    private val fetcher: LxUrlFetcher,
) : AudioProvider {
    override val name: String = "LX脚本"

    override suspend fun resolve(song: Song, quality: Quality): ResolvedAudio? {
        val url = fetcher.fetch(platform, song, quality.key)?.trim().orEmpty()
        if (url.isBlank()) return null
        return ResolvedAudio(url = url, quality = quality.key, provider = name)
    }
}
