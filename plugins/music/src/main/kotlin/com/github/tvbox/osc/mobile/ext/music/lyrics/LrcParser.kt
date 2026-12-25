package com.github.tvbox.osc.mobile.ext.music.lyrics

import com.github.tvbox.osc.mobile.ext.music.model.LyricLine
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics

/** LRC 歌词解析：支持一行多个时间标签，并可合并且翻译歌词。 */
internal object LrcParser {
    private val timeTag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val metaTag = Regex("^\\[[a-zA-Z]+:.*]$")

    fun parse(lrc: String?, translation: String? = null): Lyrics {
        val main = parseLines(lrc)
        if (main.isEmpty()) return Lyrics.EMPTY
        val trans = if (translation.isNullOrBlank()) emptyMap() else parseLines(translation).associate { it.first to it.second }
        if (trans.isEmpty()) {
            return Lyrics(main.map { LyricLine(it.first, it.second) })
        }
        return Lyrics(
            main.map { (time, text) ->
                val matched = trans[time] ?: trans.entries.firstOrNull { kotlin.math.abs(it.key - time) <= 50 }?.value
                LyricLine(time, text, matched.orEmpty())
            },
        )
    }

    /** 返回按时间排序的 (timeMs, text) 列表，自动忽略元信息与空行。 */
    fun parseLines(lrc: String?): List<Pair<Long, String>> {
        if (lrc.isNullOrBlank()) return emptyList()
        val result = ArrayList<Pair<Long, String>>()
        for (rawLine in lrc.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val matches = timeTag.findAll(line).toList()
            if (matches.isEmpty()) {
                // 纯元信息行（[ti:...]、[ar:...]）或没有时间标签的说明行直接跳过
                if (metaTag.matches(line)) continue
                continue
            }
            val text = line.substring(matches.last().range.last + 1).trim()
            if (text.isEmpty()) continue
            for (match in matches) {
                val time = toMillis(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                if (time >= 0) result.add(time to text)
            }
        }
        result.sortBy { it.first }
        return result
    }

    private fun toMillis(minutes: String, seconds: String, fraction: String): Long {
        val m = minutes.toLongOrNull() ?: return -1
        val s = seconds.toLongOrNull() ?: return -1
        var ms = 0L
        if (fraction.isNotEmpty()) {
            ms = when (fraction.length) {
                1 -> fraction.toLong() * 100
                2 -> fraction.toLong() * 10
                else -> fraction.take(3).toLong()
            }
        }
        return m * 60_000 + s * 1_000 + ms
    }

    /** 将 QQ / 网易歌词中常见的 HTML 实体还原为普通文本。 */
    fun unescapeHtml(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        if (!text.contains('&')) return text
        return text
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
    }
}
