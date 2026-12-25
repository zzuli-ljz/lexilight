package com.lexilight.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.theme.LexiTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.min

/** 今日目标环形进度（动画扫掠） */
@Composable
fun ProgressRing(done: Int, goal: Int, modifier: Modifier = Modifier) {
    val c = LexiColor
    val ratio by animateFloatAsState(
        targetValue = if (goal <= 0) 0f else min(done.toFloat() / goal, 1f),
        animationSpec = tween(700), label = "ring"
    )
    Box(modifier.size(148.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth()) {
            val stroke = 14.dp.toPx()
            val size = Size(this.size.width - stroke, this.size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
            drawArc(c.bgSurfaceAlt, 0f, 360f, false, topLeft, size, style = Stroke(stroke))
            drawArc(c.brandPrimary, -90f, 360f * ratio, false, topLeft, size, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$done", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.textPrimary)
            Text("目标 $goal 词", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        }
    }
}

/** 近 N 周学习日历热力图（5 级色阶） */
@Composable
fun StudyHeatmap(dailyCounts: Map<String, Int>, weeks: Int = 16) {
    val c = LexiColor
    val today = LocalDate.now()
    val start = today.minusWeeks(weeks.toLong()).with(java.time.DayOfWeek.MONDAY)
    val levels = listOf(
        c.bgSurfaceAlt,
        c.brandPrimary.copy(alpha = 0.25f),
        c.brandPrimary.copy(alpha = 0.45f),
        c.brandPrimary.copy(alpha = 0.70f),
        c.brandPrimary
    )
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("学习热力图", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Spacer(Modifier.weight(1f))
            Text("近 ${weeks} 周", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (w in 0 until weeks) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (d in 0 until 7) {
                        val date = start.plusWeeks(w.toLong()).plusDays(d.toLong())
                        val count = dailyCounts[date.toString()] ?: 0
                        val level = when {
                            count == 0 -> 0
                            count < 5 -> 1
                            count < 15 -> 2
                            count < 30 -> 3
                            else -> 4
                        }
                        Box(
                            Modifier
                                .size(11.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (date > today) Color.Transparent else levels[level])
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("少", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Spacer(Modifier.width(4.dp))
            levels.forEach {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(it))
                Spacer(Modifier.width(3.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text("多", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        }
    }
}

/** 掌握分布环形图 + 图例 */
@Composable
fun MasteryDonut(counts: Map<String, Int>) {
    val c = LexiColor
    val items = listOf(
        Triple("mastered", counts["mastered"] ?: 0, c.masteryMastered),
        Triple("familiar", counts["familiar"] ?: 0, c.masteryFamiliar),
        Triple("learning", counts["learning"] ?: 0, c.masteryLearning),
        Triple("new", counts["new"] ?: 0, c.masteryNew)
    )
    val total = items.sumOf { it.second }.coerceAtLeast(1)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.size(124.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth()) {
                val stroke = 15.dp.toPx()
                val sz = Size(size.width - stroke, size.height - stroke)
                val offset = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
                var start = -90f
                items.forEach { (_, count, color) ->
                    val sweep = 360f * count / total
                    if (sweep > 0.5f) {
                        drawArc(color, start, sweep, false, offset, sz, style = Stroke(stroke))
                    }
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$total", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                Text("总词数", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            val labels = mapOf("mastered" to "已掌握", "familiar" to "熟悉", "learning" to "学习中", "new" to "新词")
            items.forEach { (key, count, color) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
                    Spacer(Modifier.width(8.dp))
                    Text(labels[key] ?: key, style = MaterialTheme.typography.labelLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                    Text("$count", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                }
            }
        }
    }
}

/** 近 7 日学习量柱状图 */
@Composable
fun DailyBarChart(dailyCounts: Map<String, Int>) {
    val c = LexiColor
    val fmt = DateTimeFormatter.ofPattern("MM/dd")
    val days = (0..6).map { LocalDate.now().minusDays((6 - it).toLong()) }
    val values = days.map { dailyCounts[it.toString()] ?: 0 }
    val maxVal = values.maxOrNull()?.coerceAtLeast(1) ?: 1

    Row(Modifier.fillMaxWidth().height(130.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        days.zip(values).forEach { (date, value) ->
            val ratio by animateFloatAsState(value.toFloat() / maxVal, tween(600), label = "bar")
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text("$value", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((8 + 86 * ratio).dp)
                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                        .background(if (date == LocalDate.now()) c.brandPrimary else c.brandPrimary.copy(alpha = 0.55f))
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        days.forEach { date ->
            Text(
                date.format(fmt), style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
            )
        }
    }
}
