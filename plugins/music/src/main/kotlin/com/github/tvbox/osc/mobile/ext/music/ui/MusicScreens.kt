package com.github.tvbox.osc.mobile.ext.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.player.PlayerStatus

@Composable
internal fun MusicRoot(state: MusicAppState, bottomPadding: Dp, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findMusicActivity() }
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    DisposableEffect(dispatcher, state.showPlayer, state.detail, state.section) {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    state.showPlayer -> state.closePlayer()
                    state.detail != null -> state.closeDetail()
                    state.section != MusicSection.HOME -> state.selectSection(MusicSection.HOME)
                    else -> {
                        isEnabled = false
                        try {
                            activity?.onBackPressed()
                        } finally {
                            isEnabled = true
                        }
                    }
                }
            }
        }
        dispatcher?.addCallback(callback)
        onDispose { callback.remove() }
    }

    // 宿主导航是悬浮栏，不占用内容流：竖屏底部胶囊高 52dp + 10dp 外边距再加系统导航栏；
    // 横屏导航在侧边，只需系统导航栏 + 16dp。bottomPadding 来自宿主（自定义导航时已含让位值）。
    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val portrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val clearance = if (portrait) maxOf(bottomPadding, 62.dp + systemBottom) else maxOf(bottomPadding, systemBottom + 16.dp)

    MusicBackdrop(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = clearance),
        ) {
            MusicTopBar(state, onOpenSettings)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state.section) {
                    MusicSection.HOME -> HomeSection(state)
                    MusicSection.SEARCH -> SearchSection(state)
                    MusicSection.MINE -> MineSection(state, onOpenSettings)
                }
            }
            state.message?.let { text -> MessageBar(text) { state.consumeMessage() } }
            state.player.currentSong?.let { MiniPlayerBar(state) }
        }
        if (state.detail != null) {
            DetailOverlay(state)
        }
        if (state.showPlayer) {
            PlayerOverlay(state)
        }
    }
}

/** 顶部分段切换（首页/搜索/我的）与设置入口；底部导航交给宿主，避免双层导航重叠。 */
@Composable
private fun MusicTopBar(state: MusicAppState, onOpenSettings: () -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(999.dp)).background(palette.fill).padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicSection.entries.forEach { item ->
                val selected = state.section == item
                Box(
                    Modifier
                        .height(30.dp)
                        .musicClick(pressed = 0.94f) { state.selectSection(item) }
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) palette.accent else Color.Transparent)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.label,
                        color = if (selected) palette.onAccent else palette.secondary,
                        fontSize = MusicTokens.Footnote,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        MusicIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "音乐设置",
            onClick = onOpenSettings,
            size = 36.dp,
            iconSize = 20.dp,
            tint = palette.secondary,
            filled = false,
        )
    }
}

private fun Context.findMusicActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

// ---------------------------------------------------------------- 顶部通用

@Composable
private fun MessageBar(text: String, onDismiss: () -> Unit) {
    val palette = musicPalette()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.accentSoft)
            .rowClick(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, color = palette.accent, fontSize = MusicTokens.Footnote, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text("知道了", color = palette.accent.copy(alpha = 0.7f), fontSize = MusicTokens.Tiny)
        }
    }
}

@Composable
private fun PlatformSelector(selected: Platform, onSelect: (Platform) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Platform.entries.forEach { platform ->
            MusicSelectPill(platform.label, selected == platform, { onSelect(platform) })
        }
    }
}

// ---------------------------------------------------------------- 首页

