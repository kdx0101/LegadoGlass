package io.legado.app.service

import android.app.PendingIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.legado.app.R
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.AppPattern
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.MediaHelp
import io.legado.app.help.config.AppConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.lib.dialogs.SelectItem
import io.legado.app.model.ReadAloud
import io.legado.app.model.ReadBook
import io.legado.app.utils.GSON
import io.legado.app.utils.LogUtils
import io.legado.app.utils.fromJsonObject
import io.legado.app.utils.servicePendingIntent
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * 本地朗读
 */
class TTSReadAloudService : BaseReadAloudService(), TextToSpeech.OnInitListener {

    private var textToSpeech: TextToSpeech? = null
    private var ttsInitFinish = false
    private val ttsUtteranceListener = TTSUtteranceListener()
    private var speakJob: Coroutine<*>? = null
    private val speakGeneration = java.util.concurrent.atomic.AtomicLong()
    private val speechQueueLock = Any()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastRangeStart = 0
    private fun makeUtteranceId(generation: Long, index: Int) = "${AppConst.APP_TAG}$generation:$index"
    private fun currentUtterance(id: String?) =
        if (!pause && queueReady() && ownsSpeechPlayback()) queuedUtteranceIndex(
            id, "${AppConst.APP_TAG}${speakGeneration.get()}:", nowSpeak, contentList.size
        ) else null

    // The first paragraph can be queued starting from a suffix which contains only
    // punctuation. Align to the actual queued utterance, not just the whole paragraph.
    private fun alignUtterance(id: String?): Boolean {
        val index = currentUtterance(id) ?: return false
        if (nowSpeak != index) setCue(index)
        return true
    }
    private val TAG = "TTSReadAloudService"

