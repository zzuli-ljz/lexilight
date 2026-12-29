package com.lexilight.app.feature.study

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.RemoteConfigManager
import com.lexilight.app.core.SoundEffects
import com.lexilight.app.core.WordAudioPlayer
import com.lexilight.app.data.local.UserWordEntity
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.domain.sm2.Sm2Quality
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.ui.components.CheckInSuccessOverlay
import com.lexilight.app.ui.components.EmptyState
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.components.MasteryBadge
import com.lexilight.app.ui.components.WordImage
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable private data class BiExample(val en: String = "", val zh: String = "")
@Serializable private data class PhraseItem(val phrase: String = "", val zh: String = "")
@Serializable private data class WordFormItem(val name: String = "", val value: String = "")

private val cardJson = Json { ignoreUnknownKeys = true }
private inline fun <reified T> parseCardList(raw: String): List<T> =
    runCatching { cardJson.decodeFromString<List<T>>(raw) }.getOrDefault(emptyList())

/** 看汉选英题干只取首要释义，避免长词条挤占选项空间 */
private fun shortPromptMeaning(raw: String): String {
    val first = raw.split("；", ";", "\n", "。").firstOrNull()?.trim().orEmpty()
    if (first.isBlank()) return "暂无中文释义"
    return if (first.length > 22) first.take(22) + "…" else first
}

