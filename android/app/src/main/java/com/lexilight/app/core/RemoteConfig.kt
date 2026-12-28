package com.lexilight.app.core

import android.content.Context
import com.lexilight.app.data.remote.SupabaseModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File

/**
 * 前端内容热更新：从 Supabase Storage 公共桶拉取 config/remote.json。
 * 本地先读缓存保证离线秒开，联网后刷新并写入缓存；StateFlow 变化即可驱动 Compose 重组，
 * 无需重装 APK 即可更新首页公告、学习提示、默认配额、底部 Tab 文案与显隐。
 */
@Serializable
data class RemoteConfig(
    val version: Long = 1,
    val notice: String? = null,
    @SerialName("study_tip") val studyTip: String? = null,
    @SerialName("daily_new_default") val dailyNewDefault: Int = 20,
    @SerialName("daily_review_default") val dailyReviewDefault: Int = 60,
    val flags: Map<String, Boolean> = emptyMap(),
    val labels: Map<String, String> = emptyMap()
) {
    fun enabled(key: String, default: Boolean = true): Boolean = flags[key] ?: default
    fun label(key: String, default: String): String = labels[key]?.takeIf { it.isNotBlank() } ?: default
}

object RemoteConfigManager {
    private val _config = MutableStateFlow(RemoteConfig())
    val config: StateFlow<RemoteConfig> = _config.asStateFlow()
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var app: Context? = null
    private var lastFetchAt = 0L

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        loadCache()
        refresh()
    }

    /** 启动/前台恢复时调用，10 分钟内不重复请求 */
    fun refresh(force: Boolean = false) {
        if (app == null || (!force && System.currentTimeMillis() - lastFetchAt < 10 * 60_000L)) return
        lastFetchAt = System.currentTimeMillis()
        scope.launch { refreshSuspend(force = true) }
    }

    suspend fun refreshSuspend(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val ctx = app ?: return@withContext false
        if (!force && System.currentTimeMillis() - lastFetchAt < 10 * 60_000L) return@withContext true
        lastFetchAt = System.currentTimeMillis()
        runCatching {
            val url = Config.REMOTE_CONFIG_URL + "?t=" + System.currentTimeMillis()
            val req = Request.Builder().url(url).get().build()
            SupabaseModule.downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    _lastError.value = "HTTP ${resp.code}"
                    return@withContext false
                }
                val body = resp.body?.string().orEmpty()
                val cfg = SupabaseModule.json.decodeFromString<RemoteConfig>(body)
                _config.value = cfg
                _lastError.value = null
                File(ctx.filesDir, "remote_config.json").writeText(body)
                true
            }
        }.getOrElse {
            _lastError.value = it.message
            false
        }
    }

    private fun loadCache() {
        val ctx = app ?: return
        val f = File(ctx.filesDir, "remote_config.json")
        if (!f.exists()) return
        runCatching { _config.value = SupabaseModule.json.decodeFromString<RemoteConfig>(f.readText()) }
    }
}
