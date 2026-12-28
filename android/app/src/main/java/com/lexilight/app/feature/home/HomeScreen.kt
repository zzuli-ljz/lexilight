package com.lexilight.app.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.RemoteConfigManager
import com.lexilight.app.core.StudyLaunch
import com.lexilight.app.data.local.WordLibEntity
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.ui.components.DailyBarChart
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.components.LexiCard
import com.lexilight.app.ui.components.LexiConfirmDialog
import com.lexilight.app.ui.components.MasteryBadge
import com.lexilight.app.ui.components.MasteryDonut
import com.lexilight.app.ui.components.ProgressRing
import com.lexilight.app.ui.components.StudyHeatmap
import com.lexilight.app.ui.components.SyncStatusPill
import com.lexilight.app.ui.components.WordImage
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 首页仪表盘：柔和光晕 + 搜索 + 当前词库 + 目标进度 + 动态图表 + 下拉刷新同步 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onStartStudy: () -> Unit, onOpenWord: (String) -> Unit) {
    val vm: HomeViewModel = viewModel()
    val s by vm.stats.collectAsState()
    val syncStatus by SupabaseModule.syncManager.status.collectAsState()
    val currentLib by vm.currentLib.collectAsState()
    val libs by vm.libs.collectAsState()
    val results by vm.searchResults.collectAsState()
    val pendingSession by vm.pendingSession.collectAsState()
    val recentWords by vm.recentWords.collectAsState()
    val remoteConfig by RemoteConfigManager.config.collectAsState()
    val c = LexiColor
    val scope = rememberCoroutineScope()
    val dateText = LocalDate.now().format(DateTimeFormatter.ofPattern("M月d日 EEEE"))
    var query by remember { mutableStateOf("") }
    var showLibSheet by remember { mutableStateOf(false) }
    var pendingLib by remember { mutableStateOf<WordLibEntity?>(null) }

    LaunchedEffect(query) {
        delay(180)
        vm.search(query)
    }

    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 100.dp, y = (-120).dp)
                .size(340.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(c.brandPrimarySoft.copy(alpha = 0.9f), Color.Transparent)))
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-120).dp, y = 100.dp)
                .size(320.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(c.brandSecondary.copy(alpha = 0.18f), Color.Transparent)))
        )

        PullToRefreshBox(
            isRefreshing = syncStatus == com.lexilight.app.data.sync.SyncStatus.Syncing,
            onRefresh = { vm.syncNow() },
            modifier = Modifier.fillMaxSize().statusBarsPadding()
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("词光 · 今日", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                        Text(dateText, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    }
                    SyncStatusPill(syncStatus, onRetry = { vm.syncNow() })
                }
                // 远程配置热更新：后台发布公告后，下次打开即显示，无需重装 APK
                AnimatedVisibility(visible = !remoteConfig.notice.isNullOrBlank(), enter = fadeIn(tween(240)) + slideInVertically(tween(260)) { -8 }) {
                    remoteConfig.notice?.takeIf { it.isNotBlank() }?.let { notice ->
                        Spacer(Modifier.height(10.dp))
                        LexiCard {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(LexiIcons.Sparkle, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(notice, style = MaterialTheme.typography.labelMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                // 字典式搜单词
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜单词 / 中文释义，直达卡片", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(LexiIcons.Search, contentDescription = null, tint = c.brandPrimary) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            Icon(LexiIcons.Close, contentDescription = "清空", tint = c.textSecondary,
                                modifier = Modifier.clickable { query = "" }.padding(6.dp))
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                AnimatedVisibility(visible = query.isNotBlank(), enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -8 }) {
                    if (query.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        LexiCard {
                            Text(
                                if (results.isEmpty()) "没有找到相关单词" else "搜索结果 ${results.size} 条",
                                style = MaterialTheme.typography.labelMedium, color = c.textSecondary
                            )
                            Spacer(Modifier.height(6.dp))
                            results.take(12).forEach { item ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenWord(item.id) }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.word, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                        val meaning = item.meaning_zh.split("；", ";", "\n").firstOrNull()?.trim().orEmpty()
                                        Text(meaning, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(LexiIcons.ArrowForward, contentDescription = "查看详情", tint = c.brandPrimary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))

                // 当前学习词库卡：带封面/渐变/切换入口
                Row(
                    Modifier
                        .fillMaxWidth()
                        .shadow(4.dp, RoundedCornerShape(20.dp), ambientColor = c.outline, spotColor = c.outline)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(c.brandPrimarySoft.copy(alpha = 0.85f), c.bgSurface)))
                        .border(1.dp, c.brandPrimary.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                        .clickable { showLibSheet = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!currentLib?.cover_path.isNullOrBlank()) {
                        WordImage("lib-covers", currentLib?.cover_path, modifier = Modifier.size(48.dp), corner = 12.dp)
                        Spacer(Modifier.width(12.dp))
                    } else {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(c.bgSurface), contentAlignment = Alignment.Center) {
                            Icon(LexiIcons.LibraryBook, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("当前学习词库", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        Text(currentLib?.name ?: "请选择词库", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("切换", style = MaterialTheme.typography.labelLarge, color = c.brandPrimary)
                    Spacer(Modifier.width(4.dp))
                    Icon(LexiIcons.ArrowForward, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(16.dp))

                // 连续打卡暖杏橙色块
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.horizontalGradient(listOf(c.brandSecondary.copy(alpha = 0.24f), c.brandSecondary.copy(alpha = 0.10f))))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(LexiIcons.Trophy, contentDescription = null, tint = c.brandSecondary, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("连续打卡 ${s.streakDays} 天", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("累计已学 ${s.totalStudied} 词", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    }
                    Icon(LexiIcons.Sparkle, contentDescription = null, tint = c.brandSecondary, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(16.dp))

                // 今日目标主卡
                LexiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("今日学习目标", style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                        Icon(LexiIcons.Target, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing(done = s.todayTotal, goal = s.dailyGoal)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ColorBlock("今日新词", "${s.todayNew}", c.brandAccent)
                            ColorBlock("今日复习", "${s.todayReview}", c.brandPrimary)
                            ColorBlock("待复习任务", "${s.dueReview}", c.brandSecondary)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    LexiButton(
                        text = pendingSession ?: "开始学习",
                        icon = LexiIcons.Play,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { scope.launch { StudyLaunch.start("library"); onStartStudy() } }
                    )
                    Spacer(Modifier.height(10.dp))
                    LexiButton(
                        text = "易错词重练",
                        variant = LexiButtonVariant.SECONDARY,
                        icon = LexiIcons.Retry,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { scope.launch { StudyLaunch.start("wrong"); onStartStudy() } }
                    )
                }
                Spacer(Modifier.height(16.dp))

                LexiCard {
                    Text("近 7 日学习量", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Spacer(Modifier.height(14.dp))
                    DailyBarChart(s.dailyCounts)
                }
                Spacer(Modifier.height(16.dp))

                LexiCard {
                    Text("单词掌握分布", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Spacer(Modifier.height(14.dp))
                    MasteryDonut(s.masteryCounts)
                }
                Spacer(Modifier.height(16.dp))

                LexiCard { StudyHeatmap(s.dailyCounts) }
                Spacer(Modifier.height(16.dp))

                LexiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("最近学过", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                        if (recentWords.isNotEmpty()) {
                            Text("点击回看详情", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (recentWords.isEmpty()) {
                        Text("还没有学过的单词，开始第一张卡片吧", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                    } else {
                        recentWords.forEachIndexed { index, w ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenWord(w.wordId) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            w.word,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = c.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        MasteryBadge(w.status)
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        w.meaning.ifBlank { "暂无释义" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    LexiIcons.ArrowForward,
                                    contentDescription = null,
                                    tint = c.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (index != recentWords.lastIndex) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(c.outline.copy(alpha = 0.5f)))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showLibSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLibSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = c.bgSurface
        ) {
            Column(Modifier.padding(20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
                Text("选择学习词库", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text("新词和复习词汇将全部来自所选词库，切换需二次确认", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Spacer(Modifier.height(14.dp))
                libs.filter { it.is_public && !it.is_deleted }.forEach { lib ->
                    val selected = lib.id == currentLib?.id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) c.brandPrimarySoft else c.bgSurfaceAlt)
                            .clickable {
                                showLibSheet = false
                                if (!selected) pendingLib = lib
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(lib.name, style = MaterialTheme.typography.titleMedium, color = if (selected) c.brandPrimary else c.textPrimary)
                            Text(lib.description, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (selected) Text("学习中", style = MaterialTheme.typography.labelLarge, color = c.brandPrimary)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    pendingLib?.let { lib ->
        LexiConfirmDialog(
            title = "切换学习词库",
            message = "确定将当前学习词库切换为《${lib.name}》吗？\n切换后，新词学习与复习任务将全部来自该词库，之后也可以随时再切换。",
            confirmText = "确认切换",
            onConfirm = {
                vm.selectLib(lib.id)
                pendingLib = null
            },
            onDismiss = { pendingLib = null }
        )
    }
}

@Composable
private fun ColorBlock(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    val c = LexiColor
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.16f), color.copy(alpha = 0.07f))))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = c.textPrimary,
            maxLines = 1, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, textAlign = TextAlign.End)
    }
}
