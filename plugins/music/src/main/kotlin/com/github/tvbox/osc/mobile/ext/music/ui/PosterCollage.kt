package com.github.tvbox.osc.mobile.ext.music.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 海报墙基础图块（3×3 重复铺贴的单元）。坐标单位与 [PosterLayout] 一致，均为 dp。 */
internal data class PosterBaseTile(
    val songIndex: Int,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val localPlace: Int,
    val rad: Float,
)

/** 海报墙实际绘制的图块：包含所在重复块编号，用于点击后把任意块平移到中心块。 */
internal data class PosterTile(
    val songIndex: Int,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val rad: Float,
    val place: Int,
    val localPlace: Int,
    val block: Int,
)

/**
 * 海报墙布局：尽量复刻参考网页 `pwBuildLayout` / `pwRecenterOnBlock` 的瀑布流拼贴算法。
 * 纯 Kotlin 实现（不依赖 Compose），便于单测验证。
 */
internal data class PosterLayout(
    val tiles: List<PosterTile>,
    val baseTiles: List<PosterBaseTile>,
    val width: Float,
    val height: Float,
    val baseW: Float,
    val baseH: Float,
    val centerLocalPlace: Int,
    val cell: Float,
    val cols: Int,
    val isLand: Boolean,
) {
    /** 中心块（block = 4）内放置当前播放歌曲的图块。 */
    val centerTile: PosterTile?
        get() = tiles.firstOrNull { it.block == CENTER_BLOCK && it.localPlace == centerLocalPlace }

    fun tileAt(x: Float, y: Float): PosterTile? =
        tiles.firstOrNull { x >= it.x && x <= it.x + it.w && y >= it.y && y <= it.y + it.h }

    /** 查找某首歌的图块：优先中心块，便于“定位当前”与切歌同步时直接展开。 */
    fun findTileForSong(songIndex: Int): PosterTile? {
        tiles.firstOrNull { it.block == CENTER_BLOCK && it.songIndex == songIndex }?.let { return it }
        return tiles.firstOrNull { it.songIndex == songIndex }
    }

    fun centerBlockTile(localPlace: Int): PosterTile? =
        tiles.firstOrNull { it.block == CENTER_BLOCK && it.localPlace == localPlace }

    companion object {
        const val CENTER_BLOCK = 4

        val BLOCK_OFFSETS: List<Pair<Int, Int>> = listOf(
            -1 to -1, 0 to -1, 1 to -1,
            -1 to 0, 0 to 0, 1 to 0,
            -1 to 1, 0 to 1, 1 to 1,
        )

        private val SIZE_TYPES = listOf(
            1 to 0.72f,
            1 to 0.88f,
            1 to 1.00f,
            1 to 1.18f,
            1 to 1.42f,
            2 to 0.78f,
            2 to 1.00f,
            2 to 1.28f,
        )

        /** 与参考网页 `pwHash(i, salt)` 一致的确定性伪随机，保证每次打开拼贴纹理稳定不跳。 */
        private fun pwHash(i: Int, salt: Int = 11): Float {
            val left = ((i + 1).toLong() * 2654435761L).toInt()
            val right = (salt.toLong() * 40503L).toInt()
            val x = left xor right
            val unsigned = x.toLong() and 0xFFFFFFFFL
            return (unsigned % 10000L).toFloat() / 10000f
        }

        private fun clamp(v: Float, a: Float, b: Float): Float = when {
            v < a -> a
            v > b -> b
            else -> v
        }

        fun build(realCountInput: Int, currentIndexInput: Int, vwInput: Float, vhInput: Float): PosterLayout {
            val realCount = max(1, realCountInput)
            val vw = max(1f, vwInput)
            val vh = max(1f, vhInput)
            val isLand = vw > vh * 1.15f
            val gap = if (isLand) 5f else 4f
            val pad = if (isLand) 6f else 4f

            val viewCols = if (isLand) {
                when {
                    vw >= 1200f -> 10
                    vw >= 1000f -> 9
                    vw >= 800f -> 8
                    vw >= 640f -> 7
                    else -> 6
                }
            } else {
                when {
                    vw >= 900f -> 7
                    vw >= 700f -> 6
                    vw >= 420f -> 5
                    else -> 4
                }
            }

            var cell = floor((vw - pad * 2f - gap * (viewCols - 1)) / viewCols)
            cell = if (isLand) clamp(cell, 72f, 140f) else clamp(cell, 58f, 96f)
            if (cell < 1f) cell = 1f

            var totalCols = viewCols + 2
            totalCols = clamp(totalCols.toFloat(), (viewCols + 1).toFloat(), (if (isLand) 14 else 9).toFloat()).toInt()

            val targetH = ceil(vh * (if (isLand) 1.35f else 1.7f))

            val order = ArrayList<Int>(realCount)
            for (i in 0 until realCount) order.add(i)
            for (sh in order.lastIndex downTo 1) {
                val rj = floor(pwHash(sh, 404) * (sh + 1)).toInt().coerceIn(0, sh)
                val tmp = order[sh]
                order[sh] = order[rj]
                order[rj] = tmp
            }
            val curIdx = currentIndexInput.coerceIn(0, realCount - 1)
            order.removeAll { it == curIdx }
            if (order.isEmpty()) {
                order.add(curIdx)
            } else {
                val insertAt = min(order.size, floor(totalCols * 0.7f).toInt())
                order.add(insertAt, curIdx)
            }

            val colH = FloatArray(totalCols) { c ->
                pad + floor(pwHash(c, 7) * gap * 3f)
            }

            val baseTiles = ArrayList<PosterBaseTile>()
            var place = 0
            val maxPlace = min(
                if (isLand) 72 else 54,
                max(realCount, ceil(totalCols * targetH / (cell * 1.05f)).toInt()),
            )

            while (place < maxPlace) {
                var minH = colH[0]
                var col = 0
                for (k in 1 until totalCols) {
                    if (colH[k] < minH) {
                        minH = colH[k]
                        col = k
                    }
                }
                var allTall = true
                for (k in 0 until totalCols) {
                    if (colH[k] < targetH) {
                        allTall = false
                        break
                    }
                }
                if (allTall && baseTiles.size >= realCount) break

                val idx = order[place % order.size]
                val typeIdx = (floor(pwHash(place, 17) * SIZE_TYPES.size).toInt() % SIZE_TYPES.size).let { if (it < 0) it + SIZE_TYPES.size else it }
                var span = SIZE_TYPES[typeIdx].first
                var hMul = SIZE_TYPES[typeIdx].second
                if (span == 2 && (col >= totalCols - 1 || abs(colH[col] - colH[col + 1]) > cell * 0.7f)) {
                    span = 1
                    hMul = 0.9f + pwHash(place, 3) * 0.35f
                }

                val w = cell * span + gap * (span - 1)
                var h = (cell * hMul).roundToInt().toFloat()
                h = h.coerceIn((cell * 0.65f).roundToInt().toFloat(), (cell * 1.55f).roundToInt().toFloat())
                val x = pad + col * (cell + gap)
                val y = if (span == 2) max(colH[col], colH[col + 1]) else colH[col]
                val rad = if (span == 2) 12f else if (hMul > 1.25f) 10f else 11f
                baseTiles.add(PosterBaseTile(idx, x, y, w, h, place, rad))
                val ny = y + h + gap
                colH[col] = ny
                if (span == 2) colH[col + 1] = ny
                place++
            }

            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = 0f
            var maxY = 0f
            for (t in baseTiles) {
                if (t.x < minX) minX = t.x
                if (t.y < minY) minY = t.y
                if (t.x + t.w > maxX) maxX = t.x + t.w
                if (t.y + t.h > maxY) maxY = t.y + t.h
            }
            if (baseTiles.isEmpty()) {
                minX = 0f
                minY = 0f
                maxX = vw
                maxY = vh
            }
            val seam = gap
            val normalized = baseTiles.map { tile ->
                tile.copy(x = tile.x - minX, y = tile.y - minY, localPlace = tile.localPlace)
            }
            val baseW = max(1f, ceil(maxX - minX + seam))
            val baseH = max(1f, ceil(maxY - minY + seam))

            // 当前歌曲放到块内靠近中心的格子（参考网页 centerPlaceLocal 逻辑）。
            var centerLocalPlace = 0
            val adjusted = normalized.toMutableList()
            if (adjusted.isNotEmpty()) {
                val cx = baseW * 0.5f
                val cy = baseH * 0.42f
                var bestIdx = 0
                var bestD = Float.MAX_VALUE
                for (i in adjusted.indices) {
                    val t = adjusted[i]
                    val dx = t.x + t.w / 2f - cx
                    val dy = t.y + t.h / 2f - cy
                    val d = dx * dx + dy * dy
                    if (d < bestD) {
                        bestD = d
                        bestIdx = i
                    }
                }
                centerLocalPlace = adjusted[bestIdx].localPlace
                val prev = adjusted[bestIdx].songIndex
                if (prev != curIdx) {
                    adjusted[bestIdx] = adjusted[bestIdx].copy(songIndex = curIdx)
                    for (j in adjusted.indices) {
                        if (j != bestIdx && adjusted[j].songIndex == curIdx) {
                            adjusted[j] = adjusted[j].copy(songIndex = prev)
                            break
                        }
                    }
                }
            }

            val allTiles = ArrayList<PosterTile>(adjusted.size * 9)
            var placeId = 0
            var blockIndex = 0
            for ((dx, dy) in BLOCK_OFFSETS) {
                val ox = (dx + 1) * baseW
                val oy = (dy + 1) * baseH
                for (src in adjusted) {
                    allTiles.add(
                        PosterTile(
                            songIndex = src.songIndex,
                            x = src.x + ox,
                            y = src.y + oy,
                            w = src.w,
                            h = src.h,
                            rad = src.rad,
                            place = placeId++,
                            localPlace = src.localPlace,
                            block = blockIndex,
                        ),
                    )
                }
                blockIndex++
            }
            val centerLocal = centerLocalPlace
            return PosterLayout(
                tiles = allTiles,
                baseTiles = adjusted.map { it.copy(x = it.x, y = it.y) },
                width = baseW * 3f,
                height = baseH * 3f,
                baseW = baseW,
                baseH = baseH,
                centerLocalPlace = centerLocal,
                cell = cell,
                cols = totalCols,
                isLand = isLand,
            )
        }
    }
}
