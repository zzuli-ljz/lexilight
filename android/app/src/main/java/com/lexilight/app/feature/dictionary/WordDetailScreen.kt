package com.lexilight.app.feature.dictionary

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.WordAudioPlayer
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.MasteryBadge
import com.lexilight.app.ui.components.WordImage
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable private data class ExItem(val en: String = "", val zh: String = "")
@Serializable private data class PhraseItem(val phrase: String = "", val zh: String = "")
@Serializable private data class FormItem(val name: String = "", val value: String = "")

private val detailJson = Json { ignoreUnknownKeys = true }
private inline fun <reified T> parseList(raw: String): List<T> =
    runCatching { detailJson.decodeFromString<List<T>>(raw) }.getOrDefault(emptyList())

/** 字典式单词详情卡片：从首页搜索直达，可朗读、收藏、加入学习 */
@Composable
fun WordDetailScreen(wordId: String, onBack: () -> Unit) {
    val vm: WordDetailViewModel = viewModel()
    val ui by vm.ui.collectAsState()
    val c = LexiColor
    val context = LocalContext.current
    var speaking by remember { mutableStateOf(false) }
    val audio = remember { WordAudioPlayer(context) { speaking = it } }
    DisposableEffect(Unit) { onDispose { audio.shutdown() } }

    LaunchedEffect(wordId) { vm.load(wordId) }
    LaunchedEffect(ui.word?.id) {
        ui.word?.let { audio.speakWord(it.audio_path, it.audio_url, it.word) }
    }

    Column(Modifier.fillMaxSize().background(c.bgCanvas).statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                LexiIcons.ArrowBack, contentDescription = "返回", tint = c.textPrimary,
                modifier = Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onBack).padding(4.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text("单词详情", style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
            Icon(
                LexiIcons.Star, contentDescription = "收藏",
                tint = if (ui.userWord?.is_favorite == true) c.brandSecondary else c.textSecondary,
                modifier = Modifier.size(26.dp).clip(CircleShape).clickable { vm.toggleFavorite() }.padding(3.dp)
            )
        }
        Spacer(Modifier.height(14.dp))

        if (ui.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.brandPrimary)
            }
            return@Column
        }
        val word = ui.word
        if (word == null) {
            Text("未找到该单词", style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            return@Column
        }

        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { 18 },
                modifier = Modifier.fillMaxWidth()
            ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(c.bgSurface)
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!word.image_path.isNullOrBlank()) {
                        WordImage("word-images", word.image_path, modifier = Modifier.fillMaxWidth().height(180.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(word.word, style = MaterialTheme.typography.displayLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                        Icon(
                            LexiIcons.Speaker, contentDescription = "朗读",
                            tint = if (speaking) c.brandPrimary else c.textSecondary,
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(c.bgSurfaceAlt)
                                .clickable { audio.speakWord(word.audio_path, word.audio_url, word.word) }.padding(8.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(word.phonetic_us.ifBlank { word.phonetic_uk }, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                        if (word.pos.isNotBlank()) {
                            Spacer(Modifier.width(10.dp))
                            Text(word.pos, style = MaterialTheme.typography.labelLarge, color = c.brandPrimary)
                        }
                        Spacer(Modifier.weight(1f))
                        ui.userWord?.let { MasteryBadge(it.mastery_status) }
                    }
                    Text(word.meaning_zh.ifBlank { "暂无中文释义" }, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                    if (word.meaning_en.isNotBlank()) Text(word.meaning_en, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)

                    val phrases = parseList<PhraseItem>(word.phrases_json).take(4)
                    if (phrases.isNotEmpty()) {
                        Text("固定搭配", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.bgSurfaceAlt).padding(12.dp)) {
                            phrases.forEach { p ->
                                Text("${p.phrase}  ${p.zh}", style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                    val forms = parseList<FormItem>(word.forms_json).take(6)
                    if (forms.isNotEmpty()) {
                        Text("词形变化", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                        Text(forms.joinToString("  ·  ") { "${it.name} ${it.value}" }, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
                    }
                    val examples = parseList<ExItem>(word.examples_json).take(3)
                        .ifEmpty { listOf(ExItem(word.example_en, word.example_zh)) }
                        .filter { it.en.isNotBlank() }
                    if (examples.isNotEmpty()) {
                        Text("双语例句", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                        examples.forEach { ex ->
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.bgSurfaceAlt).padding(14.dp)) {
                                Text(ex.en, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                                if (ex.zh.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(ex.zh, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { audio.speakText(ex.en) }) {
                                    Icon(LexiIcons.Speaker, contentDescription = "朗读例句", tint = c.brandPrimary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("朗读例句", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                                }
                            }
                        }
                    }
                }
            }
            }
            Spacer(Modifier.height(14.dp))
        }
        if (ui.userWord == null) {
            LexiButton(text = "加入学习计划", icon = LexiIcons.Plus, modifier = Modifier.fillMaxWidth(), onClick = { vm.addToStudy() })
        }
    }
}
