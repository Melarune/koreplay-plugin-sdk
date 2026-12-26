package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.lx.ImportedLxScripts
import com.github.tvbox.osc.mobile.ext.music.lx.LxPrelude
import com.github.tvbox.osc.mobile.ext.music.lx.LxScript
import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LxScriptTest {
    @Test
    fun decodesBuiltinScriptsFromGeneratedResources() {
        val all = LxScript.decodeAllBuiltins()
        assertEquals(7, BuiltinUrlSources.defaultEnabledIds.size)
        assertEquals(6, all.size)
        all.keys.forEach { id ->
            assertTrue(BuiltinUrlSources.builtinIds.contains(id))
            assertNotNull(LxScript.decodeBuiltin(id))
        }
        assertNull(LxScript.decodeBuiltin("unknown"))
        assertEquals(
            listOf("鱼声浮波", "松间听雨", "淡月疏星", "星海听涛", "杰岸听风", "溯川听雪", "栖弦晚风"),
            BuiltinUrlSources.builtin.map { it.name },
        )

        val fish = LxScript.decodeBuiltin(BuiltinUrlSources.FISH)!!
        assertTrue(fish.length > 100_000)
        assertTrue(fish.contains("globalThis['lx']"))

        val changqing = LxScript.decodeBuiltin(BuiltinUrlSources.CHANGQING)!!
        assertTrue(changqing.length > 10_000)
        assertTrue(changqing.contains("globalThis.lx"))
        assertTrue(changqing.contains("EVENT_NAMES.request"))
        // 隐私改动：关闭统计上报、跳过公网 IP 查询
        assertTrue(changqing.contains("var PANEL_REPORT_URL = ''"))
        assertTrue(changqing.contains("JingPlay: 跳过初始化阶段的公网 IP 查询"))

        val xinghai = LxScript.decodeBuiltin(BuiltinUrlSources.XINGHAI)!!
        assertTrue(xinghai.contains("星海音乐源"))
        assertTrue(xinghai.contains("globalThis.lx"))

        val jiexiang = LxScript.decodeBuiltin(BuiltinUrlSources.JIEXIANG)!!
        assertTrue(jiexiang.contains("杰翔聚合音源"))
        assertTrue(jiexiang.contains("globalThis.lx"))

        val doubao = LxScript.decodeBuiltin(BuiltinUrlSources.DOUBAO)!!
        assertTrue(doubao.contains("豆包定制"))
        assertTrue(doubao.contains("globalThis.lx"))

        val qixian = LxScript.decodeBuiltin(BuiltinUrlSources.QIXIAN)!!
        assertTrue(qixian.contains("栖弦Dev"))
        assertTrue(qixian.contains("globalThis.lx"))
    }

    @Test
    fun parsesScriptMeta() {
        val code = """
            /**
             * @name 测试音源
             * @description 仅用于单测
             * @version v1.2.3
             * @author Tester
             * @homepage https://example.com/source
             */
            globalThis.lx.on('request', () => '')
        """.trimIndent()
        val meta = LxScript.parseMeta(code)
        assertEquals("测试音源", meta.name)
        assertEquals("v1.2.3", meta.version)
        assertEquals("Tester", meta.author)
        assertEquals("仅用于单测", meta.description)
        assertEquals("https://example.com/source", meta.homepage)
        assertEquals("测试音源 v1.2.3", meta.displayName())
    }

    @Test
    fun builtinMetaMatchesHtmlSources() {
        val fish = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.FISH)!!)
        assertEquals("fish_music", fish.name)
        assertTrue(fish.version.startsWith("1."))

        val changqing = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.CHANGQING)!!)
        assertTrue(changqing.name.contains("Hei Music"))
        assertTrue(changqing.version.startsWith("v"))

        val xinghai = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.XINGHAI)!!)
        assertEquals("星海音乐源", xinghai.name.trim())
        assertTrue(xinghai.version.startsWith("v"))

        val jiexiang = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.JIEXIANG)!!)
        assertEquals("杰翔聚合音源", jiexiang.name)
        assertTrue(jiexiang.version.isNotBlank())

        val doubao = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.DOUBAO)!!)
        assertTrue(doubao.name.contains("豆包定制"))

        val qixian = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.QIXIAN)!!)
        assertTrue(qixian.name.contains("栖弦Dev"))
    }

    @Test
    fun validateRejectsInvalidScripts() {
        assertNotNull(LxScript.validate(""))
        assertNotNull(LxScript.validate("   "))
        assertNotNull(LxScript.validate("console.log('hello world, this is plain js code')"))
        assertNull(LxScript.validate("const { EVENT_NAMES, on } = globalThis.lx; on(EVENT_NAMES.request, () => Promise.resolve('x'));"))
    }

    @Test
    fun preludeExposesLxContract() {
        val js = LxPrelude.JS
        assertTrue(js.contains("globalThis.__jlx"))
        assertTrue(js.contains("callMusicUrl"))
        assertTrue(js.contains("__host_request"))
        assertTrue(js.contains("__host_send"))
        assertTrue(js.contains("lx.EVENT_NAMES"))
        assertTrue(js.contains("lx.utils.crypto.md5"))
        assertTrue(js.contains("aesEncrypt"))
        assertTrue(js.contains("rsaEncrypt"))
        assertTrue(js.contains("__host_aes"))
        assertTrue(js.contains("__host_rsa"))
        assertTrue(js.contains("URLSearchParams"))
        assertTrue(js.contains("Buffer"))
        assertTrue(js.contains("replaceAll"))
        assertTrue(js.contains("setTimeout"))
        // 前导层里的定时器/HTTP 必须异步排队，避免顶层脚本求值时同步阻塞网络。
        assertTrue(js.contains("scheduleTask"))
        // 必须无条件覆盖 QuickJS wrapper 自带 console（其 stdout 默认抛错），否则脚本顶层 console.log 会初始化失败。
        assertTrue(js.contains("globalThis.console ="))
        assertTrue(js.contains("stdout:"))
        assertTrue(js.contains("setInterval"))
        assertTrue(js.contains("pending:"))
        assertFalse(js.contains("$"))
    }

    @Test
    fun importedScriptsSupportMultipleEntriesAndRoundTrip() {
        val codeA = """
            /**
             * @name 音源甲
             * @version 1.0
             */
            const { EVENT_NAMES, on } = globalThis.lx; on(EVENT_NAMES.request, () => Promise.resolve('a'));
        """.trimIndent()
        val codeB = """
            /**
             * @name 音源乙
             * @version 2.0
             */
            const { EVENT_NAMES, on } = globalThis.lx; on(EVENT_NAMES.request, () => Promise.resolve('b'));
        """.trimIndent()
        val (first, itemA) = ImportedLxScripts.upsert(emptyList(), codeA, "a.js")
        val (second, itemB) = ImportedLxScripts.upsert(first, codeB, "b.js")
        assertEquals(2, second.size)
        assertEquals("音源甲", itemA.name)
        assertEquals("音源乙", itemB.name)
        assertTrue(itemA.id.startsWith(ImportedLxScripts.ID_PREFIX))
        assertTrue(itemA.id != itemB.id)
        assertTrue(ImportedLxScripts.isImportedId(itemA.id))

        // 同内容再次导入视为更新，不新增条目并保留原位置
        val (again, updatedA) = ImportedLxScripts.upsert(second, codeA, "a2.js")
        assertEquals(2, again.size)
        assertEquals(0, again.indexOfFirst { it.id == itemA.id })
        assertEquals(itemA.id, updatedA.id)
        assertEquals("a2.js", updatedA.origin)

        val encoded = ImportedLxScripts.encode(again)
        val decoded = ImportedLxScripts.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals("音源甲", decoded[0].name)
        assertEquals("音源乙", decoded[1].name)
        assertEquals(codeB, decoded[1].code)

        val afterRemove = ImportedLxScripts.remove(decoded, itemA.id)
        assertEquals(listOf("音源乙"), afterRemove.map { it.name })
        assertEquals(listOf("音源甲", "音源乙"), ImportedLxScripts.sourceDefs(decoded).map { it.name })
        assertFalse(ImportedLxScripts.sourceDefs(decoded).first().builtin)
        assertTrue(ImportedLxScripts.decode("not-json").isEmpty())
    }
}
