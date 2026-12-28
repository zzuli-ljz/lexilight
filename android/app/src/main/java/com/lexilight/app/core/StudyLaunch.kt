package com.lexilight.app.core

import com.lexilight.app.data.local.AppDatabase
import com.lexilight.app.data.local.LocalPrefsEntity
import com.lexilight.app.data.remote.SupabaseModule

/**
 * 背词入口参数：通过本地偏好传递学习来源与练习模式，供 StudyViewModel 启动时读取。
 * 来源格式：library / book:<词本id> / favorites / wrong
 */
object StudyLaunch {
    const val SOURCE_KEY = "study_source"
    const val MODE_KEY = "study_mode"

    suspend fun source(db: AppDatabase): String = db.metaDao().pref(SOURCE_KEY) ?: "library"
    suspend fun mode(db: AppDatabase): String = db.metaDao().pref(MODE_KEY) ?: "choice"

    /** 选择学习来源后立即进入背词页，默认沿用当前已选模式 */
    suspend fun start(sourceSpec: String, modeKey: String? = null) = start(SupabaseModule.db, sourceSpec, modeKey)

    suspend fun start(db: AppDatabase, sourceSpec: String, modeKey: String? = null) {
        db.metaDao().savePref(LocalPrefsEntity(SOURCE_KEY, sourceSpec))
        if (modeKey != null) db.metaDao().savePref(LocalPrefsEntity(MODE_KEY, modeKey))
    }
}
