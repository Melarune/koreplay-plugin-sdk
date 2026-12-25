package com.github.tvbox.osc.mobile.ext.music.data

import com.github.tvbox.osc.mobile.ext.music.lyrics.LrcParser
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics
import com.github.tvbox.osc.mobile.ext.music.model.MusicSource
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.PlaylistDetail
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.SourceException
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 咪咕音乐。
 *
 * 搜索结果同时带 copyrightId（歌曲 id）与 18 位 contentId（官方 listenSong 取链必需），
 * 歌词使用结果附带的 lyricUrl 直链。咪咕暂未找到可用的公开榜单/歌单详情接口，因此不提供。
 */
internal class MiguSource : MusicSource {
    override val platform: Platform = Platform.MIGU

    override suspend fun searchSongs(keyword: String, page: Int): List<Song> = withContext(Dispatchers.IO) {
        val url = Http.url(SEARCH_URL, listOf(
            "text" to keyword,
            "pageNo" to (page + 1).toString(),
            "pageSize" to PAGE_SIZE.toString(),
            "searchSwitch" to SONG_SWITCH,
        ))
        parseSearchSongs(Http.get(url, HEADERS, timeoutSec = 10))
    }

    override suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist> = emptyList()

    override suspend fun ranks(): List<Rank> = emptyList()

    override suspend fun rankSongs(rank: Rank): List<Song> = throw SourceException("咪咕音乐暂不支持榜单")

    override suspend fun playlistSongs(id: String): PlaylistDetail = throw SourceException("咪咕音乐暂不支持歌单")

    override suspend fun lyrics(song: Song): Lyrics = withContext(Dispatchers.IO) {
        val direct = song.lyricUrl.takeIf { it.isNotBlank() }?.let { url ->
            runCatching { Http.get(url, HEADERS, timeoutSec = 8) }.getOrNull()
        }
        val text = direct?.takeIf { it.contains("[") } ?: fetchLyricBySearch(song)
        if (text.isNullOrBlank()) return@withContext Lyrics.EMPTY
        LrcParser.parse(LrcParser.unescapeHtml(text))
    }

    private fun fetchLyricBySearch(song: Song): String? {
        val keyword = listOf(song.name.trim(), song.artist.trim()).filter { it.isNotBlank() }.joinToString(" ")
        if (keyword.isBlank()) return null
        val url = Http.url(SEARCH_URL, listOf(
            "text" to keyword,
            "pageNo" to "1",
            "pageSize" to "5",
            "searchSwitch" to SONG_SWITCH,
        ))
        val root = runCatching { parseObject(Http.get(url, HEADERS, timeoutSec = 8)) }.getOrNull() ?: return null
        val list = root.obj("songResultData")?.arr("result") ?: return null
        val items = list.mapNotNull { it.takeIf { element -> element.isJsonObject }?.asJsonObject }
        val matched = items.firstOrNull { item ->
            val copyrightId = item.str("copyrightId")
            copyrightId.isNotBlank() && copyrightId == song.id
        } ?: items.firstOrNull { item ->
            val name = item.str("name").ifBlank { item.str("songName") }
            name.isNotBlank() && (name.contains(song.name, ignoreCase = true) || song.name.contains(name, ignoreCase = true))
        } ?: return null
        val lyricUrl = matched.str("lyricUrl")
        if (lyricUrl.isBlank()) return null
        return runCatching { Http.get(lyricUrl, HEADERS, timeoutSec = 8) }.getOrNull()
    }

    companion object {
        private const val SEARCH_URL = "https://pd.musicapp.migu.cn/MIGUM3.0/v1.0/content/search_all.do"
        private const val SONG_SWITCH = """{"song":1,"album":0,"singer":0,"tagSong":0,"mvSong":0,"songlist":0,"bestShow":0}"""
        private const val PAGE_SIZE = 30
        private val HEADERS = mapOf("Referer" to "https://music.migu.cn/")

        internal fun parseSearchSongs(response: String): List<Song> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.obj("songResultData")?.arr("result") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val copyrightId = item.str("copyrightId")
                val contentId = item.str("contentId")
                val id = copyrightId.ifBlank { contentId }.ifBlank { item.str("id") }
                if (id.isBlank()) return@mapNotNull null
                val name = item.str("name").ifBlank { item.str("songName") }.trim()
                if (name.isBlank()) return@mapNotNull null
                val artist = item.arr("singers")?.mapNotNull { singer ->
                    if (!singer.isJsonObject) return@mapNotNull null
                    val obj = singer.asJsonObject
                    obj.str("name").ifBlank { obj.str("singerName") }.trim().takeIf { it.isNotBlank() }
                }.orEmpty().joinToString(" / ").ifBlank { item.str("singerName").ifBlank { item.str("singer") } }
                val albumObj = item.arr("albums")?.firstOrNull { it.isJsonObject }?.asJsonObject
                val vipType = item.str("vipType")
                Song(
                    platform = Platform.MIGU,
                    id = id,
                    name = name,
                    artist = artist,
                    album = albumObj?.str("name").orEmpty(),
                    albumId = albumObj?.str("id").orEmpty(),
                    cover = pickCover(item),
                    vip = vipType.isNotBlank() && vipType != "0",
                    contentId = contentId,
                    lyricUrl = item.str("lyricUrl"),
                )
            }
        }

        private fun pickCover(item: JsonObject): String {
            val images = item.arr("imgItems")?.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val obj = element.asJsonObject
                val img = obj.str("img").ifBlank { obj.str("url") }.trim()
                if (img.isBlank()) null else obj.str("imgSizeType") to img
            }.orEmpty()
            val chosen = images.firstOrNull { it.first == "02" }?.second
                ?: images.firstOrNull()?.second
                ?: item.str("cover").ifBlank { item.str("albumPic") }
            if (chosen.isBlank()) return ""
            return if (chosen.startsWith("http://")) "https://" + chosen.removePrefix("http://") else chosen
        }
    }
}
