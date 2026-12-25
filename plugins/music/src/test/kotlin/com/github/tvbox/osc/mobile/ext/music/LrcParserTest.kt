package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.lyrics.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesMultipleTagsAndSorts() {
        val lrc = """
            [ti:测试]
            [ar:歌手]
            [00:10.00][00:20.50]副歌
            [00:05.2]第一句
            [00:15.123]中间句
        """.trimIndent()
        val lines = LrcParser.parseLines(lrc)
        assertEquals(4, lines.size)
        assertEquals(5_200L, lines[0].first)
        assertEquals("第一句", lines[0].second)
        assertEquals(10_000L, lines[1].first)
        assertEquals("副歌", lines[1].second)
        assertEquals(15_123L, lines[2].first)
        assertEquals(20_500L, lines[3].first)
    }

    @Test
    fun mergesTranslationWithinTolerance() {
        val main = "[00:01.00]Hello\n[00:02.50]World"
        val trans = "[00:01.02]你好\n[00:02.50]世界"
        val lyrics = LrcParser.parse(main, trans)
        assertEquals(2, lyrics.lines.size)
        assertEquals("你好", lyrics.lines[0].translation)
        assertEquals("世界", lyrics.lines[1].translation)
    }

    @Test
    fun indexAtReturnsLatestLineNotAfterPosition() {
        val lyrics = LrcParser.parse("[00:01.00]A\n[00:03.00]B\n[00:05.00]C")
        assertEquals(-1, lyrics.indexAt(500))
        assertEquals(0, lyrics.indexAt(1_000))
        assertEquals(0, lyrics.indexAt(2_999))
        assertEquals(1, lyrics.indexAt(3_000))
        assertEquals(2, lyrics.indexAt(99_000))
    }

    @Test
    fun emptyInputGivesEmptyLyrics() {
        assertTrue(LrcParser.parse(null).isEmpty)
        assertTrue(LrcParser.parse("   ").isEmpty)
        assertTrue(LrcParser.parse("[00:01.00]   ").isEmpty)
    }

    @Test
    fun unescapesHtmlEntities() {
        val raw = "&apos;A&apos; &quot;B&quot; &amp; &lt;C&gt;&#39;"
        assertEquals("'A' \"B\" & <C>'", LrcParser.unescapeHtml(raw))
        assertFalse(LrcParser.unescapeHtml("plain").contains("&"))
    }
}
