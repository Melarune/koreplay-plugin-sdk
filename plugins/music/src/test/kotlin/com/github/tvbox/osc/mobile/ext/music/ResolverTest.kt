package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.resolver.CyapiProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.HywProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.KugouNianxinProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.KuwoMobiProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.LxUrlFetcher
import com.github.tvbox.osc.mobile.ext.music.resolver.MiguOfficialProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.NeteaseOfficialProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.UrlResolver
import com.github.tvbox.osc.mobile.ext.music.resolver.VkeysProvider
import com.github.tvbox.osc.mobile.ext.music.resolver.normalizeQualityKey
import com.github.tvbox.osc.mobile.ext.music.resolver.qualityFromAudioUrl
import com.github.tvbox.osc.mobile.ext.music.resolver.qualityFromKbps
import com.github.tvbox.osc.mobile.ext.music.store.ResolverConfig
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
        assertEquals("flac", normalizeQualityKey("flac24bit", Quality.STANDARD))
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
        assertEquals(
            "128k",
            qualityFromAudioUrl("https://freetyst.nf.migu.cn/public/x/MP3_128_16_Stero/6005751R9TE172410.mp3?channelid=02", Quality.HIGH),
        )
    }

    @Test
    fun kugouNianxinProviderParsesLocationAndQuality() {
        val provider = KugouNianxinProvider()
        val high = provider.parse("https://car-er.kuwo.cn/x/resource/30106/trackmedia/M800003hHrGg3UTast.mp3", Quality.HIGH)
        assertNotNull(high)
        assertEquals("320k", high?.quality)
        assertEquals("酷狗直链", high?.provider)
        assertEquals("flac", provider.parse("https://car-er.kuwo.cn/x/lx/resource/a1/F000003hHrGg3UTast_1.flac", Quality.LOSSLESS)?.quality)
        assertNull(provider.parse("None", Quality.HIGH))
        assertNull(provider.parse("""{"code":500,"message":"fail"}""", Quality.HIGH))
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
        assertEquals(listOf("HYW公益", "vkeys", "收集聚合"), resolver.providerNames(Platform.QQ))
        assertEquals(listOf("酷我官方", "HYW公益"), resolver.providerNames(Platform.KUWO))
        assertEquals(listOf("网易官方"), resolver.providerNames(Platform.NETEASE))
        assertEquals(listOf("酷狗直链", "HYW公益"), resolver.providerNames(Platform.KUGOU))
        assertEquals(listOf("咪咕官方"), resolver.providerNames(Platform.MIGU))
        assertEquals(emptyList<String>(), resolver.providerNames(Platform.NETEASE, ResolverConfig(wyOfficial = false)))
    }

    @Test
    fun lxProviderIsAppendedLastWhenFetcherProvided() {
        val fetcher = LxUrlFetcher { _, _, _ -> null }
        val resolver = UrlResolver({ ResolverConfig() }, fetcher)
        val qq = resolver.providerNames(Platform.QQ)
        assertEquals("LX脚本", qq.last())
        assertEquals(4, qq.size)
        assertEquals("LX脚本", resolver.providerNames(Platform.KUWO).last())
        assertEquals("LX脚本", resolver.providerNames(Platform.NETEASE).last())
        val kugou = resolver.providerNames(Platform.KUGOU)
        assertEquals(listOf("酷狗直链", "HYW公益", "LX脚本"), kugou)
        assertEquals(listOf("咪咕官方", "LX脚本"), resolver.providerNames(Platform.MIGU))
        assertFalse(resolver.providerNames(Platform.QQ).contains("网易官方"))
        assertTrue(resolver.providerNames(Platform.NETEASE).size == 2)
    }
}
