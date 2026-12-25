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

/** 网易云音乐（仅免费曲目可播放；会员/版权曲目无可用免令牌音源）。 */
internal class NeteaseSource : MusicSource {
    override val platform: Platform = Platform.NETEASE

    override suspend fun searchSongs(keyword: String, page: Int): List<Song> = withContext(Dispatchers.IO) {
        val url = Http.url(SEARCH_URL, listOf(
            "s" to keyword,
            "type" to "1",
            "limit" to PAGE_SIZE.toString(),
            "offset" to (page * PAGE_SIZE).toString(),
        ))
        val songs = parseSearchSongs(Http.get(url, NETEASE_HEADERS))
        enrichCovers(songs)
    }

    override suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist> = withContext(Dispatchers.IO) {
        val url = Http.url(SEARCH_URL, listOf(
            "s" to keyword,
            "type" to "1000",
            "limit" to PAGE_SIZE.toString(),
            "offset" to (page * PAGE_SIZE).toString(),
        ))
        parseSearchPlaylists(Http.get(url, NETEASE_HEADERS))
    }

    override suspend fun ranks(): List<Rank> = withContext(Dispatchers.IO) {
        parseRanks(Http.get(TOPLIST_URL, NETEASE_HEADERS))
    }

    override suspend fun rankSongs(rank: Rank): List<Song> = withContext(Dispatchers.IO) {
        playlistSongsInternal(rank.id).songs
    }

    override suspend fun playlistSongs(id: String): PlaylistDetail = withContext(Dispatchers.IO) {
        playlistSongsInternal(id)
    }

    override suspend fun lyrics(song: Song): Lyrics = withContext(Dispatchers.IO) {
        val url = Http.url(LYRIC_URL, listOf(
            "id" to song.id,
            "lv" to "-1",
            "kv" to "-1",
            "tv" to "-1",
        ))
        parseLyrics(Http.get(url, NETEASE_HEADERS))
    }

    private fun playlistSongsInternal(id: String): PlaylistDetail {
        val url = Http.url(PLAYLIST_DETAIL_URL, listOf("id" to id, "n" to "100000"))
        val root = parseObject(Http.get(url, NETEASE_HEADERS))
        val data = root.obj("playlist") ?: throw SourceException("网易歌单数据为空")
        val playlist = Playlist(
            platform = Platform.NETEASE,
            id = data.str("id"),
            name = data.str("name").ifBlank { "网易云歌单" },
            cover = data.str("coverImgUrl"),
            creator = data.obj("creator")?.str("nickname").orEmpty(),
            trackCount = data.int("trackCount"),
            playCount = data.lng("playCount"),
            description = data.str("description").trim(),
        )
        val trackIds = data.arr("trackIds")?.mapNotNull { element ->
            if (element.isJsonObject) element.asJsonObject.lng("id").takeIf { it > 0 } else null
        }.orEmpty()
        val limit = minOf(maxOf(trackIds.size, playlist.trackCount), MAX_SONGS)
        val tracks = data.arr("tracks")?.let { parseTrackArray(it) }.orEmpty()
        val songs = ArrayList<Song>()
        if (tracks.isNotEmpty() && tracks.size >= minOf(limit, tracks.size)) {
            // detail 接口一次就能返回全部曲目时直接使用
            if (tracks.size >= limit || trackIds.isEmpty() || tracks.map { it.id }.toSet().containsAll(trackIds.take(limit).map { it.toString() })) {
                songs.addAll(tracks.take(limit))
            }
        }
        if (songs.isEmpty() && trackIds.isNotEmpty()) {
            for (batch in trackIds.take(limit).chunked(DETAIL_BATCH)) {
                songs.addAll(fetchSongDetails(batch).filter { it.platform == Platform.NETEASE })
            }
        }
        if (songs.isEmpty()) songs.addAll(tracks.take(limit))
        return PlaylistDetail(playlist, songs)
    }

    private fun enrichCovers(songs: List<Song>): List<Song> {
        if (songs.isEmpty()) return songs
        if (songs.none { it.cover.isBlank() || it.durationSec <= 0 }) return songs
        val ids = songs.map { it.id.toLongOrNull() ?: 0L }.filter { it > 0 }
        if (ids.isEmpty()) return songs
        val details = runCatching { fetchSongDetails(ids) }.getOrDefault(emptyList())
            .associateBy { it.id }
        return songs.map { song -> details[song.id]?.let { detail -> detail.copy(vip = song.vip || detail.vip) } ?: song }
    }

    private fun fetchSongDetails(ids: List<Long>): List<Song> {
        if (ids.isEmpty()) return emptyList()
        val url = Http.url(SONG_DETAIL_URL, listOf("ids" to ids.joinToString(",", "[", "]")))
        return parseSongDetails(Http.get(url, NETEASE_HEADERS))
    }