/** 百词斩式四选一背词：柔和提示音 + 分批断点续学 + 上一词回看 + 流畅翻转动效 */
@Composable
fun StudyScreen(onBack: () -> Unit) {
    val vm: StudyViewModel = viewModel()
    val ui by vm.ui.collectAsState()
    val remoteConfig by RemoteConfigManager.config.collectAsState()
    val c = LexiColor
    val context = LocalContext.current
    var speaking by remember { mutableStateOf(false) }
    val audio = remember { WordAudioPlayer(context) { speaking = it } }
    DisposableEffect(Unit) { onDispose { audio.shutdown() } }

    LaunchedEffect(Unit) { vm.loadSession() }

    // 只有「看单词选释义」在进入卡片时自动朗读；看释义选词 / 拼写 / 例句填空如果先读出来等于直接泄题
    val showWordPrompt = ui.effectiveMode == StudyMode.CHOICE && ui.promptType == PromptType.WORD_TO_MEANING
    LaunchedEffect(ui.current?.word?.id, ui.effectiveMode, ui.promptType) {
        val w = ui.current?.word
        if (w != null && ui.answerState == AnswerState.IDLE && showWordPrompt) {
            audio.speakWord(w.audio_path, w.audio_url, w.word)
        }
    }
    // 作答后（不论是选对还是选错）再朗读单词：看释义选词、拼写、例句填空的发音反馈
    LaunchedEffect(ui.answerState, ui.current?.word?.id, ui.effectiveMode, ui.promptType) {
        val w = ui.current?.word
        if (w != null && ui.answerState != AnswerState.IDLE && !showWordPrompt) {
            audio.speakWord(w.audio_path, w.audio_url, w.word)
        }
    }
    // 答对/答错柔和提示音
    LaunchedEffect(ui.answerState, ui.current?.word?.id) {
        when (ui.answerState) {
            AnswerState.CORRECT -> SoundEffects.playCorrect()
            AnswerState.WRONG -> SoundEffects.playWrong()
            AnswerState.IDLE -> Unit
        }
    }
    // 答对：显示中文意思 1 秒后直接翻页下一个
    LaunchedEffect(ui.answerState, ui.current?.word?.id) {
        if (ui.answerState == AnswerState.CORRECT) {
            delay(1000)
            vm.submit(Sm2Quality.KNOW)
        }
    }

    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        // 柔和背景光晕，提升画面层次
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 90.dp, y = (-100).dp)
                .size(320.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(c.brandPrimarySoft.copy(alpha = 0.65f), Color.Transparent)))
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-110).dp, y = 90.dp)
                .size(300.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(c.brandSecondary.copy(alpha = 0.16f), Color.Transparent)))
        )

        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    LexiIcons.ArrowBack, contentDescription = "返回", tint = c.textPrimary,
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onBack).padding(4.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (ui.finished) "本轮完成" else "本轮进度 ${ui.answered} / ${ui.total}",
                        style = MaterialTheme.typography.titleMedium, color = c.textPrimary
                    )
                    Text(
                        listOfNotNull(
                            ui.activeLibName.ifBlank { ui.source.label },
                            if (ui.newCount > 0) "新词 ${ui.newCount}" else null,
                            if (ui.reviewCount > 0) "复习 ${ui.reviewCount}" else null
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = c.brandPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    val progress by animateFloatAsState(
                        if (ui.total == 0) 0f else ui.answered.toFloat() / ui.total,
                        tween(420, easing = FastOutSlowInEasing), label = "progress"
                    )
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.bgSurfaceAlt)) {
                        Box(
                            Modifier.fillMaxWidth(progress).height(8.dp).clip(CircleShape)
                                .background(Brush.horizontalGradient(listOf(c.brandPrimary, c.brandAccent)))
                        )
                    }
                }
                Icon(
                    LexiIcons.Star, contentDescription = "收藏",
                    tint = if (ui.current?.userWord?.is_favorite == true) c.brandSecondary else c.textSecondary,
                    modifier = Modifier.size(26.dp).clip(CircleShape).clickable { vm.toggleFavorite() }.padding(3.dp)
                )
            }
            // 远程学习提示（后台可热更新，无需重装）
            if (!ui.finished && !remoteConfig.studyTip.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    remoteConfig.studyTip.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(8.dp))
            // 练习模式切换：四选一 / 拼写 / 例句填空
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StudyMode.values().forEach { m ->
                    val selected = ui.mode == m
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) c.brandPrimary else c.bgSurfaceAlt)
                            .clickable { vm.switchMode(m) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            m.label, style = MaterialTheme.typography.labelMedium,
                            color = if (selected) c.textOnPrimary else c.textSecondary, maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // 上一词快速回看：防止蒙对却不知道上一个词是什么
            AnimatedVisibility(
                visible = ui.lastWord != null && ui.answerState == AnswerState.IDLE && !ui.finished,
                enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { -10 },
                exit = fadeOut(tween(160))
            ) {
                ui.lastWord?.let { last ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.brandPrimarySoft.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("上一个", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                        Spacer(Modifier.width(10.dp))
                        Text(last.word, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            shortPromptMeaning(last.meaning_zh),
                            style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Icon(
                            LexiIcons.Speaker, contentDescription = "朗读上一词", tint = c.brandPrimary,
                            modifier = Modifier.size(22.dp).clip(CircleShape).clickable {
                                audio.speakWord(last.audio_path, last.audio_url, last.word)
                            }.padding(3.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            when {
                ui.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.brandPrimary)
                }
                ui.finished -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(132.dp).clip(CircleShape).background(Brush.radialGradient(listOf(c.brandPrimarySoft, c.bgSurfaceAlt))), contentAlignment = Alignment.Center) {
                        Icon(LexiIcons.CheckCircle, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(68.dp))
                        Icon(LexiIcons.Sparkle, contentDescription = null, tint = c.brandSecondary,
                            modifier = Modifier.size(30.dp).graphicsLayer { translationX = 48f; translationY = -44f })
                    }
                    Spacer(Modifier.height(22.dp))
                    Text("这一轮完成啦", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    Text("答对 ${ui.correct} · 需巩固 ${ui.wrong}", style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
                    Spacer(Modifier.height(10.dp))
                    Text("今天还可以继续学习下一批", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                    Spacer(Modifier.height(24.dp))
                    LexiButton(text = "返回首页", onClick = onBack)
                    Spacer(Modifier.height(10.dp))
                    LexiButton(text = "再练一组", variant = LexiButtonVariant.SECONDARY, onClick = { vm.loadSession(ignoreQuota = true) })
                }
                ui.current == null -> EmptyState(
                    ui.emptyReason.ifBlank { "今日配额已学完" },
                    if (ui.emptyReason.isBlank()) "想继续巩固的话，可以再练一组，不受每日计划限制" else "换个来源或先积累一些单词再回来",
                    if (ui.emptyReason.isBlank()) "再练一组" else null,
                    if (ui.emptyReason.isBlank()) ({ vm.loadSession(ignoreQuota = true) }) else null
                )
                else -> {
                    val card = ui.current!!
                    key(card.word.id + "_" + ui.effectiveMode.name) {
                        if (ui.effectiveMode == StudyMode.SPELLING) {
                            WordSpellingCard(
                                card = card,
                                ui = ui,
                                speaking = speaking,
                                modifier = Modifier.weight(1f),
                                onSpeak = { audio.speakWord(it.audio_path, it.audio_url, it.word) },
                                onSpeakText = { audio.speakText(it) },
                                onInput = { vm.updateSpellingInput(it) },
                                onHint = { vm.toggleSpellingHint() },
                                onSubmit = { vm.submitSpelling() },
                                onContinue = { vm.submit(Sm2Quality.UNKNOWN) }
                            )
                        } else {
                            WordChoiceCard(
                                card = card,
                                ui = ui,
                                speaking = speaking,
                                modifier = Modifier.weight(1f),
                                onSpeak = { audio.speakWord(it.audio_path, it.audio_url, it.word) },
                                onSpeakText = { audio.speakText(it) },
                                onChoose = { vm.choose(it) },
                                onContinue = { vm.submit(Sm2Quality.UNKNOWN) }
                            )
                        }
                    }
                }
            }
        }

        CheckInSuccessOverlay(visible = ui.checkInShown, streakDays = ui.streakDays, onDismiss = { vm.dismissCheckIn() })
    }
}

@Composable
private fun WordChoiceCard(
    card: StudyCard,
    ui: StudyUiState,
    speaking: Boolean,
    modifier: Modifier = Modifier,
    onSpeak: (WordItemEntity) -> Unit,
    onSpeakText: (String) -> Unit,
    onChoose: (String) -> Unit,
    onContinue: () -> Unit
) {
    val c = LexiColor
    val rotation = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    val entrance = remember { Animatable(0f) }
    val word = card.word
    val state = ui.answerState

    LaunchedEffect(word.id) {
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        rotation.snapTo(0f)
        shake.snapTo(0f)
    }
    LaunchedEffect(state, word.id) {
        if (state == AnswerState.WRONG) {
            shake.animateTo(-8f, tween(55))
            shake.animateTo(8f, tween(75))
            shake.animateTo(0f, tween(55))
            delay(160)
            rotation.animateTo(180f, tween(420, easing = FastOutSlowInEasing))
        } else {
            rotation.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        }
    }

    Column(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .graphicsLayer {
                    rotationY = rotation.value
                    cameraDistance = 12f * density
                    translationX = shake.value
                    alpha = entrance.value
                    translationY = (1f - entrance.value) * 26f
                }
                .shadow(10.dp, RoundedCornerShape(28.dp), ambientColor = c.outline, spotColor = c.outline)
                .clip(RoundedCornerShape(28.dp))
                .background(c.bgSurface)
                .border(1.dp, c.outline.copy(alpha = 0.6f), RoundedCornerShape(28.dp))
                .padding(20.dp)
        ) {
            if (rotation.value < 90f) {
                ChoiceFace(
                    word = word,
                    ui = ui,
                    cloze = ui.cloze.takeIf { ui.effectiveMode == StudyMode.CLOZE },
                    speaking = speaking,
                    onSpeak = onSpeak,
                    onChoose = onChoose
                )
            } else {
                DetailFace(
                    word = word,
                    userWord = card.userWord,
                    speaking = speaking,
                    modifier = Modifier.graphicsLayer { rotationY = 180f },
                    onSpeak = onSpeak,
                    onSpeakText = onSpeakText
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        when (state) {
            AnswerState.IDLE -> Text(
                if (ui.effectiveMode == StudyMode.CLOZE) "选出填入空格的单词 · 答对自动进入下一题"
                else "选出正确答案 · 答对自动进入下一词",
                style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            AnswerState.CORRECT -> Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(LexiIcons.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("回答正确", style = MaterialTheme.typography.labelMedium, color = c.success)
            }
            AnswerState.WRONG -> LexiButton(
                text = "我认识了，继续", icon = LexiIcons.ArrowForward,
                modifier = Modifier.fillMaxWidth(), onClick = onContinue
            )
        }
    }
}

@Composable
private fun ChoiceFace(
    word: WordItemEntity,
    ui: StudyUiState,
    cloze: ClozePrompt?,
    speaking: Boolean,
    onSpeak: (WordItemEntity) -> Unit,
    onChoose: (String) -> Unit
) {
    val c = LexiColor
    val isWrong = ui.answerState == AnswerState.WRONG
    val isCorrect = ui.answerState == AnswerState.CORRECT
    val isMeaningPrompt = ui.promptType == PromptType.WORD_TO_MEANING

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (cloze != null) {
            Text(
                if (cloze.fromPhrase) "固定搭配填空" else "例句填空",
                style = MaterialTheme.typography.labelMedium, color = c.brandPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Text(
                cloze.sentence,
                style = MaterialTheme.typography.headlineSmall, color = c.textPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            if (cloze.zh.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    cloze.zh, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                shortPromptMeaning(word.meaning_zh),
                style = MaterialTheme.typography.labelMedium, color = c.brandPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            if (isCorrect) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text("${cloze.answer}  ·  ${word.word}", style = MaterialTheme.typography.titleMedium, color = c.success)
                    Spacer(Modifier.width(8.dp))
                    Icon(LexiIcons.Speaker, contentDescription = "朗读", tint = c.success,
                        modifier = Modifier.size(26.dp).clip(CircleShape).background(c.bgSurfaceAlt).clickable { onSpeak(word) }.padding(4.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "选出填入空格的单词",
                style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
        } else if (isMeaningPrompt && !word.image_path.isNullOrBlank()) {
            WordImage("word-images", word.image_path, modifier = Modifier.fillMaxWidth().height(156.dp))
            Spacer(Modifier.height(14.dp))
        }
        if (cloze == null && isMeaningPrompt) {
            Text(word.word, style = MaterialTheme.typography.displayLarge, color = c.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text(word.phonetic_us.ifBlank { word.phonetic_uk }, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                Spacer(Modifier.width(8.dp))
                Icon(
                    LexiIcons.Speaker, contentDescription = "朗读", tint = if (speaking) c.brandPrimary else c.textSecondary,
                    modifier = Modifier.size(28.dp).clip(CircleShape).background(c.bgSurfaceAlt).clickable { onSpeak(word) }.padding(5.dp)
                )
            }
            if (isCorrect) {
                Spacer(Modifier.height(10.dp))
                Text(
                    word.meaning_zh.ifBlank { "暂无中文释义" },
                    style = MaterialTheme.typography.titleMedium, color = c.success,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
            }
        } else if (cloze == null) {
            Text(
                shortPromptMeaning(word.meaning_zh),
                style = MaterialTheme.typography.headlineMedium, color = c.textPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            if (word.pos.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(word.pos, style = MaterialTheme.typography.labelMedium, color = c.brandPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            if (isCorrect) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(word.word, style = MaterialTheme.typography.titleLarge, color = c.success)
                    Spacer(Modifier.width(8.dp))
                    Icon(LexiIcons.Speaker, contentDescription = "朗读", tint = c.success,
                        modifier = Modifier.size(26.dp).clip(CircleShape).background(c.bgSurfaceAlt).clickable { onSpeak(word) }.padding(4.dp))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (cloze == null) {
            Text(
                if (isMeaningPrompt) "选出正确的中文意思" else "根据中文选出对应的单词",
                style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
        }
        ui.options.forEachIndexed { index, opt ->
            val selected = ui.selectedText == opt.text
            val answered = ui.answerState != AnswerState.IDLE
            val highlight = when {
                !answered -> c.bgSurfaceAlt
                opt.isCorrect -> c.success.copy(alpha = 0.16f)
                selected && isWrong -> c.danger.copy(alpha = 0.16f)
                else -> c.bgSurfaceAlt
            }
            val borderColor = when {
                !answered -> Color.Transparent
                opt.isCorrect -> c.success
                selected && isWrong -> c.danger
                else -> Color.Transparent
            }
            val dim = answered && !opt.isCorrect && !selected
            val scale by animateFloatAsState(if (answered && opt.isCorrect) 1.02f else 1f, tween(220))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(highlight)
                    .border(if (borderColor == Color.Transparent) 0.dp else 1.5.dp, borderColor, RoundedCornerShape(16.dp))
                    .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (dim) 0.45f else 1f }
                    .clickable(enabled = !answered) { onChoose(opt.text) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(
                        if (answered && opt.isCorrect) c.success else c.bgSurface
                    ), contentAlignment = Alignment.Center
                ) {
                    Text(('A' + index).toString(), style = MaterialTheme.typography.labelLarge,
                        color = if (answered && opt.isCorrect) c.textOnPrimary else c.textSecondary)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    opt.text, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                AnimatedVisibility(visible = answered && opt.isCorrect, enter = scaleIn(tween(240)) + fadeIn(tween(180))) {
                    Icon(LexiIcons.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun DetailFace(
    word: WordItemEntity,
    userWord: UserWordEntity,
    speaking: Boolean,
    modifier: Modifier = Modifier,
    onSpeak: (WordItemEntity) -> Unit,
    onSpeakText: (String) -> Unit
) {
    val c = LexiColor
    val phrases = parseCardList<PhraseItem>(word.phrases_json).take(3)
    val forms = parseCardList<WordFormItem>(word.forms_json).take(4)
    val examples = parseCardList<BiExample>(word.examples_json).take(2)
        .ifEmpty { listOf(BiExample(word.example_en, word.example_zh)) }
        .filter { it.en.isNotBlank() }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(word.word, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
            MasteryBadge(userWord.mastery_status)
            Spacer(Modifier.width(8.dp))
            Icon(LexiIcons.Speaker, contentDescription = "朗读", tint = if (speaking) c.brandPrimary else c.textSecondary,
                modifier = Modifier.size(30.dp).clip(CircleShape).background(c.bgSurfaceAlt).clickable { onSpeak(word) }.padding(6.dp))
        }
        Text(word.phonetic_us.ifBlank { word.phonetic_uk }, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
        if (word.pos.isNotBlank()) Text(word.pos, style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
        Text(word.meaning_zh.ifBlank { "暂无中文释义" }, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        if (word.meaning_en.isNotBlank()) Text(word.meaning_en, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)

        if (!word.image_path.isNullOrBlank()) {
            WordImage("word-images", word.image_path, modifier = Modifier.fillMaxWidth().height(150.dp))
        }
        if (phrases.isNotEmpty()) {
            Text("固定搭配", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.bgSurfaceAlt).padding(12.dp)) {
                phrases.forEach { p ->
                    Text("${p.phrase}  ${p.zh}", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
        if (forms.isNotEmpty()) {
            Text("词形变化", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
            Text(forms.joinToString("  ·  ") { "${it.name} ${it.value}" }, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
        examples.forEach { ex ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.bgSurfaceAlt).padding(14.dp)) {
                Text(ex.en, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                if (ex.zh.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(ex.zh, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onSpeakText(ex.en) }) {
                    Icon(LexiIcons.Speaker, contentDescription = "朗读例句", tint = c.brandPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("朗读例句", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                }
            }
        }
    }
}

/** 回忆型拼写练习：看中文 + 音标输入英文，答错翻转查看详情 */
@Composable
private fun WordSpellingCard(
    card: StudyCard,
    ui: StudyUiState,
    speaking: Boolean,
    modifier: Modifier = Modifier,
    onSpeak: (WordItemEntity) -> Unit,
    onSpeakText: (String) -> Unit,
    onInput: (String) -> Unit,
    onHint: () -> Unit,
    onSubmit: () -> Unit,
    onContinue: () -> Unit
) {
    val c = LexiColor
    val rotation = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    val entrance = remember { Animatable(0f) }
    val word = card.word
    val state = ui.answerState

    LaunchedEffect(word.id) {
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        rotation.snapTo(0f)
        shake.snapTo(0f)
    }
    LaunchedEffect(state, word.id) {
        if (state == AnswerState.WRONG) {
            shake.animateTo(-8f, tween(55))
            shake.animateTo(8f, tween(75))
            shake.animateTo(0f, tween(55))
            delay(160)
            rotation.animateTo(180f, tween(420, easing = FastOutSlowInEasing))
        } else {
            rotation.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        }
    }

    Column(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .graphicsLayer {
                    rotationY = rotation.value
                    cameraDistance = 12f * density
                    translationX = shake.value
                    alpha = entrance.value
                    translationY = (1f - entrance.value) * 26f
                }
                .shadow(10.dp, RoundedCornerShape(28.dp), ambientColor = c.outline, spotColor = c.outline)
                .clip(RoundedCornerShape(28.dp))
                .background(c.bgSurface)
                .border(1.dp, c.outline.copy(alpha = 0.6f), RoundedCornerShape(28.dp))
                .padding(20.dp)
        ) {
            if (rotation.value < 90f) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Text("拼写练习", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Text(
                        shortPromptMeaning(word.meaning_zh),
                        style = MaterialTheme.typography.headlineMedium, color = c.textPrimary,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                    if (word.pos.isNotBlank() && !shortPromptMeaning(word.meaning_zh).startsWith(word.pos)) {
                        Spacer(Modifier.height(4.dp))
                        Text(word.pos, style = MaterialTheme.typography.labelMedium, color = c.brandPrimary,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                    val phonetic = word.phonetic_us.ifBlank { word.phonetic_uk }
                    if (phonetic.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Text(phonetic, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                            Spacer(Modifier.width(8.dp))
                            Icon(LexiIcons.Speaker, contentDescription = "朗读", tint = if (speaking) c.brandPrimary else c.textSecondary,
                                modifier = Modifier.size(28.dp).clip(CircleShape).background(c.bgSurfaceAlt).clickable { onSpeak(word) }.padding(5.dp))
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    OutlinedTextField(
                        value = ui.spellingInput,
                        onValueChange = onInput,
                        label = { Text("输入英文单词") },
                        enabled = state == AnswerState.IDLE,
                        singleLine = true,
                        isError = state == AnswerState.WRONG,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    if (state == AnswerState.IDLE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            LexiButton("提示", variant = LexiButtonVariant.SECONDARY, onClick = onHint, modifier = Modifier.weight(1f))
                            LexiButton("提交", onClick = onSubmit, enabled = ui.spellingInput.isNotBlank(), modifier = Modifier.weight(1f))
                        }
                        if (ui.spellingHint) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "首字母 ${word.word.take(1)} · 共 ${word.word.length} 个字母",
                                style = MaterialTheme.typography.labelMedium, color = c.brandPrimary,
                                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Text(
                            "正确拼写：${word.word}",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (state == AnswerState.CORRECT) c.success else c.danger,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                DetailFace(
                    word = word,
                    userWord = card.userWord,
                    speaking = speaking,
                    modifier = Modifier.graphicsLayer { rotationY = 180f },
                    onSpeak = onSpeak,
                    onSpeakText = onSpeakText
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        when (state) {
            AnswerState.IDLE -> Text(
                "根据释义拼出单词 · 答对自动进入下一词",
                style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            AnswerState.CORRECT -> Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(LexiIcons.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("拼写正确", style = MaterialTheme.typography.labelMedium, color = c.success)
            }
            AnswerState.WRONG -> LexiButton(
                text = "我认识了，继续", icon = LexiIcons.ArrowForward,
                modifier = Modifier.fillMaxWidth(), onClick = onContinue
            )
        }
    }
}
