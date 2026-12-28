package com.lexilight.app.feature.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.ActiveLib
import com.lexilight.app.core.RemoteConfigManager
import com.lexilight.app.core.StudyLaunch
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

/** 学习来源：公共词库 / 自定义生词本 / 收藏夹 / 易错词 */
enum class StudySource(val key: String, val label: String) {
    LIBRARY("library", "词库"),
    BOOK("book", "生词本"),
    FAVORITES("favorites", "收藏"),
    WRONG("wrong", "易错词");

    companion object {
        fun from(spec: String): Pair<StudySource, String> {
            val raw = spec.substringBefore(":")
            val source = values().firstOrNull { it.key == raw } ?: LIBRARY
            return source to (if (source == BOOK) spec.substringAfter(":", "") else "")
        }
    }
}

/** 练习模式：四选一 / 拼写 / 例句填空 */
enum class StudyMode(val key: String, val label: String) {
    CHOICE("choice", "四选一"),
    SPELLING("spelling", "拼写"),
    CLOZE("cloze", "例句填空");

    companion object {
        fun from(key: String): StudyMode = values().firstOrNull { it.key == key } ?: CHOICE
    }
}

enum class PromptType { WORD_TO_MEANING, MEANING_TO_WORD }

enum class AnswerState { IDLE, CORRECT, WRONG }

/** 例句 / 搭配挖空题干 */
data class ClozePrompt(val sentence: String, val zh: String, val answer: String, val fromPhrase: Boolean = false)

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
    val activeLibName: String = "",
    val source: StudySource = StudySource.LIBRARY,
    val mode: StudyMode = StudyMode.CHOICE,
    val cloze: ClozePrompt? = null,
    val spellingInput: String = "",
    val spellingHint: Boolean = false,
    val emptyReason: String = ""
) {
    val current: StudyCard? get() = queue.firstOrNull()
    /** 挖空题需要可用例句与 4 个选项，条件不满足时自动退回四选一 */
    val effectiveMode: StudyMode get() = when {
        mode == StudyMode.CLOZE && cloze != null && options.size >= 4 -> StudyMode.CLOZE
        mode == StudyMode.CLOZE -> StudyMode.CHOICE
        else -> mode
    }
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
    val reviewCount: Int,
    val source: String = "library",
    val mode: String = "choice"
)

@Serializable private data class ExRow(val en: String = "", val zh: String = "")
@Serializable private data class PhraseRow(val phrase: String = "", val zh: String = "")

private val cardJson = Json { ignoreUnknownKeys = true }
private inline fun <reified T> parseCardList(raw: String): List<T> =
    runCatching { cardJson.decodeFromString<List<T>>(raw) }.getOrDefault(emptyList())

class StudyViewModel : ViewModel() {
    private val db = SupabaseModule.db
    private val prefs = db.metaDao()
    private val _ui = MutableStateFlow(StudyUiState())
    val ui: StateFlow<StudyUiState> = _ui.asStateFlow()
    private var sessionStartedAt = System.currentTimeMillis()
    private var optionPool: List<WordOption> = emptyList()
    private var batchIds: List<String> = emptyList()
    private var activeLibId: String = ""
    private var currentSourceSpec: String = "library"

