package com.github.tvbox.osc.mobile.ext.music.ui

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.tvbox.osc.mobile.ext.music.data.Http
import com.github.tvbox.osc.mobile.ext.music.data.MusicRepository
import com.github.tvbox.osc.mobile.ext.music.lx.LxRuntimeManager
import com.github.tvbox.osc.mobile.ext.music.lx.LxScript
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.PlaylistDetail
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.RankDetail
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.player.MusicPlayer
import com.github.tvbox.osc.mobile.ext.music.store.LibraryStore
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal enum class MusicSection(val label: String) {
    HOME("首页"), SEARCH("搜索"), MINE("我的")
}

internal enum class SearchKind(val label: String) {
    SONGS("歌曲"), PLAYLISTS("歌单")
}

internal sealed class DetailTarget {
    data class RankTarget(val platform: Platform, val rank: Rank) : DetailTarget()
    data class PlaylistTarget(val platform: Platform, val playlist: Playlist) : DetailTarget()
}

/** 音乐插件界面状态与业务动作集合，随插件存活（切走 tab 后播放继续）。 */
internal class MusicAppState(context: Context) {
    private val appContext = context.applicationContext
    val settings = MusicSettings(appContext)
    val library = LibraryStore(appContext)
    private val lxManager = LxRuntimeManager(settings)
    val repository = MusicRepository(settings, lxManager)
    val player = MusicPlayer(appContext, settings, repository, library)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    // ---------------------------------------------------------------- 全局

    var section by mutableStateOf(MusicSection.HOME)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var showPlayer by mutableStateOf(false)
        private set

    var favorites by mutableStateOf(library.favorites())
        private set
    var history by mutableStateOf(library.history())
        private set
    var searchHistory by mutableStateOf(library.searchHistory())
        private set

    // ---------------------------------------------------------------- 首页

    var homePlatform by mutableStateOf(settings.defaultPlatform)
        private set
    var ranks by mutableStateOf<List<Rank>>(emptyList())
        private set
    var ranksLoading by mutableStateOf(false)
        private set
    var ranksError by mutableStateOf<String?>(null)
        private set
    private var ranksPlatform: Platform? = null

    // ---------------------------------------------------------------- 详情

    var detail by mutableStateOf<DetailTarget?>(null)
        private set
    var detailTitle by mutableStateOf("")
        private set
    var detailSubtitle by mutableStateOf("")
        private set
    var detailCover by mutableStateOf("")
        private set
    var detailDescription by mutableStateOf("")
        private set
    var detailSongs by mutableStateOf<List<Song>>(emptyList())
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var detailError by mutableStateOf<String?>(null)
        private set

    // ---------------------------------------------------------------- 搜索

    var searchText by mutableStateOf("")
        private set
    var searchKind by mutableStateOf(SearchKind.SONGS)
        private set
    var searchPlatform by mutableStateOf(settings.defaultPlatform)
        private set
    var searchedKeyword by mutableStateOf("")
        private set
    var searchSongs by mutableStateOf<List<Song>>(emptyList())
        private set
    var searchPlaylists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var searchLoading by mutableStateOf(false)
        private set
    var searchError by mutableStateOf<String?>(null)
        private set
    var searchPage by mutableStateOf(0)
        private set
    var searchHasMore by mutableStateOf(false)
        private set
    private var searchToken = ""

    // ---------------------------------------------------------------- 设置镜像

    var quality by mutableStateOf(settings.quality)
        private set
    var lxEnabled by mutableStateOf(settings.lxEnabled)
        private set
    var lxUseCustom by mutableStateOf(settings.lxUseCustom)
        private set
    var mediaSessionEnabled by mutableStateOf(settings.mediaSessionEnabled)
        private set
    var wyOfficial by mutableStateOf(settings.wyOfficial)
        private set
    var lxStatusText by mutableStateOf("")
        private set
    var lxCustomName by mutableStateOf("")
        private set
    var lxLogs by mutableStateOf<List<String>>(emptyList())
        private set
    var lxImportBusy by mutableStateOf(false)
        private set

    fun consumeMessage() {
        message = null
    }

    fun notify(text: String) {
        message = text
    }

    // ---------------------------------------------------------------- 导航

