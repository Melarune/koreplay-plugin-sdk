package com.github.tvbox.osc.mobile.ext.music.data

import com.github.tvbox.osc.mobile.ext.music.lyrics.LrcParser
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

/** QQ 音乐（移动端 musicu 接口）。 */
internal class QQSource : MusicSource {
    override val platform: Platform = Platform.QQ

    override suspend fun searchSongs(keyword: String, page: Int): List<Song> = withContext(Dispatchers.IO) {
        parseSearchSongs(search(keyword, page, 7))
    }

    override suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist> = withContext(Dispatchers.IO) {
        parseSearchPlaylists(search(keyword, page, 3))
    }

    override suspend fun ranks(): List<Rank> = withContext(Dispatchers.IO) {
        parseRanks(fetchRaw("req_0", TOPLIST_COMM, "musicToplist.ToplistInfoServer", "GetAll", JsonObject()))
    }

    override suspend fun rankSongs(rank: Rank): List<Song> = withContext(Dispatchers.IO) {
        val songs = ArrayList<Song>()
        var offset = 0
        while (songs.size < MAX_RANK_SONGS) {
            val param = JsonObject().apply {
                addProperty("topId", rank.id.toIntOrNull() ?: 62)
                addProperty("offset", offset)
                addProperty("num", RANK_PAGE_SIZE)
                addProperty("period", "")
            }
            val page = runCatching {
                parseRankSongs(fetchRaw("req_0", TOPLIST_COMM, "musicToplist.ToplistInfoServer", "GetDetail", param))
            }.getOrDefault(emptyList())
            if (page.isEmpty()) break
            songs.addAll(page)
            if (page.size < RANK_PAGE_SIZE) break
            offset += RANK_PAGE_SIZE
        }
        if (songs.isEmpty()) {
            runCatching { parseLegacyToplist(fetchLegacyToplist(rank.id)) }.getOrDefault(emptyList())
        } else {
            songs
        }
    }

    override suspend fun playlistSongs(id: String): PlaylistDetail = withContext(Dispatchers.IO) {
        val first = fetchPlaylistData(id, 0, PLAYLIST_PAGE_SIZE)
        val detail = parsePlaylistData(first)
        val total = detail.playlist.trackCount
        if (total <= detail.songs.size) return@withContext detail
        val songs = ArrayList<Song>(detail.songs)
        var begin = PLAYLIST_PAGE_SIZE
        while (songs.size < total && songs.size < MAX_PLAYLIST_SONGS) {
            val next = runCatching { fetchPlaylistData(id, begin, PLAYLIST_PAGE_SIZE) }.getOrNull() ?: break
            val page = parseSongArray(next.arr("songlist"))
            if (page.isEmpty()) break
            songs.addAll(page)
            begin += PLAYLIST_PAGE_SIZE
        }
        detail.copy(songs = songs)
    }

    override suspend fun lyrics(song: Song): Lyrics = withContext(Dispatchers.IO) {
        val url = Http.url(LYRIC_URL, listOf(
            "songmid" to song.id,
            "pcachetime" to System.currentTimeMillis().toString(),
            "g_tk" to "5381",
            "loginUin" to "0",
            "hostUin" to "0",
            "format" to "json",
            "inCharset" to "utf8",
            "outCharset" to "utf-8",
            "notice" to "0",
            "platform" to "yqq.json",
            "needNewCode" to "0",
            "nobase64" to "1",
        ))
        val text = Http.get(url, QQ_HEADERS)
        parseLyrics(text)
    }

    private fun search(keyword: String, page: Int, type: Int): String {
        val param = JsonObject().apply {
            addProperty("grp", 1)
            addProperty("num_per_page", PAGE_SIZE)
            addProperty("page_num", page + 1)
            addProperty("query", keyword)
            addProperty("search_type", type)
            addProperty("highlight", 0)
            addProperty("nqc_flag", 0)
            addProperty("searchid", System.currentTimeMillis().toString())
        }
        return fetchRaw("req_1", SEARCH_COMM, "music.search.SearchCgiService", "DoSearchForQQMusicMobile", param)
    }