    fun loadSession(ignoreQuota: Boolean = false) = viewModelScope.launch {
        _ui.value = StudyUiState(loading = true)
        val session = SupabaseModule.sessionStore.current() ?: return@launch
        val sourceSpec = StudyLaunch.source(db)
        val (source, bookId) = StudySource.from(sourceSpec)
        val mode = StudyMode.from(StudyLaunch.mode(db))
        currentSourceSpec = sourceSpec
        val today = todayDate()

        // 1) 解析当前来源的词表
        val pool: List<WordItemEntity>
        val sourceName: String
        when (source) {
            StudySource.LIBRARY -> {
                val libId = ActiveLib.resolve(db) ?: run {
                    _ui.value = StudyUiState(loading = false, source = source, mode = mode, emptyReason = "请先选择一个词库")
                    return@launch
                }
                activeLibId = libId
                pool = db.wordItemDao().getByLibs(listOf(libId)).filter { !it.is_deleted && it.meaning_zh.isNotBlank() }
                sourceName = db.wordLibDao().getById(libId)?.name.orEmpty()
            }
            StudySource.BOOK -> {
                val ids = db.wordbookItemDao().byBook(bookId).filter { !it.is_deleted }.map { it.word_item_id }
                pool = db.wordItemDao().getByIds(ids).filter { !it.is_deleted && it.meaning_zh.isNotBlank() }
                sourceName = db.wordbookDao().getById(bookId)?.name ?: "自定义词本"
            }
            StudySource.FAVORITES -> {
                pool = db.wordItemDao().favorites().filter { !it.is_deleted }
                sourceName = "我的收藏"
            }
            StudySource.WRONG -> {
                // 每个词取最近一条评分记录，仅保留最近一次答错（quality < 3）的词
                val latest = db.studyRecordDao().allActive()
                    .filter { it.quality != null && !it.word_item_id.isNullOrBlank() }
                    .groupBy { it.word_item_id.orEmpty() }
                    .mapValues { (_, rows) -> rows.maxByOrNull { it.created_at }!! }
                val wrongIds = latest.filter { it.value.quality!! < 3 }
                    .toList().sortedByDescending { it.second.created_at }.take(20).map { it.first }
                pool = db.wordItemDao().getByIds(wrongIds).filter { !it.is_deleted }
                sourceName = "易错词"
            }
        }
        if (pool.isEmpty()) {
            val hint = when (source) {
                StudySource.BOOK -> "这个词本还没有单词，先在词库页添加生词吧"
                StudySource.FAVORITES -> "还没有收藏的单词，阅读或查词时点星标即可加入"
                StudySource.WRONG -> "暂时没有易错词，答错的词会自动收进这里"
                StudySource.LIBRARY -> "所选词库暂无可用单词"
            }
            _ui.value = StudyUiState(loading = false, source = source, mode = mode, activeLibName = sourceName, emptyReason = hint)
            return@launch
        }

        optionPool = buildOptionPool(pool)

        // 2) 优先恢复今天未完成的同一来源、同一模式会话
        val restored = prefs.pref(SESSION_KEY)?.let { raw ->
            runCatching { cardJson.decodeFromString<SavedSession>(raw) }.getOrNull()
        }
        if (!ignoreQuota && restored != null && restored.source == sourceSpec && restored.mode == mode.key &&
            restored.date == today && restored.cursor in 0 until restored.queueIds.size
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
                val firstCloze = if (mode == StudyMode.CLOZE) buildCloze(queue.first().word) else null
                _ui.value = StudyUiState(
                    loading = false, queue = queue,
                    options = buildPromptOptions(queue.first().word, type, firstCloze),
                    promptType = type,
                    total = restored.queueIds.size, answered = restored.cursor,
                    correct = restored.correct, wrong = restored.wrong,
                    newCount = restored.newCount, reviewCount = restored.reviewCount,
                    activeLibName = sourceName, source = source, mode = mode,
                    cloze = firstCloze
                )
                return@launch
            }
        }

        // 3) 新建一批：公共词库走每日配额；专项来源不受配额与到期限制，直接安排来源词
        val poolMap = pool.associateBy { it.id }
        val existing = db.userWordDao().allActive().associateBy { it.word_item_id }
        val newCards: List<StudyCard>
        val reviewCards: List<StudyCard>
        if (source == StudySource.LIBRARY) {
            val records = db.studyRecordDao().allActive()
            val todayNewDone = records.count { it.study_date == today && it.action == "new" }
            val todayReviewDone = records.count { it.study_date == today && it.action == "review" }
            val dailyNew = prefs.pref("daily_new")?.toIntOrNull() ?: RemoteConfigManager.config.value.dailyNewDefault
            val dailyReview = prefs.pref("daily_review")?.toIntOrNull() ?: RemoteConfigManager.config.value.dailyReviewDefault
            val remainNew = if (ignoreQuota) 20 else (dailyNew - todayNewDone).coerceAtLeast(0)
            val remainReview = if (ignoreQuota) 60 else (dailyReview - todayReviewDone).coerceAtLeast(0)
            val due = db.userWordDao().dueReviews(nowIso(), dailyReview * 5)
                .filter { it.word_item_id in poolMap && it.mastery_status != "new" }
                .take(minOf(8, remainReview))
            val newTake = minOf(remainNew, 20 - due.size)
            val toCreate = pool.filter { !existing.containsKey(it.id) }.take(newTake)
                .map { SM2.newRecord(session.userId, it.id, it.difficulty_level) }
            toCreate.forEach { db.userWordDao().upsert(it) }
            val newWords = (toCreate + db.userWordDao().newWords(dailyNew * 2).filter { it.word_item_id in poolMap })
                .distinctBy { it.word_item_id }.take(newTake)
            newCards = newWords.mapNotNull { uw -> poolMap[uw.word_item_id]?.let { StudyCard(it, uw) } }
            reviewCards = due.mapNotNull { uw -> poolMap[uw.word_item_id]?.let { StudyCard(it, uw) } }
        } else {
            val cards = pool.take(20).mapNotNull { w ->
                val uw = existing[w.id] ?: SM2.newRecord(session.userId, w.id, w.difficulty_level)
                    .also { db.userWordDao().upsert(it) }
                StudyCard(w, uw)
            }
            newCards = cards.filter { it.userWord.mastery_status == "new" }
            reviewCards = cards.filter { it.userWord.mastery_status != "new" }
        }

