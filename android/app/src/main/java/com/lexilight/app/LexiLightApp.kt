package com.lexilight.app

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lexilight.app.core.AppUpdater
import com.lexilight.app.core.RemoteConfigManager
import com.lexilight.app.data.remote.SupabaseModule

class LexiLightApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SupabaseModule.init(this)
        RemoteConfigManager.init(this)
        AppUpdater.init(this)

        // Coil 图片缓存：内存 25% 可用堆 + 磁盘 250MB（7 天），离线命中本地缓存
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
                .diskCache {
                    DiskCache.Builder()
                        .directory(cacheDir.resolve("image_cache"))
                        .maxSizeBytes(250L * 1024 * 1024)
                        .build()
                }
                .respectCacheHeaders(true)
                .build()
        )

        // 启动时若已登录且联网，自动增量同步（15 秒内与 ON_START 去重）
        SupabaseModule.syncManager.syncAuto()
    }
}
