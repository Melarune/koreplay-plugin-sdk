package com.github.tvbox.osc.mobile.ext.music.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.github.tvbox.osc.mobile.ext.music.data.Http
import com.github.tvbox.osc.mobile.ext.music.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

private data class PosterRect(val x: Float, val y: Float, val w: Float, val h: Float)

/** 自绘双向滚动容器的边界（px），在布局阶段更新，供手势与惯性滚动夹取。 */
private class PosterScrollLimits {
    var maxX: Float = 0f
    var maxY: Float = 0f
}

private data class PosterFocus(val localPlace: Int, val songIndex: Int)

/** 海报墙封面内存缓存：按 URL 复用解码后的位图，避免 486 个图块重复下载解码。 */
private object PosterCoverCache {
    private val cache = LruCache<String, ImageBitmap>(48)

    fun get(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        return runCatching { cache.get(url) }.getOrNull()
    }

    fun load(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        get(url)?.let { return it }
        val bytes = Http.getBytes(url, timeoutSec = 10) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxSide = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > 480) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val image = bitmap.asImageBitmap()
        runCatching { cache.put(url, image) }
        return image
    }
}

private fun posterTargetSize(vw: Float, vh: Float, isLand: Boolean): Float {
    val value = if (isLand) {
        minOf(280f, maxOf(200f, minOf(vw * 0.26f, vh * 0.5f)))
    } else {
        minOf(250f, maxOf(190f, minOf(vw * 0.58f, vh * 0.32f)))
    }
    return value.roundToInt().toFloat()
}

private val PosterAccent = Color(0xFFFA2D48)

