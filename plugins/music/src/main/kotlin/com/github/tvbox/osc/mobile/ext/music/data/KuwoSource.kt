package com.github.tvbox.osc.mobile.ext.music.data

import com.github.tvbox.osc.mobile.ext.music.model.LyricLine
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics
import com.github.tvbox.osc.mobile.ext.music.model.MusicSource
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.PlaylistDetail
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.SourceException
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 酷我音乐。 */
internal class KuwoSource : MusicSource {
    override val platform: Platform = Platform.KUWO

    override suspend fun searchSongs(keyword: String, page: Int): List<Song> = withContext(Dispatchers.IO) {
        val url = Http.url(SEARCH_URL, listOf(
            "all" to keyword,
            "ft" to "music",
            "rn" to PAGE_SIZE.toString(),
            "pn" to page.toString(),
            "rformat" to "json",
            "encoding" to "utf8",
            "mobi" to "1",
            "vipver" to "1",
        ))
        parseSearchSongs(Http.get(url, KUWO_HEADERS))
    }

    override suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist> = withContext(Dispatchers.IO) {
        val url = Http.url(PLAYLIST_SEARCH_URL, listOf(
            "key" to keyword,
            "pn" to page.toString(),
            "rn" to PAGE_SIZE.toString(),
            "httpsStatus" to "1",
        ))
        parseSearchPlaylists(Http.get(url, KUWO_HEADERS))
    }

    override suspend fun ranks(): List<Rank> = withContext(Dispatchers.IO) {
        parseRanks(Http.get(RANK_LIST_URL, KUWO_HEADERS))
    }

    override suspend fun rankSongs(rank: Rank): List<Song> = withContext(Dispatchers.IO) {
        // 酷我榜单歌曲接口单页最多 30 首：rn>=50 会直接返回 {"code":-1} 导致首页榜单为空，
        // 因此固定 rn=30 逐页拉取并去重。
        val songs = ArrayList<Song>()
        val seen = HashSet<String>()
        var page = 1
        while (page <= RANK_MAX_PAGES && songs.size < RANK_MAX_SONGS) {
            val url = Http.url(RANK_MUSIC_URL, listOf(
                "bangId" to rank.id,
                "pn" to page.toString(),
                "rn" to RANK_PAGE_SIZE.toString(),
                "httpsStatus" to "1",
            ))
            val items = parseRankSongs(Http.get(url, KUWO_HEADERS))
            if (items.isEmpty()) break
            var added = 0
            for (song in items) {
                if (seen.add(song.id)) {
                    songs.add(song)
                    added++
                }
            }
            if (added == 0 || items.size < RANK_PAGE_SIZE) break
            page++
        }
        songs
    }

    override suspend fun playlistSongs(id: String): PlaylistDetail = withContext(Dispatchers.IO) {
        val first = fetchPlaylist(id, 0)
        val songs = ArrayList(parseSongArray(first.arr("musicList")))
        val total = first.int("total", songs.size)
        var page = 1
        while (songs.size < total && songs.size < MAX_PLAYLIST_SONGS && page < MAX_PAGES) {
            val next = runCatching { fetchPlaylist(id, page) }.getOrNull() ?: break
            val items = parseSongArray(next.arr("musicList"))
            if (items.isEmpty()) break
            songs.addAll(items)
            page++
        }
        val playlist = Playlist(
            platform = Platform.KUWO,
            id = id,
            name = first.str("name").ifBlank { "酷我歌单" },
            cover = first.str("img").ifBlank { first.str("img500") },
            creator = first.str("uname").ifBlank { first.str("userName") },
            trackCount = if (total > 0) total else songs.size,
            playCount = first.lng("listencnt"),
            description = first.str("info").ifBlank { first.str("desc") }.trim(),
        )
        PlaylistDetail(playlist, songs)
    }

    override suspend fun lyrics(song: Song): Lyrics = withContext(Dispatchers.IO) {
        val primary = runCatching {
            val url = Http.url(LYRIC_URL, listOf("musicId" to song.id))
            parseLyrics(Http.get(url, KUWO_HEADERS))
        }.getOrNull()
        if (primary != null && !primary.isEmpty) return@withContext primary
        val fallback = runCatching {
            val url = Http.url(LYRIC_FALLBACK_URL, listOf("musicId" to song.id))
            parseLyrics(Http.get(url, KUWO_HEADERS))
        }.getOrNull()
        fallback ?: Lyrics.EMPTY
    }

    private fun fetchPlaylist(pid: String, page: Int): JsonObject {
        val url = Http.url(PLAYLIST_DETAIL_URL, listOf(
            "pid" to pid,
            "pn" to page.toString(),
            "rn" to PLAYLIST_PAGE_SIZE.toString(),
            "httpsStatus" to "1",
        ))
        val root = parseObject(Http.get(url, KUWO_HEADERS))
        if (root.int("code", 200) != 200) throw SourceException("酷我歌单接口错误")
        return root.obj("data") ?: throw SourceException("酷我歌单数据为空")
    }

