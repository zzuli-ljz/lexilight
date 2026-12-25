package com.lexilight.app.feature.dictionary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.nowIso
import com.lexilight.app.data.local.SyncState
import com.lexilight.app.data.local.UserWordEntity
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.domain.sm2.SM2
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WordDetailUiState(
    val loading: Boolean = true,
    val word: WordItemEntity? = null,
    val userWord: UserWordEntity? = null
)

class WordDetailViewModel : ViewModel() {
    private val db = SupabaseModule.db
    private val _ui = MutableStateFlow(WordDetailUiState())
    val ui: StateFlow<WordDetailUiState> = _ui.asStateFlow()

    fun load(wordId: String) = viewModelScope.launch {
        val word = db.wordItemDao().getById(wordId)
        val userWord = db.userWordDao().getByWordItem(wordId)
        _ui.value = WordDetailUiState(loading = false, word = word, userWord = userWord)
    }

    fun toggleFavorite() = viewModelScope.launch {
        val w = _ui.value.userWord
        if (w == null) {
            val session = SupabaseModule.sessionStore.current() ?: return@launch
            val word = _ui.value.word ?: return@launch
            val created = SM2.newRecord(session.userId, word.id, word.difficulty_level)
                .copy(is_favorite = true)
            db.userWordDao().upsert(created)
            _ui.value = _ui.value.copy(userWord = created)
            SupabaseModule.syncManager.syncNow()
        } else {
            val updated = w.copy(is_favorite = !w.is_favorite, updated_at = nowIso(), sync_state = SyncState.PENDING)
            db.userWordDao().upsert(updated)
            _ui.value = _ui.value.copy(userWord = updated)
            SupabaseModule.syncManager.syncNow()
        }
    }

    fun addToStudy() = viewModelScope.launch {
        val session = SupabaseModule.sessionStore.current() ?: return@launch
        val word = _ui.value.word ?: return@launch
        if (_ui.value.userWord != null) return@launch
        val created = SM2.newRecord(session.userId, word.id, word.difficulty_level)
        db.userWordDao().upsert(created)
        _ui.value = _ui.value.copy(userWord = created)
        SupabaseModule.syncManager.syncNow()
    }
}
