package com.lexilight.app.feature.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.nowIso
import com.lexilight.app.data.local.SyncState
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.domain.sm2.SM2
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FavoritesViewModel : ViewModel() {
    private val db = SupabaseModule.db
    val favorites: StateFlow<List<WordItemEntity>> = db.wordItemDao().observeFavorites()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun removeFavorite(wordItemId: String) = viewModelScope.launch {
        val uw = db.userWordDao().getByWordItem(wordItemId)
        if (uw != null) {
            db.userWordDao().upsert(uw.copy(is_favorite = false, updated_at = nowIso(), sync_state = SyncState.PENDING))
        }
        SupabaseModule.syncManager.syncNow()
    }

    fun addFavorite(wordItemId: String) = viewModelScope.launch {
        val session = SupabaseModule.sessionStore.current() ?: return@launch
        val uw = db.userWordDao().getByWordItem(wordItemId)
        if (uw != null) {
            db.userWordDao().upsert(uw.copy(is_favorite = true, updated_at = nowIso(), sync_state = SyncState.PENDING))
        } else {
            val word = db.wordItemDao().getById(wordItemId) ?: return@launch
            db.userWordDao().upsert(SM2.newRecord(session.userId, wordItemId, word.difficulty_level).copy(is_favorite = true))
        }
        SupabaseModule.syncManager.syncNow()
    }
}
