package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.model.UrlSourceDef
import com.github.tvbox.osc.mobile.ext.music.model.UrlSourceKind
import com.github.tvbox.osc.mobile.ext.music.resolver.CyapiProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.HywProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.KuwoMobiProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.LxProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.LxUrlFetcher
import com.github.tvbox.osc.mobile.ext.music.resolver.MiguOfficialProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.NeteaseOfficialProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.NianxinProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.ResolveOutcome
import com.github.tvbox.osc.mobile.ext.music.resolver.UrlResolver
import com.github.tvbox.osc.mobile.ext.music.resolver.VkeysProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.normalizeQualityKey
import com.github.tvbox.osc.mobile.ext.music.resolver.qualityFromAudioUrl
import com.github.tvbox.osc.mobile.ext.music.resolver.qualityFromKbps
import com.github.tvbox.osc.mobile.ext.music.store.ResolverConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverTest {
    @Test
    fun hywParsesSuccessAndFailure() {
        val provider = HywProvider("http://example.invalid/api", "KEY")
        val ok = provider.parse(Samples.text("res_hyw_tx.json"), Quality.HIGH)
        assertTrue(ok != null)
        assertEquals("320k", ok?.quality)
        assertEquals("HYW公益", ok?.provider)
        assertTrue(ok?.url?.startsWith("https://") == true)

        assertNull(provider.parse("""{"code":500,"message":"upstream audio probe failed"}""", Quality.HIGH))
        assertNull(provider.parse("not json", Quality.HIGH))
    }

    @Test
    fun vkeysParsesLosslessFromKbps() {
        val provider = VkeysProvider("https://api.vkeys.cn/music/tencent/song/link")
        val ok = provider.parse(Samples.text("res_vkeys_tx.json"), Quality.HIGH)
        assertTrue(ok != null)
        assertEquals("flac", ok?.quality)
        assertEquals("vkeys", ok?.provider)
        assertNull(provider.parse("""{"code":100,"data":{}}""", Quality.HIGH))
        assertNull(provider.parse("""{"code":0,"data":{"url":""}}""", Quality.HIGH))
    }

    @Test
    fun cyapiParsesUrl() {
        val provider = CyapiProvider("https://cyapi.top/API/qq_music.php")
        val ok = provider.parse(Samples.text("res_shouji_tx.json"), Quality.HIGH)
        assertTrue(ok != null)
        assertTrue(ok?.url?.startsWith("https://") == true)
        assertEquals("收集聚合", ok?.provider)
        assertNull(provider.parse("""{"error":"quota"}""", Quality.HIGH))
    }

    @Test
    fun kuwoMobiParsesUrlAndBitrate() {
        val provider = KuwoMobiProvider("http://nmobi.kuwo.cn/mobi.s")
        val ok = provider.parse(Samples.text("res_kw_mobi.json"))
        assertTrue(ok != null)
        assertEquals("320k", ok?.quality)
        assertEquals("酷我官方", ok?.provider)
        assertTrue(ok?.url?.contains("kuwo.cn") == true)
        assertNull(provider.parse("""{"code":500,"data":{"url":""}}"""))
    }

    @Test
    fun neteaseOfficialParsesFreeTrackAndRejectsEmptyUrl() {
        val provider = NeteaseOfficialProvider()
        val ok = provider.parse(Samples.text("wy_enhance.json"), Quality.HIGH)
        assertTrue(ok != null)
        assertEquals("320k", ok?.quality)
        assertTrue(ok?.url?.startsWith("http") == true)

        assertNull(provider.parse("""{"data":[{"url":null,"code":404}]}""", Quality.HIGH))
        assertNull(provider.parse("""{"data":[]}""", Quality.HIGH))
    }

    @Test
    fun qualityNormalization() {
        assertEquals("hires", normalizeQualityKey("flac24bit", Quality.STANDARD))
        assertEquals("hires", normalizeQualityKey("hires", Quality.STANDARD))
        assertEquals("master", normalizeQualityKey("master", Quality.STANDARD))
        assertEquals("master", normalizeQualityKey("jymaster", Quality.STANDARD))
        assertEquals("flac", normalizeQualityKey("lossless", Quality.STANDARD))
        assertEquals("320k", normalizeQualityKey("exhigh", Quality.STANDARD))
        assertEquals("128k", normalizeQualityKey("standard", Quality.HIGH))
        assertEquals("320k", normalizeQualityKey("unknown", Quality.HIGH))
        assertEquals("flac", qualityFromKbps("5549kbps", Quality.STANDARD))
        assertEquals("320k", qualityFromKbps("320kbps", Quality.STANDARD))
        assertEquals("128k", qualityFromKbps("128", Quality.HIGH))
        assertEquals("320k", qualityFromKbps("", Quality.HIGH))
        assertEquals("320k", qualityFromAudioUrl("https://car-er.kuwo.cn/x/trackmedia/M800003hHrGg3UTast.mp3", Quality.STANDARD))
        assertEquals("128k", qualityFromAudioUrl("https://car-er.kuwo.cn/x/trackmedia/M500003hHrGg3UTast.mp3", Quality.HIGH))
        assertEquals("flac", qualityFromAudioUrl("https://car-er.kuwo.cn/x/trackmedia/F000003hHrGg3UTast_1.flac", Quality.HIGH))
        assertEquals("hires", qualityFromAudioUrl("https://cdn.example/x/track_hires.flac", Quality.HIGH))
        assertEquals("master", qualityFromAudioUrl("https://cdn.example/x/track_jymaster.flac", Quality.HIGH))
        assertEquals(
            "128k",
            qualityFromAudioUrl("https://freetyst.nf.migu.cn/public/x/MP3_128_16_Stero/6005751R9TE172410.mp3?channelid=02", Quality.HIGH),
        )
    }

    @Test
    fun nianxinProviderParsesLocationQualityAndCandidates() {
        val provider = NianxinProvider()
        val high = provider.parse("https://car-er.kuwo.cn/x/resource/30106/trackmedia/M800003hHrGg3UTast.mp3", Quality.HIGH)
        assertNotNull(high)
        assertEquals("320k", high?.quality)
        assertEquals("松间听雨", high?.provider)
        assertEquals("flac", provider.parse("https://car-er.kuwo.cn/x/lx/resource/a1/F000003hHrGg3UTast_1.flac", Quality.LOSSLESS)?.quality)
        assertNull(provider.parse("None", Quality.HIGH))
        assertNull(provider.parse("", Quality.HIGH))
        assertNull(provider.parse("""{"code":500,"message":"fail"}""", Quality.HIGH))

        val kg = Song(Platform.KUGOU, "C41E80A18D1448FA47086372999C7F43", "海阔天空", "BEYOND")
        assertEquals(listOf("c41e80a18d1448fa47086372999c7f43"), provider.idCandidates(kg))
        val mg = Song(Platform.MIGU, "6005751R9TE", "海阔天空", "Beyond", contentId = "600914000002771266")
        assertEquals(listOf("600914000002771266", "6005751R9TE"), provider.idCandidates(mg))
        val qq = Song(Platform.QQ, "0039MnYb0qxYhV", "晴天", "周杰伦")
        assertEquals(listOf("0039MnYb0qxYhV"), provider.idCandidates(qq))
    }

    @Test
    fun miguOfficialProviderParsesLocationAndQuality() {
        val provider = MiguOfficialProvider()
        val ok = provider.parse("https://freetyst.nf.migu.cn/public/x/MP3_128_16_Stero/6005751R9TE172410.mp3?channelid=02", Quality.HIGH)
        assertNotNull(ok)
        assertEquals("128k", ok?.quality)
        assertEquals("咪咕官方", ok?.provider)
        assertNull(provider.parse("""{"code":"200000","info":"暂不提供试听地址"}""", Quality.HIGH))
        assertNull(provider.parse(null, Quality.HIGH))
    }

    @Test
    fun providerOrderMatchesDocumentedFallback() {
        val resolver = UrlResolver({ ResolverConfig() })
        // 默认关闭内置直连兜底：只使用已启用音源（未注入 LX 运行时，仅剩松间听雨）
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.QQ))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.KUWO))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.NETEASE))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.KUGOU))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.MIGU))

        // 显式开启直连兜底：启用的音源在前，直连兜底在后
        val directOn = ResolverConfig(directEnabled = true)
        assertEquals(listOf("松间听雨", "HYW公益", "vkeys", "收集聚合"), resolver.providerNames(Platform.QQ, directOn))
        assertEquals(listOf("松间听雨", "酷我官方", "HYW公益"), resolver.providerNames(Platform.KUWO, directOn))
        assertEquals(listOf("松间听雨", "网易官方"), resolver.providerNames(Platform.NETEASE, directOn))
        assertEquals(listOf("松间听雨", "HYW公益"), resolver.providerNames(Platform.KUGOU, directOn))
        assertEquals(listOf("松间听雨", "咪咕官方"), resolver.providerNames(Platform.MIGU, directOn))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.NETEASE, directOn.copy(wyOfficial = false)))

        // 全部音源关闭时仅剩内置直连兜底
        val legacyOnly = ResolverConfig(enabledSources = emptySet(), directEnabled = true)
        assertEquals(listOf("HYW公益", "vkeys", "收集聚合"), resolver.providerNames(Platform.QQ, legacyOnly))
        assertEquals(listOf("酷我官方", "HYW公益"), resolver.providerNames(Platform.KUWO, legacyOnly))
        assertEquals(listOf("网易官方"), resolver.providerNames(Platform.NETEASE, legacyOnly))
        assertEquals(listOf("HYW公益"), resolver.providerNames(Platform.KUGOU, legacyOnly))
        assertEquals(listOf("咪咕官方"), resolver.providerNames(Platform.MIGU, legacyOnly))
    }

    @Test
    fun directFallbackIsDisabledByDefaultAndCanBeToggled() {
        val resolver = UrlResolver({ ResolverConfig() })
        val defaults = ResolverConfig()
        assertFalse("内置直连兜底默认关闭", defaults.directEnabled)
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.QQ, defaults))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.KUWO, defaults))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.NETEASE, defaults))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.KUGOU, defaults))
        assertEquals(listOf("松间听雨"), resolver.providerNames(Platform.MIGU, defaults))
        // 音源全部关闭且关闭直连兜底时没有可用音源
        assertTrue(resolver.providerNames(Platform.QQ, ResolverConfig(enabledSources = emptySet(), directEnabled = false)).isEmpty())
        // 显式开启后恢复直连兜底
        val directOn = ResolverConfig(directEnabled = true)
        assertEquals(listOf("松间听雨", "HYW公益", "vkeys", "收集聚合"), resolver.providerNames(Platform.QQ, directOn))
    }

    @Test
    fun enabledSourcesAreAppendedBeforeLegacyFallbackAndCanBeToggled() {
        val importedA = UrlSourceDef("imported-a", "自定义脚本", UrlSourceKind.LX, "导入自 a.js", builtin = false)
        val importedB = UrlSourceDef("imported-b", "第二个脚本", UrlSourceKind.LX, "导入自 b.js", builtin = false)
        val fetchers = mapOf<String, LxUrlFetcher>(
            BuiltinUrlSources.FISH to LxUrlFetcher { _, _, _ -> null },
            BuiltinUrlSources.CHANGQING to LxUrlFetcher { _, _, _ -> null },
            BuiltinUrlSources.XINGHAI to LxUrlFetcher { _, _, _ -> null },
            BuiltinUrlSources.JIEXIANG to LxUrlFetcher { _, _, _ -> null },
            BuiltinUrlSources.DOUBAO to LxUrlFetcher { _, _, _ -> null },
            BuiltinUrlSources.QIXIAN to LxUrlFetcher { _, _, _ -> null },
            importedA.id to LxUrlFetcher { _, _, _ -> null },
            importedB.id to LxUrlFetcher { _, _, _ -> null },
        )
        val resolver = UrlResolver({ ResolverConfig() }, { id -> fetchers[id] })
        val sources = BuiltinUrlSources.builtin + listOf(importedA, importedB)
        val allOn = ResolverConfig(
            enabledSources = BuiltinUrlSources.defaultEnabledIds + importedA.id + importedB.id,
            sources = sources,
            directEnabled = true,
        )

        val qq = resolver.providerNames(Platform.QQ, allOn)
        assertEquals(
            listOf("鱼声浮波", "松间听雨", "淡月疏星", "星海听涛", "杰岸听风", "溯川听雪", "栖弦晚风", "自定义脚本", "第二个脚本", "HYW公益", "vkeys", "收集聚合"),
            qq,
        )
        assertEquals(
            listOf("鱼声浮波", "松间听雨", "淡月疏星", "星海听涛", "杰岸听风", "溯川听雪", "栖弦晚风", "自定义脚本", "第二个脚本", "咪咕官方"),
            resolver.providerNames(Platform.MIGU, allOn),
        )
        assertEquals(
            listOf("鱼声浮波", "松间听雨", "淡月疏星", "星海听涛", "杰岸听风", "自定义脚本", "第二个脚本"),
            resolver.providerNames(Platform.NETEASE, ResolverConfig(
                enabledSources = allOn.enabledSources,
                sources = sources,
                directEnabled = false,
            )),
        )

        // 仅关闭部分音源后，其余音源（含另外的导入脚本）仍参与竞速
        val partial = ResolverConfig(
            enabledSources = setOf(BuiltinUrlSources.CHANGQING, BuiltinUrlSources.XINGHAI, importedB.id),
            sources = sources,
            directEnabled = true,
        )
        val partialQq = resolver.providerNames(Platform.QQ, partial)
        assertEquals(listOf("淡月疏星", "星海听涛", "第二个脚本", "HYW公益", "vkeys", "收集聚合"), partialQq)
        assertFalse(partialQq.contains("松间听雨"))
        assertFalse(partialQq.contains("鱼声浮波"))
        assertFalse(partialQq.contains("自定义脚本"))
        assertFalse(resolver.providerNames(Platform.NETEASE, partial).contains("松间听雨"))
    }

    @Test
    fun lxProviderMapsHiResToFlac24BitAndKeepsMaster() = runBlocking {
        val captured = ArrayList<String>()
        val provider = LxProvider("自定义脚本", Platform.QQ, LxUrlFetcher { _, _, quality ->
            captured.add(quality)
            "https://lx.example/a.mp3"
        })
        val song = Song(Platform.QQ, "x", "测试", "歌手")
        val hires = provider.resolve(song, Quality.HIRES)
        assertEquals("flac24bit", captured.last())
        assertEquals("hires", hires?.quality)
        val master = provider.resolve(song, Quality.MASTER)
        assertEquals("master", captured.last())
        assertEquals("master", master?.quality)
        val lossless = provider.resolve(song, Quality.LOSSLESS)
        assertEquals("flac", captured.last())
        assertEquals("flac", lossless?.quality)
    }

    @Test
    fun resolveRacesSourcesAndReturnsFirstSuccessWithoutWaitingForSlowOnes() = runBlocking {
        val slow = UrlSourceDef("imported-slow", "慢音源", UrlSourceKind.LX, "", builtin = false)
        val fast = UrlSourceDef("imported-fast", "快音源", UrlSourceKind.LX, "", builtin = false)
        val fetchers = mapOf<String, LxUrlFetcher>(
            slow.id to LxUrlFetcher { _, _, _ ->
                delay(800)
                null
            },
            fast.id to LxUrlFetcher { _, _, _ -> "https://fast.example/song.mp3" },
        )
        val config = ResolverConfig(
            enabledSources = setOf(slow.id, fast.id),
            sources = listOf(slow, fast),
        )
        val resolver = UrlResolver({ config }, { id -> fetchers[id] })
        val song = Song(Platform.MIGU, "test", "测试", "歌手")
        val started = System.nanoTime()
        val audio = resolver.resolve(song, Quality.HIGH)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000L
        assertEquals("快音源", audio.provider)
        assertEquals("https://fast.example/song.mp3", audio.url)
        assertTrue("并行竞速应迅速返回，实际耗时 ${elapsedMs}ms", elapsedMs < 500L)
    }

    @Test
    fun openCandidatesStreamsFastSuccessWithoutWaitingForSlowAndFailingSources() = runBlocking {
        val slow = UrlSourceDef("imported-slow", "慢音源", UrlSourceKind.LX, "", builtin = false)
        val fast = UrlSourceDef("imported-fast", "快音源", UrlSourceKind.LX, "", builtin = false)
        val failing = UrlSourceDef("imported-fail", "失败音源", UrlSourceKind.LX, "", builtin = false)
        val fetchers = mapOf<String, LxUrlFetcher>(
            slow.id to LxUrlFetcher { _, _, _ ->
                delay(3_000)
                null
            },
            fast.id to LxUrlFetcher { _, _, _ -> "https://fast.example/a.mp3" },
            failing.id to LxUrlFetcher { _, _, _ -> throw IllegalStateException("boom") },
        )
        val config = ResolverConfig(
            enabledSources = setOf(slow.id, fast.id, failing.id),
            sources = listOf(slow, fast, failing),
        )
        val resolver = UrlResolver({ config }, { id -> fetchers[id] })
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val session = resolver.openCandidates(Song(Platform.QQ, "x", "测试", "歌手"), Quality.HIGH, scope)
            val outcomes = ArrayList<ResolveOutcome>()
            val started = System.nanoTime()
            while (true) {
                val outcome = session.next() ?: break
                outcomes.add(outcome)
                if (outcome.audio != null) {
                    session.cancel()
                    break
                }
            }
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            val winner = outcomes.firstOrNull { it.audio != null }
            assertEquals("快音源", winner?.audio?.provider)
            assertEquals("https://fast.example/a.mp3", winner?.audio?.url)
            assertTrue("候选流应在慢音源结束前给出结果，实际耗时 ${elapsedMs}ms", elapsedMs < 1_500L)
        } finally {
            scope.cancel()
        }
    }
}
