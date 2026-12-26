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
import com.github.tvbox.osc.mobile.ext.music.lx.ImportedLxScript
import com.github.tvbox.osc.mobile.ext.music.lx.ImportedLxScripts
import com.github.tvbox.osc.mobile.ext.music.lx.LxRuntimeManager
import com.github.tvbox.osc.mobile.ext.music.lx.LxScript
import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.PlaylistDetail
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.RankDetail
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.UrlSourceKind
import com.github.tvbox.osc.mobile.ext.music.player.MusicPlayer
import com.github.tvbox.osc.mobile.ext.music.resolver.SourceProbeResult
import com.github.tvbox.osc.mobile.ext.music.store.DownloadItem
import com.github.tvbox.osc.mobile.ext.music.store.LibraryStore
import com.github.tvbox.osc.mobile.ext.music.store.MusicDownloader
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class MusicSection(val label: String) {
    HOME("主页"), SEARCH("搜索"), MINE("资料库")
}

internal enum class SearchKind(val label: String) {
    SONGS("歌曲"), PLAYLISTS("歌单")
}

internal enum class HomeFeedTab(val label: String) {
    CHANNELS("频道"), PLAYLISTS("歌单")
}

/** 首页频道卡片：关键字用于在当前平台搜索歌曲，渐变配色与参考网页一致。 */
internal data class HomeChannel(
    val name: String,
    val mark: String,
    val keyword: String,
    val colorStart: Long,
    val colorEnd: Long,
)

internal object HomeChannels {
    val ALL: List<HomeChannel> = listOf(
        HomeChannel("热歌", "热歌", "热歌榜", 0xFFFF5C8A, 0xFFE8356A),
        HomeChannel("网络流行", "流行", "网络流行", 0xFF7B5CFF, 0xFFB14DFF),
        HomeChannel("情歌", "情歌", "情歌", 0xFFFF6B9D, 0xFFE8457A),
        HomeChannel("KTV必点", "KTV", "KTV必点", 0xFF5B7CFF, 0xFF3D5BDB),
        HomeChannel("经典", "经典", "经典老歌", 0xFF2C3E6B, 0xFF1A1F3A),
        HomeChannel("摇滚", "摇滚", "摇滚", 0xFFE85A4A, 0xFFB83020),
        HomeChannel("古风", "古风", "古风", 0xFFC4A46A, 0xFF8A7040),
        HomeChannel("官方", "官方", "官方歌单", 0xFF31C27C, 0xFF1A9E5C),
        HomeChannel("民谣", "民谣", "民谣", 0xFFE8A838, 0xFFC47A18),
        HomeChannel("电子", "电子", "电子音乐", 0xFF00C2C7, 0xFF008A9A),
        HomeChannel("说唱", "说唱", "华语说唱", 0xFFFF8A3D, 0xFFE05A10),
        HomeChannel("轻音乐", "轻音", "轻音乐", 0xFF6BCB77, 0xFF3A9B5A),
        HomeChannel("粤语", "粤语", "粤语金曲", 0xFFF7B731, 0xFFD4920A),
        HomeChannel("日语", "日语", "日语流行", 0xFFFF6B81, 0xFFD63A55),
        HomeChannel("韩语", "韩语", "韩语流行", 0xFFA55EEA, 0xFF7B2CBF),
        HomeChannel("欧美", "欧美", "欧美流行", 0xFF4B7BEC, 0xFF2F5AD0),
        HomeChannel("爵士", "爵士", "爵士", 0xFF778CA3, 0xFF4B6584),
        HomeChannel("ACG", "ACG", "动漫歌曲", 0xFFFD79A8, 0xFFE84393),
        HomeChannel("影视", "影视", "影视原声", 0xFF636E72, 0xFF2D3436),
        HomeChannel("儿歌", "儿歌", "儿歌", 0xFF55EFC4, 0xFF00B894),
        HomeChannel("蓝调", "蓝调", "蓝调", 0xFF0984E3, 0xFF0652DD),
        HomeChannel("乡村", "乡村", "乡村音乐", 0xFFE17055, 0xFFD63031),
        HomeChannel("拉丁", "拉丁", "拉丁音乐", 0xFFE84393, 0xFFC0392B),
        HomeChannel("金属", "金属", "金属", 0xFF2D3436, 0xFF000000),
    )
}

