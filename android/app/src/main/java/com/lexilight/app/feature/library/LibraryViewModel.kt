package com.lexilight.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.ActiveLib
import com.lexilight.app.core.nowIso
import com.lexilight.app.data.local.CustomWordbookEntity
import com.lexilight.app.data.local.CustomWordbookItemEntity
import com.lexilight.app.data.local.SyncState
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.domain.sm2.SM2
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 词库学习进度：已学（接触过，含学习中/熟悉/已掌握）/ 总词数 */
data class LibProgress(val studied: Int, val total: Int)

class LibraryViewModel : ViewModel() {
    private val db = SupabaseModule.db
    val libs = db.wordLibDao().observeActive()
    val books = db.wordbookDao().observeActive()

    /** 直接观察 Room 数据表，学完任意单词后进度条自动实时刷新 */
    val progress: StateFlow<Map<String, LibProgress>> =
        combine(db.wordItemDao().observeLibTotals(), db.userWordDao().observeLibStudied()) { totals, studied ->
            val studiedMap = studied.associate { it.word_lib_id to it.studied }
            totals.associate { it.word_lib_id to LibProgress(studiedMap[it.word_lib_id] ?: 0, it.total) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val activeLibId: StateFlow<String?> = db.metaDao().observePref(ActiveLib.KEY)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun selectLib(libId: String) = viewModelScope.launch {
        ActiveLib.select(db, libId)
        com.lexilight.app.core.StudyLaunch.start(db, "library")
    }

    fun createBook(name: String, description: String, coverPath: String? = null) = viewModelScope.launch {
        val session = SupabaseModule.sessionStore.current() ?: return@launch
        db.wordbookDao().upsert(
            CustomWordbookEntity(
                user_id = session.userId, name = name.trim(), description = description.trim(),
                cover_path = coverPath, sync_state = SyncState.PENDING
            )
        )
        SupabaseModule.syncManager.syncNow()
    }

    /** 手动添加生词：写入 word_item(owner_id=自己) + user_word + 可选关联词本 */
    fun addWord(word: String, meaning: String, phonetic: String = "", bookId: String? = null) =
        viewModelScope.launch { addWordInternal(word, meaning, phonetic, bookId) }

    private suspend fun addWordInternal(word: String, meaning: String, phonetic: String = "", bookId: String? = null) {
        val session = SupabaseModule.sessionStore.current() ?: return
        val clean = word.trim().lowercase()
        if (clean.isBlank()) return
        val matches = db.wordItemDao().search(clean).filter { it.word.equals(clean, ignoreCase = true) }
        val existing = matches.firstOrNull { it.owner_id == session.userId } ?: matches.firstOrNull { it.owner_id == null }
        val item = existing ?: WordItemEntity(
            owner_id = session.userId,
            word = clean,
            meaning_zh = meaning.trim(),
            phonetic_us = phonetic.trim(),
            sync_state = SyncState.PENDING
        ).also { db.wordItemDao().upsertAll(listOf(it)) }
        if (db.userWordDao().getByWordItem(item.id) == null) {
            db.userWordDao().upsert(SM2.newRecord(session.userId, item.id))
        }
        if (bookId != null) {
            db.wordbookItemDao().upsert(
                CustomWordbookItemEntity(
                    user_id = session.userId, wordbook_id = bookId,
                    word_item_id = item.id, sync_state = SyncState.PENDING
                )
            )
        }
        SupabaseModule.syncManager.syncNow()
    }

    /** 粘贴文本批量导入：每行 "word,中文释义" 或 "word 中文释义" */
    fun importText(text: String, bookId: String? = null, onDone: (Int) -> Unit = {}) = viewModelScope.launch {
        var count = 0
        text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
            val parts = line.split(Regex("[,，\\t]"), limit = 2)
            val word = parts[0].trim()
            val meaning = parts.getOrNull(1)?.trim() ?: ""
            if (word.isNotEmpty() && word.contains(Regex("^[A-Za-z][A-Za-z\\s'-]*$"))) {
                addWordInternal(word, meaning, bookId = bookId)
                count++
            }
        }
        SupabaseModule.syncManager.syncNow()
        onDone(count)
    }

    fun toggleFavorite(wordItemId: String) = viewModelScope.launch {
        val uw = db.userWordDao().getByWordItem(wordItemId)
        if (uw != null) {
            db.userWordDao().upsert(uw.copy(is_favorite = !uw.is_favorite, updated_at = nowIso(), sync_state = SyncState.PENDING))
        } else {
            val session = SupabaseModule.sessionStore.current() ?: return@launch
            db.userWordDao().upsert(SM2.newRecord(session.userId, wordItemId).copy(is_favorite = true))
        }
        SupabaseModule.syncManager.syncNow()
    }
}
