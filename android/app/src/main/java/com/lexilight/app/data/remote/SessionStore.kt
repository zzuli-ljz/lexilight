package com.lexilight.app.data.remote

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore("lexilight_session")

data class Session(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String
)

/** Supabase Auth 会话持久化：打开 APP 自动保持登录，过期发出 expired 事件引导重新登录 */
class SessionStore(context: Context) {
    private val ds = context.sessionDataStore
    private val refreshMutex = Mutex()

    // 会话失效事件（401 且刷新失败时触发）
    val sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val sessionFlow = ds.data.map { p ->
        val access = p[ACCESS].orEmpty()
        val refresh = p[REFRESH].orEmpty()
        if (access.isBlank()) null else Session(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = p[EXPIRES_AT] ?: 0L,
            userId = p[USER_ID].orEmpty(),
            email = p[EMAIL].orEmpty()
        )
    }

    suspend fun current(): Session? = sessionFlow.firstOrNull()

    suspend fun save(dto: AuthSessionDto) {
        ds.edit { p ->
            p[ACCESS] = dto.access_token
            p[REFRESH] = dto.refresh_token
            // 提前 60 秒视为过期，避免临界 401
            p[EXPIRES_AT] = System.currentTimeMillis() + dto.expires_in * 1000L - 60_000L
            p[USER_ID] = dto.user?.id.orEmpty()
            p[EMAIL] = dto.user?.email.orEmpty()
        }
    }

    suspend fun clear() {
        ds.edit { it.clear() }
    }

    /** 带互斥锁的刷新，防止多个并发请求重复刷新 token */
    suspend fun refreshAccessToken(api: AuthApi, fallbackRefreshToken: String): String? =
        refreshMutex.withLock {
            val rt = current()?.refreshToken?.takeIf { it.isNotBlank() } ?: fallbackRefreshToken
            if (rt.isBlank()) {
                sessionExpired.tryEmit(Unit)
                return@withLock null
            }
            val resp = runCatching { api.refresh(RefreshRequest(rt)) }.getOrNull()
            if (resp != null && resp.isSuccessful && resp.body()?.access_token?.isNotBlank() == true) {
                save(resp.body()!!)
                resp.body()!!.access_token
            } else {
                clear()
                sessionExpired.tryEmit(Unit)
                null
            }
        }

    private companion object {
        val ACCESS = stringPreferencesKey("access_token")
        val REFRESH = stringPreferencesKey("refresh_token")
        val EXPIRES_AT = longPreferencesKey("expires_at")
        val USER_ID = stringPreferencesKey("user_id")
        val EMAIL = stringPreferencesKey("email")
    }
}
