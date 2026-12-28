package com.lexilight.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.core.ActiveLib
import com.lexilight.app.core.Config
import com.lexilight.app.core.RemoteConfigManager
import com.lexilight.app.core.WordLookup
import com.lexilight.app.core.nowIso
import com.lexilight.app.core.todayDate
import com.lexilight.app.data.local.StudyRecordEntity
import com.lexilight.app.data.local.UserWordEntity
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.local.WordLibEntity
import com.lexilight.app.data.remote.SupabaseModule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate

data class HomeStats(
    val todayNew: Int = 0,
    val todayReview: Int = 0,
    val todayTotal: Int = 0,
    val dailyGoal: Int = Config.DEFAULT_DAILY_NEW + Config.DEFAULT_DAILY_REVIEW,
    val totalStudied: Int = 0,
    val streakDays: Int = 0,
    val dueReview: Int = 0,
    val dailyCounts: Map<String, Int> = emptyMap(),
    val masteryCounts: Map<String, Int> = emptyMap(),
    val recentRecords: List<StudyRecordEntity> = emptyList()
)

/** 首页「最近学过」条目：单词 + 释义 + 掌握状态，点击可回看详情 */
data class RecentWord(
    val wordId: String,
    val word: String,
    val meaning: String,
    val status: String,
    val updatedAt: String
)

class HomeViewModel : ViewModel() {
    private val db = SupabaseModule.db
    /** 每日目标：本地设置优先，未设置时跟随远程配置热更新 */
    private val goalFlow = combine(
        db.metaDao().observePref("daily_new"),
        db.metaDao().observePref("daily_review"),
        RemoteConfigManager.config
    ) { nRaw, rRaw, cfg ->
        (nRaw?.toIntOrNull() ?: cfg.dailyNewDefault) + (rRaw?.toIntOrNull() ?: cfg.dailyReviewDefault)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Config.DEFAULT_DAILY_NEW + Config.DEFAULT_DAILY_REVIEW)
    private val activeLibWordIds = MutableStateFlow<Set<String>>(emptySet())
    private val _searchResults = MutableStateFlow<List<WordItemEntity>>(emptyList())
    val searchResults: StateFlow<List<WordItemEntity>> = _searchResults.asStateFlow()

    val libs: StateFlow<List<WordLibEntity>> = db.wordLibDao().observeActive()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeLibId: StateFlow<String?> = combine(libs, db.metaDao().observePref(ActiveLib.KEY)) { list, pref ->
        val valid = list.filter { it.is_public && !it.is_deleted }
        if (!pref.isNullOrBlank() && valid.any { it.id == pref }) pref
        else valid.minByOrNull { it.sort_order }?.id
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val currentLib: StateFlow<WordLibEntity?> = combine(libs, activeLibId) { list, id ->
        list.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 未完成学习批次提示，支持断点续学 */
    val pendingSession: StateFlow<String?> = combine(
        db.metaDao().observePref("study_session"), activeLibId
    ) { raw, libId ->
        if (raw.isNullOrBlank()) null
        else runCatching {
            val obj = Json.parseToJsonElement(raw).jsonObject
            if (libId == null || obj["libId"]?.jsonPrimitive?.content != libId) null
            else {
                val cursor = obj["cursor"]?.jsonPrimitive?.int ?: 0
                val total = obj["queueIds"]?.jsonArray?.size ?: 0
                if (cursor in 0 until total) "继续学习 $cursor/$total" else null
            }
        }.getOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            activeLibId.collect { id ->
                activeLibWordIds.value = if (id.isNullOrBlank()) emptySet()
                else db.wordItemDao().getByLibs(listOf(id)).map { it.id }.toSet()
            }
        }
    }

    val stats: StateFlow<HomeStats> = combine(
        db.userWordDao().observeAll(),
        db.studyRecordDao().observeRecent(),
        goalFlow,
        activeLibWordIds
    ) { userWords, records, goal, libWordIds -> compute(userWords, records, goal, libWordIds) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeStats())

    fun syncNow() = viewModelScope.launch { SupabaseModule.syncManager.syncNow() }

    /** 最近学过的单词（按学习时间倒序，去重，最多 6 个），比原始打卡流水更有用 */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val recentWords: StateFlow<List<RecentWord>> = combine(
        db.userWordDao().observeAll(), activeLibWordIds
    ) { words, libWordIds ->
        words.filter {
            !it.is_deleted && it.word_item_id in libWordIds &&
                (it.mastery_status != "new" || it.total_reviews > 0)
        }
            .sortedByDescending { it.updated_at }
            .distinctBy { it.word_item_id }
            .take(6)
    }.mapLatest { list ->
        if (list.isEmpty()) return@mapLatest emptyList()
        val map = db.wordItemDao().getByIds(list.map { it.word_item_id }).associateBy { it.id }
        list.mapNotNull { uw ->
            map[uw.word_item_id]?.let { w ->
                RecentWord(w.id, w.word, w.meaning_zh, uw.mastery_status, uw.updated_at)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun selectLib(libId: String) = viewModelScope.launch {
        ActiveLib.select(db, libId)
        com.lexilight.app.core.StudyLaunch.start(db, "library")
    }

    fun search(query: String) = viewModelScope.launch {
        val key = query.trim()
        if (key.isBlank()) {
            _searchResults.value = emptyList()
            return@launch
        }
        val hits = db.wordItemDao().search(key)
            .sortedByDescending { it.word.startsWith(key, ignoreCase = true) }
            .distinctBy { it.word.lowercase() }
        // 模糊结果为空且输入是英文单词时，走本地词形还原命中原形
        _searchResults.value = if (hits.isEmpty() && key.matches(Regex("^[a-zA-Z']+$"))) {
            val (lemma, _) = WordLookup.findLocal(key)
            lemma?.let { listOf(it) } ?: emptyList()
        } else hits
    }

    private fun compute(
        words: List<UserWordEntity>,
        records: List<StudyRecordEntity>,
        goal: Int,
        libWordIds: Set<String>
    ): HomeStats {
        val today = todayDate()
        val dailyCounts = records.groupingBy { it.study_date }.eachCount()
        val todayNew = records.count { it.study_date == today && it.action == "new" }
        val todayReview = records.count { it.study_date == today && it.action == "review" }
        val now = nowIso()
        val dueReview = words.count {
            !it.is_deleted && it.next_review_at <= now && it.mastery_status != "new" && it.word_item_id in libWordIds
        }
        val mastery = words.filter { !it.is_deleted && it.word_item_id in libWordIds }.groupingBy { it.mastery_status }.eachCount()
        val totalStudied = words.count { !it.is_deleted && it.mastery_status != "new" && it.word_item_id in libWordIds }

        // 连续打卡天数：从今天或昨天起向前逐日检查 checkin 记录
        val checkedDates = records.filter { it.action == "checkin" }.map { it.study_date }.toSet()
        var streak = 0
        var cursor = LocalDate.now()
        if (today !in checkedDates) cursor = cursor.minusDays(1)
        while (cursor.toString() in checkedDates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return HomeStats(
            todayNew = todayNew, todayReview = todayReview, todayTotal = todayNew + todayReview,
            dailyGoal = goal,
            totalStudied = totalStudied, streakDays = streak, dueReview = dueReview,
            dailyCounts = dailyCounts, masteryCounts = mastery, recentRecords = records.take(5)
        )
    }
}
