package com.lexilight.app.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.core.StudyLaunch
import com.lexilight.app.data.local.CustomWordbookEntity
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.local.WordLibEntity
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.theme.LexiTheme
import com.lexilight.app.ui.components.EmptyState
import com.lexilight.app.ui.components.LexiConfirmDialog
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.components.LexiCard
import com.lexilight.app.ui.components.MasteryBadge
import com.lexilight.app.ui.components.WordImage
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val DIFFICULTY_LABELS = mapOf(
    "all" to "全部", "beginner" to "零基础", "cet4" to "四级", "cet6" to "六级", "kaoyan" to "考研", "advanced" to "高阶"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onStartStudy: () -> Unit) {
    val vm: LibraryViewModel = viewModel()
    val scope = rememberCoroutineScope()
    val libs by vm.libs.collectAsState(initial = emptyList())
    val books by vm.books.collectAsState(initial = emptyList())
    val progress by vm.progress.collectAsState()
    val activeLibId by vm.activeLibId.collectAsState()
    val c = LexiColor
    var query by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf("all") }
    var showCreateBook by remember { mutableStateOf(false) }
    var showAddWord by remember { mutableStateOf(false) }
    var detailWord by remember { mutableStateOf<WordItemEntity?>(null) }
    var pendingLib by remember { mutableStateOf<WordLibEntity?>(null) }

    val filtered = libs.filter {
        (difficulty == "all" || it.difficulty == difficulty) &&
            (query.isBlank() || it.name.contains(query, true) || it.description.contains(query, true))
    }

    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 90.dp, y = (-100).dp).size(300.dp).clip(CircleShape)
                .background(Brush.radialGradient(listOf(c.brandPrimarySoft.copy(alpha = 0.85f), Color.Transparent)))
        )
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("词库", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                Icon(LexiIcons.LibraryBook, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("搜索词库") },
                leadingIcon = { Icon(LexiIcons.Search, contentDescription = null, tint = c.textSecondary) },
                singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                DIFFICULTY_LABELS.forEach { (key, label) ->
                    val selected = difficulty == key
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (selected) c.brandPrimary else c.bgSurfaceAlt)
                            .clickableSelectable { difficulty = key }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelLarge,
                            color = if (selected) c.textOnPrimary else c.textSecondary, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(filtered, key = { it.id }) { lib ->
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(tween(260)) + slideInVertically(tween(300)) { 16 },
                    modifier = Modifier.animateItem()
                ) {
                    LibCard(lib, progress[lib.id], active = lib.id == activeLibId) {
                        if (lib.id != activeLibId) pendingLib = lib
                    }
                }
            }
            items(books, key = { "book_" + it.id }) { book ->
                CustomBookCard(book, onStudy = {
                    scope.launch { StudyLaunch.start("book:" + book.id); onStartStudy() }
                })
            }
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(c.brandPrimarySoft)
                        .clickableSelectable { showCreateBook = true },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(LexiIcons.Plus, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("新建生词本", style = MaterialTheme.typography.titleMedium, color = c.brandPrimary)
                    }
                }
            }
        }

        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LexiButton(text = "手动加词", onClick = { showAddWord = true }, modifier = Modifier.weight(1f), variant = LexiButtonVariant.SECONDARY, icon = LexiIcons.Plus)
            LexiButton(text = "批量导入", onClick = { showAddWord = true }, modifier = Modifier.weight(1f), icon = LexiIcons.Upload)
        }
        }
    }

    if (showCreateBook) CreateBookSheet(onDismiss = { showCreateBook = false }, onCreate = { name, desc ->
        vm.createBook(name, desc); showCreateBook = false
    })
    if (showAddWord) AddWordSheet(
        books = books,
        onDismiss = { showAddWord = false },
        onAdd = { w, m, p, bookId -> vm.addWord(w, m, p, bookId) },
        onImport = { text, bookId, cb -> vm.importText(text, bookId, cb) }
    )
    detailWord?.let { w -> WordDetailSheet(w, onClose = { detailWord = null }) }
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
private fun LibCard(lib: WordLibEntity, prog: LibProgress?, active: Boolean, onSelect: () -> Unit) {
    val c = LexiColor
    val studied = prog?.studied ?: 0
    val total = prog?.total ?: 0
    val rawPct = if (total == 0) 0f else (studied.toFloat() / total).coerceIn(0f, 1f)
    // 已学但占比极小时保留一小段可见进度，避免看起来仍是空的
    val pct = if (studied > 0) rawPct.coerceAtLeast(0.03f) else 0f
    val animatedPct by animateFloatAsState(targetValue = pct, animationSpec = tween(650), label = "libProgress")
    Box(
        Modifier
            .shadow(if (active) 8.dp else 2.dp, RoundedCornerShape(24.dp), ambientColor = c.outline, spotColor = c.outline)
            .clip(RoundedCornerShape(24.dp))
            .background(c.bgSurface)
            .border(if (active) 2.dp else 1.dp, if (active) c.brandPrimary else c.outline, RoundedCornerShape(24.dp))
            .clickableSelectable(onSelect)
            .padding(18.dp)
    ) {
        Column {
        if (!lib.cover_path.isNullOrBlank()) {
            Box {
                WordImage("lib-covers", lib.cover_path, modifier = Modifier.fillMaxWidth().height(104.dp), corner = 16.dp)
                if (active) {
                    Box(
                        Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(16.dp))
                            .background(Brush.verticalGradient(listOf(Color.Transparent, c.brandPrimary.copy(alpha = 0.30f))))
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Text(lib.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(DIFFICULTY_LABELS[lib.difficulty] ?: lib.difficulty, style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
            if (active) {
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.clip(CircleShape).background(c.brandPrimarySoft).padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text("学习中", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(lib.description, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.bgSurfaceAlt)) {
            Box(Modifier.fillMaxWidth(animatedPct).height(6.dp).clip(CircleShape).background(c.masteryMastered))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$studied / $total 已学习", style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.weight(1f))
            if (studied > 0 && total > 0) {
                val percent = rawPct * 100f
                val label = if (percent < 10f) "%.1f%%".format(percent) else "${percent.roundToInt()}%"
                Text(label, style = MaterialTheme.typography.labelMedium, color = c.masteryMastered)
            }
        }
        }
    }
}

@Composable
private fun CustomBookCard(book: CustomWordbookEntity, onStudy: () -> Unit) {
    val c = LexiColor
    LexiCard {
        if (!book.cover_path.isNullOrBlank()) {
            WordImage("lib-covers", book.cover_path, modifier = Modifier.fillMaxWidth().height(104.dp), corner = 16.dp)
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(book.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text("自定义词本", style = MaterialTheme.typography.labelMedium, color = c.brandSecondary)
        Spacer(Modifier.height(4.dp))
        Text(book.description.ifBlank { "收藏自己的生词" }, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, maxLines = 2)
        Spacer(Modifier.height(12.dp))
        LexiButton("背诵", onClick = onStudy, modifier = Modifier.fillMaxWidth(), icon = LexiIcons.Play)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateBookSheet(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("新建生词本", style = MaterialTheme.typography.titleLarge, color = LexiColor.textPrimary)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(name, { name = it }, label = { Text("词本名称") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(desc, { desc = it }, label = { Text("简介（可选）") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(18.dp))
            LexiButton("创建", onClick = { onCreate(name, desc) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddWordSheet(
    books: List<CustomWordbookEntity>,
    onDismiss: () -> Unit,
    onAdd: (String, String, String, String?) -> Unit,
    onImport: (String, String?, (Int) -> Unit) -> Unit
) {
    var word by remember { mutableStateOf("") }
    var meaning by remember { mutableStateOf("") }
    var phonetic by remember { mutableStateOf("") }
    var paste by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var selectedBookId by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("添加生词", style = MaterialTheme.typography.titleLarge, color = LexiColor.textPrimary)
            Spacer(Modifier.height(14.dp))
            if (books.isNotEmpty()) {
                Text("加入词本", style = MaterialTheme.typography.labelMedium, color = LexiColor.textSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    Box(
                        Modifier.clip(CircleShape)
                            .background(if (selectedBookId == null) LexiColor.brandPrimary else LexiColor.bgSurfaceAlt)
                            .clickableSelectable { selectedBookId = null }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text("不指定", style = MaterialTheme.typography.labelMedium,
                            color = if (selectedBookId == null) LexiColor.textOnPrimary else LexiColor.textSecondary)
                    }
                    books.forEach { b ->
                        val selected = selectedBookId == b.id
                        Box(
                            Modifier.clip(CircleShape)
                                .background(if (selected) LexiColor.brandPrimary else LexiColor.bgSurfaceAlt)
                                .clickableSelectable { selectedBookId = b.id }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(b.name, style = MaterialTheme.typography.labelMedium,
                                color = if (selected) LexiColor.textOnPrimary else LexiColor.textSecondary, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            OutlinedTextField(word, { word = it }, label = { Text("单词") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(phonetic, { phonetic = it }, label = { Text("音标（可选）") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(meaning, { meaning = it }, label = { Text("中文释义") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(12.dp))
            LexiButton("保存单词", onClick = {
                onAdd(word, meaning, phonetic, selectedBookId); word = ""; meaning = ""; phonetic = ""; result = "已加入生词本"
            }, enabled = word.isNotBlank(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
            Text("粘贴批量导入", style = MaterialTheme.typography.titleMedium, color = LexiColor.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text("每行一条：apple,苹果 或 apple 苹果", style = MaterialTheme.typography.labelMedium, color = LexiColor.textSecondary)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(paste, { paste = it }, label = { Text("粘贴词表") }, minLines = 4, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
            if (result.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(result, color = LexiColor.success, style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.height(12.dp))
            LexiButton("批量导入", onClick = {
                onImport(paste, selectedBookId) { n -> result = "成功导入 $n 个单词" }
            }, enabled = paste.isNotBlank(), modifier = Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordDetailSheet(word: WordItemEntity, onClose: () -> Unit) {
    val c = LexiColor
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (!word.image_path.isNullOrBlank()) {
                WordImage("word-images", word.image_path, modifier = Modifier.fillMaxWidth().height(180.dp))
                Spacer(Modifier.height(14.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(word.word, style = MaterialTheme.typography.headlineLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                MasteryBadge("new")
            }
            Spacer(Modifier.height(6.dp))
            Text(word.phonetic_us.ifBlank { word.phonetic_uk }, style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
            Spacer(Modifier.height(12.dp))
            Text(word.meaning_zh, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            if (word.example_en.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(word.example_en, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                Text(word.example_zh, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
        }
    }
}

private fun Modifier.clickableSelectable(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
