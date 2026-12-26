package com.github.tvbox.osc.mobile.ext.music.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.github.tvbox.osc.mobile.ext.music.data.Http
import com.github.tvbox.osc.mobile.ext.music.data.MusicRepository
import com.github.tvbox.osc.mobile.ext.music.model.Lyrics
import com.github.tvbox.osc.mobile.ext.music.model.ResolvedAudio
import com.github.tvbox.osc.mobile.ext.music.model.Song
import com.github.tvbox.osc.mobile.ext.music.resolver.ResolveOutcome
import com.github.tvbox.osc.mobile.ext.music.resolver.ResolveSession
import com.github.tvbox.osc.mobile.ext.music.store.LibraryStore
import com.github.tvbox.osc.mobile.ext.music.store.MusicSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.random.Random

internal enum class PlayerStatus {
    IDLE, RESOLVING, PREPARING, PLAYING, PAUSED, ERROR
}

internal enum class PlayMode(val label: String) {
    ORDER("列表顺序"),
    REPEAT_ONE("单曲循环"),
    SHUFFLE("随机播放");

    fun next(): PlayMode = when (this) {
        ORDER -> REPEAT_ONE
        REPEAT_ONE -> SHUFFLE
        SHUFFLE -> ORDER
    }
}

/**
 * 进程内音乐播放器：MediaPlayer 播放队列 + 音频焦点 + MediaSessionCompat 与常驻媒体通知。
 *
 * 插件无法新增 Manifest 组件，因此没有前台服务；通知上的控制按钮通过运行时注册的
 * 非导出 BroadcastReceiver 接收，锁屏/耳机按键由 MediaSessionCompat 处理。
 * 除 [release] 外所有公开方法都应在主线程调用（界面回调天然满足）。
 */
