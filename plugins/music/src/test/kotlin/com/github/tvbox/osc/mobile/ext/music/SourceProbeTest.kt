package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics
import com.github.tvbox.osc.mobile.ext.music.model.MusicSource
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.PlaylistDetail
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.UrlSourceDef
import com.github.tvbox.osc.mobile.ext.music.resolver.LxUrlFetcher
import com.github.tvbox.osc.mobile.ext.music.resolver.SourceProbe
import com.github.tvbox.osc.mobile.ext.music.resolver.UrlResolver
import com.github.tvbox.osc.mobile.ext.music.store.ResolverConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceProbeTest {
    private val song = Song(Platform.QQ, "004aBcDe", "晴天", "周杰伦", album = "叶惠美")
    private val noSourceLookup: (Platform) -> MusicSource = { throw AssertionError("未预期调用平台数据源") }

    private fun resolver(fetcher: LxUrlFetcher): UrlResolver =
        UrlResolver(configProvider = { ResolverConfig() }, lxFetcherLookup = { fetcher })

    private fun config(enabled: Set<String> = BuiltinUrlSources.defaultEnabledIds): ResolverConfig =
        ResolverConfig(
            enabledSources = enabled,
            sources = listOf(
                BuiltinUrlSources.builtin.first { it.id == BuiltinUrlSources.CHANGQING },
                UrlSourceDef(
                    id = "limited",
                    name = "无支持平台",
                    kind = com.github.tvbox.osc.mobile.ext.music.model.UrlSourceKind.LX,
                    description = "test",
                    platforms = emptyList(),
                ),
                UrlSourceDef(
                    id = "miguOnly",
                    name = "仅咪咕",
                    kind = com.github.tvbox.osc.mobile.ext.music.model.UrlSourceKind.LX,
                    description = "test",
                    platforms = listOf(Platform.MIGU),
                ),
            ),
        )

    @Test
    fun probePassesWhenDirectUrlIsPlayable() = runBlocking {
        val resolver = resolver(LxUrlFetcher { _, _, _ -> "https://example.invalid/qq.flac" })
        val result = SourceProbe.probe(
            sourceId = BuiltinUrlSources.CHANGQING,
            sourceName = "淡月疏星",
            config = config(),
            resolver = resolver,
            sourceLookup = noSourceLookup,
            currentSong = song,
            quality = Quality.LOSSLESS,
            probeAudio = { "https://example.invalid/final.flac" },
        )
        assertTrue(result.ok)
        assertEquals("https://example.invalid/final.flac", result.url)
        assertTrue(result.displayText.contains("检测通过"))
        assertTrue(result.displayText.contains("晴天"))
    }

    @Test
    fun probeFailsWhenSourceReturnsNothing() = runBlocking {
        val resolver = resolver(LxUrlFetcher { _, _, _ -> null })
        val result = SourceProbe.probe(
            sourceId = BuiltinUrlSources.CHANGQING,
            sourceName = "淡月疏星",
            config = config(),
            resolver = resolver,
            sourceLookup = noSourceLookup,
            currentSong = song,
            quality = Quality.HIGH,
            probeAudio = { "https://example.invalid/never" },
        )
        assertFalse(result.ok)
        assertTrue(result.message.contains("未返回直链"))
    }

    @Test
    fun probeFailsWhenDirectUrlProbeRejects() = runBlocking {
        val resolver = resolver(LxUrlFetcher { _, _, _ -> "https://example.invalid/broken.mp3" })
        val result = SourceProbe.probe(
            sourceId = BuiltinUrlSources.CHANGQING,
            sourceName = "淡月疏星",
            config = config(),
            resolver = resolver,
            sourceLookup = noSourceLookup,
            currentSong = song,
            quality = Quality.HIGH,
            probeAudio = { null },
        )
        assertFalse(result.ok)
        assertTrue(result.message.contains("直链探测不可用"))
    }

    @Test
    fun probeWorksEvenWhenSourceIsDisabled() = runBlocking {
        val resolver = resolver(LxUrlFetcher { _, _, _ -> "https://example.invalid/ok.mp3" })
        val result = SourceProbe.probe(
            sourceId = BuiltinUrlSources.CHANGQING,
            sourceName = "淡月疏星",
            config = config(enabled = emptySet()),
            resolver = resolver,
            sourceLookup = noSourceLookup,
            currentSong = song,
            quality = Quality.HIGH,
            probeAudio = { it },
        )
        assertTrue(result.ok)
    }

    @Test
    fun probeRejectsSourceWithoutPlatforms() = runBlocking {
        val resolver = resolver(LxUrlFetcher { _, _, _ -> null })
        val result = SourceProbe.probe(
            sourceId = "limited",
            sourceName = "无支持平台",
            config = config(),
            resolver = resolver,
            sourceLookup = noSourceLookup,
            currentSong = song,
            quality = Quality.HIGH,
            probeAudio = { it },
        )
        assertFalse(result.ok)
        assertTrue(result.message.contains("不支持任何平台"))
    }

    @Test
    fun probeFallsBackToSupportedPlatform() = runBlocking {
        val resolver = resolver(LxUrlFetcher { platform, _, _ ->
            if (platform == Platform.MIGU) "https://example.invalid/mg.mp3" else null
        })
        val fakeMigu = object : MusicSource {
            override val platform: Platform = Platform.MIGU
            override suspend fun searchSongs(keyword: String, page: Int): List<Song> =
                listOf(Song(Platform.MIGU, "mg001", "晴天", "周杰伦", contentId = "000000000000000000"))
            override suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist> = emptyList()
            override suspend fun ranks(): List<Rank> = emptyList()
            override suspend fun rankSongs(rank: Rank): List<Song> = emptyList()
            override suspend fun playlistSongs(id: String): PlaylistDetail =
                PlaylistDetail(Playlist(Platform.MIGU, id, ""), emptyList())
            override suspend fun lyrics(song: Song): Lyrics = Lyrics.EMPTY
        }
        val result = SourceProbe.probe(
            sourceId = "miguOnly",
            sourceName = "仅咪咕",
            config = config(),
            resolver = resolver,
            sourceLookup = { fakeMigu },
            currentSong = song,
            quality = Quality.HIGH,
            probeAudio = { it },
        )
        assertTrue(result.ok)
        assertEquals(Platform.MIGU, result.platform)
    }
}
