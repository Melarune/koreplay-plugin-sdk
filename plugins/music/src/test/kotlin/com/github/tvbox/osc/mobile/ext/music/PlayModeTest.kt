package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.player.PlayMode
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayModeTest {

    @Test
    fun cyclesInOrderListRepeatOneShuffle() {
        assertEquals(PlayMode.REPEAT_ONE, PlayMode.ORDER.next())
        assertEquals(PlayMode.SHUFFLE, PlayMode.REPEAT_ONE.next())
        assertEquals(PlayMode.ORDER, PlayMode.SHUFFLE.next())
    }

    @Test
    fun labelsAreDistinctAndReadable() {
        assertEquals("列表循环", PlayMode.ORDER.label)
        assertEquals("单曲循环", PlayMode.REPEAT_ONE.label)
        assertEquals("随机播放", PlayMode.SHUFFLE.label)
        assertEquals(3, PlayMode.values().map { it.label }.toSet().size)
    }
}
