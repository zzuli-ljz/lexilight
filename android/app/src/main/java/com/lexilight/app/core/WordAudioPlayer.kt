package com.lexilight.app.core

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.net.URLEncoder

/**
 * 单词与句子的统一发音通道，优先级：
 * 1. 单词：真实人声 MP3（Storage / 有道 dictvoice，词条自带 audio_url）→ 在线 TTS → 系统 TTS
 * 2. 句子 / 短文：在线 TTS（百度翻译语音，可读任意英文句子，分段顺序播放）→ 系统 TTS
 *
 * 这样即使设备没装 TTS 引擎、引擎只有中文语音包、或引擎在后台被系统回收，也仍有声音；
 * 在线通道全部失败（如断网或设备无 TTS）时才静默降级。
 * 旧音频在切词/重播时会立刻中断，避免串音。
 */
class WordAudioPlayer(context: Context, private val onSpeakingChange: (Boolean) -> Unit = {}) {
    private val main = Handler(Looper.getMainLooper())
    private var speaking = false
    private val tts = TtsHelper(context) { setSpeaking(it) }
    private var player: MediaPlayer? = null
    private var timeout: Runnable? = null
    private var seq = 0
    private var released = false
    private val pendingChunks = ArrayDeque<String>()

    private fun setSpeaking(value: Boolean) {
        if (speaking != value) {
            speaking = value
            onSpeakingChange(value)
        }
    }

    private fun clearTimeout() {
        timeout?.let { main.removeCallbacks(it) }
        timeout = null
    }

    private fun releasePlayer() {
        clearTimeout()
        val mp = player
        player = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
    }

    /** 播放一段在线音频：失败、超时或无法创建时回调 onFail，让上层换通道 */
    private fun playUrl(url: String, token: Int, onDone: () -> Unit, onFail: () -> Unit) {
        if (released) return
        releasePlayer()
        val mp = MediaPlayer()
        val armed = runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(url)
            mp.setOnPreparedListener { m ->
                if (token != seq || player !== m) {
                    runCatching { m.release() }
                    return@setOnPreparedListener
                }
                clearTimeout()
                setSpeaking(true)
                runCatching { m.start() }
            }
            mp.setOnCompletionListener { m ->
                if (token != seq || player !== m) {
                    runCatching { m.release() }
                    return@setOnCompletionListener
                }
                player = null
                clearTimeout()
                runCatching { m.release() }
                onDone()
            }
            mp.setOnErrorListener { m, _, _ ->
                if (token == seq && player === m) {
                    player = null
                    clearTimeout()
                    runCatching { m.release() }
                    onFail()
                } else {
                    runCatching { m.release() }
                }
                true
            }
            mp.prepareAsync()
        }.isSuccess
        if (!armed) {
            runCatching { mp.release() }
            onFail()
            return
        }
        player = mp
        // 网络卡住时 prepareAsync 可能很久不回调，超时后主动换通道，避免「点了没反应」
        val r = Runnable {
            if (token == seq && player === mp) {
                player = null
                runCatching { mp.release() }
                onFail()
            }
        }
        timeout = r
        main.postDelayed(r, PREPARE_TIMEOUT_MS)
    }

    fun speakWord(audioPath: String?, audioUrl: String?, text: String) {
        if (released) return
        val token = ++seq
        pendingChunks.clear()
        tts.stop()
        val source = Config.publicImageUrl("word-audio", audioPath)?.takeIf { it.isNotBlank() }
            ?: audioUrl?.takeIf { it.isNotBlank() }
            ?: text.takeIf { it.isNotBlank() }?.let { youdaoWordUrl(it) }
        if (source == null) {
            setSpeaking(false)
            return
        }
        playUrl(source, token, onDone = {
            if (token == seq) setSpeaking(false)
        }, onFail = fail@{ 
            if (token != seq) return@fail
            Log.w(TAG, "单词音频加载失败，改用在线 TTS: $text")
            if (text.isBlank()) { setSpeaking(false); return@fail }
            playUrl(baiduTtsUrl(text), token, onDone = {
                if (token == seq) setSpeaking(false)
            }, onFail = {
                if (token != seq) return@playUrl
                Log.w(TAG, "在线 TTS 也失败，改用系统 TTS: $text")
                tts.speak(text)
            })
        })
    }

    /** 朗读句子 / 短文：按句子切成 ≤500 字符分段，在线语音依次播放，失败回退系统 TTS */
    fun speakText(text: String) {
        if (released) return
        val clean = TtsHelper.normalize(text)
        if (clean.isBlank()) return
        val token = ++seq
        pendingChunks.clear()
        tts.stop()
        TtsHelper.splitText(clean, MAX_ONLINE_CHUNK).forEach { pendingChunks.addLast(it) }
        playNextChunk(token)
    }

    private fun playNextChunk(token: Int) {
        if (token != seq || released) return
        val chunk = pendingChunks.removeFirstOrNull()
        if (chunk == null) {
            setSpeaking(false)
            return
        }
        playUrl(baiduTtsUrl(chunk), token, onDone = {
            if (token == seq) {
                if (pendingChunks.isEmpty()) setSpeaking(false) else playNextChunk(token)
            }
        }, onFail = fail@{
            if (token != seq) return@fail
            val rest = (listOf(chunk) + pendingChunks).joinToString(" ")
            pendingChunks.clear()
            Log.w(TAG, "在线语音失败，剩余 ${rest.length} 字符改用系统 TTS")
            if (tts.englishAvailable == false) {
                setSpeaking(false)
            } else {
                tts.speak(rest)
            }
        })
    }

    fun stop() {
        seq++
        pendingChunks.clear()
        releasePlayer()
        tts.stop()
        setSpeaking(false)
    }

    fun shutdown() {
        released = true
        stop()
        main.removeCallbacksAndMessages(null)
        tts.shutdown()
    }

    companion object {
        private const val TAG = "LexiAudio"
        private const val PREPARE_TIMEOUT_MS = 3500L
        private const val MAX_ONLINE_CHUNK = 500

        private fun enc(text: String): String =
            URLEncoder.encode(text, "UTF-8").replace("+", "%20")

        fun youdaoWordUrl(word: String): String =
            "https://dict.youdao.com/dictvoice?audio=${enc(word)}&type=2"

        fun baiduTtsUrl(text: String): String =
            "https://fanyi.baidu.com/gettts?lan=en&text=${enc(text)}&spd=3&source=web"
    }
}
