package com.lexilight.app.core

import com.lexilight.app.data.local.AppDatabase
import com.lexilight.app.data.local.LocalPrefsEntity

/** 当前学习词库：所有新词与复习词均严格限定在该词库内 */
object ActiveLib {
    const val KEY = "active_lib_id"

    suspend fun resolve(db: AppDatabase): String? {
        val valid = db.wordLibDao().activeList().filter { it.is_public && !it.is_deleted }
        val saved = db.metaDao().pref(KEY)
        if (!saved.isNullOrBlank() && valid.any { it.id == saved }) return saved
        val first = valid.minByOrNull { it.sort_order } ?: return null
        select(db, first.id)
        return first.id
    }

    suspend fun select(db: AppDatabase, libId: String) {
        db.metaDao().savePref(LocalPrefsEntity(KEY, libId))
    }
}