        val queue = mutableListOf<StudyCard>()
        var ni = 0; var ri = 0
        while (ni < newCards.size || ri < reviewCards.size) {
            repeat(2) { if (ni < newCards.size) queue.add(newCards[ni++]) }
            if (ri < reviewCards.size) queue.add(reviewCards[ri++])
        }
        batchIds = queue.map { it.word.id }
        sessionStartedAt = System.currentTimeMillis()
        if (batchIds.isNotEmpty()) {
            saveSession(0, 0, 0, newCards.size, reviewCards.size, sourceSpec, mode)
        } else {
            prefs.savePref(com.lexilight.app.data.local.LocalPrefsEntity(SESSION_KEY, ""))
        }
        val first = queue.firstOrNull()
        val firstType = PromptType.WORD_TO_MEANING
        val firstCloze = if (mode == StudyMode.CLOZE) first?.let { buildCloze(it.word) } else null
        _ui.value = StudyUiState(
            loading = false,
            queue = queue,
            options = first?.let { buildPromptOptions(it.word, firstType, firstCloze) } ?: emptyList(),
            promptType = firstType,
            total = queue.size,
            newCount = newCards.size,
            reviewCount = reviewCards.size,
            activeLibName = sourceName,
            source = source,
            mode = mode,
            cloze = firstCloze
        )
    }

    /** 切换练习模式并重新加载当前来源 */
    fun switchMode(mode: StudyMode) = viewModelScope.launch {
        if (mode == _ui.value.mode) return@launch
        StudyLaunch.start(currentSourceSpec, mode.key)
        loadSession(ignoreQuota = false)
    }

    /** 四选一 / 例句填空作答 */
    fun choose(text: String) = viewModelScope.launch {
        val state = _ui.value
        if (state.answerState != AnswerState.IDLE) return@launch
        val correctText = if (state.effectiveMode == StudyMode.CLOZE) {
            state.cloze?.answer
        } else {
            state.options.firstOrNull { it.isCorrect }?.text
        } ?: return@launch
        val isCorrect = text.equals(correctText, ignoreCase = true)
        _ui.value = state.copy(
            answerState = if (isCorrect) AnswerState.CORRECT else AnswerState.WRONG,
            selectedText = text,
            correct = state.correct + (if (isCorrect) 1 else 0),
            wrong = state.wrong + (if (isCorrect) 0 else 1)
        )
    }

    fun updateSpellingInput(text: String) {
        val s = _ui.value
        if (s.answerState != AnswerState.IDLE) return
        _ui.value = s.copy(spellingInput = text)
    }

    fun toggleSpellingHint() {
        val s = _ui.value
        _ui.value = s.copy(spellingHint = !s.spellingHint)
    }

    /** 拼写题提交答案 */
    fun submitSpelling() = viewModelScope.launch {
        val state = _ui.value
        val card = state.current ?: return@launch
        if (state.answerState != AnswerState.IDLE) return@launch
        val typed = state.spellingInput.trim().lowercase()
        if (typed.isEmpty()) return@launch
        val isCorrect = typed == card.word.word.trim().lowercase()
        _ui.value = state.copy(
            answerState = if (isCorrect) AnswerState.CORRECT else AnswerState.WRONG,
            correct = state.correct + (if (isCorrect) 1 else 0),
            wrong = state.wrong + (if (isCorrect) 0 else 1)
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
            saveSession(answered, state.correct, state.wrong, state.newCount, state.reviewCount, currentSourceSpec, state.mode)
        }
        val nextCard = nextQueue.firstOrNull()
        val nextType = if (answered % 2 == 0) PromptType.WORD_TO_MEANING else PromptType.MEANING_TO_WORD
        val nextCloze = if (state.mode == StudyMode.CLOZE) nextCard?.let { buildCloze(it.word) } else null
        _ui.value = state.copy(
            queue = nextQueue,
            options = nextCard?.let { buildPromptOptions(it.word, nextType, nextCloze) } ?: emptyList(),
            promptType = nextType,
            answerState = AnswerState.IDLE,
            selectedText = null,
            spellingInput = "",
            spellingHint = false,
            cloze = nextCloze,
            lastWord = card.word,
            answered = answered,
            finished = finished,
            checkInShown = checkInShown,
            streakDays = if (checkInShown) streak + 1 else streak
        )
        SupabaseModule.syncManager.syncNow()
    }

    private suspend fun saveSession(
        cursor: Int, correct: Int, wrong: Int, newCount: Int, reviewCount: Int,
        sourceSpec: String, mode: StudyMode
    ) {
        val snap = SavedSession(
            libId = activeLibId,
            date = todayDate(),
            queueIds = batchIds,
            cursor = cursor,
            correct = correct,
            wrong = wrong,
            newCount = newCount,
            reviewCount = reviewCount,
            source = sourceSpec,
            mode = mode.key
        )
        prefs.savePref(com.lexilight.app.data.local.LocalPrefsEntity(SESSION_KEY, cardJson.encodeToString(SavedSession.serializer(), snap)))
    }

    /** 从同来源随机取 3 个不重复干扰项，两种题型交替出现 */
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

    /** 干扰项池：来源词较少时补入当前公共词库词条，保证四选一 / 例句填空始终有 4 个选项 */
    private suspend fun buildOptionPool(pool: List<WordItemEntity>): List<WordOption> {
        val base = pool.filter { it.meaning_zh.isNotBlank() }.map { WordOption(it.id, it.word, it.meaning_zh) }
        if (base.size >= 12) return base
        val libId = activeLibId.ifBlank { ActiveLib.resolve(db).orEmpty() }
        val extra = if (libId.isNotBlank()) db.wordItemDao().optionPool(libId) else emptyList()
        return (base + extra).distinctBy { it.word.lowercase() }
    }

    /** 统一构建选项：优先例句填空，凑不齐 4 个选项时自动回退四选一 */
    private fun buildPromptOptions(word: WordItemEntity, type: PromptType, cloze: ClozePrompt?): List<StudyOption> {
        if (cloze != null) {
            val clozeOpts = buildClozeOptions(word, cloze)
            if (clozeOpts.size >= 4) return clozeOpts
        }
        return buildOptions(word, type)
    }

    /** 例句填空的四选一干扰项：填回句子中的单词，非完整词条原形 */
    private fun buildClozeOptions(word: WordItemEntity, cloze: ClozePrompt): List<StudyOption> {
        val correct = cloze.answer.trim()
        val used = mutableSetOf(correct.lowercase())
        val distractors = mutableListOf<String>()
        for (item in optionPool.shuffled()) {
            if (distractors.size >= 3) break
            if (item.id == word.id) continue
            val text = item.word.trim()
            if (text.isBlank() || !used.add(text.lowercase())) continue
            distractors.add(text)
        }
        if (distractors.size < 3) return emptyList()
        return (listOf(correct) + distractors).shuffled().map { StudyOption(it, it == correct) }
    }

    /** 从词库例句 / 固定搭配中挑出包含目标词的句子挖空；无可用句子时返回 null 自动降级四选一 */
    private fun buildCloze(word: WordItemEntity): ClozePrompt? {
        val target = word.word.trim()
        if (target.length < 2) return null
        val regex = Regex("\\b" + Regex.escape(target) + "(?:s|es|ed|ing|d|ies|ied)?\\b", RegexOption.IGNORE_CASE)
        val examples = parseCardList<ExRow>(word.examples_json)
        for (ex in examples) {
            val m = regex.find(ex.en) ?: continue
            return ClozePrompt(ex.en.replaceRange(m.range, "______"), ex.zh, m.value)
        }
        val phrases = parseCardList<PhraseRow>(word.phrases_json)
        for (p in phrases) {
            val m = regex.find(p.phrase) ?: continue
            return ClozePrompt(p.phrase.replaceRange(m.range, "______"), p.zh, m.value, fromPhrase = true)
        }
        if (word.example_en.isNotBlank()) {
            val m = regex.find(word.example_en) ?: return null
            return ClozePrompt(word.example_en.replaceRange(m.range, "______"), word.example_zh, m.value)
        }
        return null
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
        SupabaseModule.syncManager.syncNow()
    }

    fun dismissCheckIn() { _ui.value = _ui.value.copy(checkInShown = false) }

    companion object {
        private const val SESSION_KEY = "study_session"
    }
}
