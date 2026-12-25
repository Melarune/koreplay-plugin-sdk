package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.data.KugouSource
import com.github.tvbox.osc.mobile.ext.music.data.KuwoSource
import com.github.tvbox.osc.mobile.ext.music.data.MiguSource
import com.github.tvbox.osc.mobile.ext.music.data.NeteaseSource
import com.github.tvbox.osc.mobile.ext.music.data.QQSource
import com.github.tvbox.osc.mobile.ext.music.lyrics.LrcParser
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.store.LibraryStore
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
        // QQ 接口的 dissname 带 <em> 高亮标签，展示前必须去掉。
        assertFalse(first.name.contains("<"))
        assertTrue("QQ 歌单名不应残留 em 标签", playlists.none { it.name.contains("<em>") || it.name.contains("</em>") })
    }

    @Test
    fun qqRanksAndRankSongs() {
        val ranks = QQSource.parseRanks(Samples.text("qq_ranks.json"))
        assertTrue("QQ 榜单应有结果", ranks.size >= 5)
        assertTrue(ranks.all { it.id.isNotBlank() && it.name.isNotBlank() })
        assertTrue("QQ 榜单名不应残留 em 标签", ranks.none { it.name.contains("<") })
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

    // ---------------------------------------------------------------- 酷狗

    @Test
    fun kugouSearchSongs() {
        val songs = KugouSource.parseSearchSongs(Samples.text("kg_search_song.json"))
        assertTrue("酷狗搜索歌曲应有结果", songs.size >= 3)
        val first = songs.first()
        assertEquals(Platform.KUGOU, first.platform)
        assertTrue("hash 应为小写 32 位", first.id.length == 32 && first.id == first.id.lowercase())
        assertTrue(first.name.isNotBlank())
        assertTrue(first.artist.isNotBlank())
        assertTrue(first.durationSec > 0)
    }

    @Test
    fun kugouSearchPlaylists() {
        val playlists = KugouSource.parseSearchPlaylists(Samples.text("kg_search_playlist.json"))
        assertTrue("酷狗搜索歌单应有结果", playlists.isNotEmpty())
        val first = playlists.first()
        assertEquals(Platform.KUGOU, first.platform)
        assertTrue(first.id.all { it.isDigit() })
        assertTrue(first.name.isNotBlank())
        assertTrue(first.cover.startsWith("https://"))
        assertTrue(first.trackCount > 0)
    }

    @Test
    fun kugouRanksAndRankSongs() {
        val ranks = KugouSource.parseRanks(Samples.text("kg_ranks.json"))
        assertTrue("酷狗榜单应有结果", ranks.size >= 5)
        assertTrue(ranks.any { it.id == "8888" && it.name.contains("TOP") })
        assertTrue(ranks.all { it.id.isNotBlank() && it.name.isNotBlank() })
        val songs = KugouSource.parseRankSongs(Samples.text("kg_rank_detail.json"))
        assertTrue("酷狗榜单歌曲应有结果", songs.size >= 5)
        val first = songs.first()
        assertEquals(Platform.KUGOU, first.platform)
        assertTrue(first.id.length == 32 && first.id == first.id.lowercase())
        assertTrue(first.name.isNotBlank())
        assertTrue(first.artist.isNotBlank())
    }

    @Test
    fun kugouPlaylistSongs() {
        val songs = KugouSource.parseSpecialSongs(Samples.text("kg_special_songs.json"))
        assertTrue("酷狗歌单歌曲应有结果", songs.size >= 5)
        assertTrue(songs.all { it.platform == Platform.KUGOU && it.id.length == 32 && it.name.isNotBlank() })
    }

    @Test
    fun kugouLyrics() {
        val song = Song(platform = Platform.KUGOU, id = "b3a52a7a958bf0aed0ebfba2e9a818b7", name = "晴天", artist = "周杰伦")
        assertNotNull(KugouSource.pickLyricCandidate(Samples.text("kg_lyric_search.json"), song))
        val lyrics = KugouSource.parseLyrics(Samples.text("kg_lyric_download.json"))
        assertFalse(lyrics.isEmpty)
        assertTrue(lyrics.lines.any { it.text.contains("晴天") })
        assertTrue(lyrics.lines.zipWithNext().all { (a, b) -> a.timeMs <= b.timeMs })
    }

    // ---------------------------------------------------------------- 咪咕

    @Test
    fun miguSearchSongs() {
        val songs = MiguSource.parseSearchSongs(Samples.text("mg_search_song.json"))
        assertTrue("咪咕搜索歌曲应有结果", songs.size >= 3)
        val first = songs.first()
        assertEquals(Platform.MIGU, first.platform)
        assertTrue(first.id.isNotBlank())
        assertEquals(18, first.contentId.length)
        assertTrue(first.name.isNotBlank())
        assertTrue(first.artist.isNotBlank())
        assertTrue(first.cover.startsWith("https://"))
        assertTrue(first.lyricUrl.isNotBlank())
        assertTrue(songs.any { it.vip })
    }

    @Test
    fun miguLyricSampleParses() {
        val lyrics = LrcParser.parse(Samples.text("mg_lyric.lrc"))
        assertFalse(lyrics.isEmpty)
        assertTrue(lyrics.lines.any { it.text.contains("海阔天空") })
    }

    @Test
    fun miguRanksAndRankSongs() {
        val ranks = MiguSource.parseRanks(Samples.text("mg_ranks.json"))
        assertTrue("咪咕榜单目录应有结果", ranks.size >= 3)
        assertTrue(ranks.all { it.platform == Platform.MIGU && it.id.isNotBlank() && it.name.isNotBlank() })
        assertTrue(ranks.all { it.description.startsWith("咪咕音乐") })
        assertTrue(ranks.any { it.cover.startsWith("https://") })

        val songs = MiguSource.parseRankSongs(Samples.text("mg_rank_detail.json"))
        assertTrue("咪咕榜单歌曲应有结果", songs.size >= 3)
        val first = songs.first()
        assertEquals(Platform.MIGU, first.platform)
        assertTrue(first.id.isNotBlank())
        assertEquals(18, first.contentId.length)
        assertTrue(first.name.isNotBlank())
        assertTrue(first.artist.isNotBlank())
        assertTrue(first.cover.startsWith("https://"))
        assertTrue(first.durationSec > 0)
        assertTrue(songs.any { it.vip })
    }

    @Test
    fun miguSearchPlaylistsAndPlaylistSongs() {
        val playlists = MiguSource.parseSearchPlaylists(Samples.text("mg_search_playlist.json"))
        assertTrue("咪咕歌单搜索应有结果", playlists.isNotEmpty())
        val first = playlists.first()
        assertEquals(Platform.MIGU, first.platform)
        assertTrue(first.id.isNotBlank() && first.name.isNotBlank())
        assertTrue(first.cover.startsWith("https://"))
        assertTrue(first.trackCount > 0)
        assertTrue(first.playCount > 0)

        val info = MiguSource.parsePlaylistInfo(Samples.text("mg_playlist_info.json"), "168259541")
        assertTrue(info.name.isNotBlank())
        assertTrue(info.cover.startsWith("https://"))
        assertEquals("168259541", info.id)
        assertTrue(info.trackCount > 0 && info.playCount > 0)
        assertTrue(info.creator.isNotBlank())

        val songs = MiguSource.parsePlaylistSongs(Samples.text("mg_playlist_songs.json"))
        assertTrue("咪咕歌单歌曲应有结果", songs.size >= 3)
        assertTrue(songs.all { it.platform == Platform.MIGU && it.id.isNotBlank() && it.name.isNotBlank() })
        assertTrue(songs.any { it.cover.startsWith("https://") })
        assertTrue(songs.any { it.lyricUrl.startsWith("https://") })
    }

    @Test
    fun songPersistenceKeepsMiguFields() {
        val song = MiguSource.parseSearchSongs(Samples.text("mg_search_song.json")).first()
        val restored = LibraryStore.toSong(LibraryStore.fromSong(song))
        assertEquals(song, restored)
    }
}