    companion object {
        private const val SEARCH_URL = "https://music.163.com/api/search/get"
        private const val TOPLIST_URL = "https://music.163.com/api/toplist"
        private const val PLAYLIST_DETAIL_URL = "https://music.163.com/api/v6/playlist/detail"
        private const val SONG_DETAIL_URL = "https://music.163.com/api/song/detail/"
        private const val LYRIC_URL = "https://music.163.com/api/song/lyric"
        private const val PAGE_SIZE = 30
        private const val DETAIL_BATCH = 100
        private const val MAX_SONGS = 200
        private val NETEASE_HEADERS = mapOf("Referer" to "https://music.163.com/")
        private val TAG = Regex("<[^>]+>")

        internal fun parseSearchSongs(response: String): List<Song> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val songs = root.obj("result")?.arr("songs") ?: return emptyList()
            return songs.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                val album = item.obj("album")
                Song(
                    platform = Platform.NETEASE,
                    id = id,
                    name = item.str("name").replace(TAG, "").ifBlank { "未知歌曲" },
                    artist = joinArtists(item.arr("artists")),
                    album = album?.str("name").orEmpty(),
                    albumId = album?.str("id").orEmpty(),
                    cover = album?.str("picUrl").orEmpty(),
                    durationSec = (item.lng("duration") / 1000).toInt(),
                    vip = isVipFee(item.int("fee")),
                )
            }
        }

        internal fun parseSearchPlaylists(response: String): List<Playlist> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.obj("result")?.arr("playlists") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                Playlist(
                    platform = Platform.NETEASE,
                    id = id,
                    name = item.str("name").ifBlank { "未命名歌单" },
                    cover = item.str("coverImgUrl"),
                    creator = item.obj("creator")?.str("nickname").orEmpty(),
                    trackCount = item.int("trackCount"),
                    playCount = item.lng("playCount"),
                    description = item.str("description").trim(),
                )
            }
        }

        internal fun parseRanks(response: String): List<Rank> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val list = root.arr("list") ?: return emptyList()
            return list.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                Rank(
                    platform = Platform.NETEASE,
                    id = id,
                    name = item.str("name").ifBlank { "榜单" },
                    cover = item.str("coverImgUrl"),
                    updateTime = item.str("updateFrequency"),
                    description = item.str("description"),
                )
            }
        }

        internal fun parseSongDetails(response: String): List<Song> {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return emptyList()
            val songs = root.arr("songs") ?: return emptyList()
            return songs.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                val item = element.asJsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                val album = item.obj("album")
                Song(
                    platform = Platform.NETEASE,
                    id = id,
                    name = item.str("name").replace(TAG, "").ifBlank { "未知歌曲" },
                    artist = joinArtists(item.arr("artists")),
                    album = album?.str("name").orEmpty(),
                    albumId = album?.str("id").orEmpty(),
                    cover = album?.str("picUrl").orEmpty(),
                    durationSec = (item.lng("duration") / 1000).toInt(),
                    vip = isVipFee(item.int("fee")),
                )
            }
        }

        internal fun parsePlaylistDetail(response: String): PlaylistDetail {
            val root = runCatching { parseObject(response) }.getOrNull() ?: throw SourceException("网易歌单数据为空")
            val data = root.obj("playlist") ?: throw SourceException("网易歌单数据为空")
            val tracks = data.arr("tracks")?.let { parseTrackArray(it) }.orEmpty()
            val playlist = Playlist(
                platform = Platform.NETEASE,
                id = data.str("id"),
                name = data.str("name").ifBlank { "网易云歌单" },
                cover = data.str("coverImgUrl"),
                creator = data.obj("creator")?.str("nickname").orEmpty(),
                trackCount = data.int("trackCount", tracks.size),
                playCount = data.lng("playCount"),
                description = data.str("description").trim(),
            )
            return PlaylistDetail(playlist, tracks)
        }

        internal fun parseLyrics(response: String): Lyrics {
            val root = runCatching { parseObject(response) }.getOrNull() ?: return Lyrics.EMPTY
            val lrc = root.obj("lrc")?.str("lyric").orEmpty()
            val trans = root.obj("tlyric")?.str("lyric").orEmpty()
            return LrcParser.parse(lrc, trans)
        }

        private fun parseTrackArray(array: JsonArray): List<Song> = array.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val item = element.asJsonObject
            val id = item.str("id")
            if (id.isBlank()) return@mapNotNull null
            val album = item.obj("al") ?: item.obj("album")
            Song(
                platform = Platform.NETEASE,
                id = id,
                name = item.str("name").replace(TAG, "").ifBlank { "未知歌曲" },
                artist = joinArtists(item.arr("ar") ?: item.arr("artists")),
                album = album?.str("name").orEmpty(),
                albumId = album?.str("id").orEmpty(),
                cover = album?.str("picUrl").orEmpty(),
                durationSec = (item.lng("dt").takeIf { it > 0 } ?: item.lng("duration") / 1000).toInt(),
                vip = isVipFee(item.int("fee")),
            )
        }

        private fun joinArtists(array: JsonArray?): String {
            if (array == null) return ""
            return array.mapNotNull { element ->
                if (!element.isJsonObject) return@mapNotNull null
                element.asJsonObject.str("name").ifBlank { null }
            }.joinToString(" / ")
        }

        private fun isVipFee(fee: Int): Boolean = fee == 1 || fee == 4
    }
}
