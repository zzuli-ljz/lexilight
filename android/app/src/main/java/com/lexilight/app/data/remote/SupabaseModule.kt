package com.lexilight.app.data.remote

import android.content.Context
import com.lexilight.app.core.Config
import com.lexilight.app.data.local.AppDatabase
import com.lexilight.app.data.sync.SyncManager
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/** 轻量手动依赖注入：App 启动时调用一次 init() */
object SupabaseModule {
    lateinit var db: AppDatabase
        private set
    lateinit var sessionStore: SessionStore
        private set
    lateinit var authApi: AuthApi
        private set
    lateinit var restApi: RestApi
        private set
    lateinit var syncManager: SyncManager
        private set
    /** 公共只读下载客户端：不注入用户 token，专供远程配置与 APK 下载 */
    lateinit var downloadClient: OkHttpClient
        private set

    /**
     * encodeDefaults=true + explicitNulls=true 关键：
     * PostgREST 批量 upsert (resolution=merge-duplicates) 要求数组内所有对象键集合完全一致，
     * 否则报 PGRST102 "All object keys must match"。
     * 因此默认值与 null 字段都必须显式输出；业务字段均有合法值，nullable 列接受 null。
     */
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = true
        encodeDefaults = true
    }

    fun init(context: Context) {
        if (this::db.isInitialized) return
        val app = context.applicationContext
        db = AppDatabase.get(app)
        sessionStore = SessionStore(app)

        val logging = HttpLoggingInterceptor().apply {
            level = if (Config.SUPABASE_URL.contains("YOUR_PROJECT"))
                HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.BASIC
        }

        // 专供 token 刷新使用的无 Authenticator 客户端，避免递归
        val refreshClient = OkHttpClient.Builder()
            .addInterceptor(AuthHeadersInterceptor(sessionStore))
            .addInterceptor(logging)
            .build()

        val refreshApi = retrofit<AuthApi>(refreshClient)
        authApi = refreshApi

        val mainClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(AuthHeadersInterceptor(sessionStore))
            .authenticator(TokenAuthenticator(sessionStore) { refreshApi })
            .addInterceptor(logging)
            .build()

        restApi = retrofit<RestApi>(mainClient)
        syncManager = SyncManager(app, db, restApi, sessionStore)
        downloadClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private inline fun <reified T> retrofit(client: OkHttpClient): T =
        Retrofit.Builder()
            .baseUrl(Config.SUPABASE_URL + "/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(T::class.java)
}