@Composable
internal fun PosterWall(state: MusicAppState, onClose: () -> Unit) {
    val palette = musicPalette()
    val player = state.player
    val queue = player.queue
    if (queue.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val density = LocalDensity.current
    val densityScale = density.density
    val scope = rememberCoroutineScope()
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    val vw = with(density) { stageSize.width.toDp().value }.let { if (it < 80f) 393f else it }
    val vh = with(density) { stageSize.height.toDp().value }.let { if (it < 80f) 780f else it }
    val currentIndex = player.index.coerceIn(0, queue.lastIndex)
    val queueSignature = remember(queue) {
        val sb = StringBuilder()
        queue.forEach { sb.append(it.stableKey).append('|') }
        sb.toString()
    }
    var layoutEpoch by remember { mutableStateOf(0) }
    val layout = remember(queue.size, queueSignature, vw, vh, layoutEpoch) {
        PosterLayout.build(queue.size, currentIndex, vw, vh)
    }
    val targetSize = posterTargetSize(vw, vh, layout.isLand)

    var scrollX by remember { mutableFloatStateOf(0f) }
    var scrollY by remember { mutableFloatStateOf(0f) }
    val scrollLimits = remember { PosterScrollLimits() }
    var flingJob by remember { mutableStateOf<Job?>(null) }
    var revealed by remember { mutableStateOf(false) }
    var initialized by remember { mutableStateOf(false) }

    var focus by remember { mutableStateOf<PosterFocus?>(null) }
    var focusBaseRect by remember { mutableStateOf<PosterRect?>(null) }
    var focusTargetRect by remember { mutableStateOf<PosterRect?>(null) }
    val focusProgress = remember { Animatable(1f) }

    var coverTick by remember { mutableStateOf(0) }
    val coverState = remember { SnapshotStateMap<String, ImageBitmap>() }

    fun targetRectFor(tile: PosterTile): PosterRect {
        val tw = targetSize
        val th = targetSize
        val nx = (tile.x + tile.w / 2f - tw / 2f).coerceIn(0f, (layout.width - tw).coerceAtLeast(0f))
        val ny = (tile.y + tile.h / 2f - th / 2f).coerceIn(0f, (layout.height - th).coerceAtLeast(0f))
        return PosterRect(nx, ny, tw, th)
    }

    fun scrollTargetFor(tile: PosterTile): Pair<Float, Float> {
        val d = density.density
        val x = ((tile.x + tile.w / 2f - vw / 2f) * d).coerceIn(0f, scrollLimits.maxX.coerceAtLeast(0f))
        val y = ((tile.y + tile.h / 2f - vh * 0.46f) * d).coerceIn(0f, scrollLimits.maxY.coerceAtLeast(0f))
        return x to y
    }

    fun scrollInstantTo(tile: PosterTile) {
        val (x, y) = scrollTargetFor(tile)
        scrollX = x
        scrollY = y
    }

    fun scrollByFinger(dx: Float, dy: Float) {
        val nx = (scrollX - dx).coerceIn(0f, scrollLimits.maxX.coerceAtLeast(0f))
        val ny = (scrollY - dy).coerceIn(0f, scrollLimits.maxY.coerceAtLeast(0f))
        if (nx != scrollX) scrollX = nx
        if (ny != scrollY) scrollY = ny
    }

    suspend fun smoothScrollTo(tile: PosterTile) {
        val (endX, endY) = scrollTargetFor(tile)
        val startX = scrollX
        val startY = scrollY
        if (endX == startX && endY == startY) return
        val anim = Animatable(0f)
        anim.animateTo(1f, tween(320)) {
            scrollX = startX + (endX - startX) * value
            scrollY = startY + (endY - startY) * value
        }
    }

    fun startFocus(tile: PosterTile, animate: Boolean, scrollFirst: Boolean) {
        val center = layout.centerBlockTile(tile.localPlace) ?: return
        if (scrollFirst) scrollInstantTo(center)
        focusBaseRect = PosterRect(center.x, center.y, center.w, center.h)
        focusTargetRect = targetRectFor(center)
        focus = PosterFocus(center.localPlace, center.songIndex)
        scope.launch {
            if (animate) {
                focusProgress.snapTo(0f)
                focusProgress.animateTo(
                    1f,
                    tween(durationMillis = 360, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                )
            } else {
                focusProgress.snapTo(1f)
            }
        }
    }

    fun collapseFocus() {
        val current = focus ?: return
        scope.launch {
            runCatching {
                focusProgress.animateTo(
                    0f,
                    tween(durationMillis = 200, easing = CubicBezierEasing(0.45f, 0f, 1f, 1f)),
                )
            }
            if (focus == current) focus = null
        }
    }

    fun locateCurrent(animate: Boolean) {
        val idx = player.index.coerceIn(0, queue.lastIndex)
        val tile = layout.tiles.firstOrNull { it.block == PosterLayout.CENTER_BLOCK && it.songIndex == idx }
        if (tile == null) {
            layoutEpoch++
            return
        }
        val currentFocus = focus
        if (currentFocus != null && currentFocus.localPlace == tile.localPlace) {
            if (animate) scope.launch { smoothScrollTo(tile) } else scrollInstantTo(tile)
        } else {
            startFocus(tile, animate = animate, scrollFirst = true)
        }
    }

    fun handleTileTap(tile: PosterTile) {
        val currentFocus = focus
        if (currentFocus != null && currentFocus.localPlace == tile.localPlace) {
            collapseFocus()
            return
        }
        val center = layout.centerBlockTile(tile.localPlace) ?: return
        // 3×3 是同一拼贴的周期重复，中心块同位置的图块与点击的图块完全等价，
        // 直接滚到中心块并展开同位置图块即可（等价于参考网页的 recenter + 聚焦）。
        startFocus(center, animate = true, scrollFirst = true)
    }

    // 载入队列封面（并行），完成后触发 Canvas 重绘。
    LaunchedEffect(queueSignature) {
        val urls = LinkedHashSet<String>()
        queue.forEach { if (it.cover.isNotBlank()) urls.add(it.cover) }
        urls.forEach { url ->
            if (PosterCoverCache.get(url) == null) {
                scope.launch {
                    val image = withContext(Dispatchers.IO) { PosterCoverCache.load(url) }
                    if (image != null) {
                        coverState[url] = image
                        coverTick++
                    }
                }
            } else {
                PosterCoverCache.get(url)?.let { coverState[url] = it }
            }
        }
        if (PosterCoverCache.get(urls.firstOrNull().orEmpty()) != null) coverTick++
    }

    // 首屏：滚到当前歌曲所在图块并直接展开（跳过 FLIP 动画，与参考网页 skipAnim 一致）。
    LaunchedEffect(layout, stageSize) {
        if (initialized || stageSize.width < 80 || stageSize.height < 80) return@LaunchedEffect
        delay(32)
        val center = layout.centerTile ?: return@LaunchedEffect
        scrollInstantTo(center)
        focusBaseRect = PosterRect(center.x, center.y, center.w, center.h)
        focusTargetRect = targetRectFor(center)
        focus = PosterFocus(center.localPlace, center.songIndex)
        focusProgress.snapTo(1f)
        revealed = true
        initialized = true
    }

    // 切歌同步：焦点已是新当前曲时只切到直播态；否则自动展开新当前曲。
    LaunchedEffect(player.index, layout) {
        if (!initialized) return@LaunchedEffect
        val idx = player.index.coerceIn(0, queue.lastIndex)
        val focusedSong = focus?.let { f -> layout.centerBlockTile(f.localPlace)?.songIndex }
        if (focusedSong == idx) return@LaunchedEffect
        val tile = layout.tiles.firstOrNull { it.block == PosterLayout.CENTER_BLOCK && it.songIndex == idx }
        if (tile == null) {
            layoutEpoch++
        } else {
            startFocus(tile, animate = true, scrollFirst = true)
        }
    }

    // 预览其它海报 3 秒无操作后自动回到正在播放。
    LaunchedEffect(focus?.localPlace, focus?.songIndex, player.index) {
        val f = focus ?: return@LaunchedEffect
        val idx = player.index
        if (f.songIndex == idx) return@LaunchedEffect
        delay(3000)
        val still = focus
        if (still != null && still.localPlace == f.localPlace && player.index == idx) {
            locateCurrent(animate = true)
        }
    }

    val ambient = player.currentSong?.cover.orEmpty()
    val hasFocus = focus != null

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF050608))
            .onSizeChanged { stageSize = it },
    ) {
        // 全屏模糊氛围底：当前播放封面
        if (ambient.isNotBlank()) {
            AsyncImage(
                model = ambient,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.5f
                        scaleY = 1.5f
                        alpha = 0.62f
                    }
                    .blur(40.dp),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.35f),
                                Color.Black.copy(alpha = 0.55f),
                            ),
                        ),
                    )
                },
        )

        // 三维拼贴墙：单一手势同时驱动横纵滚动（支持斜向滑动）+ 惯性；自绘视口以解除子内容尺寸限制。
        Box(
            Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(layout, stageSize) {
                    var lastTime = 0L
                    var velocityX = 0f
                    var velocityY = 0f
                    detectDragGestures(
                        onDragStart = {
                            flingJob?.cancel()
                            flingJob = null
                            lastTime = 0L
                            velocityX = 0f
                            velocityY = 0f
                        },
                        onDragEnd = {
                            lastTime = 0L
                            val startVx = velocityX
                            val startVy = velocityY
                            if (abs(startVx) > 80f || abs(startVy) > 80f) {
                                flingJob = scope.launch {
                                    var cvx = startVx
                                    var cvy = startVy
                                    var lastNanos = System.nanoTime()
                                    while (isActive) {
                                        delay(16)
                                        val nowNanos = System.nanoTime()
                                        val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                                        lastNanos = nowNanos
                                        val beforeX = scrollX
                                        val beforeY = scrollY
                                        val nx = (scrollX + cvx * dt).coerceIn(0f, scrollLimits.maxX.coerceAtLeast(0f))
                                        val ny = (scrollY + cvy * dt).coerceIn(0f, scrollLimits.maxY.coerceAtLeast(0f))
                                        if (nx == beforeX) cvx = 0f else scrollX = nx
                                        if (ny == beforeY) cvy = 0f else scrollY = ny
                                        val decay = exp(-dt / 0.34f)
                                        cvx *= decay
                                        cvy *= decay
                                        if (abs(cvx) < 30f && abs(cvy) < 30f) break
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            lastTime = 0L
                        },
                        onDrag = { change, dragAmount ->
                            val t = change.uptimeMillis
                            if (lastTime > 0L) {
                                val dt = ((t - lastTime).coerceAtLeast(1L)) / 1000f
                                velocityX = velocityX * 0.55f + (-dragAmount.x / dt) * 0.45f
                                velocityY = velocityY * 0.55f + (-dragAmount.y / dt) * 0.45f
                            }
                            lastTime = t
                            change.consume()
                            scrollByFinger(dragAmount.x, dragAmount.y)
                        },
                    )
                }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints())
                    scrollLimits.maxX = (placeable.width - constraints.maxWidth).coerceAtLeast(0).toFloat()
                    scrollLimits.maxY = (placeable.height - constraints.maxHeight).coerceAtLeast(0).toFloat()
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                },
        ) {
            Box(
                Modifier
                    .size(layout.width.dp, layout.height.dp)
                    .offset { IntOffset(-scrollX.roundToInt(), -scrollY.roundToInt()) },
            ) {
                if (revealed) {
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(layout, focus) {
                                detectTapGestures { pos ->
                                    val x = pos.x / density.density
                                    val y = pos.y / density.density
                                    val tile = layout.tileAt(x, y) ?: return@detectTapGestures
                                    handleTileTap(tile)
                                }
                            },
                    ) {
                        // 读取 coverTick，封面加载完成后触发重绘
                        val tick = coverTick
                        drawRect(Color(0xFF050608), size = size)
                        val d = this.density
                        layout.tiles.forEach { tile ->
                            val song = queue.getOrNull(tile.songIndex) ?: return@forEach
                            val left = tile.x.dp.toPx()
                            val top = tile.y.dp.toPx()
                            val w = tile.w.dp.toPx()
                            val h = tile.h.dp.toPx()
                            if (w < 1f || h < 1f) return@forEach
                            val radius = tile.rad * d
                            val path = Path().apply {
                                addRoundRect(
                                    RoundRect(
                                        left = left,
                                        top = top,
                                        right = left + w,
                                        bottom = top + h,
                                        radiusX = radius,
                                        radiusY = radius,
                                    ),
                                )
                            }
                            drawRoundRect(
                                color = Color(0xFF1A1A1E),
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(w, h),
                                cornerRadius = CornerRadius(radius, radius),
                            )
                            val image = coverState[song.cover] ?: PosterCoverCache.get(song.cover)
                            if (image != null) {
                                val bw = image.width.toFloat()
                                val bh = image.height.toFloat()
                                val scale = max(w / bw, h / bh)
                                val srcW = (w / scale).coerceIn(1f, bw)
                                val srcH = (h / scale).coerceIn(1f, bh)
                                val srcX = ((bw - srcW) / 2f).roundToInt().coerceAtLeast(0)
                                val srcY = ((bh - srcH) / 2f).roundToInt().coerceAtLeast(0)
                                drawContext.canvas.save()
                                drawContext.canvas.clipPath(path)
                                drawImage(
                                    image = image,
                                    srcOffset = IntOffset(srcX, srcY),
                                    srcSize = IntSize(srcW.roundToInt().coerceAtLeast(1), srcH.roundToInt().coerceAtLeast(1)),
                                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                    dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                                    filterQuality = FilterQuality.Low,
                                )
                                drawContext.canvas.restore()
                            } else {
                                drawRoundRect(
                                    color = platformAccent(song.platform).copy(alpha = 0.45f),
                                    topLeft = Offset(left, top),
                                    size = androidx.compose.ui.geometry.Size(w, h),
                                    cornerRadius = CornerRadius(radius, radius),
                                )
                            }
                        }
                        if (tick < 0) drawRect(Color.Transparent)
                    }

                    val f = focus
                    val targetRect = focusTargetRect
                    val baseRect = focusBaseRect
                    if (f != null && targetRect != null && baseRect != null) {
                        val tile = layout.centerBlockTile(f.localPlace)
                        val song = queue.getOrNull(f.songIndex)
                        if (tile != null && song != null) {
                            val live = f.songIndex == player.index
                            Box(
                                Modifier
                                    .offset(targetRect.x.dp, targetRect.y.dp)
                                    .size(targetRect.w.dp, targetRect.h.dp)
                                    .graphicsLayer {
                                        val p = focusProgress.value
                                        val baseCx = baseRect.x + baseRect.w / 2f
                                        val baseCy = baseRect.y + baseRect.h / 2f
                                        val targetCx = targetRect.x + targetRect.w / 2f
                                        val targetCy = targetRect.y + targetRect.h / 2f
                                        translationX = (baseCx - targetCx) * (1f - p) * densityScale
                                        translationY = (baseCy - targetCy) * (1f - p) * densityScale
                                        val sx0 = baseRect.w / targetRect.w
                                        val sy0 = baseRect.h / targetRect.h
                                        scaleX = sx0 + (1f - sx0) * p
                                        scaleY = sy0 + (1f - sy0) * p
                                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                                    },
                            ) {
                                PosterFocusCard(
                                    state = state,
                                    song = song,
                                    queueIndex = f.songIndex,
                                    live = live,
                                    onCollapse = { collapseFocus() },
                                    onPlay = {
                                        if (live) player.toggle() else player.playAt(f.songIndex)
                                    },
                                    onSeek = { fraction ->
                                        val total = player.durationMs
                                        if (total > 0L) player.seekTo((total * fraction).toLong())
                                    },
                                    onOpenPlayerPage = { onClose() },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 进入聚焦态后的视口暗角（不压暗整墙，只压四角）
        if (hasFocus) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.38f to Color.Transparent,
                                0.58f to Color.Black.copy(alpha = 0.12f),
                                0.78f to Color.Black.copy(alpha = 0.38f),
                                1f to Color.Black.copy(alpha = 0.62f),
                            ),
                            center = Offset(vw * density.density / 2f, vh * density.density * 0.48f),
                            radius = max(vw, vh) * density.density * 0.78f,
                        ),
                    ),
            )
        }

        // 顶栏：圆形返回 + 玻璃标题胶囊
        Row(
            Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .musicClick(pressed = 0.9f, onClick = onClose)
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E).copy(alpha = 0.82f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    "返回",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(
                Modifier
                    .widthIn(max = 260.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1C1C1E).copy(alpha = 0.82f))
                    .border(0.5.dp, PosterAccent.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Text("播放队列", color = Color(0xFFF5F5F7), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    "${queue.size} 首 · 正在播放第 ${currentIndex + 1} 首",
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 右下角定位当前（带呼吸准星）
        val locateTransition = rememberInfiniteTransition(label = "pwLocate")
        val locatePulse by locateTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
            label = "pwLocatePulse",
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = 28.dp)
                .size(44.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .graphicsLayer {
                        scaleX = 0.92f + locatePulse * 0.26f
                        scaleY = 0.92f + locatePulse * 0.26f
                        alpha = 0.65f * (1f - locatePulse)
                    }
                    .border(1.dp, PosterAccent.copy(alpha = 0.45f), CircleShape),
            )
            Box(
                Modifier
                    .size(38.dp)
                    .musicClick(pressed = 0.9f, onClick = { locateCurrent(animate = true) })
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E).copy(alpha = 0.92f))
                    .border(1.dp, PosterAccent.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MyLocation,
                    "定位当前",
                    tint = Color(0xFFFF8A9A),
                    modifier = Modifier.size(17.dp),
                )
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
    onCollapse: () -> Unit,
    onPlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenPlayerPage: () -> Unit,
) {
    val player = state.player
    val shape = RoundedCornerShape(13.dp)
    val isPreparing = live && player.isPreparing
    val isPlaying = live && player.isPlaying
    val active = live && (isPlaying || isPreparing)
    val totalMs = (if (live && player.durationMs > 0L) player.durationMs else song.durationSec * 1000L).coerceAtLeast(0L)
    val positionMs = if (live) player.positionMs.coerceIn(0L, totalMs.takeIf { it > 0L } ?: Long.MAX_VALUE) else 0L
    val fraction = if (totalMs > 0L) (positionMs.toFloat() / totalMs).coerceIn(0f, 1f) else 0f
    val showSeek = live && active && totalMs > 0L
    val lyricLines = player.lyrics.lines
    val lyricIndex = if (live && active && lyricLines.isNotEmpty()) player.lyrics.indexAt(player.positionMs) else -1

    Box(
        Modifier
            .fillMaxSize()
            .shadow(12.dp, shape)
            .border(2.dp, PosterAccent.copy(alpha = 0.9f), shape)
            .clip(shape)
            .background(Color(0xFF141416)),
    ) {
        // 背景：播放中为轻模糊动态底；预览/暂停为清晰海报
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) { detectTapGestures { onCollapse() } },
        ) {
            if (song.cover.isNotBlank()) {
                if (active) {
                    AsyncImage(
                        model = song.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.12f
                                scaleY = 1.12f
                            }
                            .blur(7.dp),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFF080C12).copy(alpha = 0.28f),
                                        Color(0xFF0A0C10).copy(alpha = 0.22f),
                                        Color(0xFF080A0E).copy(alpha = 0.45f),
                                    ),
                                ),
                            ),
                    )
                } else {
                    AsyncImage(
                        model = song.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.14f),
                                    0.42f to Color.Black.copy(alpha = 0.08f),
                                    1f to Color.Black.copy(alpha = 0.74f),
                                ),
                            ),
                    )
                }
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(platformAccent(song.platform).copy(alpha = 0.72f), Color(0xFF141416)),
                            ),
                        ),
                )
            }
        }

        // 前景内容
        Box(Modifier.fillMaxSize().padding(12.dp)) {
            // 顶部右侧角标：EQ 条 + 文案
            Row(
                Modifier.align(Alignment.TopEnd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (live) PosterAccent.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.42f),
                        )
                        .border(
                            0.5.dp,
                            if (live) PosterAccent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.22f),
                            RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (live) {
                            EqBars(playing = isPlaying || isPreparing)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            when {
                                !live -> "预览 · ${queueIndex + 1}"
                                active -> "正在播放 · ${queueIndex + 1}"
                                else -> "已暂停 · ${queueIndex + 1}"
                            },
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Column(Modifier.fillMaxSize().padding(top = 26.dp)) {
                Text(
                    song.name.ifBlank { "未知歌曲" },
                    color = Color.White,
                    fontSize = 17.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = if (live) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    song.artistLine(),
                    color = Color.White.copy(alpha = 0.84f),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = if (song.album.isNotBlank()) "专辑：${song.album}" else song.platform.label
                Spacer(Modifier.height(1.dp))
                Text(
                    meta,
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                // 歌词区：仅直播播放态显示；否则用空白占位把控制条压到底部
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 4.dp),
                ) {
                    if (live && active) {
                        if (lyricLines.isNotEmpty()) {
                            Column(Modifier.fillMaxSize()) {
                                val start = (lyricIndex - 1).coerceAtLeast(0)
                                val end = (lyricIndex + 2).coerceAtMost(lyricLines.lastIndex)
                                for (i in start..end) {
                                    val line = lyricLines[i]
                                    val current = i == lyricIndex
                                    Text(
                                        line.text.ifBlank { "♪" },
                                        color = when {
                                            current -> PosterAccent
                                            i > lyricIndex -> Color.White.copy(alpha = 0.48f)
                                            else -> Color.White.copy(alpha = 0.28f)
                                        },
                                        fontSize = if (current) 14.5.sp else 12.sp,
                                        lineHeight = if (current) 18.sp else 16.sp,
                                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        } else if (player.lyricsLoading) {
                            Text("歌词加载中…", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                        }
                    }
                }

                // 底部控制条：播放/暂停 + 进度 + 进入播放页
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .shadow(4.dp, CircleShape)
                            .musicClick(pressed = 0.9f, onClick = onPlay)
                            .clip(CircleShape)
                            .background(PosterAccent.copy(alpha = 0.95f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            isPreparing -> CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            isPlaying -> Icon(
                                Icons.Rounded.Pause,
                                "暂停",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                            else -> Icon(
                                Icons.Rounded.PlayArrow,
                                "播放",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(
                        Modifier
                            .weight(1f)
                            .alpha(if (showSeek) 1f else 0f),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .then(
                                    if (showSeek) Modifier.pointerInput(totalMs, fraction) {
                                        detectTapGestures { offset ->
                                            if (size.width > 0) {
                                                onSeek((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                                            }
                                        }
                                    } else Modifier,
                                )
                                .then(
                                    if (showSeek) Modifier.pointerInput(totalMs) {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                if (size.width > 0) {
                                                    onSeek((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                                                }
                                            },
                                            onDragEnd = {},
                                            onDragCancel = {},
                                            onDrag = { change, _ ->
                                                if (size.width > 0) {
                                                    onSeek((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                                                }
                                            },
                                        )
                                    } else Modifier,
                                ),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.22f)),
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(PosterAccent),
                            )
                        }
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                formatTime(positionMs),
                                color = Color.White.copy(alpha = 0.58f),
                                fontSize = 9.5.sp,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                formatTime(totalMs),
                                color = Color.White.copy(alpha = 0.58f),
                                fontSize = 9.5.sp,
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .size(40.dp)
                            .musicClick(pressed = 0.9f, onClick = onOpenPlayerPage)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.NorthEast,
                            "进入播放页",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EqBars(playing: Boolean) {
    val transition = rememberInfiniteTransition(label = "pwEq")
    val b1 by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq1",
    )
    val b2 by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850, delayMillis = 120, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq2",
    )
    val b3 by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850, delayMillis = 240, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq3",
    )
    Row(
        Modifier.height(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val heights = listOf(4f, 9f, 6f)
        val scales = listOf(b1, b2, b3)
        for (i in 0 until 3) {
            Box(
                Modifier
                    .width(2.dp)
                    .height(heights[i].dp)
                    .graphicsLayer {
                        val s = if (playing) scales[i] else 0.35f
                        scaleY = s
                        alpha = if (playing) 1f else 0.5f
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color(0xFFFF8A9A)),
            )
            if (i < 2) Spacer(Modifier.width(1.5.dp))
        }
    }
}
