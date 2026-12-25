package com.lexilight.app.core

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** 系统 TTS 朗读：单词与例句发音，无需联网或付费接口 */
class TtsHelper(context: Context, private val onSpeakingChange: (Boolean) -> Unit = {}) {
    private var tts: TextToSpeech? = null
    private var pendingText: String? = null
    private var seq = 0
    var ready = false
        private set

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.US
                tts?.setSpeechRate(0.92f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = onSpeakingChange(true)
                    override fun onDone(utteranceId: String?) = onSpeakingChange(false)
                    override fun onError(utteranceId: String?) = onSpeakingChange(false)
                })
                pendingText?.let { text ->
                    pendingText = null
                    speak(text)
                }
            }
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (!ready) {
            pendingText = text
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lexilight_${++seq}")
    }

    fun stop() {
        pendingText = null
        tts?.stop()
    }

    fun shutdown() {
        pendingText = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
