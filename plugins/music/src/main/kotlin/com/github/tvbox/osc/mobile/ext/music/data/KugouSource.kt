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
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64

/** 酷狗音乐。歌曲 id 为音频 hash（小写 32 位）。 */
internal class KugouSource : MusicSource {
    override val platform: Platform = Platform.KUGOU

    override suspend fun searchSongs(keyword: String, page: Int): List<Song> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (base in SEARCH_ENDPOINTS) {
            val url = Http.url(base, listOf(
                "format" to "json",
                "keyword" to keyword,
                "page" to (page + 1).toString(),
                "pagesize" to PAGE_SIZE.toString(),
                "showtype" to "1",
            ))
            try {
                return@withContext parseSearchSongs(Http.get(url, HEADERS))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw SourceException("酷狗搜索失败", lastError)
    }

    override suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (base in PLAYLIST_SEARCH_ENDPOINTS) {
            val url = Http.url(base, listOf(
                "format" to "json",
                "keyword" to keyword,
                "page" to (page + 1).toString(),
                "pagesize" to PAGE_SIZE.toString(),
                "version" to "9108",
            ))
            try {
                return@withContext parseSearchPlaylists(Http.get(url, HEADERS))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw SourceException("酷狗歌单搜索失败", lastError)
    }

    override suspend fun ranks(): List<Rank> = withContext(Dispatchers.IO) {
        parseRanks(Http.get(RANK_LIST_URL, HEADERS, timeoutSec = 20))
    }

    override suspend fun rankSongs(rank: Rank): List<Song> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        for (rankType in RANK_TYPES) {
            val url = Http.url(RANK_SONG_URL, listOf(
                "version" to "9108",
                "ranktype" to rankType.toString(),
                "rankid" to rank.id,
                "page" to "1",
                "pagesize" to "100",
                "area_code" to "1",
                "apiver" to "6",
                "with_cover" to "1",
            ))
            try {
                val songs = parseRankSongs(Http.get(url, HEADERS, timeoutSec = 20))
                if (songs.isNotEmpty()) return@withContext songs
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
        }
        if (lastError != null) throw SourceException("酷狗榜单加载失败", lastError)
        emptyList()
    }

    override suspend fun playlistSongs(id: String): PlaylistDetail = withContext(Dispatchers.IO) {
        val meta = runCatching { fetchSpecialInfo(id) }.getOrNull()
        val songs = ArrayList<Song>()
        var total = meta?.int("songcount", 0) ?: 0
        var page = 1
        while (songs.size < MAX_PLAYLIST_SONGS && page <= MAX_PLAYLIST_PAGES) {
            val url = Http.url(SPECIAL_SONG_URL, listOf(
                "specialid" to id,
                "page" to page.toString(),
                "pagesize" to PLAYLIST_PAGE_SIZE.toString(),
                "version" to "9108",
                "apiver" to "6",
            ))
            val batch = parseSpecialSongs(Http.get(url, HEADERS, timeoutSec = 20))
            if (batch.isEmpty()) break
            songs.addAll(batch)
            if (total <= 0 && batch.size < PLAYLIST_PAGE_SIZE) break
            if (total > 0 && songs.size >= total) break
            if (batch.size < PLAYLIST_PAGE_SIZE) break
            page++
        }
        if (songs.isEmpty()) throw SourceException("酷狗歌单为空或已失效")
        val playlist = Playlist(
            platform = Platform.KUGOU,
            id = id,
            name = stripTags(meta?.str("specialname").orEmpty()).ifBlank { "酷狗歌单" },
            cover = fixCover(meta?.str("imgurl").orEmpty(), 400),
            creator = stripTags(meta?.str("nickname").orEmpty()),
            trackCount = if (total > 0) total else songs.size,
            playCount = meta?.lng("playcount", 0L) ?: 0L,
            description = normalizeDescription(meta?.str("intro").orEmpty()),
        )
        PlaylistDetail(playlist, songs)
    }

    override suspend fun lyrics(song: Song): Lyrics = withContext(Dispatchers.IO) {
        val keyword = listOf(song.artist.trim(), song.name.trim()).filter { it.isNotBlank() }.joinToString(" - ")
        val searchUrl = Http.url(LYRIC_SEARCH_URL, listOf(
            "ver" to "1",
            "man" to "yes",
            "client" to "pc",
            "keyword" to keyword.ifBlank { song.id },
            "duration" to (song.durationSec * 1000L).toString(),
            "hash" to song.id,
        ))
        val searchBody = runCatching { Http.get(searchUrl, HEADERS, timeoutSec = 6) }.getOrNull() ?: return@withContext Lyrics.EMPTY
        val candidate = pickLyricCandidate(searchBody, song) ?: return@withContext Lyrics.EMPTY
        val downloadUrl = Http.url(LYRIC_DOWNLOAD_URL, listOf(
            "ver" to "1",
            "client" to "pc",
            "id" to candidate.id,
            "accesskey" to candidate.accessKey,
            "fmt" to "lrc",
            "charset" to "utf8",
        ))
        val downloadBody = runCatching { Http.get(downloadUrl, HEADERS, timeoutSec = 6) }.getOrNull()
            ?: return@withContext Lyrics.EMPTY
        parseLyrics(downloadBody)
    }

    private fun fetchSpecialInfo(id: String): JsonObject? {
        val url = Http.url(SPECIAL_INFO_URL, listOf(
            "specialid" to id,
            "page" to "1",
            "pagesize" to "1",
            "version" to "9108",
            "apiver" to "6",
        ))
        return parseObject(Http.get(url, HEADERS, timeoutSec = 10)).obj("data")
    }

    internal data class LyricCandidate(val id: String, val accessKey: String, val song: String, val singer: String)

    companion object {
        private const val SEARCH_PRIMARY = "https://mobilecdn.kugou.com/api/v3/search/song"
        private const val SEARCH_FALLBACK = "https://mobilecdnbj.kugou.com/api/v3/search/song"
        private val SEARCH_ENDPOINTS = listOf(SEARCH_PRIMARY, SEARCH_FALLBACK)

        private const val PLAYLIST_SEARCH_URL = "https://msearch.kugou.com/api/v3/search/special"
        private const val PLAYLIST_SEARCH_FALLBACK = "https://mobileservice.kugou.com/api/v3/search/special"
        private val PLAYLIST_SEARCH_ENDPOINTS = listOf(PLAYLIST_SEARCH_URL, PLAYLIST_SEARCH_FALLBACK)

        private const val RANK_LIST_URL =
            "https://mobileservice.kugou.com/api/v5/rank/list?version=9108&plat=0&showtype=2&parentid=0&apiver=6&area_code=1&withsong=1"
        private const val RANK_SONG_URL = "https://mobileservice.kugou.com/api/v3/rank/song"
        private val RANK_TYPES = listOf(1, 2, 0)

        private const val SPECIAL_INFO_URL = "https://mobileservice.kugou.com/api/v5/special/info"
        private const val SPECIAL_SONG_URL = "https://mobileservice.kugou.com/api/v3/special/song"

        private const val LYRIC_SEARCH_URL = "http://lyrics.kugou.com/search"
        private const val LYRIC_DOWNLOAD_URL = "http://lyrics.kugou.com/download"

        private const val PAGE_SIZE = 30
        private const val PLAYLIST_PAGE_SIZE = 100
        private const val MAX_PLAYLIST_SONGS = 300
        private const val MAX_PLAYLIST_PAGES = 4
        private val HEADERS = mapOf("Referer" to "https://www.kugou.com/")

        internal fun fixCover(raw: String, size: Int = 240): String {
            if (raw.isBlank()) return ""
            val sized = raw.replace("{size}", size.toString(), ignoreCase = true)
            return if (sized.startsWith("http://")) "https://" + sized.removePrefix("http://") else sized
        }

        internal fun parseSearchSongs(response: String): List<Song> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.obj("data")?.arr("info") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val hash = firstNonBlank(
                    item.str("FileHash"),
                    item.str("hash"),
                    item.str("HQFileHash"),
                    item.str("sqhash"),
                    item.str("320hash"),
                ).lowercase()
                if (hash.isBlank()) return@mapNotNull null
                val filename = parseFilename(item.str("filename"))
                val name = stripTags(item.str("SongName")).ifBlank {
                    stripTags(item.str("songname")).ifBlank { filename.second }
                }
                if (name.isBlank()) return@mapNotNull null
                val artist = stripTags(item.str("SingerName")).ifBlank {
                    stripTags(item.str("singername")).ifBlank { filename.first }
                }
                Song(
                    platform = Platform.KUGOU,
                    id = hash,
                    name = name,
                    artist = artist,
                    album = stripTags(item.str("AlbumName")).ifBlank { stripTags(item.str("album_name")) },
                    albumId = item.str("album_id"),
                    cover = fixCover(
                        firstNonBlank(
                            item.str("img"),
                            item.str("Image"),
                            item.str("album_img"),
                            item.obj("trans_param")?.str("union_cover").orEmpty(),
                        ),
                        240,
                    ),
                    durationSec = normalizeDuration(item),
                    vip = item.int("privilege") >= 8,
                )
            }
        }

        internal fun parseSearchPlaylists(response: String): List<Playlist> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.obj("data")?.arr("info") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = firstNonBlank(item.str("specialid"), item.str("id"), item.str("gid"))
                if (id.isBlank() || id == "0") return@mapNotNull null
                val name = stripTags(firstNonBlank(item.str("specialname"), item.str("name")))
                if (name.isBlank()) return@mapNotNull null
                Playlist(
                    platform = Platform.KUGOU,
                    id = id,
                    name = name,
                    cover = fixCover(firstNonBlank(item.str("imgurl"), item.str("imgUrl")), 240),
                    creator = stripTags(firstNonBlank(item.str("nickname"), item.str("username"))),
                    trackCount = item.int("songcount", item.int("total")),
                    playCount = item.lng("playcount"),
                    description = normalizeDescription(item.str("intro")),
                )
            }
        }

        internal fun parseRanks(response: String): List<Rank> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.obj("data")?.arr("info") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = firstNonBlank(item.str("rankid"), item.str("rank_id"), item.str("id"))
                if (id.isBlank()) return@mapNotNull null
                val name = stripTags(firstNonBlank(item.str("rankname"), item.str("rank_name"), item.str("classname")))
                if (name.isBlank()) return@mapNotNull null
                Rank(
                    platform = Platform.KUGOU,
                    id = id,
                    name = name,
                    cover = fixCover(
                        firstNonBlank(
                            item.str("img_9"),
                            item.str("imgurl"),
                            item.str("album_img_9"),
                            item.str("album_img"),
                        ),
                        400,
                    ),
                    updateTime = item.str("update_frequency"),
                    description = normalizeDescription(firstNonBlank(item.str("intro"), item.str("update_frequency"))),
                )
            }
        }

        internal fun parseRankSongs(response: String): List<Song> = parseSongInfo(response)

        internal fun parseSpecialSongs(response: String): List<Song> = parseSongInfo(response)

        private fun parseSongInfo(response: String): List<Song> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.obj("data")?.arr("info") ?: return emptyList()
            return parseKugouSongs(list)
        }

        internal fun parseKugouSongs(list: JsonArray): List<Song> {
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val hash = firstNonBlank(
                    item.str("hash"),
                    item.str("FileHash"),
                    item.str("sqhash"),
                    item.str("HQFileHash"),
                    item.str("320hash"),
                ).lowercase()
                if (hash.isBlank()) return@mapNotNull null
                val filename = parseFilename(item.str("filename"))
                val name = stripTags(item.str("songname")).ifBlank {
                    stripTags(item.str("SongName")).ifBlank { filename.second }
                }
                if (name.isBlank()) return@mapNotNull null
                val authors = item.arr("authors")?.mapNotNull { author ->
                    if (!author.isJsonObject) return@mapNotNull null
                    val obj = author.asJsonObject
                    stripTags(firstNonBlank(obj.str("author_name"), obj.str("name"))).takeIf { it.isNotBlank() }
                }.orEmpty().joinToString(" / ")
                val artist = authors.ifBlank {
                    stripTags(firstNonBlank(item.str("singername"), item.str("SingerName"), item.str("author_name")))
                }.ifBlank { filename.first }
                Song(
                    platform = Platform.KUGOU,
                    id = hash,
                    name = name,
                    artist = artist,
                    album = stripTags(firstNonBlank(item.str("album_name"), item.str("AlbumName"))),
                    albumId = firstNonBlank(item.str("album_id"), item.str("albumId")),
                    cover = fixCover(
                        firstNonBlank(
                            item.str("album_img"),
                            item.str("album_sizable_cover"),
                            item.str("img"),
                            item.str("Image"),
                            item.obj("trans_param")?.str("union_cover").orEmpty(),
                        ),
                        240,
                    ),
                    durationSec = normalizeDuration(item),
                    vip = item.int("privilege") >= 8,
                )
            }
        }

        internal fun parseLyricSearch(response: String): List<LyricCandidate> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.arr("candidates") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("id")
                val accessKey = item.str("accesskey")
                if (id.isBlank() || accessKey.isBlank()) return@mapNotNull null
                LyricCandidate(
                    id = id,
                    accessKey = accessKey,
                    song = item.str("song").ifBlank { item.str("songname") },
                    singer = item.str("singer"),
                )
            }
        }

        internal fun pickLyricCandidate(response: String, song: Song): LyricCandidate? {
            val candidates = parseLyricSearch(response)
            if (candidates.isEmpty()) return null
            val wantName = song.name.lowercase()
            val wantArtist = song.artist.lowercase().split('/', '、', ',', '&').firstOrNull()?.trim().orEmpty()
            var best: LyricCandidate? = null
            var bestScore = -1
            for (candidate in candidates) {
                val name = candidate.song.lowercase()
                val artist = candidate.singer.lowercase()
                var score = 0
                if (wantName.isNotBlank() && name.isNotBlank() &&
                    (name == wantName || name.contains(wantName) || wantName.contains(name))
                ) {
                    score += 6
                }
                if (wantArtist.isNotBlank() && artist.isNotBlank() &&
                    (artist.contains(wantArtist) || wantArtist.contains(artist))
                ) {
                    score += 4
                }
                if (score > bestScore) {
                    bestScore = score
                    best = candidate
                }
            }
            return best ?: candidates.first()
        }

        internal fun parseLyrics(response: String): Lyrics {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return Lyrics.EMPTY
            val raw = root.str("content")
            if (raw.isBlank()) return Lyrics.EMPTY
            val text = if (raw.contains("[")) raw else decodeBase64(raw) ?: raw
            return LrcParser.parse(LrcParser.unescapeHtml(text))
        }

        private fun decodeBase64(raw: String): String? {
            return runCatching {
                val cleaned = raw.filterNot { it == '\n' || it == '\r' || it == ' ' }
                Base64.getDecoder().decode(cleaned).toString(Charsets.UTF_8)
            }.getOrNull()
        }

        private fun normalizeDuration(item: JsonObject): Int {
            val raw = item.int("duration", item.int("Duration", 0))
            return if (raw > 10000) (raw / 1000) else raw
        }

        /** 把 "歌手 - 歌名" 拆成 (歌手, 歌名)。 */
        private fun parseFilename(filename: String): Pair<String, String> {
            val text = stripTags(filename)
            val index = text.indexOf(" - ")
            return if (index > 0) text.substring(0, index).trim() to text.substring(index + 3).trim() else "" to text
        }

        private fun normalizeDescription(text: String): String =
            text.replace(Regex("\\s+"), " ").trim()

        private fun firstNonBlank(vararg values: String): String =
            values.firstOrNull { it.isNotBlank() }.orEmpty()

        private fun stripTags(text: String): String =
            text.replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").trim()
    }
}
