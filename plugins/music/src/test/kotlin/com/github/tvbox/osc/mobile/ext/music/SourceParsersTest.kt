package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.data.KuwoSource
import com.github.tvbox.osc.mobile.ext.music.data.NeteaseSource
import com.github.tvbox.osc.mobile.ext.music.data.QQSource
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceParsersTest {
    // ---------------------------------------------------------------- QQ

    @Test
    fun qqSearchSongs() {
        val songs = QQSource.parseSearchSongs(Samples.text("qq_search_song.json"))
        assertTrue("QQ 搜索歌曲应有结果", songs.size >= 10)
        val first = songs.first()
        assertEquals(Platform.QQ, first.platform)
        assertTrue(first.id.isNotBlank())
        assertTrue(first.name.isNotBlank())
        assertTrue(first.artist.isNotBlank())
        assertTrue(first.cover.startsWith("https://y.gtimg.cn/"))
        assertTrue(first.durationSec > 0)
        assertTrue(songs.all { it.mediaMid.isNotBlank() })
    }

    @Test
    fun qqSearchPlaylists() {
        val playlists = QQSource.parseSearchPlaylists(Samples.text("qq_search_playlist.json"))
        assertTrue("QQ 搜索歌单应有结果", playlists.isNotEmpty())
        val first = playlists.first()
        assertEquals(Platform.QQ, first.platform)
        assertTrue(first.id.isNotBlank())
        assertTrue(first.name.isNotBlank())
        assertFalse(first.name.contains("<"))
    }

    @Test
    fun qqRanksAndRankSongs() {
        val ranks = QQSource.parseRanks(Samples.text("qq_ranks.json"))
        assertTrue("QQ 榜单应有结果", ranks.size >= 5)
        assertTrue(ranks.all { it.id.isNotBlank() && it.name.isNotBlank() })
        val songs = QQSource.parseRankSongs(Samples.text("qq_rank_detail.json"))
        assertTrue("QQ 榜单歌曲应有结果", songs.size >= 20)
        assertTrue(songs.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun qqPlaylistDetail() {
        val detail = QQSource.parsePlaylistDetail(Samples.text("qq_playlist_detail.json"))
        assertTrue(detail.playlist.name.isNotBlank())
        assertTrue(detail.songs.isNotEmpty())
        assertTrue(detail.playlist.trackCount >= detail.songs.size)
        assertTrue(detail.songs.all { it.platform == Platform.QQ && it.id.isNotBlank() })
    }

    @Test
    fun qqLyrics() {
        val lyrics = QQSource.parseLyrics(Samples.text("qq_lyric.json"))
        assertFalse(lyrics.isEmpty)
        assertTrue(lyrics.lines.any { it.timeMs >= 0L && it.text.isNotBlank() })
        assertTrue(lyrics.lines.zipWithNext().all { (a, b) -> a.timeMs <= b.timeMs })
    }

    // ---------------------------------------------------------------- 酷我

    @Test
    fun kuwoSearchSongs() {
        val songs = KuwoSource.parseSearchSongs(Samples.text("kw_search_song.json"))
        assertTrue("酷我搜索歌曲应有结果", songs.size >= 10)
        val first = songs.first()
        assertEquals(Platform.KUWO, first.platform)
        assertTrue("rid 应为纯数字", first.id.all { it.isDigit() })
        assertTrue(first.name.isNotBlank())
        assertFalse(first.name.contains("<"))
        assertTrue(songs.all { it.id.isNotBlank() })
    }

    @Test
    fun kuwoSearchPlaylists() {
        val playlists = KuwoSource.parseSearchPlaylists(Samples.text("kw_search_playlist.json"))
        assertTrue("酷我搜索歌单应有结果", playlists.isNotEmpty())
        assertTrue(playlists.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun kuwoRanksRecursivelyCollectsLeaves() {
        val ranks = KuwoSource.parseRanks(Samples.text("kw_ranks.json"))
        assertTrue("酷我榜单应递归解析出叶子榜", ranks.size >= 5)
        assertTrue(ranks.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun kuwoRankSongs() {
        val songs = KuwoSource.parseRankSongs(Samples.text("kw_rank_detail.json"))
        assertTrue("酷我榜单歌曲应有结果", songs.size >= 10)
        assertTrue(songs.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun kuwoPlaylistDetail() {
        val detail = KuwoSource.parsePlaylistDetail(Samples.text("kw_playlist_detail.json"))
        assertTrue(detail.playlist.name.isNotBlank())
        assertTrue(detail.songs.isNotEmpty())
        assertTrue(detail.playlist.trackCount >= detail.songs.size)
    }

    @Test
    fun kuwoLyrics() {
        val lyrics = KuwoSource.parseLyrics(Samples.text("kw_lyric.json"))
        assertFalse(lyrics.isEmpty)
        assertTrue(lyrics.lines.all { it.timeMs >= 0L && it.text.isNotBlank() })
    }

    // ---------------------------------------------------------------- 网易云

    @Test
    fun neteaseSearchSongs() {
        val songs = NeteaseSource.parseSearchSongs(Samples.text("wy_search_song.json"))
        assertTrue("网易搜索歌曲应有结果", songs.size >= 5)
        val first = songs.first()
        assertEquals(Platform.NETEASE, first.platform)
        assertTrue(first.id.all { it.isDigit() })
        assertTrue(first.name.isNotBlank())
        assertTrue(first.artist.isNotBlank())
        assertTrue(songs.any { it.durationSec > 0 })
    }

    @Test
    fun neteaseSearchPlaylists() {
        val playlists = NeteaseSource.parseSearchPlaylists(Samples.text("wy_search_playlist.json"))
        assertTrue("网易搜索歌单应有结果", playlists.isNotEmpty())
        assertTrue(playlists.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun neteaseToplists() {
        val ranks = NeteaseSource.parseRanks(Samples.text("wy_toplists.json"))
        assertTrue("网易榜单应有结果", ranks.size >= 3)
        assertTrue(ranks.all { it.id.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun neteasePlaylistDetailAndSongDetails() {
        val detail = NeteaseSource.parsePlaylistDetail(Samples.text("wy_playlist_detail.json"))
        assertTrue(detail.playlist.name.isNotBlank())
        assertTrue(detail.songs.isNotEmpty())
        val details = NeteaseSource.parseSongDetails(Samples.text("wy_song_detail.json"))
        assertTrue(details.isNotEmpty())
        assertTrue(details.all { it.id.isNotBlank() && it.cover.isNotBlank() })
    }

    @Test
    fun neteaseLyrics() {
        val lyrics = NeteaseSource.parseLyrics(Samples.text("wy_lyric.json"))
        assertFalse(lyrics.isEmpty)
        assertTrue(lyrics.lines.isNotEmpty())
        assertNotNull(lyrics.lines.firstOrNull { it.text.isNotBlank() })
    }
}