    companion object {
        private const val SEARCH_URL = "https://search.kuwo.cn/r.s"
        private const val PLAYLIST_SEARCH_URL = "https://wapi.kuwo.cn/api/www/search/searchPlayListBykeyWord"
        private const val RANK_LIST_URL = "https://wapi.kuwo.cn/api/pc/bang/list?pn=1&rn=100&httpsStatus=1"
        private const val RANK_MUSIC_URL = "https://wapi.kuwo.cn/api/www/bang/bang/musicList"
        private const val PLAYLIST_DETAIL_URL = "https://wapi.kuwo.cn/api/www/playlist/playListInfo"
        private const val LYRIC_URL = "https://www.kuwo.cn/openapi/v1/www/lyric/getlyric"
        private const val LYRIC_FALLBACK_URL = "https://m.kuwo.cn/newh5/singles/songinfoandlrc"
        private const val COVER_PREFIX = "https://img1.kuwo.cn/star/albumcover/"
        private const val PAGE_SIZE = 30
        private const val PLAYLIST_PAGE_SIZE = 100
        private const val RANK_PAGE_SIZE = 30
        private const val RANK_MAX_PAGES = 4
        private const val RANK_MAX_SONGS = 100
        private const val MAX_PLAYLIST_SONGS = 300
        private const val MAX_PAGES = 4
        private val KUWO_HEADERS = mapOf("Referer" to "https://www.kuwo.cn/", "csrf" to "test")

        internal fun parseSearchSongs(response: String): List<Song> {
            val root = parseObject(response)
            val list = root.arr("abslist") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val rid = cleanNumericId(item.str("MUSICRID"))
                if (rid.isBlank()) return@mapNotNull null
                val pic = item.str("web_albumpic_short")
                Song(
                    platform = Platform.KUWO,
                    id = rid,
                    name = stripTags(item.str("SONGNAME")).ifBlank { "未知歌曲" },
                    artist = stripTags(item.str("ARTIST")),
                    album = stripTags(item.str("ALBUM")),
                    albumId = item.str("ALBUMID"),
                    cover = if (pic.isBlank()) "" else COVER_PREFIX + pic.trimStart('/'),
                    durationSec = item.int("DURATION"),
                    vip = item.str("PAY").contains("pay", ignoreCase = true) && item.str("PAY").isNotBlank(),
                )
            }
        }

        internal fun parseSearchPlaylists(response: String): List<Playlist> {
            val root = parseObject(response)
            val list = root.obj("data")?.arr("list") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                Playlist(
                    platform = Platform.KUWO,
                    id = id,
                    name = stripTags(item.str("name")).ifBlank { "未命名歌单" },
                    cover = item.str("img"),
                    creator = stripTags(item.str("uname")),
                    trackCount = item.int("total"),
                    playCount = item.lng("listencnt"),
                )
            }
        }

        internal fun parseRanks(response: String): List<Rank> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val result = ArrayList<Rank>()
            collectRanks(root, result)
            return result
        }

        private fun collectRanks(node: JsonObject, out: MutableList<Rank>) {
            val children = node.arr("child") ?: node.arr("children")
            if (children != null && children.size() > 0) {
                for (element in children) {
                    if (element.isJsonObject) collectRanks(element.asJsonObject, out)
                }
                return
            }
            // 顶层容器没有 sourceid，作为普通节点忽略
            val id = node.str("sourceid").ifBlank { node.str("id") }
            val name = node.str("name").ifBlank { node.str("disname") }
            if (id.isBlank() || name.isBlank()) return
            out.add(
                Rank(
                    platform = Platform.KUWO,
                    id = id,
                    name = stripTags(name),
                    cover = node.str("pic").ifBlank { node.str("pic2") }.ifBlank { node.str("pic5") },
                    description = node.str("intro"),
                ),
            )
        }

        internal fun parseRankSongs(response: String): List<Song> {
            val root = parseObject(response)
            val data = root.obj("data") ?: return emptyList()
            return parseSongArray(data.arr("musicList"))
        }

        internal fun parsePlaylistDetail(response: String): PlaylistDetail {
            val data = parseObject(response).obj("data") ?: throw SourceException("酷我歌单数据为空")
            val songs = parseSongArray(data.arr("musicList"))
            val total = data.int("total", songs.size)
            return PlaylistDetail(
                playlist = Playlist(
                    platform = Platform.KUWO,
                    id = data.str("id"),
                    name = data.str("name").ifBlank { "酷我歌单" },
                    cover = data.str("img").ifBlank { data.str("img500") },
                    creator = data.str("uname").ifBlank { data.str("userName") },
                    trackCount = if (total > 0) total else songs.size,
                    playCount = data.lng("listencnt"),
                    description = data.str("info").ifBlank { data.str("desc") }.trim(),
                ),
                songs = songs,
            )
        }

        internal fun parseSongArray(array: JsonArray?): List<Song> {
            if (array == null) return emptyList()
            return array.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val rid = item.str("rid").ifBlank { cleanNumericId(item.str("musicrid")) }
                if (rid.isBlank()) return@mapNotNull null
                val cover = item.str("pic").ifBlank { item.str("albumpic") }.ifBlank { item.str("pic120") }
                Song(
                    platform = Platform.KUWO,
                    id = rid,
                    name = stripTags(item.str("name")).ifBlank { "未知歌曲" },
                    artist = stripTags(item.str("artist")),
                    album = stripTags(item.str("album")),
                    albumId = item.str("albumid"),
                    cover = cover,
                    durationSec = item.int("duration"),
                    vip = item.bool("isListenFee"),
                )
            }
        }

        internal fun parseLyrics(response: String): Lyrics {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return Lyrics.EMPTY
            val list = root.obj("data")?.arr("lrclist") ?: root.arr("lrclist") ?: return Lyrics.EMPTY
            val lines = ArrayList<LyricLine>()
            for (element in list) {
                if (!element.isJsonObject) continue
                val item = element.asJsonObject
                val seconds = item.str("time").toDoubleOrNull() ?: continue
                val text = item.str("lineLyric").trim()
                if (text.isEmpty()) continue
                lines.add(LyricLine((seconds * 1000).toLong(), text))
            }
            lines.sortBy { it.timeMs }
            return if (lines.isEmpty()) Lyrics.EMPTY else Lyrics(lines)
        }

        private fun stripTags(text: String): String =
            text.replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").trim()
    }
}
