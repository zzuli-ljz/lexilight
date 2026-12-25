package com.lexilight.app.feature.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.ActiveLib
import com.lexilight.app.core.nowIso
import com.lexilight.app.core.todayDate
import com.lexilight.app.data.local.StudyRecordEntity
import com.lexilight.app.data.local.SyncState
import com.lexilight.app.data.local.UserWordEntity
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.local.WordOption
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.domain.sm2.SM2
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class StudyCard(val word: WordItemEntity, val userWord: UserWordEntity)

data class StudyOption(val text: String, val isCorrect: Boolean)

enum class PromptType { WORD_TO_MEANING, MEANING_TO_WORD }

enum class AnswerState { IDLE, CORRECT, WRONG }

data class StudyUiState(
    val loading: Boolean = true,
    val queue: List<StudyCard> = emptyList(),
    val options: List<StudyOption> = emptyList(),
    val promptType: PromptType = PromptType.WORD_TO_MEANING,
    val answerState: AnswerState = AnswerState.IDLE,
    val selectedText: String? = null,
    val total: Int = 0,
    val answered: Int = 0,
    val correct: Int = 0,
    val wrong: Int = 0,
    val newCount: Int = 0,
    val reviewCount: Int = 0,
    val lastWord: WordItemEntity? = null,
    val finished: Boolean = false,
    val checkInShown: Boolean = false,
    val streakDays: Int = 0,
    val activeLibName: String = ""
) {
    val current: StudyCard? get() = queue.firstOrNull()
}

/** 断点续学会话快照（仅本地） */
@Serializable
private data class SavedSession(
    val libId: String,
    val date: String,
    val queueIds: List<String>,
    val cursor: Int,
    val correct: Int,
    val wrong: Int,
    val newCount: Int,
    val reviewCount: Int
)

private val sessionJson = Json { ignoreUnknownKeys = true }

class StudyViewModel : ViewModel() {
    private val db = SupabaseModule.db
    private val prefs = db.metaDao()
    private val _ui = MutableStateFlow(StudyUiState())
    val ui: StateFlow<StudyUiState> = _ui.asStateFlow()
    private var sessionStartedAt = System.currentTimeMillis()
    private var optionPool: List<WordOption> = emptyList()
    private var batchIds: List<String> = emptyList()
    private var activeLibId: String = ""

