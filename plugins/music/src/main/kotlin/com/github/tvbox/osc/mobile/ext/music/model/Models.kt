package com.github.tvbox.osc.mobile.ext.music.model

/** 平台标识。key 用于持久化与界面文案，lxCode 对应 LX 音源脚本的 source 代码。 */
enum class Platform(val key: String, val label: String, val lxCode: String) {
    QQ("qq", "QQ音乐", "tx"),
    KUWO("kuwo", "酷我音乐", "kw"),
    NETEASE("netease", "网易云音乐", "wy"),
    KUGOU("kugou", "酷狗音乐", "kg"),
    MIGU("migu", "咪咕音乐", "mg");

    companion object {
        fun of(key: String?): Platform = entries.firstOrNull { it.key == key } ?: QQ
    }
}

/** 播放音质档位。 */
enum class Quality(val key: String, val label: String) {
    STANDARD("128k", "标准 128k"),
    HIGH("320k", "高品质 320k"),
    LOSSLESS("flac", "无损 FLAC"),
    HIRES("hires", "Hi-Res"),
    MASTER("master", "母带");

    companion object {
        fun of(key: String?): Quality = when (key) {
            "flac24bit", "flac32bit", "hi-res" -> HIRES
            "jymaster", "atmos" -> MASTER
            else -> entries.firstOrNull { it.key == key } ?: HIGH
        }
    }
}

/**
 * 歌曲。id 为各平台的播放标识：
 * QQ 为 songmid，酷我为 rid（纯数字），网易为歌曲数字 id，
 * 酷狗为音频 hash（小写 32 位），咪咕为 copyrightId。
 */
data class Song(
    val platform: Platform,
    val id: String,
    val name: String,
    val artist: String,
    val album: String = "",
    val albumId: String = "",
    val cover: String = "",
    val durationSec: Int = 0,
    /** QQ 的 strMediaMid / file.media_mid，用于拼接与取链兜底 */
    val mediaMid: String = "",
    /** 网易搜索结果的付费标记（fee != 0 表示可能为会员/付费曲目） */
    val vip: Boolean = false,
    /** 咪咕 18 位 contentId，官方 listenSong 取链与 LX 脚本使用 */
    val contentId: String = "",
    /** 咪咕搜索结果附带的歌词直链 */
    val lyricUrl: String = "",
) {
    val stableKey: String get() = "${platform.key}:$id"

    fun artistLine(): String = artist.ifBlank { "未知歌手" }
}

data class Playlist(
    val platform: Platform,
    val id: String,
    val name: String,
    val cover: String = "",
    val creator: String = "",
    val trackCount: Int = 0,
    val playCount: Long = 0,
    val description: String = "",
)

data class Rank(
    val platform: Platform,
    val id: String,
    val name: String,
    val cover: String = "",
    val updateTime: String = "",
    val description: String = "",
)

data class PlaylistDetail(
    val playlist: Playlist,
    val songs: List<Song>,
)

data class RankDetail(
    val rank: Rank,
    val songs: List<Song>,
)

/** 音乐来源接口：各平台实现均以挂起函数暴露，内部切换到 IO 线程执行网络请求。 */
internal interface MusicSource {
    val platform: Platform

    /** page 从 0 开始 */
    suspend fun searchSongs(keyword: String, page: Int): List<Song>

    /** page 从 0 开始 */
    suspend fun searchPlaylists(keyword: String, page: Int): List<Playlist>

    suspend fun ranks(): List<Rank>

    suspend fun rankSongs(rank: Rank): List<Song>

    suspend fun playlistSongs(id: String): PlaylistDetail

    suspend fun lyrics(song: Song): Lyrics
}

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String = "",
)

data class Lyrics(
    val lines: List<LyricLine> = emptyList(),
) {
    val isEmpty: Boolean get() = lines.isEmpty()

    /** 返回给定播放进度对应的歌词行下标，找不到时返回 -1 */
    fun indexAt(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return result
    }

    companion object {
        val EMPTY = Lyrics()
    }
}

/** 取链成功后的音频信息。 */
data class ResolvedAudio(
    val url: String,
    val quality: String,
    val provider: String,
)

internal class SourceException(message: String, cause: Throwable? = null) : Exception(message, cause)
