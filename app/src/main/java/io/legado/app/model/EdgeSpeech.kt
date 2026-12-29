package io.legado.app.model

import android.os.Build
import android.os.Process
import androidx.annotation.Keep
import io.legado.app.data.entities.HttpTTS
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import splitties.init.appCtx
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

internal data class EdgeVoices(val narrator: String = "Yunxi", val dialogue: String? = null) {
    val key get() = "edge-tts:$narrator:${dialogue.orEmpty()}"
    val title get() = listOfNotNull(narrator, dialogue).joinToString(" · ") { names.getValue(it) }
    fun engine() = HttpTTS(id = -83L, name = title, url = key)

    companion object {
        val names = linkedMapOf("Xiaoxiao" to "晓晓", "Xiaoyi" to "晓伊", "Yunxi" to "云希",
            "Yunjian" to "云健", "Yunyang" to "云扬", "Yunxia" to "云夏")
        fun parse(key: String?): EdgeVoices? {
            if (key?.startsWith("edge-tts:") != true) return null
            val fields = key.split(':')
            if (fields.size != 3 || fields[1] !in names || fields[2].isNotEmpty() && fields[2] !in names) return null
            return EdgeVoices(fields[1], fields[2].ifEmpty { null })
        }
    }

    fun parts(text: String, initial: String = ""): List<Pair<String,String>> = buildList {
        fun segment(voice: String, start: Int, end: Int) {
            var i = start
            while (i < end) {
                var j = (i + 800).coerceAtMost(end)
                if (j < end && text[j-1].isHighSurrogate()) j--
                add(voice to text.substring(i,j))
                i = j
            }
        }
        var pos = 0
        if (dialogue != null && dialogue != narrator) {
            val end = DialogueContext.scan(text, initial) { boundary, speaking ->
                segment(if (speaking) dialogue else narrator, pos, boundary)
                pos = boundary
            }
            if (end.isNotEmpty()) {
                segment(dialogue, pos, text.length)
                pos = text.length
            }
        }
        segment(narrator,pos,text.length)
    }
}

@Keep
internal object EdgeSpeech {
    val supported get() = Build.VERSION.SDK_INT >= 24 && Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" && Process.is64Bit()
    private val worker = Executors.newSingleThreadExecutor { Thread(it,"InkVoice") }.asCoroutineDispatcher()
    private external fun synthesize(root: String, request: ByteArray): ByteArray?

    // Only load files extracted from the signed APK, never a book source or remote script.
    private val root by lazy {
        check(supported)
        val dir = File(appCtx.codeCacheDir,"edge-743-slim1")
        if (!dir.resolve("ready").isFile) {
            val stage = File(appCtx.codeCacheDir,"edge-743-stage")
            stage.deleteRecursively()
            ZipInputStream(appCtx.assets.open("edge-arm64.zip").buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val dest = stage.resolve(entry.name)
                    check(dest.canonicalPath.startsWith(stage.canonicalPath + File.separator))
                    dest.parentFile?.mkdirs()
                    dest.outputStream().use { zip.copyTo(it) }
                    check(dest.setReadOnly())
                }
            }
            stage.resolve("ready").createNewFile()
            check(stage.renameTo(dir))
        }
        for (lib in listOf("crypto_python","ssl_python","python3.14","inkvoice")) {
            System.load(dir.resolve("lib/lib$lib.so").absolutePath)
        }
        dir.absolutePath
    }

    private val slots = Semaphore(3)
    private val tickets = java.util.concurrent.atomic.AtomicLong()

    private suspend fun request(voice: String, text: String, speed: Int) = slots.withPermit {
        val id = tickets.incrementAndGet()
        suspend fun invoke(action: String) = withContext(worker) {
            val command = JSONArray().put(action).put(id)
            if (action == "start") command.put(text).put(voice).put((speed.coerceIn(5,30)-10)*10)
            try {
                synthesize(root,command.toString().toByteArray())
            } catch (e: LinkageError) { throw IOException("语音组件加载失败",e) }
        }
        var done = false
        try {
            var bytes = invoke("start")
            while (bytes?.size == 1 && bytes[0] == 43.toByte()) {
                delay(80)
                bytes = invoke("poll")
            }
            done = true
            bytes
        } finally {
            if (!done) withContext(NonCancellable) { invoke("cancel") }
        }
    }

    private suspend fun segment(voice: String, part: String, speed: Int): ByteArray {
        for (attempt in 0..1) {
            val bytes = try {
                request(voice, part, speed)
            } catch (e: IOException) {
                if (attempt == 1) throw e
                delay(600)
                continue
            }
            if (bytes != null && bytes.size > 128 && bytes[0] != 33.toByte()) return bytes
            val reason = bytes?.takeIf { it.size < 100 }?.decodeToString() ?: "NoAudio"
            if (attempt == 1 || reason.contains("Handshake")) throw IOException("Edge TTS $reason")
            delay(600)
        }
        throw IOException("没有可朗读文字")
    }

    suspend fun render(voices: EdgeVoices, text: String, speed: Int, initial: String = ""): ByteArray = coroutineScope {
        val output = ByteArrayOutputStream()
        voices.parts(text, initial).filter { it.second.any(Char::isLetterOrDigit) }.chunked(3).forEach { group ->
            val clips = group.map { (voice, part) -> async { segment(voice,part,speed) } }
            for (clip in clips) output.write(clip.await())
        }
        if (output.size() == 0) throw IOException("没有可朗读文字")
        output.toByteArray()
    }
}