    fun loadSession(ignoreQuota: Boolean = false) = viewModelScope.launch {
        _ui.value = StudyUiState(loading = true)
        val session = SupabaseModule.sessionStore.current() ?: return@launch
        val libId = ActiveLib.resolve(db) ?: run {
            _ui.value = StudyUiState(loading = false)
            return@launch
        }
        activeLibId = libId
        val libName = db.wordLibDao().getById(libId)?.name.orEmpty()
        val remoteCfg = com.lexilight.app.core.RemoteConfigManager.config.value
        val dailyNew = prefs.pref("daily_new")?.toIntOrNull() ?: remoteCfg.dailyNewDefault
        val dailyReview = prefs.pref("daily_review")?.toIntOrNull() ?: remoteCfg.dailyReviewDefault
        val today = todayDate()

        optionPool = db.wordItemDao().optionPool(libId).ifEmpty {
            db.wordItemDao().getByLibs(listOf(libId)).filter { it.meaning_zh.isNotBlank() }
                .map { WordOption(it.id, it.word, it.meaning_zh) }
        }

        // 优先恢复今天未完成的同一词库会话
        val restored = prefs.pref(SESSION_KEY)?.let { raw ->
            runCatching { sessionJson.decodeFromString<SavedSession>(raw) }.getOrNull()
        }
        if (!ignoreQuota && restored != null && restored.libId == libId && restored.date == today &&
            restored.cursor in 0 until restored.queueIds.size
        ) {
            val wordMap = db.wordItemDao().getByIds(restored.queueIds).associateBy { it.id }
            val uwMap = db.userWordDao().allActive().associateBy { it.word_item_id }
            val queue = restored.queueIds.drop(restored.cursor).mapNotNull { id ->
                val w = wordMap[id] ?: return@mapNotNull null
                val uw = uwMap[id] ?: SM2.newRecord(session.userId, id, w.difficulty_level).also { db.userWordDao().upsert(it) }
                StudyCard(w, uw)
            }
            if (queue.isNotEmpty()) {
                batchIds = restored.queueIds
                sessionStartedAt = System.currentTimeMillis()
                val type = if (restored.cursor % 2 == 0) PromptType.WORD_TO_MEANING else PromptType.MEANING_TO_WORD
                _ui.value = StudyUiState(
                    loading = false, queue = queue,
                    options = buildOptions(queue.first().word, type),
                    promptType = type,
                    total = restored.queueIds.size, answered = restored.cursor,
                    correct = restored.correct, wrong = restored.wrong,
                    newCount = restored.newCount, reviewCount = restored.reviewCount,
                    activeLibName = libName
                )
                return@launch
            }
        }

        // 新建一批：最多 20 张，按今日剩余配额与实际可用的到期复习取数，不硬凑复习量
        val records = db.studyRecordDao().allActive()
        val todayNewDone = records.count { it.study_date == today && it.action == "new" }
        val todayReviewDone = records.count { it.study_date == today && it.action == "review" }
        val remainNew = if (ignoreQuota) 20 else (dailyNew - todayNewDone).coerceAtLeast(0)
        val remainReview = if (ignoreQuota) 8 else (dailyReview - todayReviewDone).coerceAtLeast(0)

        val libWords = db.wordItemDao().getByLibs(listOf(libId)).filter { !it.is_deleted }
        val libWordMap = libWords.associateBy { it.id }
        val existing = db.userWordDao().allActive().associateBy { it.word_item_id }

        val reviewTake = minOf(8, remainReview)
        val due = db.userWordDao().dueReviews(nowIso(), dailyReview * 5)
            .filter { it.word_item_id in libWordMap && it.mastery_status != "new" }
            .take(reviewTake)
        // 复习不足时用新词补足到本轮上限，但绝不硬凑不存在的复习词
        val newTake = minOf(remainNew, 20 - due.size)
        val toCreate = libWords
            .filter { !existing.containsKey(it.id) && it.meaning_zh.isNotBlank() }
            .take(newTake)
            .map { SM2.newRecord(session.userId, it.id, it.difficulty_level) }
        toCreate.forEach { db.userWordDao().upsert(it) }
        val newWords = (toCreate + db.userWordDao().newWords(dailyNew * 2).filter { it.word_item_id in libWordMap })
            .distinctBy { it.word_item_id }.take(newTake)

        val newCards = newWords.mapNotNull { uw -> libWordMap[uw.word_item_id]?.let { StudyCard(it, uw) } }
        val reviewCards = due.mapNotNull { uw -> libWordMap[uw.word_item_id]?.let { StudyCard(it, uw) } }

        val queue = mutableListOf<StudyCard>()
        var ni = 0; var ri = 0
        while (ni < newCards.size || ri < reviewCards.size) {
            repeat(2) { if (ni < newCards.size) queue.add(newCards[ni++]) }
            if (ri < reviewCards.size) queue.add(reviewCards[ri++])
        }
        batchIds = queue.map { it.word.id }
        sessionStartedAt = System.currentTimeMillis()
        if (batchIds.isNotEmpty()) {
            saveSession(0, 0, 0, newCards.size, reviewCards.size)
        } else {
            prefs.savePref(com.lexilight.app.data.local.LocalPrefsEntity(SESSION_KEY, ""))
        }
        val firstType = PromptType.WORD_TO_MEANING
        _ui.value = StudyUiState(
            loading = false,
            queue = queue,
            options = queue.firstOrNull()?.let { buildOptions(it.word, firstType) } ?: emptyList(),
            promptType = firstType,
            total = queue.size,
            newCount = newCards.size,
            reviewCount = reviewCards.size,
            activeLibName = libName
        )
    }

    /** 四选一作答：正确停 1 秒自动下一词；错误翻转显示全部内容 */
    fun choose(text: String) = viewModelScope.launch {
        val state = _ui.value
        if (state.answerState != AnswerState.IDLE) return@launch
        val option = state.options.firstOrNull { it.text == text } ?: return@launch
        _ui.value = state.copy(
            answerState = if (option.isCorrect) AnswerState.CORRECT else AnswerState.WRONG,
            selectedText = text,
            correct = state.correct + (if (option.isCorrect) 1 else 0),
            wrong = state.wrong + (if (option.isCorrect) 0 else 1)
        )
    }

