package com.lexilight.app.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.lexilight.app.core.Config
import com.lexilight.app.core.isoToMillis
import com.lexilight.app.core.millisToIso
import com.lexilight.app.core.normalizeIso
import com.lexilight.app.core.nowIso
import com.lexilight.app.data.local.AppDatabase
import com.lexilight.app.data.local.SyncCursorEntity
import com.lexilight.app.data.local.SyncErrorEntity
import com.lexilight.app.data.local.SyncState
import com.lexilight.app.data.remote.RestApi
import com.lexilight.app.data.remote.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import retrofit2.Response

/** 全局同步状态：供顶栏 SyncStatusPill 渲染四态 */
sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class Success(val at: String) : SyncStatus
    data class Failed(val reason: String) : SyncStatus
}

private class SyncException(message: String, val tableName: String, val operation: String) : Exception(message)

private data class LocalMeta(val updatedAt: String, val syncState: String)

/**
 * 本地优先双向增量同步
 * 顺序：Push 本地 PENDING → 游标回退 2 秒 → Pull 云端更新 → LWW 冲突收敛
 * 所有业务表均带 updated_at / is_deleted 软删除标记。
 */
class SyncManager(
    context: Context,
    private val db: AppDatabase,
    private val api: RestApi,
    private val sessionStore: SessionStore
) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()
    private var job: Job? = null
    private var retryJob: Job? = null
    private var retryAttempt = 0
    private var lastAutoRunAt = 0L
    private val networkCallback: ConnectivityManager.NetworkCallback

    companion object {
        const val PAGE_SIZE = 1000
        const val PUSH_CHUNK = 200
        const val MAX_PAGES = 30
        const val EPOCH = "1970-01-01T00:00:00.000Z"
        /** 同步失败后的退避重试间隔：5s → 10s → 20s → 40s → 60s */
        private val RETRY_DELAYS = longArrayOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L)
        val TABLES = listOf(
            "word_lib", "word_item", "user_word", "custom_wordbook",
            "custom_wordbook_item", "reading_article", "study_record"
        )
    }

    init {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // 网络恢复立即重试并重置退避计数（未登录时 syncNow 会直接返回）
                retryAttempt = 0
                retryJob?.cancel()
                syncAuto()
            }
        }
        cm.registerDefaultNetworkCallback(networkCallback)
    }

    fun isOnline(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        return cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    /** 自动同步入口（冷启动 / 前台恢复 / 网络恢复 / 会话就绪）：15 秒内不重复发起 */
    fun syncAuto() {
        val now = System.currentTimeMillis()
        if (now - lastAutoRunAt < 15_000L) return
        lastAutoRunAt = now
        syncNow()
    }

    /** 显式同步入口（登录成功 / 手动刷新 / 数据写入后）；正在同步时忽略重复触发 */
    fun syncNow() {
        if (job?.isActive == true) return
        retryJob?.cancel()
        lastAutoRunAt = System.currentTimeMillis()
        job = scope.launch {
            _status.value = SyncStatus.Syncing
            try {
                val session = sessionStore.current()
                if (session == null || !isOnline()) {
                    _status.value = SyncStatus.Idle
                    return@launch
                }

                // 0) 清理其他账号遗留的私有数据，避免被 RLS 拒绝或混入当前账号统计
                purgeOtherUsers(session.userId)

                // 1) Push：先上传本地待同步变更（只推当前登录用户的数据）
                pushAll(session.userId)

                // 2) 游标回退 2 秒，确保 Pull 能取回服务端权威 updated_at（消除设备时钟漂移）
                rewindCursors()

                // 3) Pull：公共词库 → 公共单词 → 用户私有表
                pullAll()

                _status.value = SyncStatus.Success(nowIso())
                retryAttempt = 0
            } catch (e: SyncException) {
                logError(e.tableName, e.operation, e.message.orEmpty())
                _status.value = SyncStatus.Failed(e.message ?: "同步失败")
                scheduleRetry()
            } catch (e: Exception) {
                logError("unknown", "sync", e.message ?: "unknown error")
                _status.value = SyncStatus.Failed(e.message ?: "网络异常，请稍后重试")
                scheduleRetry()
            }
        }
    }

    /** 失败后按指数退避自动重试，最多 5 次；网络恢复或新的手动同步会重置 */
    private fun scheduleRetry() {
        if (retryAttempt >= RETRY_DELAYS.size) return
        val delayMs = RETRY_DELAYS[retryAttempt++]
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(delayMs)
            if (sessionStore.current() != null && isOnline()) syncNow()
        }
    }

    fun cancel() {
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        job?.cancel()
        job = null
        _status.value = SyncStatus.Idle
    }

    // ------------------------------ Push ---------------------------------

    /**
     * 换账号后本地可能残留上一个账号的私有数据：
     * 这些行若被 Push 会因 RLS（user_id = auth.uid()）被拒导致整批同步失败，
     * 也会混入当前账号的统计与学习队列。发现残留时一次性清理并重置私有表游标。
     */
    private suspend fun purgeOtherUsers(userId: String) {
        if (db.metaDao().countOtherUserRows(userId) == 0) return
        db.userWordDao().deleteOtherUsers(userId)
        db.wordbookItemDao().deleteOtherUsers(userId)
        db.wordbookDao().deleteOtherUsers(userId)
        db.articleDao().deleteOtherUserSaved(userId)
        db.studyRecordDao().deleteOtherUsers(userId)
        db.syncErrorDao().deleteOtherUsers(userId)
        db.wordItemDao().deleteOtherOwner(userId)
        db.metaDao().resetUserCursors()
        db.metaDao().clearStudyPrefs()
    }

    private suspend fun pushAll(userId: String) {
        // 先推 word_item（自定义新词），再推 user_word，避免 user_word 引用尚未上传的词条导致外键 409
        pushTable(
            "word_item",
            loadPending = { db.wordItemDao().pending().filter { it.owner_id == userId } },
            push = { api.pushWordItem(it) },
            markSynced = { rows -> rows.forEach { db.wordItemDao().setSyncState(it.id, SyncState.SYNCED) } }
        )
        pushTable(
            "user_word",
            loadPending = { db.userWordDao().pending().filter { it.user_id == userId } },
            push = { api.pushUserWord(it) },
            markSynced = { rows -> rows.forEach { db.userWordDao().setSyncState(it.id, SyncState.SYNCED, it.updated_at) } }
        )
        pushTable(
            "custom_wordbook",
            loadPending = { db.wordbookDao().pending().filter { it.user_id == userId } },
            push = { api.pushWordbook(it) },
            markSynced = { rows -> db.wordbookDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) }
        )
        pushTable(
            "custom_wordbook_item",
            loadPending = { db.wordbookItemDao().pending().filter { it.user_id == userId } },
            push = { api.pushWordbookItem(it) },
            markSynced = { rows -> db.wordbookItemDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) }
        )
        pushTable(
            "reading_article",
            loadPending = { db.articleDao().pending().filter { it.user_id == userId } },
            push = { api.pushArticle(it) },
            markSynced = { rows -> db.articleDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) }
        )
        pushTable(
            "study_record",
            loadPending = { db.studyRecordDao().pending().filter { it.user_id == userId } },
            push = { api.pushStudyRecord(it) },
            markSynced = { rows -> db.studyRecordDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) }
        )
        // 同步异常日志尽力上传（失败不阻断主流程）
        runCatching {
            val errors = db.syncErrorDao().pending().filter { it.user_id == userId }
            if (errors.isNotEmpty()) {
                val resp = api.pushSyncError(errors)
                if (resp.isSuccessful) errors.forEach { db.syncErrorDao().setSyncState(it.id, SyncState.SYNCED) }
            }
        }
    }

    private suspend fun <T> pushTable(
        tableName: String,
        loadPending: suspend () -> List<T>,
        push: suspend (List<T>) -> Response<*>,
        markSynced: suspend (List<T>) -> Unit
    ) {
        val pending = loadPending()
        if (pending.isEmpty()) return
        pending.chunked(PUSH_CHUNK).forEach { chunk ->
            val resp = push(chunk)
            if (!resp.isSuccessful) {
                val detail = resp.errorBody()?.string().orEmpty().take(300)
                throw SyncException("$tableName 上传失败 HTTP ${resp.code()} $detail", tableName, "push")
            }
            markSynced(chunk)
        }
    }

    // ------------------------------ Pull ---------------------------------

    private suspend fun pullAll() {
        // 公共词库与公共单词：云端为权威来源，本地只读
        pullTable(
            tableName = "word_lib",
            localMeta = { emptyMap() },
            fetch = { f, l, o -> api.pullWordLib(filter = f, limit = l, offset = o) },
            upsertSynced = { rows -> db.wordLibDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) },
            idOf = { it.id },
            updatedAtOf = { it.updated_at }
        )
        pullTable(
            tableName = "word_item",
            localMeta = { emptyMap() },
            fetch = { f, l, o -> api.pullWordItem(filter = f, limit = l, offset = o) },
            upsertSynced = { rows -> db.wordItemDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) },
            idOf = { it.id },
            updatedAtOf = { it.updated_at }
        )
        // 用户私有表：按 updated_at 执行 LWW 冲突收敛
        pullTable(
            tableName = "user_word",
            localMeta = { db.userWordDao().getAllMeta().associate { it.id to LocalMeta(it.updated_at, it.sync_state) } },
            fetch = { f, l, o -> api.pullUserWord(filter = f, limit = l, offset = o) },
            upsertSynced = { rows -> db.userWordDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) },
            idOf = { it.id },
            updatedAtOf = { it.updated_at }
        )
        pullTable(
            tableName = "custom_wordbook",
            localMeta = { db.wordbookDao().getAllMeta().associate { it.id to LocalMeta(it.updated_at, it.sync_state) } },
            fetch = { f, l, o -> api.pullWordbook(filter = f, limit = l, offset = o) },
            upsertSynced = { rows -> db.wordbookDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) },
            idOf = { it.id },
            updatedAtOf = { it.updated_at }
        )
        pullTable(
            tableName = "custom_wordbook_item",
            localMeta = { db.wordbookItemDao().getAllMeta().associate { it.id to LocalMeta(it.updated_at, it.sync_state) } },
            fetch = { f, l, o -> api.pullWordbookItem(filter = f, limit = l, offset = o) },
            upsertSynced = { rows -> db.wordbookItemDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) },
            idOf = { it.id },
            updatedAtOf = { it.updated_at }
        )
        // 公共短文全量拉取：不走增量游标，保证新账号 / 新设备即使游标已前进也能拿到后台发布的全部短文
        pullPublicArticles()
        pullTable(
            tableName = "reading_article",
            localMeta = { db.articleDao().getAllMeta().associate { it.id to LocalMeta(it.updated_at, it.sync_state) } },
            fetch = { f, l, o -> api.pullArticle(filter = f, limit = l, offset = o) },
            upsertSynced = { rows -> db.articleDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) },
            idOf = { it.id },
            updatedAtOf = { it.updated_at }
        )
        pullTable(
            tableName = "study_record",
            localMeta = { db.studyRecordDao().getAllMeta().associate { it.id to LocalMeta(it.updated_at, it.sync_state) } },
            fetch = { f, l, o -> api.pullStudyRecord(filter = f, limit = l, offset = o) },
            upsertSynced = { rows -> db.studyRecordDao().upsertAll(rows.map { it.copy(sync_state = SyncState.SYNCED) }) },
            idOf = { it.id },
            updatedAtOf = { it.updated_at }
        )
    }

    /**
     * 全量拉取公共阅读短文（is_saved=false）。
     * 这类行由后台以发布者账号写入，其他账号通过 RLS 的公共只读策略可见；
     * 不走 updated_at 游标，避免旧账号游标已前进导致后台更早发布的短文永远拉不到。
     */
    private suspend fun pullPublicArticles() {
        val metas = db.articleDao().getAllMeta().associate { it.id to LocalMeta(it.updated_at, it.sync_state) }
        var offset = 0
        for (page in 1..MAX_PAGES) {
            val resp = api.pullPublicArticle(limit = PAGE_SIZE, offset = offset)
            if (!resp.isSuccessful) {
                val detail = resp.errorBody()?.string().orEmpty().take(300)
                throw SyncException("reading_article 拉取公共短文失败 HTTP ${resp.code()} $detail", "reading_article", "pull")
            }
            val rows = resp.body().orEmpty()
            if (rows.isEmpty()) break
            val toApply = rows.filter { r ->
                val local = metas[r.id]
                local == null || local.syncState == SyncState.SYNCED ||
                    normalizeIso(r.updated_at) > normalizeIso(local.updatedAt)
            }
            if (toApply.isNotEmpty()) db.articleDao().upsertAll(toApply.map { it.copy(sync_state = SyncState.SYNCED) })
            if (rows.size < PAGE_SIZE) break
            offset += PAGE_SIZE
        }
    }

    private suspend fun <T> pullTable(
        tableName: String,
        localMeta: suspend () -> Map<String, LocalMeta>,
        fetch: suspend (String, Int, Int) -> Response<List<T>>,
        upsertSynced: suspend (List<T>) -> Unit,
        idOf: (T) -> String,
        updatedAtOf: (T) -> String
    ) {
        var cursor = db.metaDao().cursor(tableName)?.last_pulled_at ?: EPOCH
        val metas = localMeta()
        var maxTs = cursor

        var offset = 0
        for (page in 1..MAX_PAGES) {
            val resp = fetch("gte.$cursor", PAGE_SIZE, offset)
            if (!resp.isSuccessful) {
                val detail = resp.errorBody()?.string().orEmpty().take(300)
                throw SyncException("$tableName 拉取失败 HTTP ${resp.code()} $detail", tableName, "pull")
            }
            val rows = resp.body().orEmpty()
            if (rows.isEmpty()) break

            // LWW：云端更新时间更新，或本地已是 SYNCED，则以云端覆盖；本地 PENDING 保留待 Push
            val toApply = rows.filter { r ->
                val local = metas[idOf(r)]
                local == null || local.syncState == SyncState.SYNCED ||
                    normalizeIso(updatedAtOf(r)) > normalizeIso(local.updatedAt)
            }
            if (toApply.isNotEmpty()) upsertSynced(toApply)

            val pageMax = rows.maxOf { normalizeIso(updatedAtOf(it)) }
            if (pageMax > maxTs) maxTs = pageMax
            if (rows.size < PAGE_SIZE) break
            offset += PAGE_SIZE
            if (pageMax <= cursor) break
        }
        if (maxTs > cursor) db.metaDao().saveCursor(SyncCursorEntity(tableName, maxTs))
    }

    private suspend fun rewindCursors() {
        TABLES.forEach { table ->
            val c = db.metaDao().cursor(table)?.last_pulled_at ?: EPOCH
            val rewound = millisToIso(maxOf(0L, isoToMillis(c) - 2000L))
            db.metaDao().saveCursor(SyncCursorEntity(table, rewound))
        }
    }

    private suspend fun logError(table: String, operation: String, message: String) {
        runCatching {
            val session = sessionStore.current()
            db.syncErrorDao().upsert(
                SyncErrorEntity(
                    user_id = session?.userId.orEmpty(),
                    device_id = Config.deviceId(app),
                    table_name = table,
                    operation = operation,
                    error_code = "SYNC_FAILED",
                    error_message = message.take(500),
                    sync_state = SyncState.PENDING
                )
            )
        }
    }
}