    fun selectSection(target: MusicSection) {
        section = target
        message = null
        when (target) {
            MusicSection.HOME -> ensureRanks()
            MusicSection.SEARCH -> Unit
            MusicSection.MINE -> refreshLibrary()
        }
    }

    fun openPlayer() {
        if (player.currentSong != null) showPlayer = true
    }

    fun closePlayer() {
        showPlayer = false
    }

    fun closeDetail() {
        detail = null
        detailSongs = emptyList()
        detailError = null
        detailLoading = false
    }

    // ---------------------------------------------------------------- 收藏与历史

    fun refreshLibrary() {
        favorites = library.favorites()
        history = library.history()
        searchHistory = library.searchHistory()
    }

    fun toggleFavorite(song: Song) {
        val added = library.toggleFavorite(song)
        refreshLibrary()
        message = if (added) "已收藏《${song.name}》" else "已取消收藏《${song.name}》"
    }

    fun clearHistory() {
        library.clearHistory()
        refreshLibrary()
        message = "播放历史已清空"
    }

    fun clearSearchHistory() {
        library.clearSearchHistory()
        searchHistory = library.searchHistory()
    }

    // ---------------------------------------------------------------- 首页榜单

    fun selectHomePlatform(platform: Platform) {
        if (homePlatform == platform && ranksPlatform == platform && (ranks.isNotEmpty() || ranksLoading)) return
        homePlatform = platform
        settings.defaultPlatform = platform
        ensureRanks(force = true)
    }

    fun ensureRanks(force: Boolean = false) {
        val platform = homePlatform
        if (!force && ranksPlatform == platform && (ranks.isNotEmpty() || ranksLoading)) return
        ranksPlatform = platform
        ranksLoading = true
        ranksError = null
        if (force) ranks = emptyList()
        scope.launch {
            val result = runCatching { repository.ranks(platform) }
            main.post {
                if (ranksPlatform != platform) return@post
                ranksLoading = false
                result.onSuccess { list ->
                    ranks = list
                    ranksError = null
                }.onFailure { error ->
                    ranksError = error.message?.takeIf { it.isNotBlank() } ?: "榜单加载失败"
                }
            }
        }
    }

    // ---------------------------------------------------------------- 榜单/歌单详情

    fun openRank(platform: Platform, rank: Rank) {
        detail = DetailTarget.RankTarget(platform, rank)
        detailTitle = rank.name
        detailSubtitle = rank.updateTime
        detailCover = rank.cover
        detailDescription = rank.description
        startDetailLoad()
    }

    fun openPlaylist(platform: Platform, playlist: Playlist) {
        detail = DetailTarget.PlaylistTarget(platform, playlist)
        detailTitle = playlist.name
        detailSubtitle = playlist.creator
        detailCover = playlist.cover
        detailDescription = playlist.description
        startDetailLoad()
    }

    fun reloadDetail() {
        if (detail != null) startDetailLoad()
    }

    private fun startDetailLoad() {
        val target = detail ?: return
        detailLoading = true
        detailError = null
        detailSongs = emptyList()
        scope.launch {
            val result = runCatching {
                when (target) {
                    is DetailTarget.RankTarget -> repository.rankSongs(target.platform, target.rank)
                    is DetailTarget.PlaylistTarget -> repository.playlistSongs(target.platform, target.playlist.id)
                }
            }
            main.post {
                if (detail !== target) return@post
                detailLoading = false
                result.onSuccess { value ->
                    when (value) {
                        is RankDetail -> {
                            detailSongs = value.songs
                        }
                        is PlaylistDetail -> {
                            detailSongs = value.songs
                            if (value.playlist.name.isNotBlank()) detailTitle = value.playlist.name
                            if (value.playlist.creator.isNotBlank()) detailSubtitle = value.playlist.creator
                            if (value.playlist.cover.isNotBlank()) detailCover = value.playlist.cover
                            if (value.playlist.description.isNotBlank()) detailDescription = value.playlist.description
                        }
                    }
                    if (detailSongs.isEmpty()) detailError = "该列表暂无歌曲"
                }.onFailure { error ->
                    detailError = error.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                }
            }
        }
    }

    fun playDetailFrom(position: Int) {
        if (position in detailSongs.indices) {
            player.playQueue(detailSongs, position)
            showPlayer = true
        }
    }

    fun playDetailAll() {
        if (detailSongs.isNotEmpty()) {
            player.playQueue(detailSongs, 0)
            showPlayer = true
        }
    }