    private fun fetchLegacyToplist(topId: String): String {
        val url = Http.url(LEGACY_TOPLIST_URL, listOf(
            "topid" to topId,
            "num" to "100",
            "format" to "json",
            "inCharset" to "utf8",
            "outCharset" to "utf-8",
            "notice" to "0",
            "platform" to "yqq.json",
            "needNewCode" to "0",
        ))
        return Http.get(url, QQ_HEADERS)
    }

    private fun fetchPlaylistData(disstid: String, begin: Int, count: Int): JsonObject {
        val param = JsonObject().apply {
            addProperty("disstid", disstid.toLongOrNull() ?: 0L)
            addProperty("dirid", 0)
            addProperty("onlysonglist", 0)
            addProperty("song_begin", begin)
            addProperty("song_num", count)
            addProperty("userinfo", 1)
            addProperty("orderlist", 1)
            addProperty("pic_dpi", 800)
        }
        val raw = fetchRaw("req_0", TOPLIST_COMM, "srf_diss_info.DissInfoServer", "CgiGetDiss", param)
        return parseObject(raw).obj("req_0")?.obj("data") ?: throw SourceException("QQ 歌单数据为空")
    }

    /** 请求 musicu 并返回完整响应文本；req 节点 code 非 0 时抛出异常。 */
    private fun fetchRaw(reqKey: String, comm: JsonObject, module: String, method: String, param: JsonObject): String {
        val payload = JsonObject().apply {
            add("comm", comm)
            add(reqKey, JsonObject().apply {
                addProperty("module", module)
                addProperty("method", method)
                add("param", param)
            })
        }
        val url = Http.url(MUSICU_URL, listOf("data" to payload.toString()))
        val text = Http.get(url, QQ_HEADERS)
        val root = parseObject(text)
        val request = root.obj(reqKey) ?: throw SourceException("QQ 接口无响应")
        val code = request.int("code", 0)
        if (code != 0) throw SourceException("QQ 接口错误($code)")
        return text
    }

    companion object {
        private const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        private const val LYRIC_URL = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg"
        private const val LEGACY_TOPLIST_URL = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg"
        private const val PAGE_SIZE = 30
        private const val RANK_PAGE_SIZE = 50
        private const val MAX_RANK_SONGS = 100
        private const val PLAYLIST_PAGE_SIZE = 100
        private const val MAX_PLAYLIST_SONGS = 300
        private val QQ_HEADERS = mapOf("Referer" to "https://y.qq.com/")

        private val SEARCH_COMM = JsonObject().apply {
            addProperty("ct", 11)
            addProperty("cv", 10030020)
            addProperty("g_tk", 5381)
            addProperty("uin", "0")
            addProperty("format", "json")
            addProperty("platform", "h5")
            addProperty("needNewCode", 1)
        }
        private val TOPLIST_COMM = JsonObject().apply {
            addProperty("ct", 24)
            addProperty("cv", 0)
        }

        internal fun coverUrl(albumMid: String): String =
            if (albumMid.isBlank()) "" else "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"

        internal fun parseSearchSongs(response: String): List<Song> {
            val body = parseObject(response).obj("req_1")?.obj("data")?.obj("body") ?: return emptyList()
            return parseSongArray(body.arr("item_song"))
        }

        internal fun parseSearchPlaylists(response: String): List<Playlist> {
            val body = parseObject(response).obj("req_1")?.obj("data")?.obj("body") ?: return emptyList()
            val items = body.arr("item_songlist") ?: return emptyList()
            return items.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("dissid")
                if (id.isBlank()) return@mapNotNull null
                Playlist(
                    platform = Platform.QQ,
                    id = id,
                    name = stripTags(item.str("dissname")).trim().ifBlank { "未命名歌单" },
                    cover = item.str("logo"),
                    creator = item.str("nickname"),
                    trackCount = item.int("songnum"),
                    playCount = item.lng("listennum"),
                    description = stripTags(item.str("description")).trim(),
                )
            }
        }

        internal fun parseRanks(response: String): List<Rank> {
            val data = parseObject(response).obj("req_0")?.obj("data") ?: return emptyList()
            val groups = data.arr("group") ?: return emptyList()
            val result = ArrayList<Rank>()
            for (groupElement in groups) {
                if (!groupElement.isJsonObject) continue
                val toplists = groupElement.asJsonObject.arr("toplist") ?: continue
                for (element in toplists) {
                    if (!element.isJsonObject) continue
                    val item = element.asJsonObject
                    val id = item.str("topId")
                    if (id.isBlank()) continue
                    result.add(
                        Rank(
                            platform = Platform.QQ,
                            id = id,
                            name = stripTags(item.str("title")).trim().ifBlank { "榜单" },
                            cover = item.str("headPicUrl"),
                            updateTime = item.str("updateTime").ifBlank { item.str("period") },
                            description = item.str("intro"),
                        ),
                    )
                }
            }
            return result
        }