internal sealed class DetailTarget {
    data class RankTarget(val platform: Platform, val rank: Rank) : DetailTarget()
    data class PlaylistTarget(val platform: Platform, val playlist: Playlist) : DetailTarget()
}

/** 设置页「音源管理」列表的一项。 */
internal data class AudioSourceUiState(
    val id: String,
    val name: String,
    val kindLabel: String,
    val platformsLabel: String,
    val platforms: List<Platform>,
    val description: String,
    val detail: String,
    val enabled: Boolean,
    val status: String,
    val builtin: Boolean,
    val custom: Boolean,
    val hasScript: Boolean,
)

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
    val downloader = MusicDownloader(appContext, repository, scope) { list -> main.post { downloads = list } }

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

    // 首页频道 / 歌单板块
    var homeFeedTab by mutableStateOf(HomeFeedTab.CHANNELS)
        private set
    var homeChannels by mutableStateOf(HomeChannels.ALL.take(CHANNEL_BATCH_SIZE))
        private set
    var homePlaylists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var homeFeedLoading by mutableStateOf(false)
        private set
    var homeFeedError by mutableStateOf<String?>(null)
        private set
    var channelLoadingName by mutableStateOf<String?>(null)
        private set
    private var homePlaylistsPlatform: Platform? = null
    private var homeFeedToken = 0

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
    var mediaSessionEnabled by mutableStateOf(settings.mediaSessionEnabled)
        private set
    var wyOfficial by mutableStateOf(settings.wyOfficial)
        private set
    var directEnabled by mutableStateOf(settings.directEnabled)
        private set
    var audioSources by mutableStateOf<List<AudioSourceUiState>>(emptyList())
        private set
    var lxStatusText by mutableStateOf("")
        private set
    var importedScripts by mutableStateOf<List<ImportedLxScript>>(emptyList())
        private set
    var lxLogs by mutableStateOf<List<String>>(emptyList())
        private set
    var lxErrors by mutableStateOf<List<String>>(emptyList())
        private set
    var lxImportBusy by mutableStateOf(false)
        private set
    /** 每个音源的最近一次单独检测结果（设置页「检测」按钮写入）。 */
    var sourceProbes by mutableStateOf<Map<String, SourceProbeResult>>(emptyMap())
        private set
    var sourceProbing by mutableStateOf<Set<String>>(emptySet())
        private set
    /** 下载任务列表（按时间倒序，含进行中与已完成）。 */
    var downloads by mutableStateOf<List<DownloadItem>>(emptyList())
        private set
    /** 播放页「换源」面板显示状态。 */
    var sourcePickerVisible by mutableStateOf(false)
        private set
    /** 播放页 / 歌曲行「下载」按钮选中的歌曲，非空时弹出音质选择面板。 */
    var downloadPickerSong by mutableStateOf<Song?>(null)
        private set

    init {
        // 后台预热 LX 运行时，避免首次点播时才加载脚本造成等待；完成后刷新设置页的状态与日志。
        scope.launch {
            runCatching { lxManager.prewarm() }
            main.post { runCatching { refreshSettings() } }
        }
    }

    fun consumeMessage() {
        message = null
    }

    fun notify(text: String) {
        message = text
    }

    /** 切换播放模式（列表循环 / 单曲循环 / 随机播放）并在播放页弹出提示。 */
    fun cyclePlayMode() {
        val mode = player.cyclePlayMode()
        message = "已切换为${mode.label}"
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
        resetHomePlaylists()
        if (homeFeedTab == HomeFeedTab.PLAYLISTS) loadHomePlaylists(platform)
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

    // ---------------------------------------------------------------- 首页频道 / 歌单

    /** 首次进入首页时确保频道/歌单板块有数据（歌单只在切到歌单标签后按需加载）。 */
    fun ensureHomeFeed() {
        val platform = homePlatform
        if (homeChannels.isEmpty()) homeChannels = HomeChannels.ALL.take(CHANNEL_BATCH_SIZE)
        if (homeFeedTab == HomeFeedTab.PLAYLISTS && homePlaylistsPlatform != platform && !homeFeedLoading) {
            loadHomePlaylists(platform)
        }
    }

    fun selectHomeFeedTab(tab: HomeFeedTab) {
        if (homeFeedTab == tab) return
        homeFeedTab = tab
        if (tab == HomeFeedTab.PLAYLISTS &&
            (homePlaylistsPlatform != homePlatform || (homePlaylists.isEmpty() && !homeFeedLoading))
        ) {
            loadHomePlaylists(homePlatform)
        }
    }

    /** 「换一批」：频道视图随机换 9 个频道，歌单视图按随机关键词重新拉取。 */
    fun shuffleHomeFeed() {
        if (homeFeedTab == HomeFeedTab.CHANNELS) {
            homeChannels = shuffledCopy(HomeChannels.ALL).take(CHANNEL_BATCH_SIZE)
            message = "已换一批频道"
        } else {
            loadHomePlaylists(homePlatform)
        }
    }

    private fun <T> shuffledCopy(source: List<T>): List<T> {
        val list = ArrayList(source)
        for (i in list.lastIndex downTo 1) {
            val j = kotlin.random.Random.nextInt(i + 1)
            val tmp = list[i]
            list[i] = list[j]
            list[j] = tmp
        }
        return list
    }

    private fun resetHomePlaylists() {
        homeFeedToken++
        homePlaylists = emptyList()
        homePlaylistsPlatform = null
        homeFeedError = null
        homeFeedLoading = false
    }

    private fun loadHomePlaylists(platform: Platform) {
        homeFeedLoading = true
        homeFeedError = null
        homePlaylists = emptyList()
        val token = ++homeFeedToken
        scope.launch {
            val keywords = shuffledCopy(HOME_PLAYLIST_KEYWORDS).take(HOME_PLAYLIST_KEYWORD_COUNT)
            var merged = fetchHomePlaylists(platform, keywords)
            if (merged.isEmpty()) {
                // 部分平台切换瞬间容易超时，稍等后整批重试一次
                delay(400)
                merged = fetchHomePlaylists(platform, keywords)
            }
            main.post {
                if (token != homeFeedToken) return@post
                homeFeedLoading = false
                homePlaylistsPlatform = platform
                homePlaylists = merged
                homeFeedError = if (merged.isEmpty()) "暂未加载到歌单，点「换一批」重试" else null
            }
        }
    }

    private suspend fun fetchHomePlaylists(platform: Platform, keywords: List<String>): List<Playlist> {
        val raw = ArrayList<Playlist>()
        for (keyword in keywords) {
            val batch = runCatching { repository.searchPlaylists(platform, keyword, 0) }.getOrNull().orEmpty()
            if (batch.isNotEmpty()) raw.addAll(batch)
        }
        val seen = HashSet<String>()
        val out = ArrayList<Playlist>()
        for (item in shuffledCopy(raw)) {
            if (seen.add("${item.platform.key}:${item.id}")) out.add(item)
            if (out.size >= HOME_PLAYLIST_COUNT) break
        }
        return out
    }

    /** 打开频道：按频道关键词在当前平台翻页搜索去重，攒够后随机起点播放并打开播放页。 */
    fun openChannel(channel: HomeChannel) {
        if (channelLoadingName != null) return
        val platform = homePlatform
        channelLoadingName = channel.name
        message = "正在加载「${channel.name}」…"
        scope.launch {
            val keywords = listOf(channel.keyword, channel.name).filter { it.isNotBlank() }.distinct()
            val songs = ArrayList<Song>()
            val seen = HashSet<String>()
            var page = 0
            while (songs.size < MAX_CHANNEL_SONGS && page < MAX_CHANNEL_PAGES) {
                var added = 0
                for (keyword in keywords) {
                    if (songs.size >= MAX_CHANNEL_SONGS) break
                    val batch = runCatching { repository.searchSongs(platform, keyword, page) }
                        .getOrDefault(emptyList())
                    for (song in batch) {
                        if (seen.add(song.stableKey)) {
                            songs.add(song)
                            added++
                        }
                    }
                }
                if (added == 0) break
                page++
            }
            main.post {
                channelLoadingName = null
                if (songs.isEmpty()) {
                    message = "「${channel.name}」暂无歌曲，请稍后重试"
                } else {
                    val start = kotlin.random.Random.nextInt(songs.size)
                    player.playQueue(songs, start)
                    showPlayer = true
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
        mediaSessionEnabled = settings.mediaSessionEnabled
        wyOfficial = settings.wyOfficial
        directEnabled = settings.directEnabled
        importedScripts = settings.importedScripts()
        audioSources = buildAudioSources()
        val enabledCount = audioSources.count { it.enabled && it.hasScript }
        val lxRunning = audioSources.count { it.enabled && it.hasScript && it.status == "运行中" }
        lxErrors = lxManager.errorMessages()
        lxLogs = lxManager.logsSnapshot(40)
        lxStatusText = "已启用 $enabledCount 个音源" +
            (if (lxRunning > 0) "（$lxRunning 个 LX 运行时运行中）" else "") +
            (if (lxErrors.isNotEmpty()) " · ${lxErrors.size} 个音源初始化失败" else "")
    }

    private fun buildAudioSources(): List<AudioSourceUiState> {
        val imported = settings.importedScripts()
        val defs = BuiltinUrlSources.builtin + ImportedLxScripts.sourceDefs(imported)
        return defs.map { def ->
            val isCustom = !def.builtin
            val script = if (isCustom) imported.firstOrNull { it.id == def.id } else null
            val hasScript = if (isCustom) !script?.code.isNullOrBlank() else true
            val switchOn = settings.isSourceEnabled(def.id)
            val detail = when {
                def.kind == UrlSourceKind.API -> "念心多平台接口，无需脚本"
                isCustom -> script?.displayName().orEmpty().ifBlank { "未导入脚本" }
                else -> lxManager.scriptDisplayName(def.id)
            }
            val status = when {
                !hasScript -> "未导入脚本"
                !switchOn -> "未启用"
                def.kind == UrlSourceKind.API -> "已启用"
                else -> lxManager.statusText(def.id)
            }
            AudioSourceUiState(
                id = def.id,
                name = def.name,
                kindLabel = def.kind.label,
                platformsLabel = def.platformsLabel(),
                platforms = def.platforms,
                description = def.description,
                detail = detail,
                enabled = switchOn,
                status = status,
                builtin = def.builtin,
                custom = isCustom,
                hasScript = hasScript,
            )
        }
    }

    /** 已启用音源数量摘要（用于设置入口与我的页副标题）。 */
    fun sourcesSummary(): String {
        val list = audioSources.ifEmpty { buildAudioSources() }
        val enabled = list.count { it.enabled && it.hasScript }
        return "已启用 $enabled/${list.size} 个音源"
    }

    fun updateQuality(value: Quality) {
        settings.quality = value
        quality = value
        if (player.currentSong != null) {
            player.reloadCurrent()
            message = "音质已设为「${value.label}」，正在重新取链"
        } else {
            message = "音质已设为「${value.label}」"
        }
    }

    fun updateDefaultPlatform(platform: Platform) {
        settings.defaultPlatform = platform
        homePlatform = platform
        searchPlatform = platform
        message = "默认平台已设为「${platform.label}」"
        ensureRanks(force = true)
        resetHomePlaylists()
        if (homeFeedTab == HomeFeedTab.PLAYLISTS) loadHomePlaylists(platform)
    }

    // ---------------------------------------------------------------- 定时关闭

    fun setSleepMinutes(minutes: Int) {
        player.startSleepCountdown(minutes)
        message = if (minutes > 0) "已设置 $minutes 分钟后停止播放" else "已关闭定时关闭"
    }

    fun setSleepAfterTrack() {
        player.startSleepAfterTrack()
        message = "已设置播完本首后停止播放"
    }

    fun clearSleep() {
        player.cancelSleep()
        message = "已关闭定时关闭"
    }

    fun updateMediaSession(enabled: Boolean) {
        settings.mediaSessionEnabled = enabled
        mediaSessionEnabled = enabled
        player.refreshMediaSessionSetting()
        message = if (enabled) "已开启锁屏与通知栏控制" else "已关闭锁屏与通知栏控制"
    }

    /** 单独开关一个音源；关闭后该音源不参与取链，对应 LX 运行时会立即释放。 */
    fun updateSourceEnabled(sourceId: String, enabled: Boolean) {
        settings.setSourceEnabled(sourceId, enabled)
        if (lxManager.isLxSourceId(sourceId)) lxManager.close(sourceId)
        refreshSettings()
        val name = sourceName(sourceId)
        message = if (enabled) "已启用音源「$name」" else "已关闭音源「$name」"
    }

    private fun sourceName(sourceId: String): String =
        BuiltinUrlSources.find(sourceId)?.name
            ?: settings.importedScripts().firstOrNull { it.id == sourceId }?.displayName()
            ?: sourceId

    /** 设置页单独检测一个音源：用当前歌曲或实时搜索的公开曲目单独取链并探测直链。 */
    fun probeSource(sourceId: String) {
        if (sourceId in sourceProbing) return
        sourceProbing = sourceProbing + sourceId
        scope.launch {
            val result = runCatching { repository.probeSource(sourceId, player.currentSong) }
                .getOrElse { SourceProbeResult(sourceId, sourceName(sourceId), false, 0L, message = it.message ?: "检测异常") }
            main.post {
                sourceProbing = sourceProbing - sourceId
                sourceProbes = sourceProbes + (sourceId to result)
                message = "${result.sourceName}：${result.displayText}"
                refreshSettings()
            }
        }
    }

    /** 打开播放页「换源」面板。 */
    fun openSourcePicker() {
        refreshSettings()
        sourcePickerVisible = true
    }

    fun closeSourcePicker() {
        sourcePickerVisible = false
    }

    /** 手动指定当前播放音源；sourceId 为 null 时恢复多源并行竞速。 */
    fun selectSource(sourceId: String?) {
        sourcePickerVisible = false
        player.reloadCurrent(sourceId)
        message = if (sourceId == null) "已切回自动多源竞速" else "已切换音源「${sourceName(sourceId)}」"
    }

    /** 打开「下载音质选择」面板。 */
    fun openDownloadPicker(song: Song) {
        downloadPickerSong = song
    }

    fun closeDownloadPicker() {
        downloadPickerSong = null
    }

    /** 按指定音质下载一首歌；取链与下载均在后台进行，进度与结果在设置页「下载管理」展示。 */
    fun downloadSong(song: Song, selectedQuality: Quality = quality) {
        downloader.download(song, selectedQuality)
        downloadPickerSong = null
        message = "开始下载「${song.name}」（${selectedQuality.label}）"
    }

    fun cancelDownload(key: String) {
        downloader.cancel(key)
        message = "已取消下载"
    }

    fun downloadDir(): String = downloader.downloadDir()

    fun updateWyOfficial(enabled: Boolean) {
        settings.wyOfficial = enabled
        wyOfficial = enabled
        message = if (enabled) "已开启网易官方取链" else "已关闭网易官方取链"
    }

    /** 整体开关内置直连兜底接口；默认关闭，开启后与已启用音源并行参与竞速。 */
    fun updateDirectEnabled(enabled: Boolean) {
        settings.directEnabled = enabled
        directEnabled = enabled
        message = if (enabled) "已启用内置直连兜底" else "已关闭内置直连兜底，仅使用已启用音源"
    }

    /** 校验并写入一条导入脚本（调用方负责线程切换）。返回条目；校验失败返回 null。 */
    private fun importLxScriptInternal(code: String, origin: String, fallbackName: String): ImportedLxScript? {
        val cleaned = code.trim().removePrefix("\uFEFF").trim()
        if (LxScript.validate(cleaned) != null) return null
        val item = settings.upsertImportedScript(cleaned, origin, fallbackName)
        settings.setSourceEnabled(item.id, true)
        lxManager.close(item.id)
        // 导入后立即在后台试加载一次，尽早暴露脚本本身的错误（不再等到首次取链）。
        scope.launch {
            runCatching { lxManager.runtimeFor(item.id) }
            main.post { runCatching { refreshSettings() } }
        }
        return item
    }

    /** 从系统文件选择器选中的脚本文件导入（支持一次选择多个文件，每个脚本成为独立音源）。 */
    fun importLxFromUris(
        context: Context,
        uris: List<Uri>,
        name: String = "",
        platforms: List<Platform>? = null,
        replaceId: String? = null,
    ) {
        if (uris.isEmpty() || lxImportBusy) return
        lxImportBusy = true
        scope.launch {
            val prepared = ArrayList<Triple<String, String, String>>()
            val errors = ArrayList<String>()
            val resolver = context.applicationContext.contentResolver
            for (uri in uris) {
                val label = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "所选文件"
                val result = runCatching {
                    val input = resolver.openInputStream(uri) ?: throw IllegalArgumentException("无法读取所选文件")
                    input.use { stream -> readScriptText(stream) }
                }
                result.onSuccess { code ->
                    val cleaned = code.trim().removePrefix("\uFEFF").trim()
                    val error = LxScript.validate(cleaned)
                    if (error != null) {
                        errors.add("$label：$error")
                    } else {
                        val baseName = label.substringBeforeLast('.').trim()
                        prepared.add(Triple(cleaned, label, baseName))
                    }
                }.onFailure { error ->
                    errors.add("$label：${error.message ?: "文件读取失败"}")
                }
            }
            main.post {
                lxImportBusy = false
                val imported = ArrayList<ImportedLxScript>()
                prepared.forEach { (code, origin, baseName) ->
                    val effectiveName = if (prepared.size == 1 && name.isNotBlank()) name.trim() else baseName
                    val item = if (replaceId != null && prepared.size == 1) {
                        replaceImportedScriptCode(replaceId, code, origin, effectiveName)
                    } else {
                        importLxScriptInternal(code, origin, effectiveName)
                    }
                    if (item != null) {
                        if (prepared.size == 1 && platforms != null) {
                            settings.setSourceOverride(item.id, effectiveName.ifBlank { null }, platforms)
                        }
                        imported.add(item)
                    }
                }
                refreshSettings()
                message = when {
                    imported.isNotEmpty() && errors.isEmpty() ->
                        if (replaceId != null) "已更新音源「${imported[0].displayName()}」"
                        else if (imported.size == 1) "已导入音源「${imported[0].displayName()}」"
                        else "已导入 ${imported.size} 个音源：${imported.joinToString("、") { it.name }}"
                    imported.isNotEmpty() -> "已导入 ${imported.size} 个音源，${errors.size} 个失败：${errors.first()}"
                    errors.isNotEmpty() -> "导入失败：${errors.first()}"
                    else -> "未导入任何脚本"
                }
            }
        }
    }

    private fun readScriptText(stream: java.io.InputStream): String {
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
        return buffer.toByteArray().toString(Charsets.UTF_8)
    }

    /** 移除一个导入脚本音源。 */
    fun removeImportedScript(sourceId: String) {
        val name = sourceName(sourceId)
        if (!settings.removeImportedScript(sourceId)) return
        lxManager.close(sourceId)
        refreshSettings()
        message = "已移除音源「$name」"
    }

    fun importLxFromUrl(
        url: String,
        name: String = "",
        platforms: List<Platform>? = null,
        replaceId: String? = null,
    ) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            message = "请输入脚本地址"
            return
        }
        if (lxImportBusy) return
        lxImportBusy = true
        scope.launch {
            val result = runCatching { Http.get(trimmed, timeoutSec = 12) }
            val host = runCatching { Uri.parse(trimmed).host }.getOrNull().orEmpty().ifBlank { trimmed }
            val baseName = trimmed.substringBefore('?').substringAfterLast('/').substringBeforeLast('.').takeIf { it.isNotBlank() } ?: ""
            main.post {
                lxImportBusy = false
                result.onSuccess { code ->
                    val cleaned = code.trim().removePrefix("\uFEFF").trim()
                    val error = LxScript.validate(cleaned)
                    if (error != null) {
                        message = "导入失败：$error"
                    } else {
                        val effectiveName = name.trim().ifBlank { baseName }
                        val item = if (replaceId != null) {
                            replaceImportedScriptCode(replaceId, cleaned, host, effectiveName)
                        } else {
                            importLxScriptInternal(cleaned, host, effectiveName)
                        }
                        if (item != null && platforms != null) {
                            settings.setSourceOverride(item.id, effectiveName.ifBlank { null }, platforms)
                        }
                        refreshSettings()
                        message = when {
                            item == null -> "导入失败"
                            replaceId != null -> "已更新音源「${item.displayName()}」"
                            else -> "已导入音源「${item.displayName()}」"
                        }
                    }
                }.onFailure { error ->
                    message = "导入失败：${error.message ?: "网络异常"}"
                }
            }
        }
    }

    /** 编辑音源名称与对接平台（对内置与导入音源均生效）。 */
    fun updateSourceMeta(sourceId: String, name: String, platforms: List<Platform>) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            message = "名称不能为空"
            return
        }
        if (platforms.isEmpty()) {
            message = "请至少选择一个对接平台"
            return
        }
        settings.setSourceOverride(sourceId, cleanName, platforms)
        refreshSettings()
        message = "已更新音源「$cleanName」"
    }

    /** 上移一个音源（音源管理列表顺序）。 */
    fun moveSourceUp(sourceId: String) {
        if (settings.moveSourceUp(sourceId)) {
            refreshSettings()
            message = "已上移音源「${sourceName(sourceId)}」"
        }
    }

    /** 替换导入音源的脚本代码并重建其 LX 运行时。 */
    private fun replaceImportedScriptCode(sourceId: String, code: String, origin: String, fallbackName: String): ImportedLxScript? {
        val item = settings.replaceImportedScript(sourceId, code, origin, fallbackName) ?: return null
        lxManager.close(sourceId)
        lxManager.close(item.id)
        settings.setSourceEnabled(item.id, true)
        scope.launch {
            runCatching { lxManager.runtimeFor(item.id) }
            main.post { runCatching { refreshSettings() } }
        }
        return item
    }

    fun resetResolverDefaults() {
        settings.resetResolverDefaults()
        wyOfficial = settings.wyOfficial
        directEnabled = settings.directEnabled
        message = "取链接口已恢复默认"
    }

    fun reloadLxNow() {
        lxManager.closeAll()
        lxErrors = emptyList()
        refreshSettings()
        message = "LX 运行时已重置，正在后台重新加载"
        // 重建后立即并行预热，避免下一次取链刚好落在脚本异步初始化（取 token 等）尚未完成时。
        scope.launch {
            runCatching { lxManager.prewarm() }
            main.post { runCatching { refreshSettings() } }
        }
    }

    fun release() {
        scope.cancel()
        player.release()
        repository.close()
    }

    companion object {
        const val SEARCH_PAGE_SIZE = 20
        private const val MAX_LX_SCRIPT_BYTES = 2 * 1024 * 1024
        private const val CHANNEL_BATCH_SIZE = 9
        private const val MAX_CHANNEL_SONGS = 80
        private const val MAX_CHANNEL_PAGES = 5
        private const val HOME_PLAYLIST_KEYWORD_COUNT = 3
        private const val HOME_PLAYLIST_COUNT = 18
        private val HOME_PLAYLIST_KEYWORDS =
            listOf("流行", "热门", "华语", "情歌", "经典", "民谣", "摇滚", "电子", "轻音乐", "抖音")
    }
}
