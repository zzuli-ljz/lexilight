package com.lexilight.app.core

import android.content.Context
import android.provider.Settings
import com.lexilight.app.BuildConfig

object Config {
    val SUPABASE_URL: String get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    val SUPABASE_ANON_KEY: String get() = BuildConfig.SUPABASE_ANON_KEY

    const val DEFAULT_DAILY_NEW = 20
    const val DEFAULT_DAILY_REVIEW = 60

    /** 分发公共桶：远程配置热更新 + APK 版本检查/下载 */
    val DIST_BASE: String get() = "$SUPABASE_URL/storage/v1/object/public/app-dist"
    val REMOTE_CONFIG_URL: String get() = "$DIST_BASE/config/remote.json"
    val APP_VERSION_URL: String get() = "$DIST_BASE/releases/version.json"

    /** 稳定设备标识，仅用于 sync_error_log 排障 */
    fun deviceId(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

    /** Storage 公开桶图片 URL 拼接 */
    fun publicImageUrl(bucket: String, path: String?): String? {
        if (path.isNullOrBlank()) return null
        return if (path.startsWith("http")) path
        else "$SUPABASE_URL/storage/v1/object/public/$bucket/${path.trimStart('/')}"
    }
}
