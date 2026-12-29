package com.lexilight.app.core

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * 柔和反馈提示音：合成带泛音与指数衰减包络的木琴/风铃音，避免系统默认蜂鸣的刺耳感。
 * - 答对：C5 → E5 → G5 轻快上行，清亮但不尖锐
 * - 答错：F4 → D4 柔和下行，低音量提示，不制造挫败感
 */
object SoundEffects {
    private const val TAG = "LexiSound"
    private val handler = Handler(Looper.getMainLooper())
    private var current: AudioTrack? = null

    fun playCorrect() = play(
        notes = listOf(523.25, 659.25, 783.99),
        noteMs = 115,
        gain = 0.20f,
        harmonic = 0.16f
    )

    fun playWrong() = play(
        notes = listOf(349.23, 293.66),
        noteMs = 175,
        gain = 0.14f,
        harmonic = 0.06f
    )

    private fun play(notes: List<Double>, noteMs: Int, gain: Float, harmonic: Float) {
        runCatching {
            current?.let { runCatching { it.stop(); it.release() } }
            val sampleRate = 44100
            val noteLen = noteMs * sampleRate / 1000
            val pcm = ShortArray(noteLen * notes.size)
            notes.forEachIndexed { index, freq ->
                val base = index * noteLen
                for (i in 0 until noteLen) {
                    val t = i.toDouble() / sampleRate
                    val attack = min(1.0, i / (sampleRate * 0.008))
                    val decay = exp(-4.2 * i.toDouble() / noteLen)
                    val wave = sin(2.0 * Math.PI * freq * t) + harmonic * sin(4.0 * Math.PI * freq * t)
                    pcm[base + i] = (wave * attack * decay * gain * 32767.0)
                        .toInt().coerceIn(-32768, 32767).toShort()
                }
            }
            val track = AudioTrack(
                // 用媒体流而不是 sonification 流：静音/勿扰/通知音量单独压低时也能响，与单词发音同一音量通道
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                pcm.size * 2,
                AudioTrack.MODE_STATIC,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
            track.write(pcm, 0, pcm.size)
            track.setVolume(1f)
            val res = track.play()
            current = track
            Log.d(TAG, "提示音开始播放 res=$res state=${track.playState}")
            handler.postDelayed({
                if (current === track) {
                    runCatching { track.stop(); track.release() }
                    current = null
                }
            }, noteMs.toLong() * notes.size + 120L)
        }.onFailure { Log.w(TAG, "提示音播放失败: ${it.message}") }
    }
}
