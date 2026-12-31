@file:Suppress("DEPRECATION")

package io.legado.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.PowerManager
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.annotation.CallSuper
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import io.legado.app.R
import io.legado.app.base.BaseService
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.AppPattern
import io.legado.app.constant.EventBus
import io.legado.app.constant.IntentAction
import io.legado.app.constant.NotificationId
import io.legado.app.constant.PreferKey
import io.legado.app.constant.Status
import io.legado.app.help.MediaHelp
import io.legado.app.help.config.AppConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.glide.ImageLoader
import io.legado.app.lib.permission.Permissions
import io.legado.app.lib.permission.PermissionsCompat
import io.legado.app.model.ReadAloud
import io.legado.app.model.ReadBook
import io.legado.app.receiver.MediaButtonReceiver
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.read.page.entities.TextChapter
import io.legado.app.utils.LogUtils
import io.legado.app.utils.activityPendingIntent
import io.legado.app.utils.broadcastPendingIntent
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.observeEvent
import io.legado.app.utils.observeSharedPreferences
import io.legado.app.utils.postEvent
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Dispatchers.Main
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import splitties.init.appCtx
import splitties.systemservices.audioManager
import splitties.systemservices.notificationManager
import splitties.systemservices.powerManager
import splitties.systemservices.telephonyManager
import splitties.systemservices.wifiManager

/**
 * 朗读服务
 */
