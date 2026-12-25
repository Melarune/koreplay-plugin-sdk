package com.github.tvbox.osc.mobile.ext.music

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
        assertEquals(4, BuiltinUrlSources.defaultEnabledIds.size)
        assertEquals(3, all.size)
        all.keys.forEach { id ->
            assertTrue(BuiltinUrlSources.builtinIds.contains(id))
            assertNotNull(LxScript.decodeBuiltin(id))
        }
        assertNull(LxScript.decodeBuiltin("unknown"))

        val changqing = LxScript.decodeBuiltin(BuiltinUrlSources.CHANGQING)!!
        assertTrue(changqing.length > 10_000)
        assertTrue(changqing.contains("globalThis.lx"))
        assertTrue(changqing.contains("EVENT_NAMES.request"))
        // 隐私改动：关闭统计上报、跳过公网 IP 查询
        assertTrue(changqing.contains("var PANEL_REPORT_URL = ''"))
        assertTrue(changqing.contains("JingPlay: 跳过初始化阶段的公网 IP 查询"))

        val yuxi = LxScript.decodeBuiltin(BuiltinUrlSources.YUXI)!!
        assertTrue(yuxi.contains("星海音乐源"))
        assertTrue(yuxi.contains("globalThis.lx"))

        val chenyin = LxScript.decodeBuiltin(BuiltinUrlSources.CX)!!
        assertTrue(chenyin.contains("屿溪 · 沉音"))
        assertTrue(chenyin.contains("globalThis['lx']"))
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
        val changqing = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.CHANGQING)!!)
        assertTrue(changqing.name.contains("Hei Music"))
        assertTrue(changqing.version.startsWith("v"))

        val yuxi = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.YUXI)!!)
        assertEquals("星海音乐源", yuxi.name)
        assertTrue(yuxi.version.startsWith("v"))

        // 沉音脚本会校验 currentScriptInfo.homepage 必须与头部 @homepage 完全一致
        val chenyin = LxScript.parseMeta(LxScript.decodeBuiltin(BuiltinUrlSources.CX)!!)
        assertEquals("屿溪 · 沉音", chenyin.name)
        assertEquals(
            "交流群https://qm.qq.com/q/FDrwb37XqM更新地址https://gitee.com/Myn_1/Mao_Yuna/raw/MYN_update/lx-music/YuXi.js",
            chenyin.homepage,
        )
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
        assertTrue(js.contains("setTimeout"))
        assertFalse(js.contains("$"))
    }
}
