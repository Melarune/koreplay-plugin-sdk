package com.github.tvbox.osc.mobile.ext.music.data

import com.github.tvbox.osc.mobile.ext.music.lx.LxRuntimeManager
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics
import com.github.tvbox.osc.mobile.ext.music.model.MusicSource
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.PlaylistDetail
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.RankDetail
import com.github.tvbox.osc.mobile.ext.music.model.ResolvedAudio
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.resolver.ResolveSession
import com.github.tvbox.osc.mobile.ext.music.resolver.SourceProbe
import com.github.tvbox.osc.mobile.ext.music.resolver.SourceProbeResult
import com.github.tvbox.osc.mobile.ext.music.resolver.UrlResolver
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.CoroutineScope

/** 音乐业务入口：聚合五个平台的数据源与多源取链，供界面与播放器调用。 */
internal class MusicRepository(
    private val settings: MusicSettings,
    private val lxManager: LxRuntimeManager,
) {
    private val sources: Map<Platform, MusicSource> = mapOf(
        Platform.QQ to QQSource(),
        Platform.KUWO to KuwoSource(),
        Platform.NETEASE to NeteaseSource(),
        Platform.KUGOU to KugouSource(),
        Platform.MIGU to MiguSource(),
    )

    private val resolver = UrlResolver(
        configProvider = { settings.resolverConfig() },
        lxFetcherLookup = lxManager.fetcherLookup(),
    )

    fun source(platform: Platform): MusicSource = sources.getValue(platform)

    suspend fun searchSongs(platform: Platform, keyword: String, page: Int): List<Song> =
        source(platform).searchSongs(keyword, page)

    suspend fun searchPlaylists(platform: Platform, keyword: String, page: Int): List<Playlist> =
        source(platform).searchPlaylists(keyword, page)

    suspend fun ranks(platform: Platform): List<Rank> = source(platform).ranks()

    suspend fun rankSongs(platform: Platform, rank: Rank): RankDetail {
        require(rank.platform == platform) { "榜单平台不匹配" }
        return RankDetail(rank = rank, songs = source(platform).rankSongs(rank))
    }

    suspend fun playlistSongs(platform: Platform, id: String): PlaylistDetail =
        source(platform).playlistSongs(id)

    suspend fun lyrics(song: Song): Lyrics = source(song.platform).lyrics(song)

    suspend fun resolve(song: Song): ResolvedAudio = resolver.resolve(song, settings.quality)

    /** 打开多源并行取链的候选流，供播放器与下载器逐个尝试（首个地址不可用时自动换下一个）。 */
    fun openCandidates(song: Song, scope: CoroutineScope, sourceId: String? = null): ResolveSession =
        openCandidates(song, settings.quality, scope, sourceId)

    fun openCandidates(song: Song, quality: Quality, scope: CoroutineScope, sourceId: String? = null): ResolveSession =
        resolver.openCandidates(song, quality, scope, sourceId)

    /** 设置页单独检测某个音源是否有效（不影响当前播放与既有配置）。 */
    suspend fun probeSource(sourceId: String, currentSong: Song?): SourceProbeResult {
        val name = settings.sourceDefs().firstOrNull { it.id == sourceId }?.name ?: sourceId
        return SourceProbe.probe(
            sourceId = sourceId,
            sourceName = name,
            config = settings.resolverConfig(),
            resolver = resolver,
            sourceLookup = { source(it) },
            currentSong = currentSong,
            quality = settings.quality,
        )
    }

    fun providerNames(platform: Platform): List<String> = resolver.providerNames(platform)

    fun close() {
        lxManager.close()
    }
}