abstract class BaseReadAloudService : BaseService(),
    AudioManager.OnAudioFocusChangeListener {

    data class PlayerState(val title: String, val chapter: String, val playing: Boolean, val bookUrl: String)

    data class CueState(
        val bookUrl: String, val chapterIndex: Int, val start: Int, val end: Int,
        val text: String, val following: List<String>, val previous: Boolean, val next: Boolean
    )

    companion object {
        private val player = kotlinx.coroutines.flow.MutableStateFlow<PlayerState?>(null)
        val nowPlaying: kotlinx.coroutines.flow.StateFlow<PlayerState?> = player
        private val cue = kotlinx.coroutines.flow.MutableStateFlow<CueState?>(null)
        val currentCue: kotlinx.coroutines.flow.StateFlow<CueState?> = cue

        @Volatile private var activeService: BaseReadAloudService? = null

        // Called on the main thread before RSS takes the shared speech lease.
        // Explicit pause clears pending automatic resumes; no resume is issued on RSS exit.
        internal fun pauseForArticle() {
            activeService?.let { service ->
                service.needResumeOnAudioFocusGain = false
                service.needResumeOnCallStateIdle = false
                if (!pause || service.ownsSpeechPlayback()) service.pauseReadAloud()
                else {
                    service.wantsPlayback = false
                    service.abandonFocus()
                }
            }
        }

        private val chapterSleepTimer = ChapterSleepTimer()
        val chaptersLeft: Int get() = chapterSleepTimer.remaining

        fun chapterTimer(count: Int) {
            chapterSleepTimer.set(count)
        }

        @JvmStatic
        var isRun = false
            private set

        @JvmStatic
        var pause = true
            private set

        @JvmStatic
        var timeMinute: Int = 0
            private set

        fun matchesReadingPosition(): Boolean = activeService?.let {
            it.queueBookUrl == ReadBook.book?.bookUrl &&
                it.textChapter?.chapter?.index == ReadBook.durChapterIndex &&
                it.lastPublishedPosition == ReadBook.durChapterPos
        } == true

        fun isPlay(): Boolean {
            return isRun && !pause
        }

        private const val TAG = "BaseReadAloudService"

    }

    private val useWakeLock = appCtx.getPrefBoolean(PreferKey.readAloudWakeLock, false)
    private val wakeLock by lazy {
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "legado:ReadAloudService")
            .apply {
                this.setReferenceCounted(false)
            }
    }
    private val wifiLock by lazy {
        @Suppress("DEPRECATION")
        wifiManager?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "legado:ReadAloudService")
            ?.apply {
                setReferenceCounted(false)
            }
    }
    private val mFocusRequest: AudioFocusRequestCompat by lazy {
        MediaHelp.buildAudioFocusRequestCompat(this)
    }
    private val mediaSessionCompat: MediaSessionCompat by lazy {
        MediaSessionCompat(this, "readAloud")
    }
    private val phoneStateListener by lazy {
        ReadAloudPhoneStateListener()
    }
    internal var contentList = emptyList<String>()
    private var cues = emptyList<SpeechCue>()
    private var queueBookUrl: String? = null
    private var queueByPage = false
    private var wantsPlayback = false
    private var lastSave = 0L
    private var lastPublishedPosition = -1
    private var startJob: Job? = null
    private var overlay: ListeningOverlay? = null
    internal var nowSpeak: Int = 0
    internal var readAloudNumber: Int = 0
    internal var textChapter: TextChapter? = null
    internal var pageIndex = 0
    private var needResumeOnAudioFocusGain = false
    private var needResumeOnCallStateIdle = false
    private var registeredPhoneStateListener = false
    private var dsJob: Job? = null
    private var upNotificationJob: Coroutine<*>? = null
    private var cover: Bitmap =
        BitmapFactory.decodeResource(appCtx.resources, R.drawable.icon_read_book)
    var pageChanged = false
    private var toLast = false
    var paragraphStartPos = 0
    var readAloudByPage = false
        private set
    private var waitNewReadAloud = true
    @Volatile private var chapterTimerStopping = false
    private val pendingStartGeneration = java.util.concurrent.atomic.AtomicLong()

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY == intent.action) {
                pauseReadAloud()
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    override fun onCreate() {
        super.onCreate()
        activeService = this
        isRun = true
        pause = false
        observeLiveBus()
        overlay = ListeningOverlay(this, { prevP() }, { nextP() }, {
            if (pause) resumeReadAloud() else pauseReadAloud()
        }, { stopSelf() })
        overlay?.refresh()
        initMediaSession()
        initBroadcastReceiver()
        initPhoneStateListener()
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PLAYING)
        if (chaptersLeft > 0) {
            timeMinute = 0
            doDs()
        } else setTimer(AppConfig.ttsTimer)
        if (timeMinute > 0) {
            toastOnUi("朗读定时 ${AppConfig.ttsTimer} 分钟")
        }
        execute {
            ImageLoader
                .loadBitmap(this@BaseReadAloudService, ReadBook.book?.getDisplayCover())
                .submit()
                .get()
        }.onSuccess {
            if (it.width > 16 && it.height > 16) {
                cover = it
                upReadAloudNotification()
            }
        }
    }

    fun observeLiveBus() {
        observeEvent<Bundle>(EventBus.READ_ALOUD_PLAY) {
            val play = it.getBoolean("play")
            val pageIndex = it.getInt("pageIndex")
            val startPos = it.getInt("startPos")
            newReadAloud(play, pageIndex, startPos, it.getBoolean("followExisting"))
        }
        observeSharedPreferences { _, key ->
            when (key) {
                PreferKey.listeningOverlay -> overlay?.refresh()
                PreferKey.ignoreAudioFocus,
                PreferKey.pauseReadAloudWhilePhoneCalls -> {
                    initPhoneStateListener()
                }
            }
        }
    }

    override fun onDestroy() {
        overlay?.close()
        overlay = null
        startJob?.cancel()
        super.onDestroy()
        if (activeService === this) activeService = null
        wantsPlayback = false
        pendingStartGeneration.incrementAndGet()
        if (useWakeLock) {
            if (wakeLock.isHeld) wakeLock.release()
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        isRun = false
        player.value = null
        cue.value = null
        chapterTimer(0)
        pause = true
        abandonFocus()
        unregisterReceiver(broadcastReceiver)
        postEvent(EventBus.ALOUD_STATE, Status.STOP)
        notificationManager.cancel(NotificationId.ReadAloudService)
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_STOPPED)
        mediaSessionCompat.release()
        ReadBook.saveRead(true)
        ReadBook.uploadProgress()
        unregisterPhoneStateListener(phoneStateListener)
        upNotificationJob?.invokeOnCompletion {
            notificationManager.cancel(NotificationId.ReadAloudService)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            IntentAction.play -> newReadAloud(
                intent.getBooleanExtra("play", true),
                intent.getIntExtra("pageIndex", ReadBook.durPageIndex),
                intent.getIntExtra("startPos", 0),
                intent.getBooleanExtra("followExisting", false)
            )

            IntentAction.pause -> pauseReadAloud()
            IntentAction.resume -> resumeReadAloud()
            IntentAction.upTtsSpeechRate -> upSpeechRate(true)
            IntentAction.prevParagraph -> prevP()
            IntentAction.nextParagraph -> nextP()
            IntentAction.prev -> prevChapter()
            IntentAction.next -> nextChapter()
            IntentAction.addTimer -> addTimer()
            IntentAction.setTimer -> setTimer(intent.getIntExtra("minute", 0))
            IntentAction.stop -> stopSelf()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun newReadAloud(play: Boolean, pageIndex: Int, startPos: Int, followExisting: Boolean = false) {
        // Serialize start/skip commands with their engine callbacks on the main
        // thread; never let an old chapter's layout replace a newly selected queue.
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            lifecycleScope.launch { newReadAloud(play, pageIndex, startPos, followExisting) }
            return
        }
        wantsPlayback = play
        val chapter = ReadBook.curTextChapter ?: return
        val url = ReadBook.book?.bookUrl ?: return
        if (!chapter.isCompleted || chapter.pageSize == 0) return
        val byPage = getPrefBoolean(PreferKey.readAloudByPage)
        val sameChapter = queueBookUrl == url && textChapter?.chapter?.index == chapter.chapter.index
        val sameLayout = textChapter === chapter
        val unchangedPosition = ReadBook.durChapterPos == lastPublishedPosition
        // Re-entering the reader or refreshing its visible page must not reset
        // the active sentence. Relayout with identical text retains the queue too.
        if (followExisting && unchangedPosition && !waitNewReadAloud && sameChapter && queueByPage == byPage &&
            (sameLayout || !byPage && textChapter?.getContent() == chapter.getContent())) {
            textChapter = chapter
            // Keep a paused seek's rebuild flag; the HTTP engine has discarded
            // its old media queue and must reconstruct it on resume.
            if (play && pause) resumeReadAloud()
            if (!play && !pause) pauseReadAloud()
            upTtsProgress(lastPublishedPosition)
            return
        }
        val generation = pendingStartGeneration.incrementAndGet()
        val target = if (followExisting && sameChapter && unchangedPosition && !waitNewReadAloud)
            lastPublishedPosition else if (followExisting) ReadBook.durChapterPos
            else chapter.getReadLength(pageIndex) + startPos
        val fromLast = toLast
        toLast = false
        waitNewReadAloud = true
        cue.value = null
        overlay?.update()
        // A new explicit target invalidates all previously queued playback.
        playStop()
        startJob?.cancel()
        startJob = lifecycleScope.launch {
            val nextCues = kotlinx.coroutines.withContext(IO) { SpeechCues.chapter(chapter, byPage) }
            if (generation != pendingStartGeneration.get() ||
                ReadBook.curTextChapter !== chapter || ReadBook.book?.bookUrl != url) return@launch
            textChapter = chapter
            queueBookUrl = url
            queueByPage = byPage
            readAloudByPage = byPage
            cues = nextCues
            contentList = nextCues.map { it.text }
            if (cues.isEmpty()) {
                waitNewReadAloud = false
                stopSelf()
                return@launch
            }
            val index = if (fromLast) cues.lastIndex else SpeechCues.at(cues, target)
            setCue(index, if (fromLast) 0 else (target - cues[index].start).coerceAtLeast(0))
            waitNewReadAloud = false
            pageChanged = !wantsPlayback
            upTtsProgress(readAloudNumber)
            if (wantsPlayback) play()
        }
    }

    /** Move to an exact sentence and, for an explicitly selected suffix, its character. */
    protected fun setCue(index: Int, offset: Int = 0) {
        val item = cues.getOrNull(index) ?: return
        nowSpeak = index
        paragraphStartPos = offset.coerceIn(0, item.text.lastIndex.coerceAtLeast(0))
        readAloudNumber = item.start + paragraphStartPos
    }

    protected fun skipToNextCue(completed: Boolean) {
        if (nowSpeak < cues.lastIndex) setCue(nowSpeak + 1)
        else if (completed) completeChapter() else nextChapter()
    }

    @SuppressLint("WakelockTimeout")
    open fun play() {
        if (useWakeLock) {
            wakeLock.acquire()
            wifiLock?.acquire()
        }
        isRun = true
        wantsPlayback = true
        pause = false
        needResumeOnAudioFocusGain = false
        needResumeOnCallStateIdle = false
        upReadAloudNotification()
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PLAYING)
        postEvent(EventBus.ALOUD_STATE, Status.PLAY)
        upTtsProgress(readAloudNumber)
    }

    abstract fun playStop()

    @CallSuper
    open fun pauseReadAloud(abandonFocus: Boolean = true) {
        wantsPlayback = false
        if (useWakeLock) {
            if (wakeLock.isHeld) wakeLock.release()
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        pause = true
        textChapter?.getPage(pageIndex)?.removePageAloudSpan()
        ReadBook.callBack?.upContent(resetPageOffset = false)
        if (abandonFocus) {
            needResumeOnAudioFocusGain = false
            abandonFocus()
        }
        upReadAloudNotification()
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PAUSED)
        postEvent(EventBus.ALOUD_STATE, Status.PAUSE)
        ReadBook.saveRead(true)
        ReadBook.uploadProgress()
        doDs()
    }

    @SuppressLint("WakelockTimeout")
    @CallSuper
    open fun resumeReadAloud() {
        resumeReadAloudInternal()
    }

    private fun resumeReadAloudInternal() {
        wantsPlayback = true
        pause = false
        needResumeOnAudioFocusGain = false
        needResumeOnCallStateIdle = false
        upReadAloudNotification()
        upMediaSessionPlaybackState(PlaybackStateCompat.STATE_PLAYING)
        postEvent(EventBus.ALOUD_STATE, Status.PLAY)
    }

    /** Resume requested before the new chapter queue finishes loading. */
    protected fun deferResumeWhileLoading(): Boolean {
        wantsPlayback = true
        return waitNewReadAloud
    }

    protected fun queueReady(): Boolean = !waitNewReadAloud
    protected fun shouldPlay(): Boolean = wantsPlayback && queueReady()

    abstract fun upSpeechRate(reset: Boolean = false)

    fun upTtsProgress(progress: Int) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            lifecycleScope.launch { upTtsProgress(progress) }
            return
        }
        val chapter = textChapter ?: return
        val item = cues.getOrNull(nowSpeak) ?: return
        val url = queueBookUrl ?: return
        if (ReadBook.curTextChapter !== chapter || ReadBook.book?.bookUrl != url ||
            ReadBook.durChapterIndex != chapter.chapter.index || chapter.pageSize == 0) return
        val position = progress.coerceIn(item.start, (item.end - 1).coerceAtLeast(item.start))
        val oldPage = ReadBook.durPageIndex
        pageIndex = chapter.getPageIndexByCharIndex(position).coerceIn(0, chapter.lastIndex)
        if (oldPage != pageIndex) chapter.getPage(oldPage)?.removePageAloudSpan()
        ReadBook.durChapterPos = position
        lastPublishedPosition = position
        if (!pause && wantsPlayback) chapter.getPage(pageIndex)?.upPageAloudSpan(position - chapter.getReadLength(pageIndex))
        cue.value = CueState(url, chapter.chapter.index, item.start, item.end, item.text,
            cues.subList(nowSpeak + 1, minOf(nowSpeak + 3, cues.size)).map { it.text },
            nowSpeak > 0 || chapter.chapter.index > 0,
            nowSpeak < cues.lastIndex || chapter.chapter.index + 1 < ReadBook.simulatedChapterSize)
        ReadBook.callBack?.upContent(resetPageOffset = oldPage != pageIndex)
        val now = android.os.SystemClock.elapsedRealtime()
        if (oldPage != pageIndex || now - lastSave >= 5000) {
            lastSave = now
            ReadBook.saveRead(true)
        }
        overlay?.update()
    }

    private fun prevP() {
        if (waitNewReadAloud || nowSpeak !in cues.indices) return
        val previous = (nowSpeak - 1 downTo 0).firstOrNull {
            !cues[it].text.matches(AppPattern.notReadAloudRegex)
        }
        if (previous != null) seekCue(previous)
        else if (ReadBook.durChapterIndex > 0) {
            playStop()
            toLast = true
            waitNewReadAloud = true
            ReadBook.moveToPrevChapter(true)
        }
    }

    private fun nextP() {
        if (waitNewReadAloud || nowSpeak !in cues.indices) return
        val next = (nowSpeak + 1..cues.lastIndex).firstOrNull {
            !cues[it].text.matches(AppPattern.notReadAloudRegex)
        }
        if (next != null) seekCue(next)
        else if (ReadBook.durChapterIndex + 1 < ReadBook.simulatedChapterSize) {
            if (!pause) nextChapter() else {
                playStop()
                waitNewReadAloud = true
                ReadBook.moveToNextChapter(true)
            }
        }
    }

    private fun seekCue(index: Int) {
        playStop()
        setCue(index)
        upTtsProgress(readAloudNumber)
        // Seeking while paused preserves pause, just as a media seek should.
        if (!pause) play() else pageChanged = true
    }

    private fun setTimer(minute: Int) {
        chapterTimer(if (minute < 0) -minute else 0)
        timeMinute = minute.coerceAtLeast(0)
        doDs()
    }

    private fun addTimer() {
        chapterTimer(0)
        if (timeMinute == 180) {
            timeMinute = 0
        } else {
            timeMinute += 10
            if (timeMinute > 180) timeMinute = 180
        }
        doDs()
    }

    /**
     * 定时
     */
    @Synchronized
    private fun doDs() {
        postEvent(EventBus.READ_ALOUD_DS, timeMinute)
        upReadAloudNotification()
        dsJob?.cancel()
        dsJob = lifecycleScope.launch {
            while (isActive) {
                delay(60000)
                if (!pause) {
                    if (timeMinute > 0 && --timeMinute == 0) {
                        ReadAloud.stop(this@BaseReadAloudService)
                        postEvent(EventBus.READ_ALOUD_DS, timeMinute)
                        break
                    }
                }
                postEvent(EventBus.READ_ALOUD_DS, timeMinute)
                upReadAloudNotification()
            }
        }
    }

    /**
     * 请求音频焦点
     * @return 音频焦点
     */
    fun requestFocus(): Boolean {
        // The in-process gate is independent of Android's (optional) audio focus handling.
        if (!SpeechPlayback.gate.tryAcquire(this)) {
            needResumeOnAudioFocusGain = false
            needResumeOnCallStateIdle = false
            pauseReadAloud()
            toastOnUi("请先暂停 RSS 文章朗读")
            return false
        }
        if (AppConfig.ignoreAudioFocus) {
            return true
        }
        val requestFocus = MediaHelp.requestFocus(mFocusRequest)
        if (!requestFocus) {
            pauseReadAloud(false)
            toastOnUi("未获取到音频焦点")
        }
        return requestFocus
    }

    /**
     * 放弃音频焦点
     */
    // Release only after the concrete engine has stopped or paused, including pending TTS.
    protected fun releaseSpeechPlayback() = SpeechPlayback.gate.release(this)
    protected fun ownsSpeechPlayback() = SpeechPlayback.gate.isOwner(this)

    private fun abandonFocus() {
        AudioManagerCompat.abandonAudioFocusRequest(audioManager, mFocusRequest)
    }

    /**
     * 更新媒体状态
     */
    private fun upMediaSessionPlaybackState(state: Int) {
        mediaSessionCompat.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(MediaHelp.MEDIA_SESSION_ACTIONS)
                .setState(state, nowSpeak.toLong(), 1f)
                // 为系统媒体控件添加定时按钮
                .addCustomAction(
                    PlaybackStateCompat.CustomAction.Builder(
                        "ACTION_ADD_TIMER",
                        getString(R.string.set_timer),
                        R.drawable.ic_time_add_24dp
                    ).build()
                )
                .build()
        )
    }

    /**
     * 初始化MediaSession, 注册多媒体按钮
     */
    @SuppressLint("UnspecifiedImmutableFlag")
    private fun initMediaSession() {
        if (getPrefBoolean("systemMediaControlCompatibilityChange")) {
            mediaSessionCompat.setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    resumeReadAloud()
                }

                override fun onPause() {
                    pauseReadAloud()
                }

                override fun onSkipToNext() {
                    if (getPrefBoolean("mediaButtonPerNext", false)) {
                        nextChapter()
                    } else {
                        nextP()
                    }
                }

                override fun onSkipToPrevious() {
                    if (getPrefBoolean("mediaButtonPerNext", false)) {
                        prevChapter()
                    } else {
                        prevP()
                    }
                }

                override fun onStop() {
                    stopSelf()
                }

                override fun onCustomAction(action: String, extras: Bundle?) {
                    if (action == "ACTION_ADD_TIMER") addTimer()
                }

                override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
                    return MediaButtonReceiver.handleIntent(
                        this@BaseReadAloudService, mediaButtonEvent
                    )
                }
            })
        } else {
            mediaSessionCompat.setCallback(object : MediaSessionCompat.Callback() {
                override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
                    return MediaButtonReceiver.handleIntent(
                        this@BaseReadAloudService, mediaButtonEvent
                    )
                }
            })
        }
        mediaSessionCompat.setMediaButtonReceiver(
            broadcastPendingIntent<MediaButtonReceiver>(Intent.ACTION_MEDIA_BUTTON)
        )
        mediaSessionCompat.isActive = true
    }

    /**
     * 注册多媒体按钮监听
     */
    private fun initBroadcastReceiver() {
        val intentFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        registerReceiver(broadcastReceiver, intentFilter)
    }

    /**
     * 音频焦点变化
     */
    override fun onAudioFocusChange(focusChange: Int) {
        if (AppConfig.ignoreAudioFocus) {
            AppLog.put("忽略音频焦点处理(TTS)")
            return
        }
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (needResumeOnAudioFocusGain) {
                    AppLog.put("音频焦点获得,继续朗读")
                    resumeReadAloud()
                } else {
                    AppLog.put("音频焦点获得")
                }
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                AppLog.put("音频焦点丢失,暂停朗读")
                pauseReadAloud()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                AppLog.put("音频焦点暂时丢失并会很快再次获得,暂停朗读")
                if (!pause) {
                    needResumeOnAudioFocusGain = true
                    pauseReadAloud(false)
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // 短暂丢失焦点，这种情况是被其他应用申请了短暂的焦点希望其他声音能压低音量（或者关闭声音）凸显这个声音（比如短信提示音），
                AppLog.put("音频焦点短暂丢失,不做处理")
            }
        }
    }

    private fun upReadAloudNotification() {
        if (isRun) player.value = ReadBook.book?.let {
            PlayerState(it.name, ReadBook.curTextChapter?.title.orEmpty(), !pause, it.bookUrl)
        }
        overlay?.update()
        upNotificationJob = execute {
            try {
                val notification = createNotification()
                notificationManager.notify(NotificationId.ReadAloudService, notification.build())
            } catch (e: Exception) {
                AppLog.put("创建朗读通知出错,${e.localizedMessage}", e, true)
            }
        }
    }

    private fun choiceMediaStyle(): androidx.media.app.NotificationCompat.MediaStyle {
        val mediaStyle = androidx.media.app.NotificationCompat.MediaStyle()
            .setShowActionsInCompactView(1, 2, 4)
        if (getPrefBoolean("systemMediaControlCompatibilityChange")) {
            //fix #4090 android 14 can not show play control in lock screen
            mediaStyle.setMediaSession(mediaSessionCompat.sessionToken)
        }
        return mediaStyle
    }

    private fun createNotification(): NotificationCompat.Builder {
        var nTitle: String = when {
            pause -> getString(R.string.read_aloud_pause)
            chaptersLeft > 0 -> "剩余 $chaptersLeft 章"
            timeMinute > 0 -> getString(
                R.string.read_aloud_timer,
                timeMinute
            )

            else -> getString(R.string.read_aloud_t)
        }
        nTitle += ": ${ReadBook.book?.name}"
        var nSubtitle = ReadBook.curTextChapter?.title
        if (nSubtitle.isNullOrBlank())
            nSubtitle = getString(R.string.read_aloud_s)
        val builder = NotificationCompat
            .Builder(this, AppConst.channelIdReadAloud)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setSmallIcon(R.drawable.ic_volume_up)
            .setSubText(getString(R.string.read_aloud))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(nTitle)
            .setContentText(nSubtitle)
            .setContentIntent(
                activityPendingIntent<ReadBookActivity>("activity")
            )
            .setVibrate(null)
            .setSound(null)
            .setLights(0, 0, 0)
        builder.setLargeIcon(cover)
        // 按钮定义：上一章、播放、停止、下一章、定时
        builder.addAction(
            R.drawable.ic_skip_previous,
            getString(R.string.previous_chapter),
            aloudServicePendingIntent(IntentAction.prev)
        )
        if (pause) {
            builder.addAction(
                R.drawable.ic_play_24dp,
                getString(R.string.resume),
                aloudServicePendingIntent(IntentAction.resume)
            )
        } else {
            builder.addAction(
                R.drawable.ic_pause_24dp,
                getString(R.string.pause),
                aloudServicePendingIntent(IntentAction.pause)
            )
        }
        builder.addAction(
            R.drawable.ic_stop_black_24dp,
            getString(R.string.stop),
            aloudServicePendingIntent(IntentAction.stop)
        )
        builder.addAction(
            R.drawable.ic_skip_next,
            getString(R.string.next_chapter),
            aloudServicePendingIntent(IntentAction.next)
        )
        builder.addAction(
            R.drawable.ic_time_add_24dp,
            getString(R.string.set_timer),
            aloudServicePendingIntent(IntentAction.addTimer)
        )
        builder.setStyle(choiceMediaStyle())
        return builder
    }

    /**
     * 更新通知
     */
    override fun startForegroundNotification() {
        execute {
            try {
                val notification = createNotification()
                startForeground(NotificationId.ReadAloudService, notification.build())
            } catch (e: Exception) {
                AppLog.put("创建朗读通知出错,${e.localizedMessage}", e, true)
                //创建通知出错不结束服务就会崩溃,服务必须绑定通知
                stopSelf()
            }
        }
    }

    abstract fun aloudServicePendingIntent(actionStr: String): PendingIntent?

    open fun prevChapter() {
        if (chapterTimerStopping || ReadBook.durChapterIndex <= 0) return
        playStop()
        waitNewReadAloud = true
        toLast = false
        resumeReadAloudInternal()
        ReadBook.moveToPrevChapter(true, toLast = false)
    }

    // Notification/headset/paragraph skips are not completed chapters.
    open fun nextChapter() {
        if (chapterTimerStopping) return
        playStop()
        advanceChapter(completed = false)
    }

    protected fun completeChapter() {
        if (pause || !ownsSpeechPlayback() || !queueReady()) return
        advanceChapter(completed = true)
    }

    @Synchronized
    private fun advanceChapter(completed: Boolean) {
        if (chapterTimerStopping) return
        waitNewReadAloud = true
        ReadBook.upReadTime()
        if (chapterSleepTimer.advance(completed)) {
            chapterTimerStopping = true
            stopSelf()
            return
        }
        AppLog.putDebug("${ReadBook.curTextChapter?.chapter?.title} 朗读结束跳转下一章并朗读")
        resumeReadAloudInternal()
        if (!ReadBook.moveToNextChapter(true)) {
            stopSelf()
        }
    }

    private fun initPhoneStateListener() {
        val needRegister = AppConfig.ignoreAudioFocus && AppConfig.pauseReadAloudWhilePhoneCalls
        if (needRegister && registeredPhoneStateListener) {
            return
        }
        if (needRegister) {
            registerPhoneStateListener(phoneStateListener)
        } else {
            unregisterPhoneStateListener(phoneStateListener)
        }
    }

    private fun unregisterPhoneStateListener(l: PhoneStateListener) {
        if (registeredPhoneStateListener) {
            withReadPhoneStatePermission {
                telephonyManager.listen(l, PhoneStateListener.LISTEN_NONE)
                registeredPhoneStateListener = false
            }
        }
    }

    private fun registerPhoneStateListener(l: PhoneStateListener) {
        withReadPhoneStatePermission {
            telephonyManager.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
            registeredPhoneStateListener = true
        }
    }

    private fun withReadPhoneStatePermission(block: () -> Unit) {
        try {
            block.invoke()
        } catch (_: SecurityException) {
            PermissionsCompat.Builder()
                .addPermissions(Permissions.READ_PHONE_STATE)
                .rationale(R.string.read_aloud_read_phone_state_permission_rationale)
                .onGranted {
                    try {
                        block.invoke()
                    } catch (_: SecurityException) {
                        LogUtils.d(TAG, "Grant read phone state permission fail.")
                    }
                }
                .request()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    inner class ReadAloudPhoneStateListener : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            super.onCallStateChanged(state, phoneNumber)
            when (state) {
                TelephonyManager.CALL_STATE_IDLE -> {
                    if (needResumeOnCallStateIdle) {
                        AppLog.put("来电结束,继续朗读")
                        resumeReadAloud()
                    } else {
                        AppLog.put("来电结束")
                    }
                }

                TelephonyManager.CALL_STATE_RINGING -> {
                    if (!pause) {
                        AppLog.put("来电响铃,暂停朗读")
                        needResumeOnCallStateIdle = true
                        pauseReadAloud()
                    } else {
                        AppLog.put("来电响铃")
                    }
                }

                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    AppLog.put("来电接听,不做处理")
                }
            }
        }
    }

}
