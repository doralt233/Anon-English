package com.anonenglish.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.data.local.WordStatus
import com.anonenglish.app.model.Accent
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class VocabFilter(val label: String) {
    ALL("全部"),
    UNLEARNED("未学"),
    LEARNED("已学"),
    SAVED("生词本"),
    SKIPPED("已跳过")
}

@Composable
fun VocabBrowserScreen(
    state: StudyState,
    accent: Accent,
    busy: Boolean,
    speak: (String) -> Unit,
    bookmarkWord: (Long) -> Unit,
    removeMistake: (Long) -> Unit,
    skipWord: (Long) -> Unit = {},
    unskipWord: (Long) -> Unit = {},
    back: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(VocabFilter.ALL) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var confirmSkip by remember { mutableStateOf<WordEntity?>(null) }
    val listState = rememberLazyListState()

    var filtered by remember { mutableStateOf(emptyList<WordStatus>()) }
    LaunchedEffect(state.words, query, filter) {
        val q = query.trim()
        if (q.isNotEmpty()) delay(100)
        filtered = withContext(Dispatchers.Default) {
            state.words.filter { item ->
                if (!item.word.active) return@filter false
                val matchFilter = when (filter) {
                    VocabFilter.ALL -> true
                    VocabFilter.UNLEARNED -> item.last == null && !item.skipped
                    VocabFilter.LEARNED -> item.last != null
                    VocabFilter.SAVED -> item.missed != null
                    VocabFilter.SKIPPED -> item.skipped
                }
                if (!matchFilter) return@filter false
                if (q.isEmpty()) true
                else item.word.english.contains(q, true) || item.word.meaning.contains(q, true)
            }
        }
    }

    LaunchedEffect(filter, query) {
        if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0)
    }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = withFeedback(back)) {
                    Icon(Glyphs.Arrow, "返回背单词", Modifier.rotate(180f))
                }
                Column(Modifier.weight(1f)) {
                    Text("${state.level.title}完整词库", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    val skipNote = if (state.skippedWordCount > 0) " · 已跳过 ${state.skippedWordCount}" else ""
                    Text(
                        "共 ${state.activeWordCount} 词 · 已学 ${state.learnedWordCount} · 掌握 ${state.masteredWordCount}$skipNote",
                        color = Muted, fontSize = 13.sp
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                singleLine = true,
                placeholder = { Text("搜索英文单词或中文释义…", color = Muted) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = withFeedback { query = "" }) {
                            Icon(Glyphs.Close, "清空搜索", tint = Muted)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("vocabSearch"),
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White,
                    unfocusedBorderColor = Line
                )
            )

            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VocabFilter.entries.forEach { item ->
                    val selected = filter == item
                    FilterChip(
                        selected = selected,
                        onClick = withFeedback { filter = item },
                        modifier = Modifier.testTag("vocabFilter_${item.name}"),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SoftAccent,
                            selectedLabelColor = AccentColor,
                            containerColor = Color.White,
                            labelColor = Muted
                        ),
                        label = {
                            val suffix = if (item == VocabFilter.SKIPPED && state.skippedWordCount > 0) " ${state.skippedWordCount}" else ""
                            Text(
                                item.label + suffix,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    )
                }
            }
            Text(
                "匹配 ${filtered.size} 词 · 按近年真题高频优先排列",
                color = Muted, fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
            )
        }

        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f).testTag("vocabList"),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    Panel {
                        Text(
                            if (filter == VocabFilter.SKIPPED) "当前还没有已跳过的熟词。可在翻面后的单词卡、词库或单词地图中暂停复习。"
                            else "没有找到符合条件的单词，换个关键词或筛选条件试试。",
                            color = Muted
                        )
                    }
                }
            }
            items(
                items = filtered,
                key = { it.word.id },
                contentType = { if (expandedId == it.word.id) "expanded" else "compact" }
            ) { item ->
                VocabItemCard(
                    item = item,
                    accent = accent,
                    expanded = expandedId == item.word.id,
                    busy = busy,
                    onToggle = { expandedId = if (expandedId == item.word.id) null else item.word.id },
                    speak = speak,
                    onBookmark = { bookmarkWord(item.word.id) },
                    onRemoveMistake = { removeMistake(item.word.id) },
                    onRequestSkip = { confirmSkip = item.word },
                    onUnskip = { unskipWord(item.word.id) }
                )
            }
        }
    }

    confirmSkip?.let { word ->
        AlertDialog(
            onDismissRequest = { confirmSkip = null },
            title = { Text("暂停复习「${word.english}」？") },
            text = { Text("设为已熟悉后将从每日复习和随身听今日组暂停，不会删除学习历史和生词本记录，随时可在「已跳过」中恢复。") },
            confirmButton = {
                TextButton(onClick = withFeedback { confirmSkip = null; skipWord(word.id) }) {
                    Text("确认暂停")
                }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { confirmSkip = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun VocabItemCard(
    item: WordStatus,
    accent: Accent,
    expanded: Boolean,
    busy: Boolean,
    onToggle: () -> Unit,
    speak: (String) -> Unit,
    onBookmark: () -> Unit,
    onRemoveMistake: () -> Unit,
    onRequestSkip: () -> Unit,
    onUnskip: () -> Unit
) {
    val word = item.word
    val phonetic = if (accent == Accent.UK) word.ukPhonetic.ifBlank { word.phonetic } else word.phonetic
    val saved = item.missed != null
    val statusBadge = when {
        item.skipped -> "已跳过"
        (item.last?.proficiency ?: 0) >= 1 -> "已掌握 ${item.last!!.proficiency}级"
        item.last != null -> "复习中"
        else -> null
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = withFeedback(onToggle))
            .testTag("vocab_${word.english}")
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(word.english, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        if (statusBadge != null) {
                            Text(
                                statusBadge,
                                Modifier.background(if (item.skipped) Track else SoftAccent, CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                color = if (item.skipped) Muted else AccentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (phonetic.isNotBlank()) {
                        Text(phonetic, color = Muted, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(word.definition, fontSize = 15.sp, lineHeight = 21.sp)
                }
                SpeakButton("朗读 ${word.english}") { speak(word.english) }
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = Line)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(word.example, fontSize = 15.sp, lineHeight = 22.sp)
                            Text(word.translation, color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
                        }
                        SpeakButton("朗读例句") { speak(word.example) }
                    }
                    if (word.tip.isNotBlank()) {
                        Row(
                            Modifier.fillMaxWidth().background(SoftAccent.copy(alpha = .7f), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Glyphs.SparkPick, null, Modifier.padding(top = 3.dp).size(14.dp), tint = AccentColor)
                            Text(
                                word.tip,
                                fontSize = 13.sp, lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            word.source.ifBlank { "${word.level.title}大纲词汇" },
                            color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                enabled = !busy,
                                onClick = withFeedback { if (item.skipped) onUnskip() else onRequestSkip() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag(if (item.skipped) "unskip_${word.english}" else "skip_${word.english}")
                            ) {
                                Text(if (item.skipped) "恢复复习" else "暂停复习", fontWeight = FontWeight.Medium)
                            }
                            TextButton(
                                enabled = !busy,
                                onClick = withFeedback { if (saved) onRemoveMistake() else onBookmark() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(if (saved) "移出生词本" else "加入生词本", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
