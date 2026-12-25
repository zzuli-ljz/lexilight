package com.lexilight.app.feature.settings

import android.content.Context
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.data.remote.SupabaseModule
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

class SettingsViewModel : ViewModel() {
    private val db = SupabaseModule.db
    val session = SupabaseModule.sessionStore.sessionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    suspend fun pref(key: String): String? = db.metaDao().pref(key)

    fun savePref(key: String, value: String) = viewModelScope.launch {
        db.metaDao().savePref(com.lexilight.app.data.local.LocalPrefsEntity(key, value))
    }

    /** 设置/修改当前账号的登录密码（已登录会话下调用 PUT /auth/v1/user） */
    private val _passwordResult = kotlinx.coroutines.flow.MutableStateFlow<Pair<Boolean, String>?>(null)
    val passwordResult = _passwordResult
    private val _passwordSaving = kotlinx.coroutines.flow.MutableStateFlow(false)
    val passwordSaving = _passwordSaving

    fun setPassword(password: String) = viewModelScope.launch {
        _passwordResult.value = null
        _passwordSaving.value = true
        runCatching {
            SupabaseModule.authApi.updatePassword(com.lexilight.app.data.remote.UpdatePasswordRequest(password))
        }.onSuccess { resp ->
            _passwordResult.value = if (resp.isSuccessful) {
                true to "密码已保存，下次可直接用邮箱 + 密码登录"
            } else {
                val raw = resp.errorBody()?.string().orEmpty()
                false to "保存失败（${resp.code()}）${if (raw.isNotBlank()) "：${raw.take(80)}" else ""}"
            }
        }.onFailure {
            _passwordResult.value = false to "保存失败：${it.message ?: "网络异常"}"
        }
        _passwordSaving.value = false
    }

    fun clearPasswordResult() { _passwordResult.value = null }

    /** 导出个人单词本为 JSON（含 SM2 参数），写入应用外部 Downloads 目录 */
    suspend fun exportJson(context: Context): String {
        val words = db.wordItemDao().allActive()
        val userWords = db.userWordDao().allActive().associateBy { it.word_item_id }
        val books = db.wordbookDao().allActive()
        val json = buildJsonObject {
            put("app", "LexiLight")
            put("exported_at", com.lexilight.app.core.nowIso())
            put("words", buildJsonArray {
                words.forEach { w ->
                    val uw = userWords[w.id]
                    add(buildJsonObject {
                        put("word", w.word)
                        put("phonetic_us", w.phonetic_us)
                        put("phonetic_uk", w.phonetic_uk)
                        put("meaning_zh", w.meaning_zh)
                        put("example_en", w.example_en)
                        put("example_zh", w.example_zh)
                        put("mastery_status", uw?.mastery_status ?: "new")
                        put("repetitions", uw?.repetitions ?: 0)
                        put("interval_days", uw?.interval_days ?: 0)
                        put("ease_factor", uw?.ease_factor ?: 2.50)
                        put("is_favorite", uw?.is_favorite ?: false)
                    })
                }
            })
            put("wordbooks", buildJsonArray {
                books.forEach { b ->
                    add(buildJsonObject {
                        put("name", b.name)
                        put("description", b.description)
                    })
                }
            })
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val file = File(dir, "lexilight-wordbook.json")
        file.writeText(SupabaseModule.json.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), json))
        return file.absolutePath
    }
}
