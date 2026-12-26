package com.github.tvbox.osc.mobile.ext.music.store

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.github.tvbox.osc.mobile.ext.music.data.Http
import com.github.tvbox.osc.mobile.ext.music.data.MusicRepository
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal enum class DownloadStatus {
    RESOLVING,
    DOWNLOADING,
    DONE,
    FAILED,
    CANCELLED,
}

internal data class DownloadItem(
    val key: String,
    val song: Song,
    val qualityLabel: String,
    val status: DownloadStatus,
    val progress: Float = 0f,
    val bytes: Long = 0L,
    val path: String = "",
    val error: String = "",
    val timestamp: Long = System.currentTimeMillis(),
) {
    val title: String get() = "${song.name} - ${song.artistLine()}"
}

/**
 * 音乐下载器：复用多源并行取链逐个尝试候选直链，写入系统公共下载目录 `/Download/Music`，
 * 用户可在任意文件管理器中直接查看，无需 Android/data 访问权限，也不新增系统权限。
 *
 * - Android 10+（API 29+）：通过 MediaStore.Downloads 写入 `RELATIVE_PATH = Download/Music/`，
 *   使用 IS_PENDING 隐藏半成品，完成后置 0 由系统索引；
 * - Android 9 及更早：直接写公共 Download/Music 并触发 MediaScanner 扫描。
 */
