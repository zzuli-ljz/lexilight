package com.lexilight.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** 选择题干扰项轻量投影 */
data class WordOption(val id: String, val word: String, val meaning_zh: String)

/** 词库总词数投影 */
data class LibTotalRow(val word_lib_id: String, val total: Int)

/** 词库已学词数投影（mastery_status != 'new' 即视为学过） */
data class LibStudiedRow(val word_lib_id: String, val studied: Int)

@Dao
interface WordLibDao {
    @Query("SELECT * FROM word_lib WHERE is_deleted = 0 ORDER BY sort_order ASC")
    fun observeActive(): Flow<List<WordLibEntity>>

    @Query("SELECT * FROM word_lib WHERE is_deleted = 0 ORDER BY sort_order ASC")
    suspend fun activeList(): List<WordLibEntity>

    @Query("SELECT * FROM word_lib ORDER BY updated_at ASC")
    suspend fun allForSync(): List<WordLibEntity>

    @Query("SELECT * FROM word_lib WHERE id = :id")
    suspend fun getById(id: String): WordLibEntity?

    @Query("SELECT * FROM word_lib WHERE updated_at > :since ORDER BY updated_at ASC LIMIT :limit")
    suspend fun updatedSince(since: String, limit: Int): List<WordLibEntity>

    @Upsert
    suspend fun upsertAll(items: List<WordLibEntity>)
}

@Dao
interface WordItemDao {
    @Query("SELECT * FROM word_item WHERE word_lib_id = :libId AND is_deleted = 0 ORDER BY sort_order ASC")
    fun observeByLib(libId: String): Flow<List<WordItemEntity>>

    @Query("SELECT * FROM word_item WHERE id = :id")
    suspend fun getById(id: String): WordItemEntity?

