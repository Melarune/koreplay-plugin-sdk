package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.ui.PosterLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterCollageTest {
    @Test
    fun portraitLayoutCoversBlocksAndCentersCurrentSong() {
        val layout = PosterLayout.build(30, 0, 393f, 780f)
        assertTrue(layout.tiles.isNotEmpty())
        assertEquals(9, layout.tiles.map { it.block }.toSet().size)
        assertTrue(layout.tiles.all { it.block in 0..8 && it.localPlace >= 0 })
        assertEquals(layout.baseTiles.size * 9, layout.tiles.size)
        assertEquals(layout.tiles.size, layout.tiles.map { it.place }.toSet().size)
        assertEquals(layout.baseW * 3f, layout.width, 0.01f)
        assertEquals(layout.baseH * 3f, layout.height, 0.01f)
        assertTrue(layout.tiles.all { it.x >= 0f && it.y >= 0f })
        assertTrue(layout.tiles.all { it.x + it.w <= layout.width + 0.01f && it.y + it.h <= layout.height + 0.01f })
        assertTrue(layout.tiles.all { it.w > 0f && it.h > 0f })

        val center = layout.centerTile
        assertNotNull(center)
        assertEquals(0, center!!.songIndex)
        assertEquals(PosterLayout.CENTER_BLOCK, center.block)
        assertTrue(layout.cell in 58f..96f)

        // 任意图块都应能命中；中心块内当前曲的图块应被 findTileForSong 优先返回。
        val probe = layout.tiles.first()
        assertEquals(probe.localPlace, layout.tileAt(probe.x + 1f, probe.y + 1f)?.localPlace)
        val found = layout.findTileForSong(0)
        assertNotNull(found)
        assertEquals(PosterLayout.CENTER_BLOCK, found!!.block)
    }

    @Test
    fun currentIndexMovesToCenterAndSingleSongWorks() {
        val index = 5
        val layout = PosterLayout.build(12, index, 393f, 780f)
        assertEquals(index, layout.centerTile?.songIndex)
        assertNotNull(layout.findTileForSong(index))

        val single = PosterLayout.build(1, 0, 393f, 780f)
        assertTrue(single.tiles.isNotEmpty())
        assertTrue(single.tiles.all { it.songIndex == 0 })
        assertEquals(0, single.centerTile?.songIndex)
    }

    @Test
    fun landscapeAndSmallScreensKeepValidLayout() {
        val landscape = PosterLayout.build(20, 3, 800f, 400f)
        assertTrue(landscape.isLand)
        assertTrue(landscape.cols in 7..14)
        assertEquals(3, landscape.centerTile?.songIndex)
        assertTrue(landscape.baseW >= 1f && landscape.baseH >= 1f)

        val tiny = PosterLayout.build(8, 2, 240f, 320f)
        assertTrue(tiny.tiles.isNotEmpty())
        assertEquals(2, tiny.centerTile?.songIndex)
        assertTrue(tiny.cell > 0f)
    }
}