@Composable
private fun HomeSection(state: MusicAppState) {
    val palette = musicPalette()
    // 首次进入首页（以及默认平台变化后）自动拉取榜单，无需先点击平台。
    LaunchedEffect(state.homePlatform) { state.ensureRanks() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("音乐", color = palette.label, fontSize = MusicTokens.LargeTitle, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    MusicTag("五平台")
                }
                Spacer(Modifier.height(4.dp))
                Text("QQ / 酷我 / 网易云 / 酷狗 / 咪咕，搜索、榜单、歌单与多源取链", color = palette.secondary, fontSize = MusicTokens.Footnote)
            }
        }
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.fill)
                    .border(1.dp, palette.separator, RoundedCornerShape(14.dp))
                    .rowClick { state.selectSection(MusicSection.SEARCH) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = palette.tertiary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("搜索歌曲、歌手或歌单", color = palette.tertiary, fontSize = MusicTokens.Body)
                }
            }
        }
        item {
            Column {
                Text("榜单平台", color = palette.secondary, fontSize = MusicTokens.Footnote, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                PlatformSelector(state.homePlatform, { state.selectHomePlatform(it) })
            }
        }
        item {
            SectionHeader("热门榜单")
        }
        when {
            state.ranksLoading && state.ranks.isEmpty() -> item { LoadingRow("正在加载榜单…") }
            state.ranksError != null && state.ranks.isEmpty() -> item {
                ErrorCard(state.ranksError ?: "加载失败", "重试") { state.ensureRanks(force = true) }
            }
            state.ranks.isEmpty() -> item { EmptyHint("该平台暂未提供榜单，切换其他平台看看吧") }
            else -> items(state.ranks.size) { index ->
                val rank = state.ranks[index]
                RankRow(rank) { state.openRank(state.homePlatform, rank) }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun RankRow(rank: Rank, onClick: () -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier
            .fillMaxWidth()
            .rowClick(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(rank.cover, Modifier.size(58.dp), corner = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(rank.name, color = palette.label, fontSize = MusicTokens.Body, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val subtitle = listOf(rank.updateTime, rank.description).filter { it.isNotBlank() }.joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, color = palette.secondary, fontSize = MusicTokens.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = palette.tertiary, modifier = Modifier.size(20.dp))
    }
}

// ---------------------------------------------------------------- 搜索

@Composable
private fun SearchSection(state: MusicAppState) {
    val palette = musicPalette()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.fill)
                    .border(1.dp, palette.separator, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = palette.tertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (state.searchText.isEmpty()) {
                        Text("歌曲 / 歌手 / 歌单关键词", color = palette.tertiary, fontSize = MusicTokens.Body)
                    }
                    BasicTextField(
                        value = state.searchText,
                        onValueChange = { state.onSearchTextChange(it) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = palette.label, fontSize = MusicTokens.Body),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            MusicPillButton("搜索", onClick = { state.submitSearch() }, height = 42.dp)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchKind.entries.forEach { kind ->
                MusicSelectPill(kind.label, state.searchKind == kind, { state.selectSearchKind(kind) }, Modifier.padding(end = 8.dp))
            }
            Spacer(Modifier.weight(1f))
            Text("搜索平台：${state.searchPlatform.label}", color = palette.tertiary, fontSize = MusicTokens.Tiny)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            PlatformSelector(
                selected = state.searchPlatform,
                onSelect = { state.selectSearchPlatform(it) },
            )
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (state.searchedKeyword.isBlank()) {
                if (state.searchHistory.isNotEmpty()) {
                    item {
                        SectionHeader("搜索历史", trailing = {
                            MusicPillButton("清空", onClick = { state.clearSearchHistory() }, filled = false, height = 30.dp)
                        })
                    }
                    items(state.searchHistory.size) { index ->
                        val keyword = state.searchHistory[index]
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .rowClick { state.submitSearch(keyword) }
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = palette.tertiary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(keyword, color = palette.label, fontSize = MusicTokens.Body)
                        }
                    }
                } else {
                    item { EmptyHint("输入关键词，搜索 ${state.searchPlatform.label} 的歌曲或歌单") }
                }
                return@LazyColumn
            }
            if (state.searchKind == SearchKind.PLAYLISTS && state.searchPlatform == Platform.MIGU) {
                item { EmptyHint("咪咕音乐暂不支持歌单，请使用「歌曲」搜索或切换其他平台") }
                item { Spacer(Modifier.height(12.dp)) }
                return@LazyColumn
            }
            when {
                state.searchLoading && state.searchKind == SearchKind.SONGS && state.searchSongs.isEmpty() ->
                    item { LoadingRow("正在搜索歌曲…") }
                state.searchLoading && state.searchKind == SearchKind.PLAYLISTS && state.searchPlaylists.isEmpty() ->
                    item { LoadingRow("正在搜索歌单…") }
                state.searchError != null && currentSearchEmpty(state) -> item {
                    ErrorCard(state.searchError ?: "搜索失败", "重试") { state.retrySearch() }
                }
                else -> {
                    if (state.searchKind == SearchKind.SONGS) {
                        items(state.searchSongs.size) { index ->
                            val song = state.searchSongs[index]
                            SongRow(
                                song = song,
                                index = index + 1,
                                contextList = state.searchSongs,
                                showPlatform = true,
                                favorite = state.favorites.any { it.stableKey == song.stableKey },
                                onClick = { state.playSong(song, state.searchSongs) },
                                onFavorite = { state.toggleFavorite(song) },
                            )
                        }
                    } else {
                        items(state.searchPlaylists.size) { index ->
                            val playlist = state.searchPlaylists[index]
                            PlaylistRow(playlist) { state.openPlaylist(state.searchPlatform, playlist) }
                        }
                    }
                    if (state.searchLoading) {
                        item { LoadingRow("加载中…") }
                    } else if (state.searchHasMore) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                MusicPillButton("加载更多", onClick = { state.loadMoreSearch() }, filled = false)
                            }
                        }
                    } else if (!currentSearchEmpty(state)) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                Text("已到末尾", color = palette.tertiary, fontSize = MusicTokens.Footnote)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

private fun currentSearchEmpty(state: MusicAppState): Boolean =
    if (state.searchKind == SearchKind.SONGS) state.searchSongs.isEmpty() else state.searchPlaylists.isEmpty()

@Composable
private fun PlaylistRow(playlist: Playlist, onClick: () -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier
            .fillMaxWidth()
            .rowClick(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(playlist.cover, Modifier.size(54.dp), corner = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(playlist.name, color = palette.label, fontSize = MusicTokens.Body, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            val meta = buildString {
                if (playlist.creator.isNotBlank()) append(playlist.creator)
                if (playlist.trackCount > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("${playlist.trackCount} 首")
                }
                if (playlist.playCount > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("${formatCount(playlist.playCount)} 播放")
                }
            }
            if (meta.isNotBlank()) {
                Text(meta, color = palette.secondary, fontSize = MusicTokens.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MusicTag(playlist.platform.label)
    }
}

private fun formatCount(count: Long): String = when {
    count >= 100_000_000L -> (count / 10_000_000L).toString() + "亿"
    count >= 10_000L -> (count / 1_000L).toString() + "万"
    else -> count.toString()
}

// ---------------------------------------------------------------- 我的

@Composable
private fun MineSection(state: MusicAppState, onOpenSettings: () -> Unit) {
    val palette = musicPalette()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("我的", color = palette.label, fontSize = MusicTokens.LargeTitle, fontWeight = FontWeight.Bold)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MusicCard(Modifier.weight(1f)) {
                    Column {
                        Text(state.favorites.size.toString(), color = palette.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("收藏歌曲", color = palette.secondary, fontSize = MusicTokens.Footnote)
                    }
                }
                MusicCard(Modifier.weight(1f)) {
                    Column {
                        Text(state.history.size.toString(), color = palette.label, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("播放历史", color = palette.secondary, fontSize = MusicTokens.Footnote)
                    }
                }
            }
        }
        item {
            SectionHeader("我的收藏", trailing = {
                if (state.favorites.isNotEmpty()) {
                    MusicPillButton("播放全部", onClick = { state.playAll(state.favorites) }, height = 32.dp)
                }
            })
        }
        if (state.favorites.isEmpty()) {
            item { EmptyHint("还没有收藏，去歌曲右侧点一下爱心吧") }
        } else {
            items(state.favorites.size) { index ->
                val song = state.favorites[index]
                SongRow(
                    song = song,
                    index = index + 1,
                    contextList = state.favorites,
                    showPlatform = true,
                    favorite = true,
                    onClick = { state.playSong(song, state.favorites) },
                    onFavorite = { state.toggleFavorite(song) },
                )
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            SectionHeader("最近播放", trailing = {
                if (state.history.isNotEmpty()) {
                    MusicPillButton("清空", onClick = { state.clearHistory() }, filled = false, height = 30.dp)
                }
            })
        }
        if (state.history.isEmpty()) {
            item { EmptyHint("播放过的歌曲会出现在这里") }
        } else {
            items(state.history.size.coerceAtMost(30)) { index ->
                val song = state.history[index]
                SongRow(
                    song = song,
                    index = index + 1,
                    contextList = state.history,
                    showPlatform = true,
                    favorite = state.favorites.any { it.stableKey == song.stableKey },
                    onClick = { state.playSong(song, state.history) },
                    onFavorite = { state.toggleFavorite(song) },
                )
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(MusicTokens.CardRadius))
                    .background(palette.fill)
                    .border(1.dp, palette.separator, RoundedCornerShape(MusicTokens.CardRadius))
                    .rowClick(onClick = onOpenSettings)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Settings, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("音乐设置", color = palette.label, fontSize = MusicTokens.Body, fontWeight = FontWeight.SemiBold)
                    Text(
                        "音质 ${state.quality.label} · LX 脚本${if (state.lxEnabled) "已启用" else "未启用"} · 取链接口",
                        color = palette.secondary,
                        fontSize = MusicTokens.Footnote,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = palette.tertiary, modifier = Modifier.size(20.dp))
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

// ---------------------------------------------------------------- 通用列表行

@Composable
internal fun SongRow(
    song: Song,
    index: Int?,
    contextList: List<Song>,
    showPlatform: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
) {
    val palette = musicPalette()
    Row(
        Modifier
            .fillMaxWidth()
            .rowClick(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Text(
                index.toString(),
                color = palette.tertiary,
                fontSize = MusicTokens.Footnote,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(26.dp),
            )
        }
        CoverArt(song.cover, Modifier.size(46.dp), corner = 10.dp, iconSize = 18.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.name,
                    color = palette.label,
                    fontSize = MusicTokens.Body,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (song.vip) {
                    Spacer(Modifier.width(6.dp))
                    MusicTag("VIP", Color(0xFFE6A23C))
                }
            }
            Spacer(Modifier.height(2.dp))
            val meta = buildString {
                append(song.artistLine())
                if (song.album.isNotBlank()) append(" · ").append(song.album)
            }
            Text(meta, color = palette.secondary, fontSize = MusicTokens.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showPlatform) {
            MusicTag(song.platform.label)
            Spacer(Modifier.width(4.dp))
        }
        if (song.durationSec > 0) {
            Text(formatTime(song.durationSec * 1000L), color = palette.tertiary, fontSize = MusicTokens.Tiny)
            Spacer(Modifier.width(4.dp))
        }
        MusicIconButton(
            icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (favorite) "取消收藏" else "收藏",
            onClick = onFavorite,
            size = 34.dp,
            iconSize = 18.dp,
            tint = if (favorite) palette.accent else palette.tertiary,
            filled = false,
        )
    }
}

@Composable
private fun LoadingRow(text: String) {
    val palette = musicPalette()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = palette.secondary, fontSize = MusicTokens.Subhead)
    }
}

@Composable
private fun ErrorCard(text: String, actionLabel: String, onAction: () -> Unit) {
    val palette = musicPalette()
    MusicCard(Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = palette.secondary, fontSize = MusicTokens.Subhead, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            MusicPillButton(actionLabel, onClick = onAction, height = 34.dp)
        }
    }
}

// ---------------------------------------------------------------- 迷你播放器

@Composable
private fun MiniPlayerBar(state: MusicAppState) {
    val palette = musicPalette()
    val player = state.player
    val song = player.currentSong ?: return
    val fraction = if (player.durationMs > 0L) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.fill)
            .border(1.dp, palette.separator, RoundedCornerShape(16.dp))
            .rowClick { state.openPlayer() },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(song.cover, Modifier.size(42.dp), corner = 10.dp, iconSize = 18.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(song.name, color = palette.label, fontSize = MusicTokens.Subhead, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        player.status == PlayerStatus.RESOLVING -> "正在解析音源…"
                        player.status == PlayerStatus.PREPARING -> "正在缓冲…"
                        player.status == PlayerStatus.ERROR -> player.errorMessage ?: "播放失败"
                        else -> song.artistLine()
                    },
                    color = if (player.status == PlayerStatus.ERROR) Color(0xFFE5534B) else palette.secondary,
                    fontSize = MusicTokens.Footnote,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MusicIconButton(
                icon = if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (player.isPlaying) "暂停" else "播放",
                onClick = { player.toggle() },
                size = 38.dp,
                iconSize = 24.dp,
            )
            Spacer(Modifier.width(2.dp))
            MusicIconButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = "下一首",
                onClick = { player.next() },
                size = 38.dp,
                iconSize = 24.dp,
                filled = false,
            )
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(palette.separator)) {
            if (fraction > 0f) {
                Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(palette.accent))
            }
        }
    }
}

// ---------------------------------------------------------------- 详情（榜单 / 歌单）

@Composable
private fun DetailOverlay(state: MusicAppState) {
    val palette = musicPalette()
    val target = state.detail ?: return
    val platformLabel = when (target) {
        is DetailTarget.RankTarget -> target.platform.label
        is DetailTarget.PlaylistTarget -> target.platform.label
    }
    MusicBackdrop(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "返回", onClick = { state.closeDetail() })
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.detailTitle, color = palette.label, fontSize = MusicTokens.Title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (state.detailSubtitle.isNotBlank()) {
                        Text(state.detailSubtitle, color = palette.secondary, fontSize = MusicTokens.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                MusicIconButton(Icons.Rounded.Refresh, "刷新", onClick = { state.reloadDetail() })
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverArt(state.detailCover, Modifier.size(96.dp), corner = 16.dp, iconSize = 34.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(state.detailTitle, color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MusicTag(platformLabel)
                                MusicTag("${state.detailSongs.size} 首")
                            }
                            if (state.detailDescription.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(state.detailDescription, color = palette.secondary, fontSize = MusicTokens.Footnote, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MusicPillButton("播放全部", onClick = { state.playDetailAll() }, icon = Icons.Rounded.PlayArrow, height = 38.dp, enabled = state.detailSongs.isNotEmpty())
                        Spacer(Modifier.width(10.dp))
                        Text("共 ${state.detailSongs.size} 首", color = palette.secondary, fontSize = MusicTokens.Footnote)
                    }
                }
                when {
                    state.detailLoading -> item { LoadingRow("正在加载歌曲…") }
                    state.detailError != null && state.detailSongs.isEmpty() -> item {
                        ErrorCard(state.detailError ?: "加载失败", "重试") { state.reloadDetail() }
                    }
                    else -> items(state.detailSongs.size) { index ->
                        val song = state.detailSongs[index]
                        SongRow(
                            song = song,
                            index = index + 1,
                            contextList = state.detailSongs,
                            showPlatform = false,
                            favorite = state.favorites.any { it.stableKey == song.stableKey },
                            onClick = { state.playDetailFrom(index) },
                            onFavorite = { state.toggleFavorite(song) },
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------- 全屏播放页

@Composable
private fun PlayerOverlay(state: MusicAppState) {
    val palette = musicPalette()
    val player = state.player
    val song = player.currentSong ?: return
    val favorite = state.favorites.any { it.stableKey == song.stableKey }
    val fraction = if (player.durationMs > 0L) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f

    MusicBackdrop(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "收起播放页", onClick = { state.closePlayer() })
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("正在播放", color = palette.secondary, fontSize = MusicTokens.Footnote, fontWeight = FontWeight.SemiBold)
                    Text(
                        buildString {
                            append(song.platform.label)
                            if (player.resolvedQuality.isNotBlank()) append(" · ").append(player.resolvedQuality)
                            if (player.resolvedProvider.isNotBlank()) append(" · ").append(player.resolvedProvider)
                        },
                        color = palette.tertiary,
                        fontSize = MusicTokens.Tiny,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(42.dp))
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                        CoverArt(song.cover, Modifier.size(236.dp), corner = 26.dp, iconSize = 72.dp)
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(song.name, color = palette.label, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            listOf(song.artistLine(), song.album).filter { it.isNotBlank() }.joinToString(" · "),
                            color = palette.secondary,
                            fontSize = MusicTokens.Subhead,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (song.vip) MusicTag("VIP", Color(0xFFE6A23C))
                            if (state.library.isFavorite(song)) MusicTag("已收藏")
                        }
                    }
                }
                if (player.status == PlayerStatus.ERROR || player.status == PlayerStatus.RESOLVING || player.status == PlayerStatus.PREPARING) {
                    item {
                        MusicCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                val hint = when (player.status) {
                                    PlayerStatus.RESOLVING -> "正在解析音源…"
                                    PlayerStatus.PREPARING -> "正在缓冲音频…"
                                    else -> player.errorMessage ?: "播放失败"
                                }
                                Text(
                                    hint,
                                    color = if (player.status == PlayerStatus.ERROR) Color(0xFFE5534B) else palette.secondary,
                                    fontSize = MusicTokens.Subhead,
                                    textAlign = TextAlign.Center,
                                )
                                if (player.status == PlayerStatus.ERROR) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        MusicPillButton("重试", onClick = { player.retry() }, height = 34.dp)
                                        MusicPillButton("下一首", onClick = { player.next() }, filled = false, height = 34.dp)
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .pointerInput(player.durationMs) {
                                    detectTapGestures { offset ->
                                        if (player.durationMs > 0L && size.width > 0) {
                                            val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                                            player.seekTo((player.durationMs * ratio).toLong())
                                        }
                                    }
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)).background(palette.fillStrong))
                            Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(RoundedCornerShape(999.dp)).background(palette.accent))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            Text(formatTime(player.positionMs), color = palette.secondary, fontSize = MusicTokens.Tiny)
                            Spacer(Modifier.weight(1f))
                            Text(formatTime(if (player.durationMs > 0L) player.durationMs else song.durationSec * 1000L), color = palette.secondary, fontSize = MusicTokens.Tiny)
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .musicClick(pressed = 0.94f) { player.cyclePlayMode() }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(player.playMode.label, color = palette.secondary, fontSize = MusicTokens.Tiny, fontWeight = FontWeight.SemiBold)
                        }
                        MusicIconButton(Icons.Rounded.SkipPrevious, "上一首", onClick = { player.previous() }, size = 46.dp, iconSize = 28.dp, filled = false)
                        Box(
                            Modifier
                                .size(64.dp)
                                .musicClick(pressed = 0.92f) { player.toggle() }
                                .clip(CircleShape)
                                .background(palette.accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (player.isPlaying) "暂停" else "播放",
                                tint = palette.onAccent,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        MusicIconButton(Icons.Rounded.SkipNext, "下一首", onClick = { player.next() }, size = 46.dp, iconSize = 28.dp, filled = false)
                        MusicIconButton(
                            icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (favorite) "取消收藏" else "收藏",
                            onClick = { state.toggleFavorite(song) },
                            size = 40.dp,
                            iconSize = 21.dp,
                            tint = if (favorite) palette.accent else palette.secondary,
                            filled = false,
                        )
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MusicPillButton("后退 15s", onClick = { player.seekBy(-15_000L) }, filled = false, height = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        MusicPillButton("前进 15s", onClick = { player.seekBy(15_000L) }, filled = false, height = 34.dp)
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        SectionHeader("歌词", trailing = {
                            if (player.lyricsLoading) {
                                Text("加载中…", color = palette.tertiary, fontSize = MusicTokens.Tiny)
                            }
                        })
                        Spacer(Modifier.height(8.dp))
                        LyricsPanel(player.lyrics, player.positionMs, player.lyricsLoading)
                    }
                }
                item {
                    SectionHeader("播放队列 (${player.queue.size})")
                }
                items(player.queue.size) { index ->
                    val item = player.queue[index]
                    val current = index == player.index
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .rowClick { player.playAt(index) }
                            .clip(RoundedCornerShape(12.dp))
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (current) {
                            Icon(Icons.Rounded.MusicNote, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        } else {
                            Text((index + 1).toString(), color = palette.tertiary, fontSize = MusicTokens.Tiny, modifier = Modifier.width(16.dp), textAlign = TextAlign.Center)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.name,
                                color = if (current) palette.accent else palette.label,
                                fontSize = MusicTokens.Subhead,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(item.artistLine(), color = palette.secondary, fontSize = MusicTokens.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(formatTime(item.durationSec * 1000L), color = palette.tertiary, fontSize = MusicTokens.Tiny)
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun LyricsPanel(lyrics: Lyrics, positionMs: Long, loading: Boolean) {
    val palette = musicPalette()
    if (lyrics.isEmpty) {
        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
            Text(if (loading) "歌词加载中…" else "暂无歌词", color = palette.tertiary, fontSize = MusicTokens.Subhead)
        }
        return
    }
    val current = lyrics.indexAt(positionMs)
    val lines = lyrics.lines
    val start = (current - 1).coerceAtLeast(0)
    val end = (current + 2).coerceAtMost(lines.lastIndex)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.fill)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (i in start..end) {
            val line = lines[i]
            val isCurrent = i == current
            Text(
                line.text.ifBlank { "♪" },
                color = when {
                    isCurrent -> palette.accent
                    i < current -> palette.tertiary
                    else -> palette.secondary
                },
                fontSize = if (isCurrent) 18.sp else MusicTokens.Subhead,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = if (isCurrent) 6.dp else 4.dp),
            )
            if (isCurrent && line.translation.isNotBlank()) {
                Text(
                    line.translation,
                    color = palette.secondary,
                    fontSize = MusicTokens.Footnote,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