    override fun onCreate() {
        super.onCreate()
        kotlin.runCatching {
            initTts()
        }.onFailure {
            AppLog.put("${getString(R.string.tts_init_failed)}\n$it", it, true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { playStop(); clearTTS() } finally { releaseSpeechPlayback() }
    }

    @Synchronized
    private fun initTts() {
        ttsInitFinish = false
        val engine = GSON.fromJsonObject<SelectItem<String>>(ReadAloud.ttsEngine).getOrNull()?.value
        LogUtils.d(TAG, "initTts engine:$engine")
        textToSpeech = if (engine.isNullOrBlank()) {
            TextToSpeech(this, this)
        } else {
            TextToSpeech(this, this, engine)
        }
        upSpeechRate()
    }

    @Synchronized
    fun clearTTS() {
        textToSpeech?.runCatching {
            stop()
            shutdown()
        }
        textToSpeech = null
        ttsInitFinish = false
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            textToSpeech?.let {
                it.setOnUtteranceProgressListener(ttsUtteranceListener)
                ttsInitFinish = true
                if (shouldPlay()) play()
            }
        } else {
            pauseReadAloud()
            toastOnUi(R.string.tts_init_failed)
        }
    }

    @Synchronized
    override fun play() {
        if (!ttsInitFinish || !queueReady()) return
        if (!requestFocus()) return
        if (contentList.isEmpty()) {
            AppLog.putDebug("朗读列表为空")
            ReadBook.readAloud()
            return
        }
        super.play()
        MediaHelp.playSilentSound(this@TTSReadAloudService)
        val generation = speakGeneration.incrementAndGet()
        val first = nowSpeak
        val offset = paragraphStartPos
        lastRangeStart = offset
        speakJob?.cancel()
        speakJob = execute {
            LogUtils.d(TAG, "朗读列表大小 ${contentList.size}")
            LogUtils.d(TAG, "朗读页数 ${textChapter?.pageSize}")
            val tts = textToSpeech ?: throw NoStackTraceException("tts is null")
            val contentList = contentList
            var isAddedText = false
            for (i in first until contentList.size) {
                ensureActive()
                var text = contentList[i]
                if (offset > 0 && i == first) {
                    text = text.drop(offset)
                }
                if (text.matches(AppPattern.notReadAloudRegex)) {
                    continue
                }
                if (!isAddedText) {
                    val result = tts.runCatching {
                        synchronized(speechQueueLock) {
                            if (generation != speakGeneration.get() || pause || !ownsSpeechPlayback()) return@execute
                            speak(text, TextToSpeech.QUEUE_FLUSH, null, makeUtteranceId(generation, i))
                        }
                    }.getOrElse {
                        AppLog.put("tts出错\n${it.localizedMessage}", it, true)
                        TextToSpeech.ERROR
                    }
                    if (result == TextToSpeech.ERROR) {
                        AppLog.put("tts出错 尝试重新初始化")
                        clearTTS()
                        initTts()
                        return@execute
                    }
                } else {
                    val result = tts.runCatching {
                        synchronized(speechQueueLock) {
                            if (generation != speakGeneration.get() || pause || !ownsSpeechPlayback()) return@execute
                            speak(text, TextToSpeech.QUEUE_ADD, null, makeUtteranceId(generation, i))
                        }
                    }.getOrElse {
                        AppLog.put("tts出错\n${it.localizedMessage}", it, true)
                        TextToSpeech.ERROR
                    }
                    if (result == TextToSpeech.ERROR) {
                        AppLog.put("tts朗读出错:$text")
                    }
                }
                isAddedText = true
            }
            LogUtils.d(TAG, "朗读内容添加完成")
            if (!isAddedText) {
                // No audible text was completed: advance without consuming the timer.
                delay(1000)
                ensureActive()
                if (generation == speakGeneration.get() && !pause) nextChapter()
            }
        }.onError {
            AppLog.put("tts朗读出错\n${it.localizedMessage}", it, true)
        }
    }

    override fun playStop() {
        synchronized(speechQueueLock) {
            speakGeneration.incrementAndGet()
            speakJob?.cancel()
            textToSpeech?.runCatching { stop() }
        }
    }

    /**
     * 更新朗读速度
     */
    override fun upSpeechRate(reset: Boolean) {
        if (AppConfig.ttsFlowSys) {
            if (reset) {
                clearTTS()
                initTts()
            }
        } else {
            val speechRate = (AppConfig.ttsSpeechRate + 5) / 10f
            textToSpeech?.setSpeechRate(speechRate)
        }
    }

    /**
     * 暂停朗读
     */
    override fun pauseReadAloud(abandonFocus: Boolean) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            mainHandler.post { pauseReadAloud(abandonFocus) }
            return
        }
        if (!pause && queueReady() && nowSpeak in contentList.indices) {
            // TTS onRangeStart is optional; on engines without it resume from
            // this sentence rather than replaying the page/paragraph.
            setCue(nowSpeak, lastRangeStart)
            upTtsProgress(readAloudNumber)
        }
        super.pauseReadAloud(abandonFocus)
        try { playStop() } finally { releaseSpeechPlayback() }
    }

    /**
     * 恢复朗读
     */
    override fun resumeReadAloud() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            mainHandler.post { resumeReadAloud() }
            return
        }
        if (deferResumeWhileLoading() || !requestFocus()) return
        super.resumeReadAloud()
        play()
    }

    /**
     * 朗读监听
     */
    private inner class TTSUtteranceListener : UtteranceProgressListener() {

        private val TAG = "TTSUtteranceListener"

        override fun onStart(s: String) {
            mainHandler.post {
                if (!alignUtterance(s)) return@post
                lastRangeStart = paragraphStartPos
                upTtsProgress(readAloudNumber)
            }
        }

        override fun onDone(s: String) {
            mainHandler.post {
                if (!alignUtterance(s)) return@post
                nextParagraph(completed = true)
            }
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            mainHandler.post {
                if (currentUtterance(utteranceId) != nowSpeak) return@post
                lastRangeStart = (paragraphStartPos + start).coerceIn(0,
                    contentList[nowSpeak].lastIndex.coerceAtLeast(0))
                val absolute = readAloudNumber + start
                val chapter = textChapter ?: return@post
                if (chapter.getPageIndexByCharIndex(absolute) != pageIndex) upTtsProgress(absolute)
            }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            mainHandler.post {
                if (!alignUtterance(utteranceId)) return@post
                LogUtils.d(TAG, "onError nowSpeak:$nowSpeak utteranceId:$utteranceId errorCode:$errorCode")
                nextParagraph(completed = false)
            }
        }

        private fun nextParagraph(completed: Boolean) {
            val next = (nowSpeak + 1 until contentList.size).firstOrNull {
                !contentList[it].matches(AppPattern.notReadAloudRegex)
            }
            if (next == null) {
                if (completed) completeChapter() else nextChapter()
            } else {
                setCue(next)
                lastRangeStart = 0
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(s: String) {
            onError(s, TextToSpeech.ERROR)
        }

    }

    override fun aloudServicePendingIntent(actionStr: String): PendingIntent? {
        return servicePendingIntent<TTSReadAloudService>(actionStr)
    }

}