internal class MusicPlayer(
    context: Context,
    private val settings: MusicSettings,
    private val repository: MusicRepository,
    private val library: LibraryStore,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager = NotificationManagerCompat.from(appContext)

    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var index by mutableStateOf(-1)
        private set
    var currentSong by mutableStateOf<Song?>(null)
        private set
    var status by mutableStateOf(PlayerStatus.IDLE)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var resolvedProvider by mutableStateOf("")
        private set
    var resolvedQuality by mutableStateOf("")
        private set
    /** 用户手动指定的音源；null 表示自动多源竞速。 */
    var preferredSourceId by mutableStateOf<String?>(null)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var playMode by mutableStateOf(PlayMode.ORDER)
        private set
    var lyrics by mutableStateOf(Lyrics.EMPTY)
        private set
    var lyricsLoading by mutableStateOf(false)
        private set

    /** 定时关闭：到点时间戳（毫秒，0 表示未计时） / 剩余分钟文案 / 是否播完本首后停止。 */
    var sleepUntil by mutableStateOf(0L)
        private set
    var sleepMinutes by mutableStateOf(0)
        private set
    var sleepAfterTrack by mutableStateOf(false)
        private set
    /** 定时关闭触发后待界面提示的文案（消费后清空）。 */
    var sleepNotice by mutableStateOf<String?>(null)
        private set

    val sleepActive: Boolean get() = sleepAfterTrack || sleepUntil > 0L
    val sleepLabel: String
        get() = when {
            sleepAfterTrack -> "本首后"
            sleepUntil > 0L -> {
                val remaining = ((sleepUntil - System.currentTimeMillis() + 59_999L) / 60_000L).coerceAtLeast(1L)
                "${remaining}分"
            }
            else -> "定时"
        }

    val isPlaying: Boolean get() = status == PlayerStatus.PLAYING
    val isPreparing: Boolean get() = status == PlayerStatus.RESOLVING || status == PlayerStatus.PREPARING

    private var mediaPlayer: MediaPlayer? = null
    private var loadToken = 0
    private var resolveJob: Job? = null
    private var candidateSession: ResolveSession? = null
    private val pendingAudio = ArrayDeque<ResolvedAudio>()
    private var activeAudio: ResolvedAudio? = null
    private var resolutionDone = false
    private var overallTimeout: Runnable? = null
    private var prepareTimeout: Runnable? = null
    private val attemptNotes = ArrayList<String>()
    private var session: MediaSessionCompat? = null
    private var focusRequest: AudioFocusRequest? = null
    private var resumeOnFocusGain = false
    private var receiverRegistered = false
    private var released = false
    private var sleepRunnable: Runnable? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                pauseInternal(fromFocus = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocusGain = isPlaying
                pauseInternal(fromFocus = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                mediaPlayer?.let { mp -> runCatching { mp.setVolume(0.35f, 0.35f) } }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                mediaPlayer?.let { mp -> runCatching { mp.setVolume(1f, 1f) } }
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resumeInternal()
                }
            }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            val mp = mediaPlayer
            if (mp != null && status == PlayerStatus.PLAYING) {
                positionMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
                mainHandler.postDelayed(this, TICK_MS)
            }
        }
    }

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_TOGGLE -> toggle()
                ACTION_PREV -> previous()
                ACTION_NEXT -> next()
                ACTION_STOP -> stop()
            }
        }
    }

    init {
        createChannel()
        registerActionReceiver()
    }

    // ---------------------------------------------------------------- 公开控制

    fun playQueue(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) return
        queue = songs
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        loadAndPlay(safeIndex)
    }

    fun playSong(song: Song, contextList: List<Song> = listOf(song)) {
        val list = contextList.ifEmpty { listOf(song) }
        val start = list.indexOfFirst { it.stableKey == song.stableKey }.takeIf { it >= 0 } ?: 0
        playQueue(list, start)
    }

    fun toggle() {
        when (status) {
            PlayerStatus.PLAYING -> pause()
            PlayerStatus.PAUSED -> resume()
            PlayerStatus.ERROR -> retry()
            PlayerStatus.RESOLVING, PlayerStatus.PREPARING -> Unit
            PlayerStatus.IDLE -> currentSong?.let { playSong(it, queue.ifEmpty { listOf(it) }) }
        }
    }

    fun playAt(position: Int) {
        if (position in queue.indices) loadAndPlay(position)
    }

    fun pause() {
        pauseInternal(fromFocus = false)
    }

    fun resume() {
        resumeInternal()
    }

    fun next(auto: Boolean = false) {
        if (queue.isEmpty()) return
        val nextIndex = when (playMode) {
            PlayMode.SHUFFLE -> randomIndex()
            else -> {
                val candidate = index + 1
                if (candidate <= queue.lastIndex) candidate else if (auto && playMode == PlayMode.ORDER) -1 else 0
            }
        }
        if (nextIndex >= 0) loadAndPlay(nextIndex) else finishQueue()
    }

    fun previous() {
        if (queue.isEmpty()) return
        if (positionMs > 3_000L) {
            seekTo(0L)
            return
        }
        val prevIndex = if (index > 0) index - 1 else queue.lastIndex
        loadAndPlay(prevIndex)
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val target = positionMs.coerceIn(0L, if (durationMs > 0L) durationMs else positionMs.coerceAtLeast(0L))
        runCatching { mp.seekTo(target.toInt()) }
        this.positionMs = target
        updateSession(playbackStateCode())
    }

    fun seekBy(deltaMs: Long) {
        seekTo(positionMs + deltaMs)
    }

    fun cyclePlayMode() {
        playMode = playMode.next()
    }

    fun retry() {
        if (currentSong != null && index in queue.indices) loadAndPlay(index)
    }

    /** 当前曲目重新取链；sourceId 非空时只使用该音源取链，null 时恢复多源并行竞速。 */
    fun reloadCurrent(sourceId: String? = null) {
        preferredSourceId = sourceId
        if (index in queue.indices) loadAndPlay(index)
    }

    // ---------------------------------------------------------------- 定时关闭

    /** 设置 N 分钟后停止播放；minutes <= 0 等价于关闭定时。 */
    fun startSleepCountdown(minutes: Int) {
        if (minutes <= 0) {
            cancelSleep()
            return
        }
        cancelSleepTimer()
        sleepAfterTrack = false
        sleepMinutes = minutes
        sleepUntil = System.currentTimeMillis() + minutes * 60_000L
        val countdown = Runnable {
            if (released) return@Runnable
            sleepRunnable = null
            sleepUntil = 0L
            sleepMinutes = 0
            sleepAfterTrack = false
            onSleepTriggered()
        }
        sleepRunnable = countdown
        mainHandler.postDelayed(countdown, minutes * 60_000L)
    }

    /** 本首播完后停止播放，不再自动切下一首。 */
    fun startSleepAfterTrack() {
        cancelSleepTimer()
        sleepUntil = 0L
        sleepMinutes = 0
        sleepAfterTrack = true
    }

    fun cancelSleep() {
        cancelSleepTimer()
        sleepUntil = 0L
        sleepMinutes = 0
        sleepAfterTrack = false
    }

    fun consumeSleepNotice() {
        sleepNotice = null
    }

    private fun cancelSleepTimer() {
        sleepRunnable?.let { mainHandler.removeCallbacks(it) }
        sleepRunnable = null
    }

    private fun onSleepTriggered() {
        when (status) {
            PlayerStatus.PLAYING -> pauseInternal(fromFocus = false)
            PlayerStatus.PAUSED -> Unit
            else -> stop()
        }
        sleepNotice = "定时关闭：已停止播放"
    }

    fun stop() {
        loadToken++
        cancelResolution()
        releasePlayer()
        abandonFocus()
        status = PlayerStatus.IDLE
        positionMs = 0L
        errorMessage = null
        resumeOnFocusGain = false
        updateSession(PlaybackStateCompat.STATE_STOPPED)
        cancelNotification()
    }

    /** 设置页切换媒体会话开关后调用。 */
    fun refreshMediaSessionSetting() {
        if (settings.mediaSessionEnabled) {
            ensureSession()
            updateSession(playbackStateCode())
            if (currentSong != null) updateNotification()
        } else {
            cancelNotification()
            releaseSession()
        }
    }

    fun release() {
        if (released) return
        released = true
        loadToken++
        cancelResolution()
        scope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        releasePlayer()
        abandonFocus()
        cancelNotification()
        releaseSession()
        unregisterActionReceiver()
    }

    // ---------------------------------------------------------------- 播放流程

    private fun loadAndPlay(targetIndex: Int) {
        val song = queue.getOrNull(targetIndex) ?: return
        index = targetIndex
        loadToken++
        val token = loadToken
        currentSong = song
        status = PlayerStatus.RESOLVING
        errorMessage = null
        resolvedProvider = ""
        resolvedQuality = ""
        lyrics = Lyrics.EMPTY
        lyricsLoading = true
        positionMs = 0L
        durationMs = song.durationSec * 1000L
        cancelResolution()
        releasePlayer()
        library.addHistory(song)
        updateSession(PlaybackStateCompat.STATE_BUFFERING)
        updateNotification()
        loadLyrics(song, token)
        startResolution(song, token)
    }

    private fun loadLyrics(song: Song, token: Int) {
        scope.launch {
            val result = runCatching { repository.lyrics(song) }
            mainHandler.post {
                if (released || token != loadToken) return@post
                lyricsLoading = false
                lyrics = result.getOrDefault(Lyrics.EMPTY)
            }
        }
    }

    /**
     * 打开多源并行取链并逐个消费候选：某个音源先给出直链就先探测并试播；
     * 直链不可用、MediaPlayer 报错或缓冲超时就自动换下一个候选，直到成功或全部失败。
     * 这样即使并行竞速里最快的音源返回了坏地址，也不会一直卡在缓冲。
     */
    private fun startResolution(song: Song, token: Int) {
        val session = repository.openCandidates(song, scope, preferredSourceId)
        candidateSession = session
        val deadline = Runnable {
            if (released || token != loadToken) return@Runnable
            if (status == PlayerStatus.PLAYING || status == PlayerStatus.PAUSED) return@Runnable
            failPlayback("取流超时" + attemptSuffix())
        }
        overallTimeout = deadline
        mainHandler.postDelayed(deadline, TOTAL_TIMEOUT_MS)
        resolveJob = scope.launch {
            while (true) {
                val outcome = session.next() ?: break
                mainHandler.post {
                    if (released || token != loadToken) return@post
                    onResolveOutcome(token, outcome)
                }
            }
            mainHandler.post {
                if (released || token != loadToken) return@post
                resolutionDone = true
                if (activeAudio == null && pendingAudio.isEmpty() &&
                    status != PlayerStatus.PLAYING && status != PlayerStatus.PAUSED
                ) {
                    failPlayback(lastFailureText())
                }
            }
        }
    }

    private fun onResolveOutcome(token: Int, outcome: ResolveOutcome) {
        if (released || token != loadToken) return
        val audio = outcome.audio
        if (audio != null) {
            pendingAudio.addLast(audio)
            pumpAttempts(token)
        } else {
            noteAttempt(outcome.provider, outcome.error?.message ?: "无可用结果")
        }
    }

    private fun pumpAttempts(token: Int) {
        if (released || token != loadToken) return
        if (activeAudio != null) return
        if (status == PlayerStatus.PLAYING || status == PlayerStatus.PAUSED) return
        if (currentSong == null) return
        val next = pendingAudio.removeFirstOrNull() ?: return
        activeAudio = next
        status = PlayerStatus.PREPARING
        resolvedProvider = next.provider
        resolvedQuality = next.quality
        updateSession(PlaybackStateCompat.STATE_BUFFERING)
        updateNotification()
        scope.launch {
            val finalUrl = Http.probeAudio(next.url)
            mainHandler.post {
                if (released || token != loadToken || activeAudio !== next) return@post
                if (finalUrl.isNullOrBlank()) {
                    onAttemptFailed(token, next, "地址不可用")
                } else {
                    val resolved = next.copy(url = finalUrl)
                    activeAudio = resolved
                    beginPlayback(resolved, token)
                }
            }
        }
    }

    private fun beginPlayback(audio: ResolvedAudio, token: Int) {
        resolvedProvider = audio.provider
        resolvedQuality = audio.quality
        status = PlayerStatus.PREPARING
        ensureSession()
        val watchdog = Runnable {
            if (released || token != loadToken || activeAudio !== audio) return@Runnable
            onAttemptFailed(token, audio, "缓冲超时")
        }
        prepareTimeout = watchdog
        mainHandler.postDelayed(watchdog, PREPARE_TIMEOUT_MS)
        try {
            val player = MediaPlayer()
            mediaPlayer = player
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            player.setDataSource(appContext, Uri.parse(audio.url), mapOf("User-Agent" to Http.UA))
            player.setOnPreparedListener { mp ->
                if (released || token != loadToken || activeAudio !== audio) {
                    releasePlayer()
                    return@setOnPreparedListener
                }
                cancelPrepareTimeout()
                val mpDuration = runCatching { mp.duration.toLong() }.getOrDefault(0L)
                if (mpDuration > 0L) durationMs = mpDuration
                activeAudio = null
                errorMessage = null
                status = PlayerStatus.PLAYING
                finishResolution()
                requestFocus()
                runCatching { mp.start() }
                startTicker()
                updateSession(PlaybackStateCompat.STATE_PLAYING)
                updateNotification()
            }
            player.setOnCompletionListener {
                if (!released && token == loadToken) onCompleted()
            }
            player.setOnErrorListener { _, what, extra ->
                if (!released && token == loadToken) {
                    if (activeAudio === audio) onAttemptFailed(token, audio, "播放失败（$what/$extra）")
                    else onPlaybackError("播放失败（$what/$extra）")
                }
                true
            }
            player.prepareAsync()
        } catch (e: Throwable) {
            onAttemptFailed(token, audio, e.message ?: "无法打开音频")
        }
    }

    private fun onAttemptFailed(token: Int, audio: ResolvedAudio, reason: String) {
        if (released || token != loadToken) return
        noteAttempt(audio.provider, reason)
        cancelPrepareTimeout()
        releasePlayer()
        activeAudio = null
        status = PlayerStatus.RESOLVING
        updateSession(PlaybackStateCompat.STATE_BUFFERING)
        updateNotification()
        pumpAttempts(token)
        if (activeAudio == null && pendingAudio.isEmpty() && resolutionDone) {
            failPlayback(lastFailureText())
        }
    }

    private fun finishResolution() {
        candidateSession?.cancel()
        candidateSession = null
        resolveJob?.cancel()
        resolveJob = null
        pendingAudio.clear()
        overallTimeout?.let { mainHandler.removeCallbacks(it) }
        overallTimeout = null
    }

    private fun cancelResolution() {
        finishResolution()
        activeAudio = null
        resolutionDone = false
        attemptNotes.clear()
        cancelPrepareTimeout()
    }

    private fun cancelPrepareTimeout() {
        prepareTimeout?.let { mainHandler.removeCallbacks(it) }
        prepareTimeout = null
    }

    private fun noteAttempt(provider: String, message: String) {
        val label = provider.ifBlank { "取链" }
        val text = "$label: ${message.trim().ifBlank { "失败" }.take(40)}"
        if (attemptNotes.size >= MAX_ATTEMPTS) attemptNotes.removeAt(0)
        attemptNotes.add(text)
    }

    private fun lastFailureText(): String {
        val detail = attemptNotes.takeLast(3).joinToString("；")
        return if (detail.isBlank()) "暂无可用音源" else "暂无可用音源（$detail）"
    }

    private fun attemptSuffix(): String {
        val detail = attemptNotes.takeLast(3).joinToString("；")
        return if (detail.isBlank()) "" else "（$detail）"
    }

    private fun failPlayback(message: String) {
        loadToken++
        cancelResolution()
        releasePlayer()
        abandonFocus()
        lyricsLoading = false
        status = PlayerStatus.ERROR
        errorMessage = message
        updateSession(PlaybackStateCompat.STATE_ERROR)
        updateNotification()
    }

    private fun onPlaybackError(message: String) {
        loadToken++
        cancelResolution()
        releasePlayer()
        abandonFocus()
        status = PlayerStatus.ERROR
        errorMessage = message
        updateSession(PlaybackStateCompat.STATE_ERROR)
        updateNotification()
    }

    private fun onCompleted() {
        positionMs = if (durationMs > 0L) durationMs else positionMs
        if (sleepAfterTrack) {
            sleepAfterTrack = false
            sleepUntil = 0L
            sleepMinutes = 0
            finishQueue()
            sleepNotice = "定时关闭：已停止播放"
            return
        }
        when (playMode) {
            PlayMode.REPEAT_ONE -> {
                val mp = mediaPlayer
                if (mp != null) {
                    runCatching {
                        mp.seekTo(0)
                        mp.start()
                    }
                    positionMs = 0L
                    status = PlayerStatus.PLAYING
                    updateSession(PlaybackStateCompat.STATE_PLAYING)
                } else {
                    loadAndPlay(index)
                }
            }
            else -> next(auto = true)
        }
    }

    private fun finishQueue() {
        releasePlayer()
        abandonFocus()
        status = PlayerStatus.IDLE
        positionMs = 0L
        updateSession(PlaybackStateCompat.STATE_STOPPED)
        cancelNotification()
    }

    private fun pauseInternal(fromFocus: Boolean) {
        if (status != PlayerStatus.PLAYING) return
        runCatching { mediaPlayer?.pause() }
        status = PlayerStatus.PAUSED
        if (!fromFocus) abandonFocus()
        updateSession(PlaybackStateCompat.STATE_PAUSED)
        updateNotification()
    }

    private fun resumeInternal() {
        if (status != PlayerStatus.PAUSED) return
        val mp = mediaPlayer ?: return
        requestFocus()
        runCatching { mp.start() }
        status = PlayerStatus.PLAYING
        startTicker()
        updateSession(PlaybackStateCompat.STATE_PLAYING)
        updateNotification()
    }

    private fun randomIndex(): Int {
        if (queue.size <= 1) return 0
        var candidate = Random.nextInt(queue.size)
        if (candidate == index) candidate = (candidate + 1) % queue.size
        return candidate
    }

    private fun releasePlayer() {
        mainHandler.removeCallbacks(ticker)
        cancelPrepareTimeout()
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching { mp.setOnPreparedListener(null) }
            runCatching { mp.setOnCompletionListener(null) }
            runCatching { mp.setOnErrorListener(null) }
            runCatching { mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    private fun startTicker() {
        mainHandler.removeCallbacks(ticker)
        mainHandler.post(ticker)
    }

    // ---------------------------------------------------------------- 音频焦点

    private fun requestFocus() {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .setWillPauseWhenDucked(false)
            .build()
        focusRequest = request
        audioManager.requestAudioFocus(request)
    }

    private fun abandonFocus() {
        val request = focusRequest ?: return
        focusRequest = null
        runCatching { audioManager.abandonAudioFocusRequest(request) }
    }

    // ---------------------------------------------------------------- 媒体会话与通知

    private fun ensureSession() {
        if (!settings.mediaSessionEnabled || session != null) return
        val s = MediaSessionCompat(appContext, "JingPlayMusic")
        s.setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() = resume()
            override fun onPause() = pause()
            override fun onSkipToNext() = next()
            override fun onSkipToPrevious() = previous()
            override fun onSeekTo(pos: Long) = seekTo(pos)
            override fun onStop() = stop()
        })
        launchIntent()?.let { s.setSessionActivity(it) }
        s.isActive = true
        session = s
    }

    private fun releaseSession() {
        val s = session
        session = null
        if (s != null) {
            runCatching { s.isActive = false }
            runCatching { s.release() }
        }
    }

    private fun playbackStateCode(): Int = when (status) {
        PlayerStatus.PLAYING -> PlaybackStateCompat.STATE_PLAYING
        PlayerStatus.PAUSED -> PlaybackStateCompat.STATE_PAUSED
        PlayerStatus.RESOLVING, PlayerStatus.PREPARING -> PlaybackStateCompat.STATE_BUFFERING
        PlayerStatus.ERROR -> PlaybackStateCompat.STATE_ERROR
        PlayerStatus.IDLE -> PlaybackStateCompat.STATE_STOPPED
    }

    private fun updateSession(stateCode: Int) {
        val s = session ?: return
        val song = currentSong
        if (song != null) {
            val metadata = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, song.name)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, song.artistLine())
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, song.album)
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, song.id)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
                .build()
            s.setMetadata(metadata)
        }
        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
        val state = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(stateCode, positionMs, if (status == PlayerStatus.PLAYING) 1f else 0f)
            .build()
        s.setPlaybackState(state)
    }

    private fun updateNotification() {
        val song = currentSong
        if (song == null || !settings.mediaSessionEnabled) {
            if (song == null) cancelNotification()
            return
        }
        val s = session
        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(song.name)
            .setContentText("${song.artistLine()} · ${song.platform.label}")
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setOngoing(status == PlayerStatus.PLAYING)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "上一首", actionPendingIntent(ACTION_PREV, 1))
            .addAction(
                if (status == PlayerStatus.PLAYING) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (status == PlayerStatus.PLAYING) "暂停" else "播放",
                actionPendingIntent(ACTION_TOGGLE, 2),
            )
            .addAction(android.R.drawable.ic_media_next, "下一首", actionPendingIntent(ACTION_NEXT, 3))
            .addAction(android.R.drawable.ic_delete, "停止", actionPendingIntent(ACTION_STOP, 4))
        launchIntent()?.let { builder.setContentIntent(it) }
        if (s != null) {
            builder.setStyle(
                MediaNotificationCompat.MediaStyle()
                    .setMediaSession(s.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        }
        try {
            if (notificationManager.areNotificationsEnabled()) {
                notificationManager.notify(NOTIFICATION_ID, builder.build())
            }
        } catch (_: Throwable) {
        }
    }

    private fun cancelNotification() {
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
    }

    private fun launchIntent(): PendingIntent? {
        val intent = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            appContext,
            100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).setPackage(appContext.packageName)
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun registerActionReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_TOGGLE)
            addAction(ACTION_PREV)
            addAction(ACTION_NEXT)
            addAction(ACTION_STOP)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(actionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(actionReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun unregisterActionReceiver() {
        if (!receiverRegistered) return
        receiverRegistered = false
        runCatching { appContext.unregisterReceiver(actionReceiver) }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(CHANNEL_ID, "音乐播放", NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "jingplay_music_playback"
        private const val NOTIFICATION_ID = 0x4D555349
        private const val TICK_MS = 400L

        /** 单次 MediaPlayer 准备超时：超过视为该候选地址卡死，换下一个音源候选。 */
        private const val PREPARE_TIMEOUT_MS = 10_000L

        /** 整次点播（取链 + 探测 + 缓冲）总超时：超过必给错误提示，不会无限转圈。 */
        private const val TOTAL_TIMEOUT_MS = 30_000L
        private const val MAX_ATTEMPTS = 12
        private const val ACTION_TOGGLE = "com.github.tvbox.osc.mobile.ext.music.action.TOGGLE"
        private const val ACTION_PREV = "com.github.tvbox.osc.mobile.ext.music.action.PREV"
        private const val ACTION_NEXT = "com.github.tvbox.osc.mobile.ext.music.action.NEXT"
        private const val ACTION_STOP = "com.github.tvbox.osc.mobile.ext.music.action.STOP"
    }
}
