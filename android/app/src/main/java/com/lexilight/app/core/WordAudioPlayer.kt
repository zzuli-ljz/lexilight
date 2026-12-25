package com.lexilight.app.core

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * 单词发音：优先播放真实人声 MP3（有道 dictvoice），失败或离线时回退系统 TTS。
 * 每次切词都会自动朗读，且旧音频会立即中断，避免串音。
 */
class WordAudioPlayer(context: Context, private val onSpeakingChange: (Boolean) -> Unit = {}) {
    private val tts = TtsHelper(context, onSpeakingChange)
    private var player: MediaPlayer? = null
    private var seq = 0

    fun speakWord(audioPath: String?, audioUrl: String?, text: String) {
        stopMedia()
        val current = ++seq
        val source = Config.publicImageUrl("word-audio", audioPath) ?: audioUrl
        if (!source.isNullOrBlank()) {
            val mp = MediaPlayer()
            val ok = runCatching {
                mp.apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(source)
                    setOnPreparedListener {
                        if (current == seq && player === mp) {
                            onSpeakingChange(true)
                            it.start()
                        } else {
                            release()
                        }
                    }
                    setOnCompletionListener {
                        if (player === mp) {
                            player = null
                            onSpeakingChange(false)
                        }
                        release()
                    }
                    setOnErrorListener { _, _, _ ->
                        if (player === mp) {
                            player = null
                            onSpeakingChange(false)
                        }
                        release()
                        if (current == seq) tts.speak(text)
                        true
                    }
                    prepareAsync()
                }
            }.isSuccess
            if (ok) {
                player = mp
                return
            }
            runCatching { mp.release() }
        }
        tts.speak(text)
    }

    fun speakText(text: String) {
        seq++
        stopMedia()
        tts.speak(text)
    }

    private fun stopMedia() {
        player?.let { mp ->
            player = null
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        onSpeakingChange(false)
    }

    fun shutdown() {
        seq++
        stopMedia()
        tts.shutdown()
    }
}