    // ---------------------------------------------------------------- 搜索

    fun onSearchTextChange(value: String) {
        searchText = value
    }

    fun submitSearch(keyword: String = searchText) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            message = "请输入歌名、歌手或歌单关键词"
            return
        }
        searchText = trimmed
        library.addSearch(trimmed)
        searchHistory = library.searchHistory()
        startSearch(reset = true)
    }

    fun selectSearchKind(kind: SearchKind) {
        if (searchKind == kind) return
        searchKind = kind
        if (searchedKeyword.isNotBlank()) startSearch(reset = true)
    }

    fun selectSearchPlatform(platform: Platform) {
        if (searchPlatform == platform) return
        searchPlatform = platform
        if (searchedKeyword.isNotBlank()) startSearch(reset = true)
    }

    fun loadMoreSearch() {
        if (searchLoading || !searchHasMore || searchedKeyword.isBlank()) return
        startSearch(reset = false)
    }

    fun retrySearch() {
        if (searchedKeyword.isNotBlank()) startSearch(reset = true)
    }

    private fun startSearch(reset: Boolean) {
        val keyword = searchText.trim()
        if (keyword.isEmpty()) return
        val page = if (reset) 0 else searchPage + 1
        val kind = searchKind
        val platform = searchPlatform
        val token = "${platform.key}|${kind.name}|$keyword|$page"
        searchToken = token
        searchedKeyword = keyword
        searchLoading = true
        searchError = null
        if (reset) {
            searchPage = 0
            searchHasMore = false
            searchSongs = emptyList()
            searchPlaylists = emptyList()
        }
        scope.launch {
            if (kind == SearchKind.SONGS) {
                val result = runCatching { repository.searchSongs(platform, keyword, page) }
                main.post {
                    if (searchToken != token) return@post
                    searchLoading = false
                    result.onSuccess { list ->
                        searchPage = page
                        searchHasMore = list.size >= SEARCH_PAGE_SIZE
                        searchSongs = if (page == 0) list else searchSongs + list
                        searchError = if (searchSongs.isEmpty()) "没有找到相关歌曲" else null
                    }.onFailure { error ->
                        searchError = error.message?.takeIf { it.isNotBlank() } ?: "搜索失败"
                    }
                }
            } else {
                val result = runCatching { repository.searchPlaylists(platform, keyword, page) }
                main.post {
                    if (searchToken != token) return@post
                    searchLoading = false
                    result.onSuccess { list ->
                        searchPage = page
                        searchHasMore = list.size >= SEARCH_PAGE_SIZE
                        searchPlaylists = if (page == 0) list else searchPlaylists + list
                        searchError = if (searchPlaylists.isEmpty()) "没有找到相关歌单" else null
                    }.onFailure { error ->
                        searchError = error.message?.takeIf { it.isNotBlank() } ?: "搜索失败"
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 播放动作

    fun playSong(song: Song, contextList: List<Song> = listOf(song)) {
        player.playSong(song, contextList)
        showPlayer = true
    }

    fun playAll(songs: List<Song>) {
        if (songs.isEmpty()) return
        player.playQueue(songs, 0)
        showPlayer = true
    }

    // ---------------------------------------------------------------- 设置动作

    fun refreshSettings() {
        quality = settings.quality
        lxEnabled = settings.lxEnabled
        lxUseCustom = settings.lxUseCustom
        mediaSessionEnabled = settings.mediaSessionEnabled
        wyOfficial = settings.wyOfficial
        lxCustomName = settings.lxCustomScript.takeIf { it.isNotBlank() }?.let { LxScript.parseMeta(it).displayName() }.orEmpty()
        lxStatusText = lxManager.statusText()
        lxLogs = lxManager.logsSnapshot()
        if (lxLogs.isEmpty()) {
            lxManager.lastError()?.let { lxStatusText = "初始化失败：$it" }
        }
    }

    fun updateQuality(value: Quality) {
        settings.quality = value
        quality = value
        message = "音质已设为「${value.label}」，下一首生效"
    }

    fun updateDefaultPlatform(platform: Platform) {
        settings.defaultPlatform = platform
        homePlatform = platform
        searchPlatform = platform
        message = "默认平台已设为「${platform.label}」"
        ensureRanks(force = true)
    }

    fun updateMediaSession(enabled: Boolean) {
        settings.mediaSessionEnabled = enabled
        mediaSessionEnabled = enabled
        player.refreshMediaSessionSetting()
        message = if (enabled) "已开启锁屏与通知栏控制" else "已关闭锁屏与通知栏控制"
    }

    fun updateLxEnabled(enabled: Boolean) {
        settings.lxEnabled = enabled
        lxEnabled = enabled
        lxManager.close()
        refreshSettings()
        message = if (enabled) "LX 音源脚本已启用" else "LX 音源脚本已关闭"
    }

    fun updateLxCustom(custom: Boolean) {
        if (custom && settings.lxCustomScript.isBlank()) {
            message = "请先通过文件或 URL 导入自定义脚本"
            return
        }
        settings.lxUseCustom = custom
        lxUseCustom = custom
        lxManager.close()
        refreshSettings()
        message = if (custom) "已切换到自定义脚本" else "已切换到内置脚本"
    }

    fun updateWyOfficial(enabled: Boolean) {
        settings.wyOfficial = enabled
        wyOfficial = enabled
        message = if (enabled) "已开启网易官方取链" else "已关闭网易官方取链"
    }

    fun saveCustomScript(code: String): String? {
        val cleaned = code.trim().removePrefix("\uFEFF").trim()
        val error = LxScript.validate(cleaned)
        if (error != null) return error
        settings.lxCustomScript = cleaned
        settings.lxUseCustom = true
        lxUseCustom = true
        lxManager.close()
        refreshSettings()
        message = "自定义脚本已导入（${LxScript.parseMeta(cleaned).displayName()}）"
        return null
    }

    /** 从系统文件选择器选中的脚本文件导入（UTF-8 文本，最大 2MB）。 */
    fun importLxFromUri(context: Context, uri: Uri) {
        if (lxImportBusy) return
        lxImportBusy = true
        scope.launch {
            val result = runCatching {
                val resolver = context.applicationContext.contentResolver
                val input = resolver.openInputStream(uri) ?: throw IllegalArgumentException("无法读取所选文件")
                input.use { stream ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val read = stream.read(chunk)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_LX_SCRIPT_BYTES) throw IllegalArgumentException("脚本文件超过 2MB 限制")
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toByteArray().toString(Charsets.UTF_8)
                }
            }
            main.post {
                lxImportBusy = false
                result.onSuccess { code ->
                    val error = saveCustomScript(code)
                    if (error != null) message = "导入失败：$error"
                }.onFailure { error ->
                    message = "导入失败：${error.message ?: "文件读取失败"}"
                }
            }
        }
    }

    fun clearCustomScript() {
        if (settings.lxCustomScript.isBlank()) return
        settings.lxCustomScript = ""
        settings.lxUseCustom = false
        lxUseCustom = false
        lxManager.close()
        refreshSettings()
        message = "已清除自定义脚本，恢复使用内置脚本"
    }

    fun importLxFromUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            message = "请输入脚本地址"
            return
        }
        if (lxImportBusy) return
        lxImportBusy = true
        scope.launch {
            val result = runCatching { Http.get(trimmed, timeoutSec = 12) }
            main.post {
                lxImportBusy = false
                result.onSuccess { code ->
                    val error = saveCustomScript(code)
                    if (error != null) message = "导入失败：$error"
                }.onFailure { error ->
                    message = "导入失败：${error.message ?: "网络异常"}"
                }
            }
        }
    }

    fun resetResolverDefaults() {
        settings.resetResolverDefaults()
        wyOfficial = settings.wyOfficial
        message = "取链接口已恢复默认"
    }

    fun reloadLxNow() {
        lxManager.close()
        val runtime = runCatching { lxManager.current() }.getOrNull()
        refreshSettings()
        message = when {
            runtime == null -> "LX 脚本未启用或初始化失败"
            else -> "LX 运行时已重建"
        }
    }

    fun providerSummary(platform: Platform): String {
        val names = repository.providerNames(platform)
        return names.joinToString(" → ")
    }

    fun release() {
        scope.cancel()
        player.release()
        repository.close()
    }

    companion object {
        const val SEARCH_PAGE_SIZE = 20
        private const val MAX_LX_SCRIPT_BYTES = 2 * 1024 * 1024
    }
}
