package com.lexilight.app.feature.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.LookupResult
import com.lexilight.app.core.WordAudioPlayer
import com.lexilight.app.core.WordLookup
import com.lexilight.app.data.local.ReadingArticleEntity
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.theme.LexiTheme
import com.lexilight.app.ui.components.EmptyState
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.components.LexiCard
import com.lexilight.app.ui.components.WordImage
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.launch

/** 内置示例短文（自选，用户保存的文章从 Room 读取） */
private val BUILTIN_ARTICLES = listOf(
    ReadingArticleEntity(
        id = "builtin_morning", title = "A Quiet Morning", level = "beginner",
        content = "The morning light came through the window. I made a cup of tea and opened my book. " +
            "Outside, a small bird sang on the branch. It was a simple moment, but it felt peaceful. " +
            "Learning a new language is like this morning: small steps, repeated every day, bring quiet confidence.",
        is_saved = false
    ),
    ReadingArticleEntity(
        id = "builtin_habit", title = "The Power of Small Habits", level = "cet4",
        content = "Most people think change requires a dramatic decision. In fact, lasting change usually grows " +
            "from tiny actions repeated over time. Reading ten pages a day, reviewing five words before sleep, " +
            "or writing one sentence in English can reshape your skills within a year. " +
            "The key is consistency rather than intensity. When a habit becomes effortless, progress follows naturally."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingScreen() {
    val c = LexiColor
    val context = LocalContext.current
    val vm: ReadingViewModel = viewModel()
    val saved by vm.articles.collectAsState(initial = emptyList())
    val wordStates by vm.wordStates.collectAsState()
    val scope = rememberCoroutineScope()
    // 后台发布的公共短文（is_saved=false）；用户收藏的副本（is_saved=true）
    val published = saved.filter { !it.is_saved && !it.is_deleted }
    val savedArticles = saved.filter { it.is_saved && !it.is_deleted }
    val recommended = if (published.isEmpty()) BUILTIN_ARTICLES else published
    var active by remember { mutableStateOf<ReadingArticleEntity?>(null) }
    var pickedWord by remember { mutableStateOf<String?>(null) }
    var speaking by remember { mutableStateOf(false) }
    val audio = remember { WordAudioPlayer(context) { speaking = it } }
    DisposableEffect(Unit) { onDispose { audio.shutdown() } }

    if (active == null) {
        Column(Modifier.fillMaxSize().background(c.bgCanvas).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("阅读", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
            Text("点击任意单词查看释义，一键加入收藏夹", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            Spacer(Modifier.height(18.dp))
            Text("推荐短文", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Spacer(Modifier.height(10.dp))
            recommended.forEach { article ->
                ArticleCard(article, onOpen = { active = article }, onSave = { vm.saveArticle(article) })
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text("我的收藏", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Spacer(Modifier.height(10.dp))
            if (savedArticles.isEmpty()) {
                EmptyState("还没有收藏文章", "打开一篇短文，点击右上角收藏即可离线阅读")
            } else {
                savedArticles.forEach { article ->
                    ArticleCard(article, onOpen = { active = article }, onSave = {})
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    } else {
        val article = active!!
        Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
            Row(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(LexiIcons.ArrowBack, contentDescription = "返回", tint = c.textPrimary,
                    modifier = Modifier.size(28.dp).clickableClean { active = null }.padding(4.dp))
                Spacer(Modifier.width(10.dp))
                Text(article.title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                Icon(LexiIcons.Speaker, contentDescription = "朗读全文", tint = if (speaking) c.brandPrimary else c.textSecondary,
                    modifier = Modifier.size(28.dp).clickableClean { audio.speakText(article.content) }.padding(4.dp))
                Icon(if (article.is_saved) LexiIcons.BookmarkFilled else LexiIcons.Bookmark,
                    contentDescription = "收藏文章", tint = if (article.is_saved) c.brandPrimary else c.textSecondary,
                    modifier = Modifier.size(28.dp).clickableClean {
                        if (!article.is_saved) vm.saveArticle(article)
                        active = article.copy(is_saved = true)
                    }.padding(4.dp))
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                WordImage("article-images", article.cover_path, modifier = Modifier.fillMaxWidth().height(180.dp))
                Spacer(Modifier.height(18.dp))
                Text(article.level.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                Spacer(Modifier.height(6.dp))
                Text("蓝色下划线：生词 · 灰色：已学 · 橙色：已收藏", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                Spacer(Modifier.height(10.dp))
                ClickableEnglishText(article.content, wordStates) { pickedWord = it }
                Spacer(Modifier.height(24.dp))
                ArticleVocabularySection(
                    content = article.content,
                    learned = wordStates.learned,
                    favorites = wordStates.favorites,
                    onWordClick = { pickedWord = it },
                    onAddAll = { words -> scope.launch { vm.addWordsToWordbook(words) } }
                )
                Spacer(Modifier.height(20.dp))
                FollowReadSection(article.content, onSpeak = { audio.speakText(it) })
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    pickedWord?.let { w ->
        WordPopupSheet(word = w, onDismiss = { pickedWord = null }, onSpeak = { audio.speakWord(null, null, w) }, onSaved = {})
    }
}

@Composable
private fun ArticleCard(article: ReadingArticleEntity, onOpen: () -> Unit, onSave: () -> Unit) {
    val c = LexiColor
    LexiCard(onClick = onOpen) {
        WordImage("article-images", article.cover_path, modifier = Modifier.fillMaxWidth().height(110.dp), corner = 16.dp)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clip(RoundedCornerShape(6.dp)).background(c.brandPrimarySoft).padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(article.level.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
            }
            Spacer(Modifier.weight(1f))
            if (article.is_saved) {
                Icon(LexiIcons.BookmarkFilled, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(article.title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Spacer(Modifier.height(6.dp))
        Text(article.content.take(90) + "...", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, maxLines = 2)
    }
}

@Composable
private fun ClickableEnglishText(text: String, states: ReadingWordStates, onWordClick: (String) -> Unit) {
    val c = LexiColor
    val annotated = buildAnnotatedString {
        var last = 0
        Regex("[A-Za-z]+(?:'[A-Za-z]+)?").findAll(text).forEach { m ->
            append(text.substring(last, m.range.first))
            val lower = m.value.lowercase()
            pushStringAnnotation("WORD", lower)
            val style = when {
                lower in states.favorites -> SpanStyle(
                    color = c.brandSecondary, fontWeight = FontWeight.SemiBold,
                    textDecoration = TextDecoration.Underline
                )
                lower in states.learned -> SpanStyle(color = c.textSecondary)
                else -> SpanStyle(color = c.brandPrimary, textDecoration = TextDecoration.Underline)
            }
            withStyle(style) { append(m.value) }
            pop()
            last = m.range.last + 1
        }
        append(text.substring(last))
    }
    ClickableText(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.45f),
        onClick = { offset ->
            annotated.getStringAnnotations("WORD", offset, offset).firstOrNull()?.let { onWordClick(it.item) }
        }
    )
}

private val STOP_WORDS = setOf(
    "the", "and", "for", "that", "with", "this", "from", "have", "were", "they", "there", "their",
    "what", "when", "which", "while", "where", "would", "could", "should", "about", "after", "before",
    "through", "between", "because", "during", "against", "into", "over", "under", "also", "just",
    "very", "more", "most", "some", "any", "all", "each", "every", "both", "such", "only", "same",
    "other", "than", "then", "here", "been", "being", "does", "did", "not", "but", "was", "are",
    "can", "will", "may", "has", "had", "who", "how", "why", "our", "your", "his", "her", "its",
    "you", "she", "him", "them", "who", "out", "off", "own", "too", "now", "way", "day", "one"
)

/** 本篇生词表：按出现顺序提取未学过的词，点击查词或一键加入收藏 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArticleVocabularySection(
    content: String,
    learned: Set<String>,
    favorites: Set<String>,
    onWordClick: (String) -> Unit,
    onAddAll: (List<String>) -> Unit
) {
    val c = LexiColor
    val words = remember(content, learned) {
        Regex("[A-Za-z]+(?:'[A-Za-z]+)?").findAll(content)
            .map { it.value.lowercase() }
            .filter { it.length >= 3 && it !in STOP_WORDS && it !in learned }
            .distinct()
            .take(12)
            .toList()
    }
    if (words.isEmpty()) return
    val remaining = words.filter { it !in favorites }
    LexiCard {
        Text("本篇生词 · ${words.size} 个", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text("点击生词查看释义，收藏后可在「我的收藏」中背诵", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            words.forEach { w ->
                Box(
                    Modifier
                        .heightIn(min = 34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (w in favorites) c.brandSecondary.copy(alpha = 0.18f) else c.bgSurfaceAlt)
                        .clickable { onWordClick(w) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        w, style = MaterialTheme.typography.labelLarge,
                        color = if (w in favorites) c.brandSecondary else c.textPrimary
                    )
                }
            }
        }
        if (remaining.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            LexiButton(
                "全部加入收藏", onClick = { onAddAll(remaining) },
                modifier = Modifier.fillMaxWidth(), variant = LexiButtonVariant.SECONDARY, icon = LexiIcons.Star
            )
        }
    }
}

/** 跟读基础版：用户输入听到的/跟读文本，按词级比对给出准确率，不接付费打分 API */
@Composable
private fun FollowReadSection(text: String, onSpeak: (String) -> Unit) {
    val c = LexiColor
    val firstSentence = text.split(Regex("(?<=[.!?])\\s+")).firstOrNull().orEmpty()
    var input by remember { mutableStateOf("") }
    LexiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(LexiIcons.Mic, contentDescription = null, tint = c.brandPrimary)
            Spacer(Modifier.width(8.dp))
            Text("跟读校验", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Spacer(Modifier.weight(1f))
            Icon(LexiIcons.Speaker, contentDescription = "朗读例句", tint = c.brandPrimary,
                modifier = Modifier.size(28.dp).clickableClean { onSpeak(firstSentence) }.padding(4.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(firstSentence, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(input, { input = it }, label = { Text("输入你跟读的内容") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        if (input.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            val score = tokenAccuracy(firstSentence, input)
            Text("词级匹配准确率：${(score * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = c.brandPrimary)
        }
    }
}

private fun tokenAccuracy(target: String, spoken: String): Float {
    val a = target.lowercase().split(Regex("[^a-z']+")).filter { it.isNotBlank() }
    val b = spoken.lowercase().split(Regex("[^a-z']+")).filter { it.isNotBlank() }
    if (a.isEmpty()) return 0f
    val bSet = b.toMutableList()
    val hit = a.count { w -> bSet.remove(w) }
    return hit.toFloat() / a.size
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordPopupSheet(word: String, onDismiss: () -> Unit, onSpeak: () -> Unit, onSaved: () -> Unit) {
    val c = LexiColor
    val vm: ReadingViewModel = viewModel()
    var result by remember(word) { mutableStateOf<LookupResult?>(null) }
    LaunchedEffect(word) {
        result = WordLookup.lookup(word)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Column(Modifier.padding(20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(word, style = MaterialTheme.typography.headlineLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                Icon(LexiIcons.Speaker, contentDescription = "朗读", tint = c.brandPrimary,
                    modifier = Modifier.size(32.dp).clickableClean(onSpeak).padding(5.dp))
            }
            Spacer(Modifier.height(8.dp))
            val r = result
            if (r?.displayLemma != null) {
                Text(
                    "原形：${r.displayLemma}${r.formLabel?.let { " · $it" } ?: ""}",
                    style = MaterialTheme.typography.labelLarge, color = c.brandPrimary
                )
                Spacer(Modifier.height(6.dp))
            }
            val f = r?.word
            if (f != null) {
                Text(f.phonetic_us.ifBlank { f.phonetic_uk }, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                Text(f.meaning_zh.ifBlank { f.meaning_en }, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                if (f.example_en.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(f.example_en, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            } else if (r?.online != null) {
                val online = r.online
                if (online.phonetic.isNotBlank()) {
                    Text(online.phonetic, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    Spacer(Modifier.height(8.dp))
                }
                Text(online.meaningZh, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text("在线释义 · 有道词典", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            } else if (r == null) {
                Text("正在查询…", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            } else {
                Text("词库中暂无该词释义，可直接加入收藏并稍后补充", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
            Spacer(Modifier.height(18.dp))
            LexiButton(text = "加入收藏", onClick = {
                vm.addToWordbook(
                    word = r?.displayLemma ?: word,
                    wordItemId = f?.id,
                    meaning = f?.meaning_zh ?: r?.online?.meaningZh.orEmpty(),
                    phonetic = f?.phonetic_us ?: r?.online?.phonetic.orEmpty()
                )
                onSaved(); onDismiss()
            }, modifier = Modifier.fillMaxWidth(), icon = LexiIcons.Star)
        }
    }
}

private fun Modifier.clickableClean(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
