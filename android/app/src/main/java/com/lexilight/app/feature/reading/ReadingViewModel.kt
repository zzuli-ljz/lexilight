package com.lexilight.app.feature.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.WordLookup
import com.lexilight.app.core.nowIso
import com.lexilight.app.data.local.ReadingArticleEntity
import com.lexilight.app.data.local.SyncState
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.domain.sm2.SM2
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 文章中每个词的掌握状态，用于高亮区分生词 / 已学 / 已收藏 */
data class ReadingWordStates(
    val learned: Set<String> = emptySet(),
    val favorites: Set<String> = emptySet()
)

class ReadingViewModel : ViewModel() {
    private val db = SupabaseModule.db
    val articles = db.articleDao().observeSaved()
    private val _wordStates = MutableStateFlow(ReadingWordStates())
    val wordStates: StateFlow<ReadingWordStates> = _wordStates.asStateFlow()

    init { refreshWordStates() }

    fun refreshWordStates() = viewModelScope.launch {
        val words = db.wordItemDao().allActive().associateBy { it.id }
        val records = db.userWordDao().allActive()
        val learnedSet = mutableSetOf<String>()
        val favoritesSet = mutableSetOf<String>()
        records.forEach { r ->
            val item = words[r.word_item_id] ?: return@forEach
            val variants = variantsOf(item.word, item.forms_json)
            if (r.mastery_status != "new") learnedSet += variants
            if (r.is_favorite) favoritesSet += variants
        }
        _wordStates.value = ReadingWordStates(learned = learnedSet, favorites = favoritesSet)
    }

    /** 已学 / 已收藏状态应覆盖其常见词形，使正文与本篇生词表中的变形词同步高亮 */
    private fun variantsOf(word: String, formsJson: String?): Set<String> {
        val out = mutableSetOf(word.lowercase())
        if (!formsJson.isNullOrBlank()) {
            try {
                val arr = org.json.JSONArray(formsJson)
                for (i in 0 until arr.length()) {
                    val v = arr.optJSONObject(i)?.optString("value").orEmpty()
                    if (v.isNotBlank()) out += v.lowercase()
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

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
            addOne(word, wordItemId, meaning, phonetic)
            refreshWordStates()
        }

    /** 本篇生词表批量加入收藏，只在最后统一同步一次 */
    fun addWordsToWordbook(words: List<String>) = viewModelScope.launch {
        words.forEach { addOne(it, sync = false) }
        refreshWordStates()
        SupabaseModule.syncManager.syncNow()
    }

    private suspend fun addOne(
        word: String,
        wordItemId: String? = null,
        meaning: String = "",
        phonetic: String = "",
        sync: Boolean = true
    ) {
        val session = SupabaseModule.sessionStore.current() ?: return
        val clean = word.trim()
        if (clean.isEmpty()) return

        val localMatch = WordLookup.findLocal(clean)
        val existingWord = wordItemId?.let { db.wordItemDao().getById(it) }
            ?: localMatch.first
            ?: WordItemEntity(
                owner_id = session.userId,
                word = localMatch.second ?: clean.lowercase(),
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
        if (sync) SupabaseModule.syncManager.syncNow()
    }
}
