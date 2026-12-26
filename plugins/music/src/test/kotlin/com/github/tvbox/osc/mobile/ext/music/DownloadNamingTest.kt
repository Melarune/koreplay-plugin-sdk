package com.github.tvbox.osc.mobile.ext.music

import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.store.DownloadNaming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DownloadNamingTest {
    @Test
    fun sanitizeRemovesIllegalChars() {
        assertEquals("周杰伦_晴天___ - 叶惠美", DownloadNaming.sanitize("周杰伦/晴天:*? - 叶惠美"))
        assertEquals("A B", DownloadNaming.sanitize("  A \n\t B  "))
    }

    @Test
    fun extensionFollowsQuality() {
        assertEquals(".mp3", DownloadNaming.extensionFor(Quality.STANDARD))
        assertEquals(".mp3", DownloadNaming.extensionFor(Quality.HIGH))
        assertEquals(".flac", DownloadNaming.extensionFor(Quality.LOSSLESS))
        assertEquals(".flac", DownloadNaming.extensionFor(Quality.HIRES))
        assertEquals(".flac", DownloadNaming.extensionFor(Quality.MASTER))
    }

    @Test
    fun uniqueTargetAvoidsExistingFiles() {
        val dir = Files.createTempDirectory("music-dl-test").toFile()
        try {
            val song = Song(Platform.QQ, "id", "晴天/追加", "周杰伦")
            val first = DownloadNaming.uniqueTarget(dir, song, Quality.HIGH)
            assertEquals("周杰伦 - 晴天_追加 - 高品质_320k.mp3", first.name)
            assertTrue(first.createNewFile())
            val second = DownloadNaming.uniqueTarget(dir, song, Quality.HIGH)
            assertEquals("周杰伦 - 晴天_追加 - 高品质_320k (2).mp3", second.name)
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }

    @Test
    fun uniqueNameAndMimeWorkForPublicDownloadDir() {
        val song = Song(Platform.QQ, "id", "晴天", "周杰伦")
        val existing = setOf(
            "周杰伦 - 晴天 - 高品质_320k.mp3",
            "周杰伦 - 晴天 - 高品质_320k (2).mp3",
        )
        assertEquals(
            "周杰伦 - 晴天 - 高品质_320k (3).mp3",
            DownloadNaming.uniqueName(existing, song, Quality.HIGH),
        )
        assertEquals(
            "周杰伦 - 晴天 - 无损_FLAC.flac",
            DownloadNaming.uniqueName(emptySet(), song, Quality.LOSSLESS),
        )
        assertEquals("audio/mpeg", DownloadNaming.mimeType(Quality.STANDARD))
        assertEquals("audio/flac", DownloadNaming.mimeType(Quality.MASTER))
    }
}
