package com.lexilight.app.feature.favorites

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.StudyLaunch
import com.lexilight.app.core.WordAudioPlayer
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.ui.components.EmptyState
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.components.WordImage
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.launch

/** 收藏单词本：查看、检索、朗读、取消收藏、直达详情 */
@Composable
fun FavoritesScreen(onOpenWord: (String) -> Unit, onStartStudy: () -> Unit) {
    val vm: FavoritesViewModel = viewModel()
    val scope = rememberCoroutineScope()
    val all by vm.favorites.collectAsState()
    val c = LexiColor
    val context = LocalContext.current
    var speaking by remember { mutableStateOf(false) }
    val audio = remember { WordAudioPlayer(context) { speaking = it } }
    DisposableEffect(Unit) { onDispose { audio.shutdown() } }
    var query by remember { mutableStateOf("") }

    val filtered = all.filter {
        query.isBlank() || it.word.contains(query, true) || it.meaning_zh.contains(query, true)
    }

    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 80.dp, y = (-110).dp)
                .size(280.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(c.brandSecondary.copy(alpha = 0.20f), Color.Transparent)))
        )
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("我的收藏", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("共 ${all.size} 个单词", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                }
                Icon(LexiIcons.StarFilled, contentDescription = null, tint = c.brandSecondary, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("在收藏中搜索") },
                leadingIcon = { Icon(LexiIcons.Search, contentDescription = null, tint = c.textSecondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) Icon(LexiIcons.Close, contentDescription = "清空", tint = c.textSecondary,
                        modifier = Modifier.clickable { query = "" }.padding(6.dp))
                },
                singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            if (all.isNotEmpty()) {
                LexiButton(
                    text = "背诵收藏的单词",
                    onClick = { scope.launch { StudyLaunch.start("favorites"); onStartStudy() } },
                    modifier = Modifier.fillMaxWidth(),
                    variant = LexiButtonVariant.SECONDARY,
                    icon = LexiIcons.Play
                )
                Spacer(Modifier.height(12.dp))
            }

            if (all.isEmpty()) {
                EmptyState("还没有收藏的单词", "学习或查词时点右上角星标，就能把词收进这里随时复习", null, null)
            } else if (filtered.isEmpty()) {
                EmptyState("没有匹配的收藏", "换个关键词试试", null, null)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(filtered, key = { _, w -> w.id }) { index, word ->
                        AnimatedVisibility(
                            visible = true,
                            enter = fadeIn(tween(240)) + slideInVertically(tween(280)) { 12 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(c.bgSurface)
                                    .clickable { onOpenWord(word.id) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!word.image_path.isNullOrBlank()) {
                                    WordImage("word-images", word.image_path, modifier = Modifier.size(56.dp), corner = 14.dp)
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(word.word, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        word.meaning_zh.split("；", ";", "\n").firstOrNull()?.trim().orEmpty().ifBlank { "暂无释义" },
                                        style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(word.phonetic_us.ifBlank { word.phonetic_uk }, style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                                }
                                Icon(
                                    LexiIcons.Speaker, contentDescription = "朗读", tint = if (speaking) c.brandPrimary else c.textSecondary,
                                    modifier = Modifier.size(32.dp).clip(CircleShape).background(c.bgSurfaceAlt)
                                        .clickable { audio.speakWord(word.audio_path, word.audio_url, word.word) }.padding(6.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    LexiIcons.StarFilled, contentDescription = "取消收藏", tint = c.brandSecondary,
                                    modifier = Modifier.size(30.dp).clip(CircleShape).clickable { vm.removeFavorite(word.id) }.padding(5.dp)
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
