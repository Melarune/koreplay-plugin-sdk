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
 * 搜索、榜单（rank-index + rank-info）、歌单搜索（search_all.do songlist）、歌单详情
 * （resourceinfo + resource/playlist/song）均接入咪咕公开接口；搜索结果同时带 copyrightId（歌曲 id）
 * 与 18 位 contentId（官方 listenSong 取链必需），歌词优先使用接口附带的 lrcUrl 直链。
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

    override suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist> = withContext(Dispatchers.IO) {
        val url = Http.url(SEARCH_URL, listOf(
            "ua" to "Android_migu",
            "version" to "5.0.1",
            "text" to keyword,
            "pageNo" to (page + 1).toString(),
            "pageSize" to PLAYLIST_PAGE_SIZE.toString(),
            "searchSwitch" to PLAYLIST_SWITCH,
        ))
        parseSearchPlaylists(Http.get(url, API_HEADERS, timeoutSec = 10))
    }

    override suspend fun ranks(): List<Rank> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (url in RANK_INDEX_URLS) {
            val result = runCatching { parseRanks(Http.get(url, API_HEADERS, timeoutSec = 10)) }
            val list = result.getOrNull()
            if (!list.isNullOrEmpty()) return@withContext list
            result.exceptionOrNull()?.let { lastError = it }
        }
        if (lastError != null) throw SourceException(lastError?.message ?: "咪咕榜单加载失败", lastError)
        emptyList()
    }

    override suspend fun rankSongs(rank: Rank): List<Song> = withContext(Dispatchers.IO) {
        val songs = ArrayList<Song>()
        val seen = HashSet<String>()
        var pageNo = 1
        var hasNext = true
        while (hasNext && pageNo <= RANK_MAX_PAGES && songs.size < RANK_MAX_SONGS) {
            val url = Http.url(RANK_INFO_URL, listOf(
                "pageNo" to pageNo.toString(),
                "rankId" to rank.id,
            ))
            val data = parseObject(Http.get(url, API_HEADERS, timeoutSec = 10)).obj("data") ?: break
            val items = parseRankSongsArray(data)
            if (items.isEmpty()) break
            for (song in items) {
                if (seen.add(song.id)) songs.add(song)
            }
            hasNext = data.bool("hasNextPage", false)
            pageNo++
        }
        songs
    }

    override suspend fun playlistSongs(id: String): PlaylistDetail = withContext(Dispatchers.IO) {
        val playlist = runCatching {
            val url = Http.url(RESOURCE_INFO_URL, listOf(
                "needSimple" to "00",
                "resourceType" to "2021",
                "resourceId" to id,
            ))
            parsePlaylistInfo(Http.get(url, API_HEADERS, timeoutSec = 10), id)
        }.getOrNull() ?: Playlist(platform = Platform.MIGU, id = id, name = "咪咕歌单")

        val songs = ArrayList<Song>()
        val seen = HashSet<String>()
        var pageNo = 1
        var total = playlist.trackCount
        while (pageNo <= PLAYLIST_MAX_PAGES && songs.size < MAX_PLAYLIST_SONGS) {
            val url = Http.url(PLAYLIST_SONGS_URL, listOf(
                "pageNo" to pageNo.toString(),
                "pageSize" to PLAYLIST_SONGS_PAGE_SIZE.toString(),
                "playlistId" to id,
            ))
            val data = parseObject(Http.get(url, API_HEADERS, timeoutSec = 12)).obj("data") ?: break
            val items = parsePlaylistSongsArray(data)
            if (items.isEmpty()) break
            for (song in items) {
                if (seen.add(song.id)) songs.add(song)
            }
            val totalCount = data.int("totalCount", 0)
            if (totalCount > 0) total = totalCount
            if (items.size < PLAYLIST_SONGS_PAGE_SIZE || (total > 0 && songs.size >= total)) break
            pageNo++
        }
        val finalPlaylist = playlist.copy(trackCount = if (total > 0) total else songs.size)
        PlaylistDetail(finalPlaylist, songs)
    }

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
        private const val RANK_INFO_URL = "https://app.c.nf.migu.cn/bmw/rank/rank-info/v1.0"
        private const val RESOURCE_INFO_URL = "https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/resourceinfo.do"
        private const val PLAYLIST_SONGS_URL = "https://app.c.nf.migu.cn/MIGUM3.0/resource/playlist/song/v2.0"
        private const val MIGU_IMG_HOST = "https://d.musicapp.migu.cn"
        private val RANK_INDEX_URLS = listOf(
            "https://app.u.nf.migu.cn/bmw/rank/rank-index/v2.0",
            "https://app.c.nf.migu.cn/pc/bmw/rank/rank-index/v1.0",
        )
        private const val SONG_SWITCH = """{"song":1,"album":0,"singer":0,"tagSong":0,"mvSong":0,"songlist":0,"bestShow":0}"""
        private const val PLAYLIST_SWITCH = """{"song":0,"album":0,"singer":0,"tagSong":0,"mvSong":0,"songlist":1,"bestShow":1}"""
        private const val PAGE_SIZE = 30
        private const val PLAYLIST_PAGE_SIZE = 20
        private const val PLAYLIST_SONGS_PAGE_SIZE = 50
        private const val RANK_MAX_PAGES = 2
        private const val RANK_MAX_SONGS = 100
        private const val PLAYLIST_MAX_PAGES = 6
        private const val MAX_PLAYLIST_SONGS = 300
        private val HEADERS = mapOf("Referer" to "https://music.migu.cn/")
        private val API_HEADERS = mapOf(
            "Referer" to "https://music.migu.cn/",
            "User-Agent" to "Mozilla/5.0 (iPhone; CPU iPhone OS 9_1 like Mac OS X) AppleWebKit/601.1.46 (KHTML, like Gecko) Version/9.0 Mobile/13B143 Safari/601.1",
        )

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

        /** 解析榜单目录：data.contents 为分组列表，每组 style 为分组名、contents 为榜单条目。 */
        internal fun parseRanks(response: String): List<Rank> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val data = root.obj("data") ?: return emptyList()
            val groups = data.arr("contents") ?: return emptyList()
            val out = ArrayList<Rank>()
            val seen = HashSet<String>()
            for (groupElement in groups) {
                if (!groupElement.isJsonObject) continue
                val group = groupElement.asJsonObject
                val style = group.str("style").trim()
                val items = group.arr("contents") ?: continue
                for (itemElement in items) {
                    if (!itemElement.isJsonObject) continue
                    val item = itemElement.asJsonObject
                    val id = item.str("rankId").ifBlank { item.str("id") }.trim()
                    val name = stripHtml(item.str("rankName").ifBlank { item.str("name") })
                    if (id.isBlank() || name.isBlank() || !seen.add(id)) continue
                    out.add(
                        Rank(
                            platform = Platform.MIGU,
                            id = id,
                            name = name,
                            cover = normalizeUrl(item.str("imageUrl").ifBlank { item.str("img") }),
                            updateTime = item.str("updateTime"),
                            description = if (style.isNotBlank()) "咪咕音乐 · $style" else item.str("desc"),
                        ),
                    )
                }
            }
            return out
        }

        /** 解析榜单歌曲：data.contents 每项的 songData 为 JSON 字符串。 */
        internal fun parseRankSongs(response: String): List<Song> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val data = root.obj("data") ?: return emptyList()
            return parseRankSongsArray(data)
        }

        private fun parseRankSongsArray(data: JsonObject): List<Song> {
            val list = data.arr("contents") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val songData = item.str("songData")
                    .takeIf { it.isNotBlank() }
                    ?.let { raw -> runCatching { parseObject(raw) }.getOrNull() }
                parseMiguSong(songData, item)
            }
        }

        internal fun parseSearchPlaylists(response: String): List<Playlist> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.obj("songListResultData")?.arr("result") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("id").ifBlank { item.str("musicListId") }.trim()
                if (id.isBlank()) return@mapNotNull null
                val name = stripHtml(item.str("name")).ifBlank { "咪咕歌单" }
                val tags = item.arr("ts")?.mapNotNull { tag ->
                    tag.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotBlank() }
                }.orEmpty()
                Playlist(
                    platform = Platform.MIGU,
                    id = id,
                    name = name,
                    cover = normalizeUrl(item.str("musicListPicUrl").ifBlank { item.str("img") }),
                    creator = item.str("ownerName").ifBlank { item.str("userName") }.ifBlank { item.str("creator") },
                    trackCount = item.int("musicNum"),
                    playCount = item.lng("playNum"),
                    description = item.str("tsDesc").ifBlank { tags.joinToString(" · ") },
                )
            }
        }

        internal fun parsePlaylistInfo(response: String, id: String): Playlist {
            val fallback = Playlist(platform = Platform.MIGU, id = id, name = "咪咕歌单")
            val root = runCatching { parseObject(response) }.getOrNull() ?: return fallback
            val item = root.arr("resource")?.firstOrNull { it.isJsonObject }?.asJsonObject ?: return fallback
            val cover = item.obj("imgItem")?.str("img").orEmpty().ifBlank { item.str("originalImgUrl") }
            return Playlist(
                platform = Platform.MIGU,
                id = item.str("musicListId").ifBlank { id },
                name = stripHtml(item.str("title")).ifBlank { "咪咕歌单" },
                cover = normalizeUrl(cover),
                creator = item.str("ownerName").ifBlank { item.str("userName") },
                trackCount = item.int("musicNum"),
                playCount = item.obj("opNumItem")?.lng("playNum", 0L) ?: 0L,
                description = item.str("summary").replace("\\n", "\n").trim(),
            )
        }

        internal fun parsePlaylistSongs(response: String): List<Song> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val data = root.obj("data") ?: return emptyList()
            return parsePlaylistSongsArray(data)
        }

        private fun parsePlaylistSongsArray(data: JsonObject): List<Song> {
            val list = data.arr("songList") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                parseMiguSong(item, item)
            }
        }

        private fun parseMiguSong(primary: JsonObject?, fallback: JsonObject? = null): Song? {
            val src = primary ?: fallback ?: return null
            val fb = fallback ?: src
            val copyrightId = src.str("copyrightId").ifBlank { fb.str("copyrightId") }
            val contentId = src.str("contentId").ifBlank { fb.str("contentId") }.ifBlank { fb.str("resId") }
            val id = copyrightId.ifBlank { contentId }.ifBlank { src.str("songId") }.ifBlank { fb.str("songId") }.trim()
            if (id.isBlank()) return null
            val name = src.str("songName").ifBlank { src.str("name") }
                .ifBlank { fb.str("songName") }.ifBlank { fb.str("txt") }.ifBlank { fb.str("name") }.trim()
            if (name.isBlank()) return null
            val artist = parseArtist(src, fb)
            val album = src.str("album").ifBlank { fb.str("album") }.ifBlank { fb.str("txt3") }.trim()
            val albumId = src.str("albumId").ifBlank { fb.str("albumId") }
            val cover = normalizeUrl(
                src.str("img1").ifBlank { src.str("img") }
                    .ifBlank { fb.str("img") }.ifBlank { fb.str("img1") },
            )
            val duration = src.int("duration", 0).let { if (it > 0) it else fb.int("duration", 0) }
            val lyricUrl = src.str("lrcUrl").ifBlank { src.str("mrcUrl") }.ifBlank { src.str("lyricUrl") }
                .ifBlank { fb.str("lrcUrl") }.ifBlank { fb.str("lyricUrl") }
            return Song(
                platform = Platform.MIGU,
                id = id,
                name = stripHtml(name),
                artist = artist,
                album = album,
                albumId = albumId.trim(),
                cover = cover,
                durationSec = duration,
                vip = isVip(src, fb),
                contentId = contentId.trim(),
                lyricUrl = lyricUrl.trim(),
            )
        }

        private fun parseArtist(primary: JsonObject, fallback: JsonObject): String {
            for (obj in listOf(primary, fallback)) {
                val list = obj.arr("singerList") ?: obj.arr("singers") ?: continue
                val names = list.mapNotNull { element ->
                    if (!element.isJsonObject) return@mapNotNull null
                    val item = element.asJsonObject
                    item.str("name").ifBlank { item.str("singerName") }.trim().takeIf { it.isNotBlank() }
                }
                if (names.isNotEmpty()) return names.joinToString(" / ")
            }
            return primary.str("artist").ifBlank { primary.str("singer") }.ifBlank { primary.str("singerName") }
                .ifBlank { primary.str("txt2") }
                .ifBlank { fallback.str("artist") }.ifBlank { fallback.str("singer") }
                .ifBlank { fallback.str("singerName") }.ifBlank { fallback.str("txt2") }
                .trim()
        }

        private fun isVip(primary: JsonObject, fallback: JsonObject): Boolean {
            for (obj in listOf(primary, fallback)) {
                val tags = obj.arr("showTags") ?: obj.arr("showLabels")
                if (tags != null && tags.any { it.isJsonPrimitive && it.asString.lowercase().contains("vip") }) {
                    return true
                }
                val vip = obj.str("vip")
                if (vip == "1" || vip.equals("true", ignoreCase = true)) return true
            }
            return false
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
            return normalizeUrl(chosen)
        }

        private fun normalizeUrl(raw: String): String {
            val value = raw.trim()
            if (value.isEmpty()) return ""
            if (value.startsWith("//")) return "https:$value"
            if (value.startsWith("/")) return MIGU_IMG_HOST + value
            if (value.startsWith("http://")) return "https://" + value.removePrefix("http://")
            return value
        }

        private fun stripHtml(text: String): String =
            text.replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").trim()
    }
}