    @Query("SELECT * FROM word_item WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<WordItemEntity>

    @Query("SELECT * FROM word_item WHERE is_deleted = 0")
    suspend fun allActive(): List<WordItemEntity>

    @Query("SELECT w.* FROM word_item w INNER JOIN user_word u ON u.word_item_id = w.id WHERE u.is_favorite = 1 AND u.is_deleted = 0 AND w.is_deleted = 0 ORDER BY u.updated_at DESC")
    fun observeFavorites(): Flow<List<WordItemEntity>>

    @Query("SELECT w.* FROM word_item w INNER JOIN user_word u ON u.word_item_id = w.id WHERE u.is_favorite = 1 AND u.is_deleted = 0 AND w.is_deleted = 0 ORDER BY u.updated_at DESC")
    suspend fun favorites(): List<WordItemEntity>

    @Query("SELECT * FROM word_item WHERE (word LIKE '%' || :q || '%' OR meaning_zh LIKE '%' || :q || '%') AND is_deleted = 0 ORDER BY CASE WHEN word LIKE :q || '%' THEN 0 ELSE 1 END, sort_order ASC LIMIT 60")
    suspend fun search(q: String): List<WordItemEntity>

    /** 精确按词形查词，公共词条优先，供词形还原与阅读点词使用 */
    @Query("SELECT * FROM word_item WHERE word = :q AND is_deleted = 0 ORDER BY CASE WHEN owner_id IS NULL THEN 0 ELSE 1 END, sort_order ASC LIMIT 1")
    suspend fun exact(q: String): WordItemEntity?

    @Query("SELECT id, word, meaning_zh FROM word_item WHERE word_lib_id = :libId AND is_deleted = 0 AND meaning_zh != ''")
    suspend fun optionPool(libId: String): List<WordOption>

    @Query("SELECT word_lib_id, COUNT(*) AS total FROM word_item WHERE is_deleted = 0 AND word_lib_id IS NOT NULL GROUP BY word_lib_id")
    fun observeLibTotals(): Flow<List<LibTotalRow>>

    @Query("SELECT * FROM word_item WHERE word_lib_id IN (:libIds) AND is_deleted = 0 ORDER BY sort_order ASC")
    suspend fun getByLibs(libIds: List<String>): List<WordItemEntity>

    @Query("SELECT * FROM word_item WHERE sync_state = 'PENDING' LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<WordItemEntity>

    @Query("SELECT * FROM word_item WHERE updated_at > :since ORDER BY updated_at ASC LIMIT :limit")
    suspend fun updatedSince(since: String, limit: Int): List<WordItemEntity>

    @Upsert
    suspend fun upsertAll(items: List<WordItemEntity>)

    @Query("UPDATE word_item SET sync_state = :state WHERE id = :id")
    suspend fun setSyncState(id: String, state: String)

    /** 清理其他账号遗留的自定义词条（公共词条 owner_id 为空，保留） */
    @Query("DELETE FROM word_item WHERE owner_id IS NOT NULL AND owner_id != :userId")
    suspend fun deleteOtherOwner(userId: String)
}

@Dao
interface UserWordDao {
    @Query("SELECT * FROM user_word WHERE is_deleted = 0 ORDER BY updated_at DESC LIMIT 4000")
    fun observeAll(): Flow<List<UserWordEntity>>

    @Query("SELECT w.word_lib_id AS word_lib_id, COUNT(*) AS studied FROM user_word u INNER JOIN word_item w ON w.id = u.word_item_id WHERE u.is_deleted = 0 AND w.is_deleted = 0 AND w.word_lib_id IS NOT NULL AND u.mastery_status != 'new' GROUP BY w.word_lib_id")
    fun observeLibStudied(): Flow<List<LibStudiedRow>>

    @Query("SELECT * FROM user_word WHERE word_item_id = :wordItemId AND is_deleted = 0 LIMIT 1")
    suspend fun getByWordItem(wordItemId: String): UserWordEntity?

    @Query("SELECT * FROM user_word WHERE id = :id")
    suspend fun getById(id: String): UserWordEntity?

    @Query("SELECT * FROM user_word WHERE is_deleted = 0 AND next_review_at <= :now ORDER BY next_review_at ASC LIMIT :limit")
    suspend fun dueReviews(now: String, limit: Int): List<UserWordEntity>

    @Query("SELECT * FROM user_word WHERE is_deleted = 0 AND mastery_status = 'new' ORDER BY created_at ASC LIMIT :limit")
    suspend fun newWords(limit: Int): List<UserWordEntity>

    @Query("SELECT * FROM user_word WHERE is_deleted = 0")
    suspend fun allActive(): List<UserWordEntity>

    @Query("SELECT id, updated_at, sync_state FROM user_word")
    suspend fun getAllMeta(): List<LocalRowMeta>

    @Query("SELECT * FROM user_word WHERE sync_state = 'PENDING' LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<UserWordEntity>

    @Query("SELECT * FROM user_word WHERE updated_at > :since ORDER BY updated_at ASC LIMIT :limit")
    suspend fun updatedSince(since: String, limit: Int): List<UserWordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: UserWordEntity)

    @Upsert
    suspend fun upsertAll(items: List<UserWordEntity>)

    @Query("UPDATE user_word SET sync_state = :state, updated_at = :updatedAt WHERE id = :id")
    suspend fun setSyncState(id: String, state: String, updatedAt: String)

    /** 清理其他账号遗留的学习记录，避免混入统计或被 RLS 拒绝 */
    @Query("DELETE FROM user_word WHERE user_id != :userId")
    suspend fun deleteOtherUsers(userId: String)
}

@Dao
interface CustomWordbookDao {
    @Query("SELECT * FROM custom_wordbook WHERE is_deleted = 0 ORDER BY created_at DESC")
    fun observeActive(): Flow<List<CustomWordbookEntity>>

    @Query("SELECT * FROM custom_wordbook WHERE is_deleted = 0")
    suspend fun allActive(): List<CustomWordbookEntity>

    @Query("SELECT * FROM custom_wordbook WHERE id = :id AND is_deleted = 0")
    suspend fun getById(id: String): CustomWordbookEntity?

    @Query("SELECT id, updated_at, sync_state FROM custom_wordbook")
    suspend fun getAllMeta(): List<LocalRowMeta>

    @Query("SELECT * FROM custom_wordbook WHERE sync_state = 'PENDING' LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<CustomWordbookEntity>

    @Query("SELECT * FROM custom_wordbook WHERE updated_at > :since ORDER BY updated_at ASC LIMIT :limit")
    suspend fun updatedSince(since: String, limit: Int): List<CustomWordbookEntity>

    @Upsert
    suspend fun upsert(item: CustomWordbookEntity)

    @Upsert
    suspend fun upsertAll(items: List<CustomWordbookEntity>)

    @Query("DELETE FROM custom_wordbook WHERE user_id != :userId")
    suspend fun deleteOtherUsers(userId: String)
}

@Dao
interface CustomWordbookItemDao {
    @Query("SELECT * FROM custom_wordbook_item WHERE wordbook_id = :bookId AND is_deleted = 0")
    fun observeByBook(bookId: String): Flow<List<CustomWordbookItemEntity>>

    @Query("SELECT * FROM custom_wordbook_item WHERE wordbook_id = :bookId AND is_deleted = 0 ORDER BY created_at ASC")
    suspend fun byBook(bookId: String): List<CustomWordbookItemEntity>

    @Query("SELECT id, updated_at, sync_state FROM custom_wordbook_item")
    suspend fun getAllMeta(): List<LocalRowMeta>

    @Query("SELECT * FROM custom_wordbook_item WHERE sync_state = 'PENDING' LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<CustomWordbookItemEntity>

    @Query("SELECT * FROM custom_wordbook_item WHERE updated_at > :since ORDER BY updated_at ASC LIMIT :limit")
    suspend fun updatedSince(since: String, limit: Int): List<CustomWordbookItemEntity>

    @Upsert
    suspend fun upsert(item: CustomWordbookItemEntity)

    @Upsert
    suspend fun upsertAll(items: List<CustomWordbookItemEntity>)

    @Query("DELETE FROM custom_wordbook_item WHERE user_id != :userId")
    suspend fun deleteOtherUsers(userId: String)
}

@Dao
interface ReadingArticleDao {
    @Query("SELECT * FROM reading_article WHERE is_deleted = 0 ORDER BY created_at DESC")
    fun observeSaved(): Flow<List<ReadingArticleEntity>>

    @Query("SELECT * FROM reading_article WHERE id = :id")
    suspend fun getById(id: String): ReadingArticleEntity?

    @Query("SELECT id, updated_at, sync_state FROM reading_article")
    suspend fun getAllMeta(): List<LocalRowMeta>

    @Query("SELECT * FROM reading_article WHERE sync_state = 'PENDING' LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<ReadingArticleEntity>

    @Query("SELECT * FROM reading_article WHERE updated_at > :since ORDER BY updated_at ASC LIMIT :limit")
    suspend fun updatedSince(since: String, limit: Int): List<ReadingArticleEntity>

    @Upsert
    suspend fun upsert(item: ReadingArticleEntity)

    @Upsert
    suspend fun upsertAll(items: List<ReadingArticleEntity>)

    /** 只清理其他账号保存的私有短文，公共短文（is_saved=0）保留 */
    @Query("DELETE FROM reading_article WHERE user_id != :userId AND is_saved = 1")
    suspend fun deleteOtherUserSaved(userId: String)
}

@Dao
interface StudyRecordDao {
    @Query("SELECT * FROM study_record WHERE is_deleted = 0 ORDER BY study_date DESC, created_at DESC LIMIT 1000")
    fun observeRecent(): Flow<List<StudyRecordEntity>>

    @Query("SELECT * FROM study_record WHERE study_date = :date AND is_deleted = 0")
    fun observeByDate(date: String): Flow<List<StudyRecordEntity>>

    @Query("SELECT * FROM study_record WHERE is_deleted = 0 ORDER BY study_date DESC LIMIT 1000")
    suspend fun allActive(): List<StudyRecordEntity>

    @Query("SELECT * FROM study_record WHERE study_date = :date AND action = 'checkin' AND is_deleted = 0 LIMIT 1")
    suspend fun todayCheckIn(date: String): StudyRecordEntity?

    @Query("SELECT id, updated_at, sync_state FROM study_record")
    suspend fun getAllMeta(): List<LocalRowMeta>

    @Query("SELECT * FROM study_record WHERE sync_state = 'PENDING' LIMIT :limit")
    suspend fun pending(limit: Int = 200): List<StudyRecordEntity>

    @Query("SELECT * FROM study_record WHERE updated_at > :since ORDER BY updated_at ASC LIMIT :limit")
    suspend fun updatedSince(since: String, limit: Int): List<StudyRecordEntity>

    @Upsert
    suspend fun upsert(item: StudyRecordEntity)

    @Upsert
    suspend fun upsertAll(items: List<StudyRecordEntity>)

    @Query("DELETE FROM study_record WHERE user_id != :userId")
    suspend fun deleteOtherUsers(userId: String)
}

@Dao
interface SyncErrorDao {
    @Query("SELECT * FROM sync_error_log ORDER BY created_at DESC LIMIT 100")
    fun observeRecent(): Flow<List<SyncErrorEntity>>

    @Query("SELECT * FROM sync_error_log WHERE sync_state = 'PENDING' LIMIT :limit")
    suspend fun pending(limit: Int = 50): List<SyncErrorEntity>

    @Upsert
    suspend fun upsert(item: SyncErrorEntity)

    @Query("UPDATE sync_error_log SET sync_state = :state WHERE id = :id")
    suspend fun setSyncState(id: String, state: String)

    @Query("DELETE FROM sync_error_log WHERE user_id != :userId")
    suspend fun deleteOtherUsers(userId: String)
}

@Dao
interface MetaDao {
    @Query("SELECT * FROM local_sync_cursor WHERE table_name = :tableName")
    suspend fun cursor(tableName: String): SyncCursorEntity?

    @Upsert
    suspend fun saveCursor(cursor: SyncCursorEntity)

    @Query("SELECT value FROM local_prefs WHERE `key` = :key")
    suspend fun pref(key: String): String?

    @Query("SELECT value FROM local_prefs WHERE `key` = :key")
    fun observePref(key: String): Flow<String?>

    @Upsert
    suspend fun savePref(pref: LocalPrefsEntity)

    /** 检测本地是否残留其他账号的私有数据（换账号后需要一次性清理） */
    @Query(
        "SELECT (SELECT COUNT(*) FROM user_word WHERE user_id != :userId)" +
            " + (SELECT COUNT(*) FROM custom_wordbook WHERE user_id != :userId)" +
            " + (SELECT COUNT(*) FROM custom_wordbook_item WHERE user_id != :userId)" +
            " + (SELECT COUNT(*) FROM reading_article WHERE user_id != :userId AND is_saved = 1)" +
            " + (SELECT COUNT(*) FROM study_record WHERE user_id != :userId)" +
            " + (SELECT COUNT(*) FROM sync_error_log WHERE user_id != :userId)" +
            " + (SELECT COUNT(*) FROM word_item WHERE owner_id IS NOT NULL AND owner_id != :userId)"
    )
    suspend fun countOtherUserRows(userId: String): Int

    /** 换账号后重置用户私有表游标，让当前账号重新全量拉取；公共词库游标保留 */
    @Query("DELETE FROM local_sync_cursor WHERE table_name NOT IN ('word_lib', 'word_item')")
    suspend fun resetUserCursors()

    /** 换账号后清除断点续学等学习状态 */
    @Query("DELETE FROM local_prefs WHERE `key` IN ('study_session', 'study_source', 'study_mode')")
    suspend fun clearStudyPrefs()
}
