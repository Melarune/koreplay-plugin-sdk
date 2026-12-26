package com.github.tvbox.osc.mobile.ext.music.store

import android.content.Context
import androidx.core.content.ContextCompat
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
 * 音乐下载器：复用多源并行取链逐个尝试候选直链，流式写入应用外部私有 Music/JingPlay 目录，
 * 不新增系统权限、不依赖宿主未导出的 MediaStore/Environment 符号。
 *
 * 目录通过宿主已导出的 [ContextCompat.getExternalFilesDirs] 获取，用户可在文件管理器中直接访问。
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

    fun downloadDir(): String {
        val base = runCatching {
            ContextCompat.getExternalFilesDirs(appContext, "Music").firstOrNull()
        }.getOrNull()
        val dir = File(base ?: appContext.filesDir, "JingPlay")
        runCatching { if (!dir.exists()) dir.mkdirs() }
        return dir.absolutePath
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
        val dir = File(downloadDir())
        if (!dir.exists() && !dir.mkdirs()) {
            publish(key, DownloadStatus.FAILED, error = "无法创建下载目录")
            return
        }
        val target = DownloadNaming.uniqueTarget(dir, song, quality)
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
                // Range 探测失败时也保留原地址继续尝试，由 downloadToFile 自行判断响应类型。
                val finalUrl = Http.probeAudio(audio.url, timeoutSec = 8) ?: audio.url
                val ok = Http.downloadToFile(
                    url = finalUrl,
                    target = target,
                    onProgress = { bytes, total ->
                        val fraction = if (total != null && total > 0L) {
                            (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        publish(key, DownloadStatus.DOWNLOADING, progress = fraction, bytes = bytes)
                    },
                    shouldCancel = { cancelFlag.get() },
                )
                if (cancelFlag.get()) {
                    publish(key, DownloadStatus.CANCELLED, error = "已取消")
                    return
                }
                if (ok && target.exists() && target.length() > 0L) {
                    publish(key, DownloadStatus.DONE, progress = 1f, bytes = target.length(), path = target.absolutePath)
                    return
                }
                reasons.add("${audio.provider} 地址不可用")
            }
            publish(key, DownloadStatus.FAILED, error = "暂无可用音源（${reasons.takeLast(2).joinToString("；")}）")
        } finally {
            session.cancel()
        }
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

/** 下载文件名与扩展名规则（纯函数，便于单测）。 */
internal object DownloadNaming {
    fun uniqueTarget(dir: File, song: Song, quality: Quality): File {
        val base = sanitize("${song.artistLine()} - ${song.name}").take(80).ifBlank { song.id.ifBlank { "music" } }
        val ext = extensionFor(quality)
        val stem = "$base - ${quality.label.replace(' ', '_')}"
        var candidate = File(dir, "$stem$ext")
        var suffix = 2
        while (candidate.exists()) {
            candidate = File(dir, "$stem ($suffix)$ext")
            suffix++
        }
        return candidate
    }

    fun extensionFor(quality: Quality): String = when (quality) {
        Quality.LOSSLESS, Quality.HIRES, Quality.MASTER -> ".flac"
        Quality.STANDARD, Quality.HIGH -> ".mp3"
    }

    fun sanitize(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("[\\r\\n\\t]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
