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
import com.github.tvbox.osc.mobile.ext.music.store.LibraryStore
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal enum class MusicSection(val label: String) {
    HOME("主页"), SEARCH("搜索"), MINE("资料库")
}

internal enum class SearchKind(val label: String) {
    SONGS("歌曲"), PLAYLISTS("歌单")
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
    var lxImportBusy by mutableStateOf(false)
        private set

    init {
        // 后台预热 LX 运行时，避免首次点播时才加载脚本造成等待
        scope.launch { runCatching { lxManager.prewarm() } }
    }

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
        mediaSessionEnabled = settings.mediaSessionEnabled
        wyOfficial = settings.wyOfficial
        directEnabled = settings.directEnabled
        importedScripts = settings.importedScripts()
        audioSources = buildAudioSources()
        val enabledCount = audioSources.count { it.enabled && it.hasScript }
        val lxRunning = audioSources.count { it.enabled && it.hasScript && it.status == "运行中" }
        lxStatusText = "已启用 $enabledCount 个音源" + if (lxRunning > 0) "（$lxRunning 个 LX 运行时运行中）" else ""
        lxLogs = lxManager.logsSnapshot()
        if (lxLogs.isEmpty()) {
            lxManager.lastError()?.let { lxStatusText = "$lxStatusText · 初始化失败：$it" }
        }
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

    fun updateWyOfficial(enabled: Boolean) {
        settings.wyOfficial = enabled
        wyOfficial = enabled
        message = if (enabled) "已开启网易官方取链" else "已关闭网易官方取链"
    }

    /** 整体开关内置直连兜底接口；关闭后只使用音源管理中已启用的音源取链。 */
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
        return item
    }

    /** 从系统文件选择器选中的脚本文件导入（支持一次选择多个文件，每个脚本成为独立音源）。 */
    fun importLxFromUris(context: Context, uris: List<Uri>) {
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
                    importLxScriptInternal(code, origin, baseName)?.let { imported.add(it) }
                }
                refreshSettings()
                message = when {
                    imported.isNotEmpty() && errors.isEmpty() ->
                        if (imported.size == 1) "已导入音源「${imported[0].displayName()}」"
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
                        val item = importLxScriptInternal(cleaned, host, baseName)
                        refreshSettings()
                        message = if (item != null) "已导入音源「${item.displayName()}」" else "导入失败"
                    }
                }.onFailure { error ->
                    message = "导入失败：${error.message ?: "网络异常"}"
                }
            }
        }
    }

    fun resetResolverDefaults() {
        settings.resetResolverDefaults()
        wyOfficial = settings.wyOfficial
        directEnabled = settings.directEnabled
        message = "取链接口已恢复默认"
    }

    fun reloadLxNow() {
        lxManager.closeAll()
        refreshSettings()
        message = "LX 运行时已重置，下次取链时重新加载"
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