internal class MusicDownloader(
    context: Context,
    private val repository: MusicRepository,
    private val scope: CoroutineScope,
    private val onUpdate: (List<DownloadItem>) -> Unit,
) {
    private val appContext = context.applicationContext
    private val items = ConcurrentHashMap<String, DownloadItem>()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val cancels = ConcurrentHashMap<String, AtomicBoolean>()

    /** 公共下载目录绝对路径，通常为 /storage/emulated/0/Download/Music。 */
    fun downloadDir(): String {
        val downloads = runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()
        val base = downloads?.absolutePath ?: "/sdcard/Download"
        return File(base, "Music").absolutePath
    }

    fun itemsSnapshot(): List<DownloadItem> =
        items.values.sortedByDescending { it.timestamp }

    fun download(song: Song, quality: Quality): String {
        val key = "${song.stableKey}:${quality.key}"
        if (jobs[key]?.isActive == true) return key
        val cancelFlag = AtomicBoolean(false)
        cancels[key] = cancelFlag
        publish(key, DownloadStatus.RESOLVING, song = song, qualityLabel = quality.label)
        val job = scope.launch(Dispatchers.IO) {
            try {
                perform(key, song, quality, cancelFlag)
            } catch (e: Throwable) {
                publish(key, DownloadStatus.FAILED, error = e.message ?: "下载失败")
            } finally {
                jobs.remove(key)
                cancels.remove(key)
            }
        }
        jobs[key] = job
        return key
    }

    fun cancel(key: String) {
        cancels[key]?.set(true)
        jobs[key]?.cancel()
        if (items[key]?.status in setOf(DownloadStatus.RESOLVING, DownloadStatus.DOWNLOADING)) {
            publish(key, DownloadStatus.CANCELLED, error = "已取消")
        }
    }

    private suspend fun perform(key: String, song: Song, quality: Quality, cancelFlag: AtomicBoolean) {
        val name = DownloadNaming.uniqueName(existingNames(), song, quality)
        val displayPath = "/Download/Music/$name"
        val session = repository.openCandidates(song, quality, scope)
        val reasons = ArrayList<String>()
        try {
            while (true) {
                if (cancelFlag.get()) {
                    publish(key, DownloadStatus.CANCELLED, error = "已取消")
                    return
                }
                val outcome = session.next() ?: break
                val audio = outcome.audio
                if (audio == null) {
                    reasons.add(outcome.error?.message?.take(40) ?: "无可用结果")
                    continue
                }
                publish(key, DownloadStatus.DOWNLOADING, progress = 0f, error = "正在通过 ${audio.provider} 下载")
                // Range 探测失败时也保留原地址继续尝试，由 downloadToStream 自行判断响应类型。
                val finalUrl = Http.probeAudio(audio.url, timeoutSec = 8) ?: audio.url
                val ok = if (Build.VERSION.SDK_INT >= 29) {
                    downloadViaMediaStore(finalUrl, name, quality, cancelFlag) { bytes, total ->
                        val fraction = if (total != null && total > 0L) {
                            (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        publish(key, DownloadStatus.DOWNLOADING, progress = fraction, bytes = bytes)
                    }
                } else {
                    downloadViaFile(finalUrl, name, quality, cancelFlag) { bytes, total ->
                        val fraction = if (total != null && total > 0L) {
                            (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        publish(key, DownloadStatus.DOWNLOADING, progress = fraction, bytes = bytes)
                    }
                }
                if (cancelFlag.get()) {
                    publish(key, DownloadStatus.CANCELLED, error = "已取消")
                    return
                }
                if (ok) {
                    publish(key, DownloadStatus.DONE, progress = 1f, path = displayPath)
                    return
                }
                reasons.add("${audio.provider} 地址不可用")
            }
            publish(key, DownloadStatus.FAILED, error = "暂无可用音源（${reasons.takeLast(2).joinToString("；")}）")
        } finally {
            session.cancel()
        }
    }

    /** Android 10+：通过 MediaStore.Downloads 直接写入公共 Download/Music。 */
    private fun downloadViaMediaStore(
        url: String,
        name: String,
        quality: Quality,
        cancelFlag: AtomicBoolean,
        onProgress: (bytes: Long, total: Long?) -> Unit,
    ): Boolean {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, DownloadNaming.mimeType(quality))
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Music")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return false
        var finalized = false
        try {
            val output = resolver.openOutputStream(uri, "w") ?: return false
            val ok = Http.downloadToStream(url, output, onProgress, { cancelFlag.get() })
            if (!ok || cancelFlag.get()) return false
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            finalized = runCatching { resolver.update(uri, done, null, null) >= 0 }.getOrDefault(false)
            return finalized
        } catch (_: Throwable) {
            return false
        } finally {
            if (!finalized) runCatching { resolver.delete(uri, null, null) }
        }
    }

    /** Android 9-：直接写公共 Download/Music，完成后通知媒体扫描。 */
    private fun downloadViaFile(
        url: String,
        name: String,
        quality: Quality,
        cancelFlag: AtomicBoolean,
        onProgress: (bytes: Long, total: Long?) -> Unit,
    ): Boolean {
        val dir = File(downloadDir())
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = File(dir, name)
        val ok = Http.downloadToFile(url, target, onProgress, { cancelFlag.get() })
        if (ok && target.exists() && target.length() > 0L) {
            runCatching { MediaScannerConnection.scanFile(appContext, arrayOf(target.absolutePath), arrayOf(DownloadNaming.mimeType(quality)), null) }
            return true
        }
        return false
    }

    /** 读取 Download/Music 中已有文件名（MediaStore 查询优先，失败时退回目录列举）。 */
    private fun existingNames(): Set<String> {
        if (Build.VERSION.SDK_INT >= 29) {
            val out = HashSet<String>()
            val projection = arrayOf(MediaStore.Downloads.DISPLAY_NAME)
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} = ?"
            val args = arrayOf("${Environment.DIRECTORY_DOWNLOADS}/Music/")
            runCatching {
                appContext.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    null,
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                    if (idx >= 0) {
                        while (cursor.moveToNext()) {
                            cursor.getString(idx)?.let { out.add(it) }
                        }
                    }
                }
            }
            if (out.isNotEmpty()) return out
        }
        return File(downloadDir()).listFiles()?.map { it.name }?.toSet().orEmpty()
    }

    private fun publish(
        key: String,
        status: DownloadStatus,
        progress: Float = 0f,
        bytes: Long = 0L,
        path: String = "",
        error: String = "",
        song: Song? = null,
        qualityLabel: String? = null,
    ) {
        val existing = items[key]
        val updated = DownloadItem(
            key = key,
            song = song ?: existing?.song ?: Song(Platform.QQ, "", "", ""),
            qualityLabel = qualityLabel ?: existing?.qualityLabel.orEmpty(),
            status = status,
            progress = progress,
            bytes = bytes,
            path = path.ifBlank { existing?.path.orEmpty() },
            error = error,
            timestamp = existing?.timestamp ?: System.currentTimeMillis(),
        )
        items[key] = updated
        onUpdate(itemsSnapshot())
    }

}

/** 下载文件名、扩展名与 MIME 规则（纯函数，便于单测）。 */
internal object DownloadNaming {
    fun uniqueTarget(dir: File, song: Song, quality: Quality): File {
        val existing = dir.listFiles()?.map { it.name }?.toSet().orEmpty()
        return File(dir, uniqueName(existing, song, quality))
    }

    fun uniqueName(existing: Set<String>, song: Song, quality: Quality): String {
        val base = sanitize("${song.artistLine()} - ${song.name}").take(80).ifBlank { song.id.ifBlank { "music" } }
        val ext = extensionFor(quality)
        val stem = "$base - ${quality.label.replace(' ', '_')}"
        var candidate = "$stem$ext"
        var suffix = 2
        while (candidate in existing) {
            candidate = "$stem ($suffix)$ext"
            suffix++
        }
        return candidate
    }

    fun extensionFor(quality: Quality): String = when (quality) {
        Quality.LOSSLESS, Quality.HIRES, Quality.MASTER -> ".flac"
        Quality.STANDARD, Quality.HIGH -> ".mp3"
    }

    fun mimeType(quality: Quality): String = when (quality) {
        Quality.LOSSLESS, Quality.HIRES, Quality.MASTER -> "audio/flac"
        Quality.STANDARD, Quality.HIGH -> "audio/mpeg"
    }

    fun sanitize(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("[\\r\\n\\t]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
