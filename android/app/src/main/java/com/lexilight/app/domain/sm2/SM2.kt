package com.lexilight.app.domain.sm2

import com.lexilight.app.core.millisToIso
import com.lexilight.app.core.nowIso
import com.lexilight.app.data.local.UserWordEntity
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

/** 三态按钮 → SM2 质量分（0~5） */
object Sm2Quality {
    const val KNOW = 5
    const val FUZZY = 3
    const val UNKNOWN = 1
}

/**
 * 经典 SM-2 间隔重复算法
 * - q < 3：遗忘，重置 repetitions=0，1 天后复习，lapses+1
 * - q >= 3：n=0 → 1 天；n=1 → 6 天；之后 interval = round(上次 interval * EF)
 * - EF' = EF + (0.1 - (5-q)*(0.08 + (5-q)*0.02))，下限 1.30
 */
object SM2 {

    fun review(current: UserWordEntity, quality: Int, now: Instant = Instant.now()): UserWordEntity {
        val q = quality.coerceIn(0, 5)
        val efDelta = 0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)
        val newEf = max(1.30, current.ease_factor + efDelta).let { (it * 100).roundToInt() / 100.0 }

        val (newRep, newInterval, newLapses) = if (q < 3) {
            Triple(0, 1, current.lapses + 1)
        } else {
            val interval = when (current.repetitions) {
                0 -> 1
                1 -> 6
                else -> max(current.interval_days + 1, (current.interval_days * newEf).roundToInt())
            }
            Triple(current.repetitions + 1, interval, current.lapses)
        }

        val status = when {
            q < 3 -> "learning"
            newRep >= 4 && newInterval >= 21 -> "mastered"
            newInterval >= 6 -> "familiar"
            else -> "learning"
        }

        return current.copy(
            repetitions = newRep,
            interval_days = newInterval,
            ease_factor = newEf,
            lapses = newLapses,
            mastery_status = status,
            next_review_at = millisToIso(now.plus(newInterval.toLong(), ChronoUnit.DAYS).toEpochMilli()),
            last_review_at = millisToIso(now.toEpochMilli()),
            last_quality = q,
            total_reviews = current.total_reviews + 1,
            updated_at = nowIso(),
            sync_state = com.lexilight.app.data.local.SyncState.PENDING
        )
    }

    /** 首次接触某词时创建个人记录，立即可进入今日新词学习 */
    fun newRecord(userId: String, wordItemId: String, difficulty: Int = 2): UserWordEntity =
        UserWordEntity(
            user_id = userId,
            word_item_id = wordItemId,
            mastery_status = "new",
            user_difficulty = difficulty,
            next_review_at = nowIso(),
            sync_state = com.lexilight.app.data.local.SyncState.PENDING
        )
}
