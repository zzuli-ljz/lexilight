package com.lexilight.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WordLibEntity::class,
        WordItemEntity::class,
        UserWordEntity::class,
        CustomWordbookEntity::class,
        CustomWordbookItemEntity::class,
        ReadingArticleEntity::class,
        StudyRecordEntity::class,
        SyncErrorEntity::class,
        SyncCursorEntity::class,
        LocalPrefsEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wordLibDao(): WordLibDao
    abstract fun wordItemDao(): WordItemDao
    abstract fun userWordDao(): UserWordDao
    abstract fun wordbookDao(): CustomWordbookDao
    abstract fun wordbookItemDao(): CustomWordbookItemDao
    abstract fun articleDao(): ReadingArticleDao
    abstract fun studyRecordDao(): StudyRecordDao
    abstract fun syncErrorDao(): SyncErrorDao
    abstract fun metaDao(): MetaDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "lexilight.db"
            ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
        }
    }
}