        internal fun parseRankSongs(response: String): List<Song> {
            val data = parseObject(response).obj("req_0")?.obj("data") ?: return emptyList()
            return parseSongArray(data.arr("songInfoList"))
        }

        internal fun parseLegacyToplist(response: String): List<Song> {
            val list = parseObject(response).arr("songlist") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val data = element.asJsonObject.obj("data") ?: return@mapNotNull null
                val mid = data.str("songmid")
                if (mid.isBlank()) return@mapNotNull null
                val albumMid = data.str("albummid")
                Song(
                    platform = Platform.QQ,
                    id = mid,
                    name = stripTags(data.str("songname").ifBlank { data.str("songorig") }).trim(),
                    artist = joinSingers(data.arr("singer")),
                    album = stripTags(data.str("albumname")).trim(),
                    albumId = albumMid,
                    cover = coverUrl(albumMid),
                    durationSec = data.int("interval"),
                    mediaMid = data.str("strMediaMid").ifBlank { mid },
                )
            }
        }

        internal fun parsePlaylistData(data: JsonObject): PlaylistDetail {
            val dirinfo = data.obj("dirinfo") ?: JsonObject()
            val songs = parseSongArray(data.arr("songlist"))
            val total = dirinfo.int("songnum", data.int("total_song_num", songs.size))
            return PlaylistDetail(
                playlist = Playlist(
                    platform = Platform.QQ,
                    id = dirinfo.str("id"),
                    name = stripTags(dirinfo.str("title")).trim().ifBlank { "QQ音乐歌单" },
                    cover = dirinfo.str("picurl"),
                    creator = dirinfo.str("host_nick").ifBlank { dirinfo.str("creator") },
                    trackCount = if (total > 0) total else songs.size,
                    playCount = dirinfo.lng("listennum"),
                    description = dirinfo.str("desc").trim(),
                ),
                songs = songs,
            )
        }

        internal fun parsePlaylistDetail(response: String): PlaylistDetail {
            val data = parseObject(response).obj("req_0")?.obj("data") ?: throw SourceException("QQ 歌单数据为空")
            return parsePlaylistData(data)
        }

        internal fun parseLyrics(response: String): Lyrics {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return Lyrics.EMPTY
            val lrc = LrcParser.unescapeHtml(root.str("lyric"))
            val trans = LrcParser.unescapeHtml(root.str("trans"))
            return LrcParser.parse(lrc, trans)
        }

        internal fun parseSongArray(array: JsonArray?): List<Song> {
            if (array == null) return emptyList()
            return array.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                songFromItem(element.asJsonObject)
            }
        }

        private fun songFromItem(item: JsonObject): Song? {
            val mid = item.str("mid").ifBlank { item.str("songmid") }
            if (mid.isBlank()) return null
            val album = item.obj("album")
            val albumMid = album?.str("mid").orEmpty()
            val mediaMid = item.obj("file")?.str("media_mid").orEmpty()
            val name = stripTags(item.str("name").ifBlank { item.str("title") }).trim()
            return Song(
                platform = Platform.QQ,
                id = mid,
                name = name.ifBlank { "未知歌曲" },
                artist = joinSingers(item.arr("singer")),
                album = stripTags(album?.str("name")?.ifBlank { album.str("title") }.orEmpty()).trim(),
                albumId = albumMid,
                cover = coverUrl(albumMid),
                durationSec = item.int("interval"),
                mediaMid = mediaMid.ifBlank { mid },
            )
        }

        private fun joinSingers(array: JsonArray?): String {
            if (array == null) return ""
            return array.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val obj = element.asJsonObject
                obj.str("name").ifBlank { obj.str("title") }.let(::stripTags).trim().ifBlank { null }
            }.joinToString(" / ")
        }

        private fun stripTags(text: String): String =
            text.replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ")
    }
}
