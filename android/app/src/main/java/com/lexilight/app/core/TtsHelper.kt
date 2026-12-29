package com.lexilight.app.core

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * 系统 TTS 朗读（兜底通道）：在线语音不可用或断网时朗读单词与句子。
 *
 * 做了几处兼容处理，避免「系统根本不读」：
 * 1. 初始化失败自动重试；找不到任何 TTS 引擎时安静降级，不阻塞调用方；
 * 2. 依次尝试 US / UK / en / CA 口音，只有引擎真的带英文语音包才标记可用（很多国产 ROM 默认引擎只有中文）；
 * 3. speak() 检查返回值，引擎被系统回收时重建并重试一次；
 * 4. 长文本按句子切成 ≤3500 字符分批 QUEUE_ADD，绕开单次 4000 字符上限；
 * 5. 统一走 USAGE_MEDIA 音频流，和单词 MP3 一样受媒体音量控制（静音/勿扰下 sonification 流会被拦）。
 */
class TtsHelper(context: Context, private val onSpeakingChange: (Boolean) -> Unit = {}) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var pendingText: String? = null
    private var seq = 0
    private var initAttempts = 0
    private var released = false
    @Volatile private var ready = false

    /** 英文语音是否可用：null=初始化中，true=可用，false=引擎缺失或无英文语音包 */
    @Volatile var englishAvailable: Boolean? = null
        private set

    init {
        initEngine()
    }

    private fun initEngine() {
        if (released) return
        runCatching {
            tts?.let { runCatching { it.shutdown() } }
            tts = TextToSpeech(appContext) { status -> onInit(status) }
        }.onFailure {
            Log.w(TAG, "TTS 构造失败: ${it.message}")
            scheduleRetry()
        }
    }

    private fun onInit(status: Int) {
        if (released) return
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TTS 初始化失败 status=$status（第 ${initAttempts + 1} 次）")
            scheduleRetry()
            return
        }
        val engine = tts ?: return
        val englishOk = runCatching {
            runCatching {
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
            }
            // 逐个试探英文口音，选第一个真正可用的
            var localeOk = false
            for (loc in listOf(Locale.US, Locale.UK, Locale.ENGLISH, Locale.CANADA)) {
                val res = runCatching { engine.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (res >= TextToSpeech.LANG_AVAILABLE) {
                    localeOk = true
                    Log.i(TAG, "TTS 就绪，使用语音区域 $loc")
                    break
                }
            }
            runCatching { engine.setSpeechRate(0.92f) }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    main.post { onSpeakingChange(true) }
                }

                override fun onDone(utteranceId: String?) {
                    // 只有最后一段读完才结束「正在朗读」状态
                    if (utteranceId?.endsWith(LAST_SUFFIX) == true) main.post { onSpeakingChange(false) }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    main.post { onSpeakingChange(false) }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    Log.w(TAG, "TTS 朗读出错 code=$errorCode")
                    main.post { onSpeakingChange(false) }
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    if (utteranceId?.endsWith(LAST_SUFFIX) == true) main.post { onSpeakingChange(false) }
                }
            })
            localeOk
        }.getOrDefault(false)

        englishAvailable = englishOk
        if (!englishOk) {
            Log.w(TAG, "系统 TTS 引擎缺少英文语音包，将由在线语音兜底")
            ready = false
            return
        }
        ready = true
        pendingText?.let { text ->
            pendingText = null
            speak(text)
        }
    }

    private fun scheduleRetry() {
        if (released) return
        initAttempts++
        if (initAttempts >= MAX_INIT_ATTEMPTS) {
            englishAvailable = false
            Log.w(TAG, "TTS 多次初始化失败，按不可用处理")
            return
        }
        main.postDelayed({ if (!released) initEngine() }, 1500L * initAttempts)
    }

    /** 引擎被系统回收或异常时重建并重播当前文本 */
    private fun reinitAndSpeak(text: String) {
        if (released) return
        if (initAttempts >= MAX_INIT_ATTEMPTS) {
            englishAvailable = false
            onSpeakingChange(false)
            return
        }
        initAttempts++
        ready = false
        pendingText = text
        main.postDelayed({
            if (!released) {
                englishAvailable = null
                initEngine()
            }
        }, 300)
    }

    fun speak(text: String) {
        val clean = normalize(text)
        if (clean.isBlank() || released) return
        val engine = tts
        if (!ready || engine == null) {
            // 已知没有可用英文引擎就不再排空队，直接静默交给上层兜底
            if (englishAvailable != false) pendingText = clean
            return
        }
        val chunks = splitText(clean, MAX_CHARS_PER_UTTERANCE)
        val s = ++seq
        chunks.forEachIndexed { i, chunk ->
            val id = "lexilight_${s}_${i}" + if (i == chunks.lastIndex) LAST_SUFFIX else ""
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val ret = runCatching { engine.speak(chunk, mode, null, id) }.getOrDefault(TextToSpeech.ERROR)
            if (ret == TextToSpeech.ERROR) {
                Log.w(TAG, "TTS speak 返回 ERROR（第 ${i + 1}/${chunks.size} 段），重建引擎重试")
                reinitAndSpeak(clean)
                return
            }
        }
    }

    fun stop() {
        pendingText = null
        seq++
        runCatching { tts?.stop() }
        onSpeakingChange(false)
    }

    fun shutdown() {
        released = true
        pendingText = null
        seq++
        main.removeCallbacksAndMessages(null)
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }

    companion object {
        private const val TAG = "LexiTts"
        private const val MAX_INIT_ATTEMPTS = 3
        private const val MAX_CHARS_PER_UTTERANCE = 3500
        private const val LAST_SUFFIX = "_last"

        fun normalize(text: String): String =
            text.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')
                .replace(Regex("\\s+"), " ").trim()

        /** 长文本按句子边界切块，单块不超过 maxChars，避免超过 TTS 引擎 4000 字符上限被整段丢弃 */
        fun splitText(text: String, maxChars: Int): List<String> {
            if (text.length <= maxChars) return listOf(text)
            val sentences = Regex("(?<=[.!?;:])\\s+").split(text)
            val chunks = mutableListOf<String>()
            val sb = StringBuilder()
            for (raw in sentences) {
                var piece = raw.trim()
                if (piece.isEmpty()) continue
                while (piece.length > maxChars) {
                    if (sb.isNotEmpty()) { chunks.add(sb.toString()); sb.clear() }
                    chunks.add(piece.take(maxChars))
                    piece = piece.drop(maxChars)
                }
                if (sb.isNotEmpty() && sb.length + piece.length + 1 > maxChars) {
                    chunks.add(sb.toString()); sb.clear()
                }
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(piece)
            }
            if (sb.isNotEmpty()) chunks.add(sb.toString())
            return chunks
        }
    }
}
