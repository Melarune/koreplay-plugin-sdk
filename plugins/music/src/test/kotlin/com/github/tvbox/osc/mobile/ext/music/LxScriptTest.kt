package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.lx.LxPrelude
import com.github.tvbox.osc.mobile.ext.music.lx.LxScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LxScriptTest {
    @Test
    fun decodesBuiltinScriptFromGeneratedResource() {
        val code = LxScript.decodeBuiltin()
        assertTrue(code.length > 10_000)
        assertTrue(code.contains("globalThis.lx"))
        assertTrue(code.contains("EVENT_NAMES.request"))
        // 隐私改动：关闭统计上报、跳过公网 IP 查询
        assertTrue(code.contains("var PANEL_REPORT_URL = ''"))
        assertTrue(code.contains("JingPlay: 跳过初始化阶段的公网 IP 查询"))
    }

    @Test
    fun parsesScriptMeta() {
        val code = """
            /**
             * @name 测试音源
             * @description 仅用于单测
             * @version v1.2.3
             * @author Tester
             */
            globalThis.lx.on('request', () => '')
        """.trimIndent()
        val meta = LxScript.parseMeta(code)
        assertEquals("测试音源", meta.name)
        assertEquals("v1.2.3", meta.version)
        assertEquals("Tester", meta.author)
        assertEquals("仅用于单测", meta.description)
        assertEquals("测试音源 v1.2.3", meta.displayName())
    }

    @Test
    fun builtinMetaIsHeiMusic() {
        val meta = LxScript.parseMeta(LxScript.decodeBuiltin())
        assertTrue(meta.name.contains("Hei Music"))
        assertTrue(meta.version.startsWith("v"))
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