    /** 提交 SM2 结果并切换到下一张卡片，同时保存断点 */
    fun submit(quality: Int) = viewModelScope.launch {
        val state = _ui.value
        val card = state.current ?: return@launch
        val session = SupabaseModule.sessionStore.current() ?: return@launch
        val updated = SM2.review(card.userWord, quality)
        db.userWordDao().upsert(updated)
        db.studyRecordDao().upsert(
            StudyRecordEntity(
                user_id = session.userId,
                study_date = todayDate(),
                action = if (card.userWord.mastery_status == "new") "new" else "review",
                word_item_id = card.word.id,
                quality = quality,
                studied_seconds = ((System.currentTimeMillis() - sessionStartedAt) / 1000).toInt(),
                sync_state = SyncState.PENDING
            )
        )
        val nextQueue = state.queue.drop(1)
        val answered = state.answered + 1
        val finished = nextQueue.isEmpty()
        var checkInShown = false
        val streak = computeStreak()
        if (finished) {
            prefs.savePref(com.lexilight.app.data.local.LocalPrefsEntity(SESSION_KEY, ""))
            val todayCheckIn = db.studyRecordDao().todayCheckIn(todayDate())
            if (todayCheckIn == null) {
                db.studyRecordDao().upsert(
                    StudyRecordEntity(
                        user_id = session.userId,
                        study_date = todayDate(),
                        action = "checkin",
                        sync_state = SyncState.PENDING
                    )
                )
                checkInShown = true
            }
        } else {
            saveSession(answered, state.correct, state.wrong, state.newCount, state.reviewCount)
        }
        val nextCard = nextQueue.firstOrNull()
        val nextType = if (answered % 2 == 0) PromptType.WORD_TO_MEANING else PromptType.MEANING_TO_WORD
        _ui.value = state.copy(
            queue = nextQueue,
            options = nextCard?.let { buildOptions(it.word, nextType) } ?: emptyList(),
            promptType = nextType,
            answerState = AnswerState.IDLE,
            selectedText = null,
            lastWord = card.word,
            answered = answered,
            finished = finished,
            checkInShown = checkInShown,
            streakDays = if (checkInShown) streak + 1 else streak
        )
        SupabaseModule.syncManager.syncNow()
    }

    private suspend fun saveSession(cursor: Int, correct: Int, wrong: Int, newCount: Int, reviewCount: Int) {
        val snap = SavedSession(
            libId = activeLibId,
            date = todayDate(),
            queueIds = batchIds,
            cursor = cursor,
            correct = correct,
            wrong = wrong,
            newCount = newCount,
            reviewCount = reviewCount
        )
        prefs.savePref(com.lexilight.app.data.local.LocalPrefsEntity(SESSION_KEY, sessionJson.encodeToString(SavedSession.serializer(), snap)))
    }

    /** 从同词库随机取 3 个不重复干扰项，两种题型交替出现 */
    private fun buildOptions(word: WordItemEntity, type: PromptType): List<StudyOption> {
        val correct = when (type) {
            PromptType.WORD_TO_MEANING -> shortMeaning(word.meaning_zh.ifBlank { word.word })
            PromptType.MEANING_TO_WORD -> word.word.trim()
        }
        val used = mutableSetOf(correct.lowercase())
        val distractors = mutableListOf<String>()
        val candidates = optionPool.shuffled()
        for (item in candidates) {
            if (distractors.size >= 3) break
            if (item.id == word.id) continue
            val text = when (type) {
                PromptType.WORD_TO_MEANING -> shortMeaning(item.meaning_zh)
                PromptType.MEANING_TO_WORD -> item.word.trim()
            }
            if (text.isBlank() || !used.add(text.lowercase())) continue
            distractors.add(text)
        }
        return (listOf(correct) + distractors).shuffled().map { StudyOption(it, it == correct) }
    }

    private fun shortMeaning(raw: String): String {
        val first = raw.split("；", ";", "\n", "。").firstOrNull()?.trim().orEmpty()
        return if (first.length > 24) first.take(24) + "…" else first
    }

    private suspend fun computeStreak(): Int {
        val dates = db.studyRecordDao().allActive()
            .filter { it.action == "checkin" && !it.is_deleted }
            .map { it.study_date }.toSet()
        var cursor = java.time.LocalDate.now()
        if (cursor.toString() !in dates) cursor = cursor.minusDays(1)
        var n = 0
        while (cursor.toString() in dates) {
            n++
            cursor = cursor.minusDays(1)
        }
        return n
    }

    fun toggleFavorite() = viewModelScope.launch {
        val card = _ui.value.current ?: return@launch
        val updated = card.userWord.copy(
            is_favorite = !card.userWord.is_favorite,
            updated_at = nowIso(),
            sync_state = SyncState.PENDING
        )
        db.userWordDao().upsert(updated)
        _ui.value = _ui.value.copy(
            queue = _ui.value.queue.mapIndexed { index, c -> if (index == 0) c.copy(userWord = updated) else c }
        )
    }

    fun dismissCheckIn() { _ui.value = _ui.value.copy(checkInShown = false) }

    companion object {
        private const val SESSION_KEY = "study_session"
    }
}
