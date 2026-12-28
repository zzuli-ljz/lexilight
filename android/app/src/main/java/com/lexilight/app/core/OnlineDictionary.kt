package com.lexilight.app.core

import com.lexilight.app.data.remote.SupabaseModule
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 本地词库与词形还原都未命中时的在线兜底：有道公开词典 JSON 接口。
 * 免密钥、国内直连、约 0.2~0.4s，可返回中文释义、音标与常见原形。
 * 仅作兜底；任何网络或解析异常都静默返回 null，不阻塞阅读。
 */
object OnlineDictionary {
    data class OnlineEntry(
        val query: String,
        val lemma: String?,        // 有道给出的原形，可能为空或个别不准
        val meaningZh: String,
        val phonetic: String,
        val audioUrl: String
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, OnlineEntry?>()

    suspend fun lookup(word: String): OnlineEntry? = withContext(Dispatchers.IO) {
        val key = word.trim().lowercase()
        if (key.isBlank() || !key.any { it in 'a'..'z' }) return@withContext null
        if (cache.containsKey(key)) return@withContext cache[key]
        val entry = runCatching { fetch(key) }.getOrNull()
        cache[key] = entry
        entry
    }

    private fun fetch(key: String): OnlineEntry? {
        val url = "https://dict.youdao.com/jsonapi?q=" + URLEncoder.encode(key, Charsets.UTF_8.name())
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) LexiLight/1.0")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val root = runCatching {
                SupabaseModule.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            }.getOrNull() ?: return null
            val first = root["ec"]?.jsonObject?.get("word")?.jsonArray?.firstOrNull()?.jsonObject ?: return null

            // 确认返回的确是查询词本身，避免把联想词当释义
            val returned = first["return-phrase"]?.jsonObject?.get("l")?.jsonObject?.get("i")?.jsonPrimitive?.contentOrNull
            if (returned != null && !returned.equals(key, ignoreCase = true)) return null

            val meanings = mutableListOf<String>()
            first["trs"]?.jsonArray?.forEach { group ->
                group.jsonObject["tr"]?.jsonArray?.forEach { item ->
                    val li = item.jsonObject["l"]?.jsonObject?.get("i") ?: return@forEach
                    val lines = runCatching {
                        li.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
                    }.getOrNull() ?: listOfNotNull(li.jsonPrimitive.contentOrNull)
                    lines.forEach { line -> if (line.isNotBlank()) meanings.add(line.trim()) }
                }
            }
            if (meanings.isEmpty()) return null

            val phonetic = first["usphone"]?.jsonPrimitive?.contentOrNull
                ?: first["ukphone"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val proto = first["prototype"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()
                ?.takeIf { it.isNotBlank() && it != key }
            val speech = first["usspeech"]?.jsonPrimitive?.contentOrNull
            val audio = if (speech.isNullOrBlank()) "" else
                "https://dict.youdao.com/dictvoice?audio=" + URLEncoder.encode(speech, Charsets.UTF_8.name()) + "&type=2"

            return OnlineEntry(
                query = key,
                lemma = proto,
                meaningZh = meanings.joinToString("；").take(500),
                phonetic = phonetic.orEmpty(),
                audioUrl = audio
            )
        }
    }
}
