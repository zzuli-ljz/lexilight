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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.TtsHelper
import com.lexilight.app.data.local.ReadingArticleEntity
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.theme.LexiTheme
import com.lexilight.app.ui.components.EmptyState
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.components.LexiCard
import com.lexilight.app.ui.components.WordImage
import com.lexilight.app.ui.icons.LexiIcons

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
    // 后台发布的公共短文（is_saved=false）；用户收藏的副本（is_saved=true）
    val published = saved.filter { !it.is_saved && !it.is_deleted }
    val savedArticles = saved.filter { it.is_saved && !it.is_deleted }
    val recommended = if (published.isEmpty()) BUILTIN_ARTICLES else published
    var active by remember { mutableStateOf<ReadingArticleEntity?>(null) }
    var pickedWord by remember { mutableStateOf<String?>(null) }
    var speaking by remember { mutableStateOf(false) }
    val tts = remember { TtsHelper(context) { speaking = it } }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }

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
                    modifier = Modifier.size(28.dp).clickableClean { tts.speak(article.content) }.padding(4.dp))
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
                Spacer(Modifier.height(8.dp))
                ClickableEnglishText(article.content) { pickedWord = it }
                Spacer(Modifier.height(24.dp))
                FollowReadSection(article.content, onSpeak = { tts.speak(it) })
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    pickedWord?.let { w ->
        WordPopupSheet(word = w, onDismiss = { pickedWord = null }, onSpeak = { tts.speak(w) }, onSaved = {})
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
private fun ClickableEnglishText(text: String, onWordClick: (String) -> Unit) {
    val c = LexiColor
    val annotated = buildAnnotatedString {
        var last = 0
        Regex("[A-Za-z]+(?:'[A-Za-z]+)?").findAll(text).forEach { m ->
            append(text.substring(last, m.range.first))
            pushStringAnnotation("WORD", m.value.lowercase())
            withStyle(SpanStyle(color = c.textPrimary, textDecoration = TextDecoration.Underline)) { append(m.value) }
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
    var found by remember(word) { mutableStateOf<com.lexilight.app.data.local.WordItemEntity?>(null) }
    LaunchedEffect(word) {
        found = runCatching { SupabaseModule.db.wordItemDao().search(word) }
            .getOrNull()?.firstOrNull { it.word.equals(word, ignoreCase = true) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Column(Modifier.padding(20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(word, style = MaterialTheme.typography.headlineLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                Icon(LexiIcons.Speaker, contentDescription = "朗读", tint = c.brandPrimary,
                    modifier = Modifier.size(32.dp).clickableClean(onSpeak).padding(5.dp))
            }
            Spacer(Modifier.height(8.dp))
            val f = found
            if (f != null) {
                Text(f.phonetic_us.ifBlank { f.phonetic_uk }, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                Text(f.meaning_zh.ifBlank { f.meaning_en }, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                if (f.example_en.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(f.example_en, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            } else {
                Text("词库中暂无该词释义，可直接加入收藏并稍后补充", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
            Spacer(Modifier.height(18.dp))
            LexiButton(text = "加入收藏", onClick = {
                vm.addToWordbook(
                    word = word,
                    wordItemId = found?.id,
                    meaning = found?.meaning_zh.orEmpty(),
                    phonetic = found?.phonetic_us.orEmpty()
                )
                onSaved(); onDismiss()
            }, modifier = Modifier.fillMaxWidth(), icon = LexiIcons.Star)
        }
    }
}

private fun Modifier.clickableClean(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
