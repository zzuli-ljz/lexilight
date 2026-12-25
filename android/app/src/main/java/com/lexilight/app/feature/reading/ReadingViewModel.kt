package com.lexilight.app.feature.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.nowIso
import com.lexilight.app.data.local.ReadingArticleEntity
import com.lexilight.app.data.local.SyncState
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.domain.sm2.SM2
import kotlinx.coroutines.launch

class ReadingViewModel : ViewModel() {
    private val db = SupabaseModule.db
    val articles = db.articleDao().observeSaved()

    fun saveArticle(article: ReadingArticleEntity) = viewModelScope.launch {
        val session = SupabaseModule.sessionStore.current() ?: return@launch
        if (article.is_saved) return@launch
        // 公共短文 / 内置示例：另存一份带新 id 的收藏副本，避免改动公共行本身
        db.articleDao().upsert(
            article.copy(
                id = java.util.UUID.randomUUID().toString(),
                user_id = session.userId,
                is_saved = true,
                created_at = nowIso(),
                updated_at = nowIso(),
                sync_state = SyncState.PENDING
            )
        )
        SupabaseModule.syncManager.syncNow()
    }

    /**
     * 阅读点词加入收藏夹。
     * 优先复用词库里已有的公共词条（或弹层命中的词条），只有词库完全没有该词时才新建本地自定义词条，
     * 并把 user_word.is_favorite 置为 true，保证「收藏」页立即可见。
     */
    fun addToWordbook(word: String, wordItemId: String? = null, meaning: String = "", phonetic: String = "") =
        viewModelScope.launch {
            val session = SupabaseModule.sessionStore.current() ?: return@launch
            val clean = word.trim()
            if (clean.isEmpty()) return@launch

            val existingWord = wordItemId?.let { db.wordItemDao().getById(it) }
                ?: pickExistingWord(session.userId, clean)
                ?: WordItemEntity(
                    owner_id = session.userId,
                    word = clean.lowercase(),
                    meaning_zh = meaning,
                    phonetic_us = phonetic,
                    sync_state = SyncState.PENDING
                ).also { db.wordItemDao().upsertAll(listOf(it)) }

            val current = db.userWordDao().getByWordItem(existingWord.id)
            val record = if (current != null) {
                current.copy(
                    is_favorite = true,
                    updated_at = nowIso(),
                    sync_state = SyncState.PENDING
                )
            } else {
                SM2.newRecord(session.userId, existingWord.id, existingWord.difficulty_level)
                    .copy(is_favorite = true)
            }
            db.userWordDao().upsert(record)
            SupabaseModule.syncManager.syncNow()
        }

    /** 在本地词表里找同名词条：优先公共词条，其次自己的自定义词条 */
    private suspend fun pickExistingWord(userId: String, word: String): WordItemEntity? {
        val exact = db.wordItemDao().search(word).filter { it.word.equals(word, ignoreCase = true) }
        return exact.firstOrNull { it.owner_id == null } ?: exact.firstOrNull { it.owner_id == userId }
    }
}
