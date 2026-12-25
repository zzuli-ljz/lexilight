@file:Suppress("PropertyName")

package com.lexilight.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.lexilight.app.core.nowIso
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

/** 同步状态：仅本地存储，不发送到 Supabase（@Transient 排除序列化） */
object SyncState {
    const val SYNCED = "SYNCED"
    const val PENDING = "PENDING"
    const val FAILED = "FAILED"
}

@Serializable
@Entity(tableName = "word_lib")
data class WordLibEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val owner_id: String? = null,
    val name: String = "",
    val description: String = "",
    val difficulty: String = "beginner",
    val cover_path: String? = null,
    val is_public: Boolean = true,
    val sort_order: Int = 0,
    val created_at: String = nowIso(),
    val updated_at: String = nowIso(),
    val is_deleted: Boolean = false,
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.SYNCED
)

@Serializable
@Entity(tableName = "word_item")
data class WordItemEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val owner_id: String? = null,
    val word_lib_id: String? = null,
    val word: String = "",
    val phonetic_uk: String = "",
    val phonetic_us: String = "",
    val meaning_zh: String = "",
    val meaning_en: String = "",
    val pos: String = "",
    val example_en: String = "",
    val example_zh: String = "",
    // 富字段：JSON 字符串存储，兼容 PostgREST text 列
    val examples_json: String = "[]",        // 双语例句 [{"en","zh"}]
    val phrases_json: String = "[]",         // 固定搭配 [{"phrase","zh"}]
    val forms_json: String = "[]",           // 词形变化 [{"name","value"}]
    val synonyms_json: String = "[]",        // 同义词
    val exam_tags: String = "",              // 考试标签
    val image_path: String? = null,
    val audio_url: String? = null,
    val audio_path: String? = null,          // Storage 发音路径
    val difficulty_level: Int = 2,
    val sort_order: Int = 0,
    val created_at: String = nowIso(),
    val updated_at: String = nowIso(),
    val is_deleted: Boolean = false,
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.SYNCED
)

@Serializable
@Entity(tableName = "user_word")
data class UserWordEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val user_id: String = "",
    val word_item_id: String = "",
    val repetitions: Int = 0,
    val interval_days: Int = 0,
    val ease_factor: Double = 2.50,
    val lapses: Int = 0,
    val mastery_status: String = "new",
    val next_review_at: String = nowIso(),
    val last_review_at: String? = null,
    val last_quality: Int? = null,
    val total_reviews: Int = 0,
    val is_favorite: Boolean = false,
    val user_difficulty: Int = 2,
    val created_at: String = nowIso(),
    val updated_at: String = nowIso(),
    val is_deleted: Boolean = false,
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.SYNCED
)

@Serializable
@Entity(tableName = "custom_wordbook")
data class CustomWordbookEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val user_id: String = "",
    val name: String = "",
    val description: String = "",
    val cover_path: String? = null,
    val created_at: String = nowIso(),
    val updated_at: String = nowIso(),
    val is_deleted: Boolean = false,
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.SYNCED
)

@Serializable
@Entity(tableName = "custom_wordbook_item")
data class CustomWordbookItemEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val user_id: String = "",
    val wordbook_id: String = "",
    val word_item_id: String = "",
    val note: String = "",
    val created_at: String = nowIso(),
    val updated_at: String = nowIso(),
    val is_deleted: Boolean = false,
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.SYNCED
)

@Serializable
@Entity(tableName = "reading_article")
data class ReadingArticleEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val user_id: String = "",
    val title: String = "",
    val content: String = "",
    val cover_path: String? = null,
    val source_url: String? = null,
    val level: String = "cet4",
    val is_saved: Boolean = true,
    val created_at: String = nowIso(),
    val updated_at: String = nowIso(),
    val is_deleted: Boolean = false,
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.SYNCED
)

@Serializable
@Entity(tableName = "study_record")
data class StudyRecordEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val user_id: String = "",
    val study_date: String = "",
    val action: String = "new",          // new / review / checkin
    val word_item_id: String? = null,
    val quality: Int? = null,            // SM2 质量分 5=认识 3=模糊 1=不认识
    val studied_seconds: Int = 0,
    val created_at: String = nowIso(),
    val updated_at: String = nowIso(),
    val is_deleted: Boolean = false,
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.SYNCED
)

@Serializable
@Entity(tableName = "sync_error_log")
data class SyncErrorEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val user_id: String = "",
    val device_id: String = "",
    val table_name: String = "",
    val operation: String = "",
    val entity_id: String = "",
    val error_code: String = "",
    val error_message: String = "",
    val created_at: String = nowIso(),
    @Transient @ColumnInfo(name = "sync_state") val sync_state: String = SyncState.PENDING
)

/** LWW 冲突判定用的轻量投影 */
data class LocalRowMeta(
    val id: String,
    val updated_at: String,
    val sync_state: String
)

/** 本地表同步游标，不上传到云端 */
@Entity(tableName = "local_sync_cursor")
data class SyncCursorEntity(
    @PrimaryKey val table_name: String,
    val last_pulled_at: String = "1970-01-01T00:00:00.000Z"
)

/** 用户偏好设置（本地） */
@Entity(tableName = "local_prefs")
data class LocalPrefsEntity(
    @PrimaryKey val key: String,
    val value: String
)
