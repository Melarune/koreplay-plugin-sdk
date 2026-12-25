package com.github.tvbox.osc.mobile.ext.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Playlist
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Rank
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.player.PlayMode
import com.github.tvbox.osc.mobile.ext.music.player.PlayerStatus
import kotlinx.coroutines.delay

@Composable
internal fun MusicRoot(state: MusicAppState, bottomPadding: Dp, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findMusicActivity() }
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val hostNav = HostNavigationBridge.controller()
    var queueVisible by remember { mutableStateOf(false) }
    var qualityVisible by remember { mutableStateOf(false) }
    var sleepVisible by remember { mutableStateOf(false) }
    var posterVisible by remember { mutableStateOf(false) }

    DisposableEffect(
        dispatcher,
        state.showPlayer,
        state.detail,
        state.section,
        queueVisible,
        qualityVisible,
        sleepVisible,
        posterVisible,
    ) {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    state.showPlayer && posterVisible -> posterVisible = false
                    state.showPlayer && qualityVisible -> qualityVisible = false
                    state.showPlayer && sleepVisible -> sleepVisible = false
                    state.showPlayer && queueVisible -> queueVisible = false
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
    LaunchedEffect(state.showPlayer) {
        if (!state.showPlayer) {
            queueVisible = false
            qualityVisible = false
            sleepVisible = false
            posterVisible = false
        }
    }
    LaunchedEffect(state.player.sleepNotice) {
        state.player.sleepNotice?.let { text ->
            state.notify(text)
            state.player.consumeSleepNotice()
        }
    }

    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hostHidden = hostNav.available
    // 宿主导航隐藏成功（与短剧一致的全屏形态）时只让出系统手势条，最多 10dp；
    // 旧宿主没有隐藏能力时退回按宿主传入的 bottomPadding 让位，保证不重叠。
    val dockBottom = if (hostHidden) {
        minOf(systemBottom, 10.dp) + 4.dp
    } else {
        maxOf(bottomPadding, systemBottom + 12.dp) + 4.dp
    }
    val hasMini = state.player.currentSong != null
    val dockHeight = 58.dp + if (hasMini) 62.dp else 0.dp
    val contentBottom = dockBottom + dockHeight + 18.dp

    MusicBackdrop(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            when (state.section) {
                MusicSection.HOME -> HomeSection(state, contentBottom)
                MusicSection.SEARCH -> SearchSection(state, contentBottom)
                MusicSection.MINE -> LibrarySection(state, onOpenSettings, contentBottom)
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 13.dp)
                .padding(bottom = dockBottom),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (hasMini) MiniPlayerCapsule(state)
            DockTabBar(state, onOpenSettings)
        }
        state.message?.let { text ->
            MusicToast(
                text = text,
                onDismiss = { state.consumeMessage() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 24.dp, end = 24.dp, bottom = contentBottom),
            )
        }
        if (state.detail != null) {
            DetailOverlay(state)
        }
        if (state.showPlayer) {
            PlayerOverlay(
                state = state,
                queueVisible = queueVisible,
                onToggleQueue = { queueVisible = !queueVisible },
                onOpenQuality = {
                    queueVisible = false
                    sleepVisible = false
                    qualityVisible = true
                },
                onOpenSleep = {
                    queueVisible = false
                    qualityVisible = false
                    sleepVisible = true
                },
                onOpenPoster = { posterVisible = true },
            )
            if (qualityVisible) QualityPanel(state) { qualityVisible = false }
            if (sleepVisible) SleepPanel(state) { sleepVisible = false }
            if (posterVisible) PosterWall(state) { posterVisible = false }
        }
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

// ---------------------------------------------------------------- 通用头部/提示

@Composable
private fun MusicHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    val palette = musicPalette()
    Row(
        modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = palette.label,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1).sp,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

@Composable
private fun MusicToast(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val palette = musicPalette()
    LaunchedEffect(text) {
        delay(2600)
        onDismiss()
    }
    Box(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (palette.dark) Color(0xFF2C2C2E).copy(alpha = 0.95f) else Color(0xFF1C1C1E).copy(alpha = 0.88f))
            .rowClick(onClick = onDismiss)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PlatformPill(platform: Platform, expanded: Boolean, onClick: () -> Unit) {
    val palette = musicPalette()
    val accent = platformAccent(platform)
    GlassSurface(
        modifier = Modifier.height(30.dp).musicClick(pressed = 0.94f, onClick = onClick),
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            Modifier.height(30.dp).padding(start = 8.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(6.dp))
            Text(platformShort(platform), color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.width(3.dp))
            Icon(
                Icons.Rounded.ExpandMore,
                null,
                tint = accent,
                modifier = Modifier.size(15.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f },
            )
        }
    }
}

@Composable
private fun PlatformMenu(
    current: Platform,
    onSelect: (Platform) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = musicPalette()
    Column(
        modifier
            .width(176.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.glassMenu)
            .border(0.5.dp, palette.glassBorder, RoundedCornerShape(14.dp))
            .padding(6.dp),
    ) {
        Platform.entries.forEach { platform ->
            val selected = platform == current
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) palette.accentSoft else Color.Transparent)
                    .musicClick(pressed = 0.97f) { onSelect(platform) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(platformAccent(platform)))
                Spacer(Modifier.width(8.dp))
                Text(
                    platform.label,
                    color = if (selected) palette.accent else palette.label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(Icons.Rounded.Check, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun PlatformBadge(platform: Platform) {
    val accent = platformAccent(platform)
    Box(
        Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        Text(platformShort(platform), color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

// ---------------------------------------------------------------- 首页

@Composable
private fun HomeSection(state: MusicAppState, bottomInset: Dp) {
    var menuOpen by remember { mutableStateOf(false) }
    // 首次进入首页（以及默认平台变化后）自动拉取榜单、频道与歌单，无需先点击平台。
    LaunchedEffect(state.homePlatform) {
        state.ensureRanks()
        state.ensureHomeFeed()
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomInset),
        ) {
            item {
                MusicHeader(
                    title = "现在就听",
                    trailing = { PlatformPill(state.homePlatform, menuOpen) { menuOpen = !menuOpen } },
                )
            }
            item { DuoShelf(state) }
            item { HomeFeedSection(state) }
            when {
                state.ranksLoading && state.ranks.isEmpty() -> item { LoadingHint("正在加载榜单…") }
                state.ranksError != null && state.ranks.isEmpty() -> item {
                    ErrorCard(state.ranksError ?: "榜单加载失败", "重试") { state.ensureRanks(force = true) }
                }
                state.ranks.isEmpty() -> item { EmptyHint("该平台暂未提供榜单，点右上角切换其他平台") }
                else -> {
                    item { SectionHead("精品榜单", action = "换一批") { state.ensureRanks(force = true) } }
                    items(state.ranks.chunked(3)) { row ->
                        RankGridRow(row, state.homePlatform) { rank -> state.openRank(state.homePlatform, rank) }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            if (state.history.isNotEmpty()) {
                item { SectionHead("最近播放") }
                items(state.history.take(8).chunked(2)) { row ->
                    HotRow(row, state) { song -> state.playSong(song, state.history) }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
        if (menuOpen) {
            Box(Modifier.fillMaxSize().rowClick { menuOpen = false })
            PlatformMenu(
                current = state.homePlatform,
                onSelect = { platform ->
                    menuOpen = false
                    state.selectHomePlatform(platform)
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 44.dp, end = 20.dp),
            )
        }
    }
}

@Composable
private fun SectionHead(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = musicPalette()
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            title,
            color = palette.label,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            Text(
                action,
                color = palette.accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .musicClick(pressed = 0.92f, onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun DuoShelf(state: MusicAppState) {
    val ranks = state.ranks
    Row(
        Modifier.fillMaxWidth().padding(bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val first = ranks.getOrNull(0)
        DuoCard(
            kicker = "猜你喜欢",
            title = first?.name ?: if (state.ranksLoading) "正在加载…" else "暂无榜单",
            subtitle = first?.let { rank ->
                listOf(rank.updateTime, rank.description).filter { it.isNotBlank() }.joinToString(" · ")
            }?.ifBlank { state.homePlatform.label } ?: state.homePlatform.label,
            cover = first?.cover.orEmpty(),
            accent = platformAccent(state.homePlatform),
            modifier = Modifier.weight(1f),
            onClick = {
                if (first != null) state.openRank(state.homePlatform, first) else state.ensureRanks(force = true)
            },
        )
        val second = ranks.getOrNull(1)
        DuoCard(
            kicker = "听歌雷达",
            title = second?.name ?: "精品榜单",
            subtitle = second?.description?.ifBlank { state.homePlatform.label } ?: "换一批看看",
            cover = second?.cover.orEmpty(),
            accent = Color(0xFF0A84FF),
            modifier = Modifier.weight(1f),
            onClick = {
                if (second != null) state.openRank(state.homePlatform, second) else state.ensureRanks(force = true)
            },
        )
    }
}

@Composable
private fun DuoCard(
    kicker: String,
    title: String,
    subtitle: String,
    cover: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = musicPalette()
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .height(176.dp)
            .musicClick(pressed = 0.97f, onClick = onClick)
            .clip(shape)
            .background(if (palette.dark) Color(0xFF1C1C1E) else Color(0xFFE8E8ED)),
    ) {
        if (cover.isNotBlank()) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(accent.copy(alpha = 0.62f), Color(0xFF1C1C1E).copy(alpha = 0.9f))),
                ),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.10f),
                    0.45f to Color.Transparent,
                    0.72f to Color.Black.copy(alpha = 0.22f),
                    1f to Color.Black.copy(alpha = 0.60f),
                ),
            ),
        )
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.22f))
                .border(0.5.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
                .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(3.dp).height(11.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            Spacer(Modifier.width(6.dp))
            Text(kicker, color = Color.White.copy(alpha = 0.98f), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        ) {
            Text(
                title,
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    color = Color.White.copy(alpha = 0.84f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RankGridRow(items: List<Rank>, platform: Platform, onClick: (Rank) -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items.forEach { rank ->
            Column(
                Modifier.weight(1f).musicClick(pressed = 0.96f) { onClick(rank) },
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .shadow(6.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surface2),
                ) {
                    if (rank.cover.isNotBlank()) {
                        AsyncImage(
                            model = rank.cover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.linearGradient(
                                    listOf(platformAccent(platform).copy(alpha = 0.58f), palette.surface2),
                                ),
                            ),
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.24f)),
                        ),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    rank.name,
                    color = palette.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        repeat(3 - items.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun HotRow(items: List<Song>, state: MusicAppState, onClick: (Song) -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items.forEach { song ->
            Row(
                Modifier
                    .weight(1f)
                    .musicClick(pressed = 0.97f) { onClick(song) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(song.cover, Modifier.size(48.dp), corner = 9.dp, iconSize = 18.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.name,
                        color = palette.label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlatformBadge(song.platform)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            song.artistLine(),
                            color = palette.secondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (items.size == 1) Spacer(Modifier.weight(1f))
    }
}

// ---------------------------------------------------------------- 首页频道 / 歌单板块

@Composable
private fun HomeFeedSection(state: MusicAppState) {
    val palette = musicPalette()
    val channels = state.homeFeedTab == HomeFeedTab.CHANNELS
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (channels) "频道" else "热门歌单",
                color = palette.label,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                "换一批",
                color = palette.accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .musicClick(pressed = 0.92f) { state.shuffleHomeFeed() }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(6.dp))
            HomeFeedTabs(state.homeFeedTab) { state.selectHomeFeedTab(it) }
        }
        if (channels) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.homeChannels.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { channel ->
                            ChannelCard(
                                channel = channel,
                                loading = state.channelLoadingName == channel.name,
                                modifier = Modifier.weight(1f),
                            ) { state.openChannel(channel) }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        } else {
            when {
                state.homeFeedLoading && state.homePlaylists.isEmpty() -> LoadingHint("正在加载歌单…")
                state.homePlaylists.isEmpty() -> EmptyHint(state.homeFeedError ?: "暂无歌单，点「换一批」重试")
                else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    state.homePlaylists.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { playlist ->
                                HomePlaylistCard(playlist, Modifier.weight(1f)) {
                                    state.openPlaylist(playlist.platform, playlist)
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeFeedTabs(current: HomeFeedTab, onSelect: (HomeFeedTab) -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier.clip(RoundedCornerShape(999.dp)).background(palette.fill).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HomeFeedTab.entries.forEach { tab ->
            val selected = tab == current
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (selected) (if (palette.dark) Color(0xFF48484A) else Color.White) else Color.Transparent,
                    )
                    .musicClick(pressed = 0.94f) { onSelect(tab) }
                    .padding(horizontal = 11.dp, vertical = 4.dp),
            ) {
                Text(
                    tab.label,
                    color = if (selected) palette.label else palette.secondary,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ChannelCard(
    channel: HomeChannel,
    loading: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = musicPalette()
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.musicClick(pressed = 0.96f, onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(5.dp, shape)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(channel.colorStart), Color(channel.colorEnd)),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .size(42.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 8.dp)
                    .size(26.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    channel.mark,
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "CHANNEL",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    maxLines = 1,
                )
            }
            if (loading) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            channel.name,
            color = palette.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun HomePlaylistCard(playlist: Playlist, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = musicPalette()
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.musicClick(pressed = 0.96f, onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(5.dp, shape)
                .clip(shape)
                .background(palette.surface2),
        ) {
            if (playlist.cover.isNotBlank()) {
                AsyncImage(
                    model = playlist.cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(
                            listOf(platformAccent(playlist.platform).copy(alpha = 0.55f), palette.surface2),
                        ),
                    ),
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.30f)),
                ),
            )
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    platformShort(playlist.platform),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            playlist.name,
            color = palette.label,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = buildString {
            if (playlist.creator.isNotBlank()) append(playlist.creator)
            if (playlist.playCount > 0) {
                if (isNotEmpty()) append(" · ")
                append(formatCount(playlist.playCount))
            }
        }
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(meta, color = palette.tertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- 搜索

@Composable
private fun SearchSection(state: MusicAppState, bottomInset: Dp) {
    val palette = musicPalette()
    Column(Modifier.fillMaxSize()) {
        MusicHeader(title = "搜索", modifier = Modifier.padding(horizontal = 20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF787880).copy(alpha = if (palette.dark) 0.28f else 0.16f))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = palette.tertiary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.searchText.isEmpty()) {
                        Text("歌曲、歌手、歌单", color = palette.tertiary, fontSize = 17.sp, maxLines = 1)
                    }
                    BasicTextField(
                        value = state.searchText,
                        onValueChange = { state.onSearchTextChange(it) },
                        singleLine = true,
                        textStyle = TextStyle(color = palette.label, fontSize = 17.sp),
                        cursorBrush = SolidColor(palette.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { state.submitSearch() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.searchText.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        "清空",
                        tint = palette.tertiary,
                        modifier = Modifier
                            .size(22.dp)
                            .musicClick(pressed = 0.9f) { state.onSearchTextChange("") }
                            .padding(2.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            SearchKind.entries.forEach { kind ->
                SearchTab(kind.label, state.searchKind == kind) { state.selectSearchKind(kind) }
            }
        }
        MusicDivider(Modifier.padding(horizontal = 20.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Platform.entries.forEach { platform ->
                MusicSelectPill(platform.label, state.searchPlatform == platform, { state.selectSearchPlatform(platform) })
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = bottomInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (state.searchedKeyword.isBlank()) {
                if (state.searchHistory.isNotEmpty()) {
                    item {
                        SectionHead("搜索历史", action = "清空") { state.clearSearchHistory() }
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            state.searchHistory.forEach { keyword ->
                                Box(
                                    Modifier
                                        .musicClick(pressed = 0.94f) { state.submitSearch(keyword) }
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF787880).copy(alpha = if (palette.dark) 0.24f else 0.16f))
                                        .padding(horizontal = 11.dp, vertical = 5.dp),
                                ) {
                                    Text(keyword, color = palette.secondary, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                } else {
                    item {
                        EmptyHint("搜索 ${state.searchPlatform.label} 曲库\n输入歌名、歌手或歌单关键词")
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
                return@LazyColumn
            }
            when {
                state.searchLoading && state.searchKind == SearchKind.SONGS && state.searchSongs.isEmpty() ->
                    item { LoadingHint("正在搜索歌曲…") }
                state.searchLoading && state.searchKind == SearchKind.PLAYLISTS && state.searchPlaylists.isEmpty() ->
                    item { LoadingHint("正在搜索歌单…") }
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
                        item { LoadingHint("加载中…") }
                    } else if (state.searchHasMore) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                MusicPillButton("加载更多", onClick = { state.loadMoreSearch() }, filled = false, height = 38.dp)
                            }
                        }
                    } else if (!currentSearchEmpty(state)) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                                Text("已到末尾", color = palette.tertiary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun SearchTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = musicPalette()
    Column(
        Modifier.musicClick(pressed = 0.94f, onClick = onClick).padding(top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            color = if (selected) palette.label else palette.tertiary,
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
        Spacer(Modifier.height(9.dp))
        Box(
            Modifier
                .width(18.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) palette.accent else Color.Transparent),
        )
        Spacer(Modifier.height(1.dp))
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
            .clip(RoundedCornerShape(12.dp))
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(playlist.cover, Modifier.size(56.dp), corner = 12.dp, iconSize = 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                playlist.name,
                color = palette.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(playlist.platform)
                if (meta.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(meta, color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun formatCount(count: Long): String = when {
    count >= 100_000_000L -> (count / 10_000_000L).toString() + "亿"
    count >= 10_000L -> (count / 1_000L).toString() + "万"
    else -> count.toString()
}

// ---------------------------------------------------------------- 资料库

@Composable
private fun LibrarySection(state: MusicAppState, onOpenSettings: () -> Unit, bottomInset: Dp) {
    val palette = musicPalette()
    var expanded by remember { mutableStateOf("fav") }
    LaunchedEffect(Unit) { state.refreshLibrary() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomInset),
    ) {
        item { MusicHeader(title = "资料库") }
        item {
            LibItem(
                icon = Icons.Rounded.Favorite,
                label = "喜欢的音乐",
                count = state.favorites.size.toString(),
                expanded = expanded == "fav",
            ) { expanded = if (expanded == "fav") "" else "fav" }
        }
        if (expanded == "fav") {
            if (state.favorites.isEmpty()) {
                item { EmptyHint("还没有收藏，点歌曲右侧的爱心即可收藏") }
            } else {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MusicPillButton(
                            "播放全部",
                            onClick = { state.playAll(state.favorites) },
                            icon = Icons.Rounded.PlayArrow,
                            height = 34.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("共 ${state.favorites.size} 首", color = palette.secondary, fontSize = 13.sp)
                    }
                }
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
        }
        item { MusicDivider(Modifier.padding(vertical = 2.dp)) }
        item {
            LibItem(
                icon = Icons.Rounded.History,
                label = "最近播放",
                count = state.history.size.toString(),
                expanded = expanded == "recent",
            ) { expanded = if (expanded == "recent") "" else "recent" }
        }
        if (expanded == "recent") {
            val history = state.history.take(60)
            if (history.isEmpty()) {
                item { EmptyHint("播放过的歌曲会出现在这里") }
            } else {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MusicPillButton(
                            "播放全部",
                            onClick = { state.playAll(history) },
                            icon = Icons.Rounded.PlayArrow,
                            height = 34.dp,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "清空",
                            color = palette.accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .musicClick(pressed = 0.94f) { state.clearHistory() }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
                items(history.size) { index ->
                    val song = history[index]
                    SongRow(
                        song = song,
                        index = index + 1,
                        contextList = history,
                        showPlatform = true,
                        favorite = state.favorites.any { it.stableKey == song.stableKey },
                        onClick = { state.playSong(song, history) },
                        onFavorite = { state.toggleFavorite(song) },
                    )
                }
            }
        }
        item { MusicDivider(Modifier.padding(vertical = 2.dp)) }
        item {
            LibItem(
                icon = Icons.Rounded.Settings,
                label = "音乐设置",
                count = "",
                expanded = false,
                subtitle = "音质 ${state.quality.label} · ${state.sourcesSummary()}",
                onClick = onOpenSettings,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun LibItem(
    icon: ImageVector,
    label: String,
    count: String,
    expanded: Boolean,
    subtitle: String = "",
    onClick: () -> Unit,
) {
    val palette = musicPalette()
    Row(
        Modifier.fillMaxWidth().rowClick(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = palette.accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = palette.label, fontSize = 17.sp)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = palette.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (count.isNotBlank()) {
            Text(count, color = palette.tertiary, fontSize = 15.sp)
            Spacer(Modifier.width(8.dp))
        }
        if (subtitle.isBlank()) {
            Text(
                "›",
                color = palette.tertiary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 90f else 0f },
            )
        }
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
    modifier: Modifier = Modifier,
) {
    val palette = musicPalette()
    Row(
        modifier
            .fillMaxWidth()
            .rowClick(onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Text(
                index.toString(),
                color = palette.tertiary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(26.dp),
            )
        }
        CoverArt(song.cover, Modifier.size(48.dp), corner = 9.dp, iconSize = 18.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.name,
                    color = palette.label,
                    fontSize = 16.sp,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showPlatform) {
                    PlatformBadge(song.platform)
                    Spacer(Modifier.width(6.dp))
                }
                val meta = buildString {
                    append(song.artistLine())
                    if (song.album.isNotBlank()) append(" · ").append(song.album)
                }
                Text(meta, color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (song.durationSec > 0) {
            Spacer(Modifier.width(8.dp))
            Text(formatTime(song.durationSec * 1000L), color = palette.tertiary, fontSize = 11.sp)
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
private fun LoadingHint(text: String) {
    val palette = musicPalette()
    Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
        Text(text, color = palette.secondary, fontSize = 14.sp)
    }
}

@Composable
private fun ErrorCard(text: String, actionLabel: String, modifier: Modifier = Modifier, onAction: () -> Unit) {
    val palette = musicPalette()
    MusicCard(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = palette.secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            MusicPillButton(actionLabel, onClick = onAction, height = 34.dp)
        }
    }
}

// ---------------------------------------------------------------- 悬浮 Dock（迷你播放器 + 胶囊底栏）

@Composable
private fun MiniPlayerCapsule(state: MusicAppState) {
    val palette = musicPalette()
    val player = state.player
    val song = player.currentSong ?: return
    val fraction = if (player.durationMs > 0L) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f
    val transition = rememberInfiniteTransition(label = "miniArtSpin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)),
        label = "miniArtAngle",
    )
    val lyricLine = if (player.lyrics.isEmpty) {
        ""
    } else {
        player.lyrics.lines.getOrNull(player.lyrics.indexAt(player.positionMs))?.text.orEmpty()
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .musicClick(pressed = 0.98f) { state.openPlayer() },
        shape = RoundedCornerShape(999.dp),
    ) {
        if (fraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(58.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFFFA2D48).copy(alpha = if (palette.dark) 0.32f else 0.24f),
                                Color(0xFFFA2D48).copy(alpha = 0.02f),
                            ),
                        ),
                    ),
            )
        }
        Row(
            Modifier.fillMaxSize().padding(start = 7.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                song.cover,
                Modifier
                    .size(44.dp)
                    .graphicsLayer { rotationZ = if (player.isPlaying) angle else 0f },
                corner = 22.dp,
                iconSize = 18.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.name,
                    color = palette.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                val sub = when {
                    player.status == PlayerStatus.RESOLVING -> "正在解析音源…"
                    player.status == PlayerStatus.PREPARING -> "正在缓冲…"
                    player.status == PlayerStatus.ERROR -> player.errorMessage ?: "播放失败"
                    lyricLine.isNotBlank() -> lyricLine
                    else -> song.artistLine()
                }
                val subIsLyric = lyricLine.isNotBlank() && sub == lyricLine
                Text(
                    sub,
                    color = when {
                        subIsLyric -> palette.npLyricOn
                        player.status == PlayerStatus.ERROR -> Color(0xFFE5534B)
                        else -> palette.secondary
                    },
                    fontSize = if (subIsLyric) 13.sp else 12.sp,
                    fontWeight = if (subIsLyric) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier.size(40.dp).musicClick(pressed = 0.86f) { player.toggle() }.clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (player.isPreparing) {
                    CircularProgressIndicator(color = palette.label, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Icon(
                        if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (player.isPlaying) "暂停" else "播放",
                        tint = palette.label,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Box(
                Modifier.size(40.dp).musicClick(pressed = 0.86f) { player.next() }.clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SkipNext, "下一首", tint = palette.label, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun DockTabBar(state: MusicAppState, onOpenSettings: () -> Unit) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth().height(58.dp),
        shape = RoundedCornerShape(28.dp),
    ) {
        Row(Modifier.fillMaxSize()) {
            DockItem("主页", Icons.Rounded.Home, state.section == MusicSection.HOME) {
                state.selectSection(MusicSection.HOME)
            }
            DockItem("搜索", Icons.Rounded.Search, state.section == MusicSection.SEARCH) {
                state.selectSection(MusicSection.SEARCH)
            }
            DockItem("资料库", Icons.Rounded.ViewList, state.section == MusicSection.MINE) {
                state.selectSection(MusicSection.MINE)
            }
            DockItem("设置", Icons.Rounded.Settings, false) { onOpenSettings() }
        }
    }
}

@Composable
private fun RowScope.DockItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val palette = musicPalette()
    val tint = if (selected) palette.accent else palette.secondary.copy(alpha = 0.78f)
    val scale by animateFloatAsState(
        if (selected) 1.12f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "dockIconScale",
    )
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .musicClick(pressed = 0.9f, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            label,
            tint = tint,
            modifier = Modifier.size(24.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        )
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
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
    Box(Modifier.fillMaxSize().background(palette.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "返回", onClick = { state.closeDetail() })
                Spacer(Modifier.width(8.dp))
                Text(
                    state.detailTitle,
                    color = palette.label,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                MusicIconButton(Icons.Rounded.Refresh, "刷新", onClick = { state.reloadDetail() }, filled = false, tint = palette.secondary)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                item {
                    Box(Modifier.fillMaxWidth().height(250.dp)) {
                        if (state.detailCover.isNotBlank()) {
                            AsyncImage(
                                model = state.detailCover,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.linearGradient(listOf(palette.accent.copy(alpha = 0.42f), palette.bg)),
                                ),
                            )
                        }
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    0f to palette.bg.copy(alpha = 0.12f),
                                    0.42f to palette.bg.copy(alpha = 0.50f),
                                    1f to palette.bg,
                                ),
                            ),
                        )
                        Column(
                            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                        ) {
                            Text(
                                state.detailTitle,
                                color = palette.label,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.8).sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MusicTag(platformLabel)
                                Spacer(Modifier.width(6.dp))
                                MusicTag("${state.detailSongs.size} 首")
                                if (state.detailSubtitle.isNotBlank()) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        state.detailSubtitle,
                                        color = palette.secondary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (state.detailDescription.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    state.detailDescription,
                                    color = palette.secondary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MusicPillButton(
                            "播放全部",
                            onClick = { state.playDetailAll() },
                            icon = Icons.Rounded.PlayArrow,
                            height = 40.dp,
                            enabled = state.detailSongs.isNotEmpty(),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("共 ${state.detailSongs.size} 首", color = palette.secondary, fontSize = 13.sp)
                    }
                }
                when {
                    state.detailLoading -> item { LoadingHint("正在加载歌曲…") }
                    state.detailError != null && state.detailSongs.isEmpty() -> item {
                        ErrorCard(
                            text = state.detailError ?: "加载失败",
                            actionLabel = "重试",
                            modifier = Modifier.padding(horizontal = 20.dp),
                        ) { state.reloadDetail() }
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
                            modifier = Modifier.padding(horizontal = 14.dp),
                        )
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------- 全屏播放页

@Composable
private fun PlayerOverlay(
    state: MusicAppState,
    queueVisible: Boolean,
    onToggleQueue: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenPoster: () -> Unit,
) {
    val palette = musicPalette()
    val player = state.player
    val song = player.currentSong ?: return
    val favorite = state.favorites.any { it.stableKey == song.stableKey }
    val fraction = if (player.durationMs > 0L) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f
    val context = LocalContext.current
    val screenWidth = context.resources.configuration.screenWidthDp.dp
    val artSize = minOf(screenWidth * 0.72f, 320.dp)
    val totalMs = if (player.durationMs > 0L) player.durationMs else song.durationSec * 1000L

    Box(Modifier.fillMaxSize().background(palette.npBg)) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(
                        Color(0xFFFA2D48).copy(alpha = if (palette.dark) 0.22f else 0.22f),
                        Color.Transparent,
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(
                        Color(0xFFF0C8D2).copy(alpha = if (palette.dark) 0.08f else 0.32f),
                        Color.Transparent,
                    ),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.label.copy(alpha = 0.18f)),
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    song.name,
                    color = palette.label,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    song.artistLine(),
                    color = palette.secondary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                val qualityText = qualityLabel(player.resolvedQuality.ifBlank { state.quality.key })
                val providerText = player.resolvedProvider
                Text(
                    "音质 $qualityText" + if (providerText.isNotBlank()) " · $providerText" else "",
                    color = palette.tertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier.fillMaxWidth().padding(start = 36.dp, end = 36.dp, top = 12.dp, bottom = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                CoverArt(
                    song.cover,
                    Modifier
                        .size(artSize)
                        .shadow(18.dp, RoundedCornerShape(16.dp), clip = false),
                    corner = 16.dp,
                    iconSize = 72.dp,
                )
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    player.status == PlayerStatus.ERROR -> PlayerStatusPanel(
                        message = player.errorMessage ?: "播放失败",
                        isError = true,
                        onRetry = { player.retry() },
                        onNext = { player.next() },
                    )
                    player.lyrics.isEmpty -> Text(
                        when {
                            player.lyricsLoading -> "歌词加载中…"
                            player.status == PlayerStatus.RESOLVING -> "正在解析音源…"
                            player.status == PlayerStatus.PREPARING -> "正在缓冲音频…"
                            else -> "暂无歌词"
                        },
                        color = palette.tertiary,
                        fontSize = 14.sp,
                    )
                    else -> LyricsStage(player.lyrics, player.positionMs)
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .height(26.dp)
                    .pointerInput(totalMs) {
                        detectTapGestures { offset ->
                            if (totalMs > 0L && size.width > 0) {
                                val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                                player.seekTo((totalMs * ratio).toLong())
                            }
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)).background(palette.fillStrong))
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.npAccent),
                )
            }
            Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 2.dp, bottom = 6.dp)) {
                Text(formatTime(player.positionMs), color = palette.tertiary, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                Text(formatTime(totalMs), color = palette.tertiary, fontSize = 11.sp)
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerIconControl(
                    icon = when (player.playMode) {
                        PlayMode.ORDER, PlayMode.REPEAT_ONE -> Icons.Rounded.Repeat
                        PlayMode.SHUFFLE -> Icons.Rounded.SwapHoriz
                    },
                    description = "播放模式：${player.playMode.label}",
                    size = 42.dp,
                    iconSize = 22.dp,
                    tint = if (player.playMode == PlayMode.ORDER) palette.tertiary else palette.accent,
                    onClick = { player.cyclePlayMode() },
                )
                Spacer(Modifier.width(14.dp))
                PlayerIconControl(
                    icon = Icons.Rounded.SkipPrevious,
                    description = "上一首",
                    size = 52.dp,
                    iconSize = 32.dp,
                    tint = palette.label,
                    onClick = { player.previous() },
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(64.dp).musicClick(pressed = 0.9f) { player.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (player.isPreparing) {
                        CircularProgressIndicator(
                            color = palette.label,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(36.dp),
                        )
                    } else {
                        Icon(
                            if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (player.isPlaying) "暂停" else "播放",
                            tint = palette.label,
                            modifier = Modifier.size(46.dp),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                PlayerIconControl(
                    icon = Icons.Rounded.SkipNext,
                    description = "下一首",
                    size = 52.dp,
                    iconSize = 32.dp,
                    tint = palette.label,
                    onClick = { player.next() },
                )
                Spacer(Modifier.width(14.dp))
                PlayerIconControl(
                    icon = Icons.Rounded.FormatListBulleted,
                    description = "播放队列",
                    size = 42.dp,
                    iconSize = 22.dp,
                    tint = if (queueVisible) palette.accent else palette.tertiary,
                    onClick = onToggleQueue,
                )
            }
            Spacer(Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, bottom = 8.dp)
                    .height(58.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerToolButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = "返回",
                        tint = palette.secondary,
                        modifier = Modifier.weight(1f),
                    ) { state.closePlayer() }
                    PlayerToolButton(
                        icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        label = if (favorite) "已喜欢" else "喜欢",
                        tint = if (favorite) palette.accent else palette.secondary,
                        modifier = Modifier.weight(1f),
                    ) { state.toggleFavorite(song) }
                    PlayerToolButton(
                        icon = Icons.Rounded.GraphicEq,
                        label = "音质",
                        tint = palette.secondary,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenQuality,
                    )
                    PlayerToolButton(
                        icon = Icons.Rounded.Timer,
                        label = player.sleepLabel,
                        tint = if (player.sleepActive) palette.accent else palette.secondary,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenSleep,
                    )
                    PlayerToolButton(
                        icon = Icons.Rounded.GridView,
                        label = "海报",
                        tint = palette.secondary,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenPoster,
                    )
                    PlayerToolButton(
                        icon = Icons.Rounded.Refresh,
                        label = "换源",
                        tint = palette.secondary,
                        modifier = Modifier.weight(1f),
                    ) { player.reloadCurrent() }
                }
            }
        }
        if (queueVisible) {
            Box(Modifier.fillMaxSize().rowClick { onToggleQueue() })
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp)
                    .heightIn(max = 440.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.glassMenu)
                    .border(0.5.dp, palette.glassBorder, RoundedCornerShape(18.dp))
                    .padding(top = 6.dp, bottom = 8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("播放队列", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${player.queue.size} 首", color = palette.secondary, fontSize = 13.sp)
                }
                MusicDivider(Modifier.padding(horizontal = 18.dp))
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(player.queue.size) { index ->
                        val item = player.queue[index]
                        val current = index == player.index
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .rowClick { player.playAt(index) }
                                .clip(RoundedCornerShape(12.dp))
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (current) "♪" else (index + 1).toString(),
                                color = if (current) palette.accent else palette.tertiary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(24.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.name,
                                    color = if (current) palette.accent else palette.label,
                                    fontSize = 15.sp,
                                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    item.artistLine(),
                                    color = palette.secondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (item.durationSec > 0) {
                                Text(formatTime(item.durationSec * 1000L), color = palette.tertiary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerStatusPanel(
    message: String,
    isError: Boolean,
    onRetry: () -> Unit,
    onNext: () -> Unit,
) {
    val palette = musicPalette()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            message,
            color = if (isError) Color(0xFFE5534B) else palette.secondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (isError) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MusicPillButton("重试", onClick = onRetry, height = 34.dp)
                MusicPillButton("下一首", onClick = onNext, filled = false, height = 34.dp)
            }
        }
    }
}

@Composable
private fun LyricsStage(lyrics: Lyrics, positionMs: Long) {
    val palette = musicPalette()
    val current = lyrics.indexAt(positionMs)
    val lines = lyrics.lines
    val anchor = if (current < 0) 0 else current
    val start = (anchor - 1).coerceAtLeast(0)
    val end = (anchor + 2).coerceAtMost(lines.lastIndex)
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        for (i in start..end) {
            val line = lines[i]
            val isCurrent = i == current
            Text(
                line.text.ifBlank { "♪" },
                color = when {
                    isCurrent -> palette.npLyricOn
                    i == current - 1 -> palette.secondary
                    else -> palette.tertiary.copy(alpha = 0.72f)
                },
                fontSize = if (isCurrent) 18.sp else 15.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = if (isCurrent) 6.dp else 4.dp),
            )
            if (isCurrent && line.translation.isNotBlank()) {
                Text(
                    line.translation,
                    color = palette.secondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlayerIconControl(
    icon: ImageVector,
    description: String,
    size: Dp,
    iconSize: Dp,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(size).musicClick(pressed = 0.9f, onClick = onClick).clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun PlayerToolButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .musicClick(pressed = 0.92f, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

// ---------------------------------------------------------------- 播放页弹层：音质 / 定时关闭

private fun qualityLabel(key: String): String = when (key.trim().lowercase()) {
    "128k" -> "标准 128k"
    "320k" -> "高品质 320k"
    "flac", "lossless" -> "无损 FLAC"
    "hires", "flac24bit", "flac32bit" -> "Hi-Res"
    "master", "jymaster" -> "母带"
    else -> key
}

private fun qualityDescription(quality: Quality): String = when (quality) {
    Quality.STANDARD -> "省流量，兼容性最好"
    Quality.HIGH -> "日常推荐"
    Quality.LOSSLESS -> "CD 级无损 FLAC"
    Quality.HIRES -> "高解析度 24bit"
    Quality.MASTER -> "母带级音质（需音源支持）"
}

@Composable
private fun PlayerSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val palette = musicPalette()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .rowClick { onDismiss() },
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.glassMenu)
                .border(0.5.dp, palette.glassBorder, RoundedCornerShape(20.dp))
                .rowClick { }
                .padding(vertical = 8.dp),
            content = content,
        )
    }
}

@Composable
private fun QualityPanel(state: MusicAppState, onDismiss: () -> Unit) {
    val palette = musicPalette()
    PlayerSheet(onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("播放音质", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("选择后当前歌曲会按新音质重新取链", color = palette.tertiary, fontSize = 11.sp)
            }
            Text(
                "完成",
                color = palette.accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.musicClick(pressed = 0.94f, onClick = onDismiss).padding(6.dp),
            )
        }
        MusicDivider(Modifier.padding(horizontal = 18.dp))
        Quality.entries.forEach { value ->
            val selected = state.quality == value
            Row(
                Modifier
                    .fillMaxWidth()
                    .rowClick {
                        state.updateQuality(value)
                        onDismiss()
                    }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        value.label,
                        color = if (selected) palette.accent else palette.label,
                        fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(qualityDescription(value), color = palette.tertiary, fontSize = 11.sp)
                }
                if (selected) {
                    Icon(Icons.Rounded.Check, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                }
            }
        }
        Text(
            "Hi-Res / 母带需要音源支持；实际按取链结果播放，未达档位时自动降级。",
            color = palette.tertiary,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}

private val SLEEP_MINUTE_OPTIONS = listOf(15, 30, 45, 60)

@Composable
private fun SleepPanel(state: MusicAppState, onDismiss: () -> Unit) {
    val palette = musicPalette()
    val player = state.player
    PlayerSheet(onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("定时关闭", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (player.sleepActive) "当前：${player.sleepLabel}，到点自动停止播放" else "到点自动停止播放，不关闭应用",
                    color = palette.tertiary,
                    fontSize = 11.sp,
                )
            }
            Text(
                "完成",
                color = palette.accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.musicClick(pressed = 0.94f, onClick = onDismiss).padding(6.dp),
            )
        }
        MusicDivider(Modifier.padding(horizontal = 18.dp))
        SleepOptionRow(label = "关闭定时", selected = !player.sleepActive) {
            state.clearSleep()
            onDismiss()
        }
        SLEEP_MINUTE_OPTIONS.forEach { minutes ->
            SleepOptionRow(
                label = "$minutes 分钟",
                selected = !player.sleepAfterTrack && player.sleepMinutes == minutes && player.sleepActive,
            ) {
                state.setSleepMinutes(minutes)
                onDismiss()
            }
        }
        SleepOptionRow(label = "播完本首", selected = player.sleepAfterTrack) {
            state.setSleepAfterTrack()
            onDismiss()
        }
    }
}

@Composable
private fun SleepOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier.fillMaxWidth().rowClick(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = if (selected) palette.accent else palette.label,
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(Icons.Rounded.Check, null, tint = palette.accent, modifier = Modifier.size(18.dp))
        }
    }
}

// ---------------------------------------------------------------- 海报墙

@Composable
private fun PosterWall(state: MusicAppState, onClose: () -> Unit) {
    val palette = musicPalette()
    val player = state.player
    val queue = player.queue
    if (queue.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val currentIndex = player.index.coerceIn(0, queue.lastIndex)
    var focusIndex by remember { mutableStateOf(currentIndex) }
    var focusTick by remember { mutableStateOf(0) }
    val shownIndex = focusIndex.coerceIn(0, queue.lastIndex)

    // 切歌时同步聚焦到正在播放的海报
    LaunchedEffect(player.index) {
        focusIndex = player.index.coerceIn(0, queue.lastIndex)
        focusTick++
    }
    // 预览其他海报 3 秒无操作后自动回到正在播放的海报
    LaunchedEffect(shownIndex, player.index, focusTick) {
        if (shownIndex != player.index) {
            delay(3000)
            focusIndex = player.index.coerceIn(0, queue.lastIndex)
        }
    }

    val focusedSong = queue.getOrNull(shownIndex) ?: queue.first()
    val live = shownIndex == player.index
    val totalMs = if (live && player.durationMs > 0L) player.durationMs else focusedSong.durationSec * 1000L
    val positionMs = if (live) player.positionMs else 0L
    val fraction = if (totalMs > 0L) (positionMs.toFloat() / totalMs).coerceIn(0f, 1f) else 0f
    val ambient = focusedSong.cover.ifBlank { player.currentSong?.cover.orEmpty() }

    Box(Modifier.fillMaxSize().background(palette.npBg)) {
        if (ambient.isNotBlank()) {
            AsyncImage(
                model = ambient,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1.18f
                    scaleY = 1.18f
                    alpha = 0.42f
                },
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        palette.npBg.copy(alpha = 0.55f),
                        palette.npBg.copy(alpha = 0.86f),
                        palette.npBg,
                    ),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "返回", onClick = onClose)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("播放队列", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        "${queue.size} 首 · 正在播放第 ${currentIndex + 1} 首",
                        color = palette.secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "定位当前",
                    color = palette.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.fill)
                        .musicClick(pressed = 0.94f) {
                            focusIndex = currentIndex
                            focusTick++
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            PosterFocusCard(
                state = state,
                song = focusedSong,
                queueIndex = shownIndex,
                live = live,
                totalMs = totalMs,
                positionMs = positionMs,
                fraction = fraction,
                onInteract = { focusTick++ },
                onOpenPlayerPage = {
                    if (!live) player.playAt(shownIndex)
                    onClose()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(310.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "全部海报",
                    color = palette.label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "点海报预览，3 秒后回到正在播放",
                    color = palette.tertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(count = queue.size) { idx ->
                    val item = queue[idx]
                    val focused = idx == shownIndex
                    val playing = idx == player.index
                    Column(
                        Modifier.musicClick(pressed = 0.96f) {
                            focusIndex = idx
                            focusTick++
                        },
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.78f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surface2)
                                .then(
                                    if (focused) Modifier.border(2.dp, palette.accent, RoundedCornerShape(12.dp))
                                    else Modifier,
                                ),
                        ) {
                            if (item.cover.isNotBlank()) {
                                AsyncImage(
                                    model = item.cover,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    Modifier.fillMaxSize().background(
                                        Brush.linearGradient(
                                            listOf(platformAccent(item.platform).copy(alpha = 0.55f), palette.surface2),
                                        ),
                                    ),
                                )
                            }
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f)),
                                ),
                            )
                            if (playing) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopStart)
                                        .padding(5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.accent)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text("正在播放", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            item.name,
                            color = if (focused) palette.accent else palette.label,
                            fontSize = 11.sp,
                            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterFocusCard(
    state: MusicAppState,
    song: Song,
    queueIndex: Int,
    live: Boolean,
    totalMs: Long,
    positionMs: Long,
    fraction: Float,
    onInteract: () -> Unit,
    onOpenPlayerPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = musicPalette()
    val player = state.player
    val shape = RoundedCornerShape(22.dp)
    val lyricLine = if (live && !player.lyrics.isEmpty) {
        player.lyrics.lines.getOrNull(player.lyrics.indexAt(player.positionMs))?.text.orEmpty()
    } else {
        ""
    }
    Box(
        modifier
            .shadow(14.dp, shape)
            .clip(shape)
            .background(palette.surface2),
    ) {
        if (song.cover.isNotBlank()) {
            AsyncImage(
                model = song.cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(platformAccent(song.platform).copy(alpha = 0.72f), Color(0xFF141416))),
                ),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.18f),
                    0.38f to Color.Black.copy(alpha = 0.10f),
                    0.62f to Color.Black.copy(alpha = 0.62f),
                    1f to Color.Black.copy(alpha = 0.88f),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Bottom) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.20f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        (if (live) "正在播放" else "预览") + " · ${queueIndex + 1}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                if (live && player.sleepActive) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("定时 ${player.sleepLabel}", color = Color.White, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                song.name,
                color = Color.White,
                fontSize = 21.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                song.artistLine(),
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOf(song.platform.label, song.album).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    meta,
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    live && lyricLine.isNotBlank() -> lyricLine
                    live && player.lyricsLoading -> "歌词加载中…"
                    live && player.lyrics.isEmpty -> "暂无歌词"
                    else -> if (live) " " else "点击播放预览这首"
                },
                color = if (live && lyricLine.isNotBlank()) Color.White else Color.White.copy(alpha = 0.58f),
                fontSize = 13.sp,
                fontWeight = if (live && lyricLine.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .pointerInput(live, totalMs) {
                        if (!live) return@pointerInput
                        detectTapGestures { offset ->
                            if (totalMs > 0L && size.width > 0) {
                                val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                                player.seekTo((totalMs * ratio).toLong())
                            }
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.28f)),
                )
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White),
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(positionMs), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
                Text(formatTime(totalMs), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .musicClick(pressed = 0.9f) {
                            onInteract()
                            if (live) player.toggle() else player.playAt(queueIndex)
                        }
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (live && player.isPreparing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(
                            if (live && player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (live && player.isPlaying) "暂停" else "播放",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.18f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                        .musicClick(pressed = 0.94f, onClick = onOpenPlayerPage)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("进入播放页", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Spacer(Modifier.width(4.dp))
                    Text("›", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
