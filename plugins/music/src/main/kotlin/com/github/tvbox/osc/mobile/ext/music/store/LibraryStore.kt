package com.github.tvbox.osc.mobile.ext.music.store

import android.content.Context
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** 收藏、播放历史、搜索历史的本地持久化（SharedPreferences + Gson）。 */
internal class LibraryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun favorites(): List<Song> = readSongs(KEY_FAVORITES)

    fun isFavorite(song: Song): Boolean = favorites().any { it.stableKey == song.stableKey }

    /** 切换收藏状态，返回切换后是否已收藏。 */
    fun toggleFavorite(song: Song): Boolean {
        val current = favorites().toMutableList()
        val removed = current.removeAll { it.stableKey == song.stableKey }
        if (!removed) current.add(0, song)
        writeSongs(KEY_FAVORITES, current)
        return !removed
    }

    fun removeFavorite(song: Song) {
        writeSongs(KEY_FAVORITES, favorites().filter { it.stableKey != song.stableKey })
    }

    fun history(): List<Song> = readSongs(KEY_HISTORY)

    fun addHistory(song: Song) {
        val current = history().filter { it.stableKey != song.stableKey }.toMutableList()
        current.add(0, song)
        writeSongs(KEY_HISTORY, current.take(MAX_HISTORY))
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    fun searchHistory(): List<String> =
        prefs.getString(KEY_SEARCH_HISTORY, "").orEmpty().split(SEP).filter { it.isNotBlank() }

    fun addSearch(keyword: String) {
        val keywordTrimmed = keyword.trim()
        if (keywordTrimmed.isEmpty()) return
        val current = searchHistory().filter { it != keywordTrimmed }.toMutableList()
        current.add(0, keywordTrimmed)
        prefs.edit().putString(KEY_SEARCH_HISTORY, current.take(MAX_SEARCH).joinToString(SEP)).apply()
    }

    fun clearSearchHistory() {
        prefs.edit().remove(KEY_SEARCH_HISTORY).apply()
    }

    private fun readSongs(key: String): List<Song> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JsonParser.parseString(raw) as JsonArray
            array.mapNotNull { element -> element.takeIf { it.isJsonObject }?.asJsonObject?.let(::toSong) }
        }.getOrDefault(emptyList())
    }

    private fun writeSongs(key: String, songs: List<Song>) {
        val array = JsonArray()
        songs.forEach { array.add(fromSong(it)) }
        prefs.edit().putString(key, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jingplay_music_library"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_HISTORY = "history"
        private const val KEY_SEARCH_HISTORY = "search_history"
        private const val MAX_HISTORY = 100
        private const val MAX_SEARCH = 20
        private const val SEP = "\u0001"

        internal fun fromSong(song: Song): JsonObject = JsonObject().apply {
            addProperty("platform", song.platform.key)
            addProperty("id", song.id)
            addProperty("name", song.name)
            addProperty("artist", song.artist)
            addProperty("album", song.album)
            addProperty("albumId", song.albumId)
            addProperty("cover", song.cover)
            addProperty("durationSec", song.durationSec)
            addProperty("mediaMid", song.mediaMid)
            addProperty("vip", song.vip)
            addProperty("contentId", song.contentId)
            addProperty("lyricUrl", song.lyricUrl)
        }

        internal fun toSong(obj: JsonObject): Song? {
            val id = obj.get("id")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            if (id.isBlank() || name.isBlank()) return null
            return Song(
                platform = Platform.of(obj.get("platform")?.takeIf { it.isJsonPrimitive }?.asString),
                id = id,
                name = name,
                artist = obj.get("artist")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                album = obj.get("album")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                albumId = obj.get("albumId")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                cover = obj.get("cover")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                durationSec = obj.get("durationSec")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0,
                mediaMid = obj.get("mediaMid")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                vip = obj.get("vip")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false,
                contentId = obj.get("contentId")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                lyricUrl = obj.get("lyricUrl")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
            )
        }

        fun encodeList(songs: List<Song>): String {
            val array = JsonArray()
            songs.forEach { array.add(fromSong(it)) }
            return array.toString()
        }

        fun decodeList(raw: String?): List<Song> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JsonParser.parseString(raw) as JsonArray
                array.mapNotNull { element -> element.takeIf { it.isJsonObject }?.asJsonObject?.let(::toSong) }
            }.getOrDefault(emptyList())
        }
    }
}
