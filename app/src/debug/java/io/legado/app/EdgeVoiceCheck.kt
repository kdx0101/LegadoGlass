package io.legado.app

import android.app.Instrumentation
import android.os.Bundle
import android.media.MediaPlayer
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import android.net.Uri
import io.legado.app.model.EdgeSpeech
import io.legado.app.model.EdgeVoices
import kotlinx.coroutines.runBlocking
import java.io.File

/** Explicit device smoke test. Never loads reader text or changes the selected voice. */
class EdgeVoiceCheck : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { start() }

    override fun onStart() {
        val result = Bundle()
        val sample = File(targetContext.cacheDir, "edge-check.mp3")
        try {
            val pair = EdgeVoices("Yunxi","Xiaoxiao")
            val text = "窗外下起了雨。“欢迎使用墨舟。”"
            check(pair.parts(text).map { it.first } == listOf("Yunxi","Xiaoxiao"))
            check(pair.parts(text).joinToString("") { it.second } == text)
            for (voices in EdgeVoices.names.keys.map { EdgeVoices(it) } + pair) {
                check(EdgeVoices.parse(voices.key) == voices)
                val bytes = runBlocking { EdgeSpeech.render(voices,if (voices == pair) text else "欢迎使用墨舟。",10) }
                sample.writeBytes(bytes)
                val player = MediaPlayer()
                try {
                    player.setDataSource(sample.path)
                    player.prepare()
                    check(player.duration > 0)
                    if (voices == pair) {
                        lateinit var exo: ExoPlayer
                        runOnMainSync {
                            exo = ExoPlayer.Builder(targetContext).build()
                            exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(sample)))
                            exo.prepare()
                            exo.play()
                        }
                        try {
                            Thread.sleep(1250)
                            var position = 0L
                            runOnMainSync { position = exo.currentPosition }
                            check(position > 0)
                            Thread.sleep(player.duration.toLong())
                            var end = 0L
                            runOnMainSync { end = exo.currentPosition }
                            check(end > player.duration - 350)
                            result.putString("Media3","$position -> $end ms")
                        } finally { runOnMainSync { exo.release() } }
                    }
                    result.putString(voices.title,"${bytes.size} bytes, ${player.duration} ms")
                } finally { player.release() }
            }
            finish(-1,result)
        } catch (e: Throwable) {
            result.putString("failure",e.stackTraceToString().take(900))
            finish(0,result)
        } finally { sample.delete() }
    }
}
