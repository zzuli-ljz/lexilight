package com.lexilight.app.data.remote

import com.lexilight.app.core.Config
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/** 统一注入 Supabase apikey 与 Bearer JWT；Auth 公开端点不附带旧 token */
class AuthHeadersInterceptor(private val sessionStore: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath
        val isPublicAuth = path == "/auth/v1/signup" ||
            path == "/auth/v1/recover" ||
            path == "/auth/v1/otp" ||
            path == "/auth/v1/verify" ||
            path == "/auth/v1/token"
        val builder = request.newBuilder().header("apikey", Config.SUPABASE_ANON_KEY)
        if (!isPublicAuth) {
            val access = runBlocking { sessionStore.current()?.accessToken }
            if (!access.isNullOrBlank()) builder.header("Authorization", "Bearer $access")
        }
        return chain.proceed(builder.build())
    }
}

/** 收到 401 时自动刷新 JWT 并重放原请求；刷新失败则通知会话过期 */
class TokenAuthenticator(
    private val sessionStore: SessionStore,
    private val refreshApiProvider: () -> AuthApi
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val path = response.request.url.encodedPath
        if (path == "/auth/v1/token" || path == "/auth/v1/signup" ||
            path == "/auth/v1/recover" || path == "/auth/v1/otp" || path == "/auth/v1/verify"
        ) return null
        val refreshToken = runBlocking { sessionStore.current()?.refreshToken }.orEmpty()
        val newToken = runBlocking {
            sessionStore.refreshAccessToken(refreshApiProvider(), refreshToken)
        } ?: return null
        return response.request.newBuilder()
            .header("Authorization", "Bearer $newToken")
            .build()
    }
}
