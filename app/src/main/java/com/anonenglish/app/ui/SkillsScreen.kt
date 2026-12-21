package com.anonenglish.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.glossary
import com.anonenglish.app.data.lessons
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState

@Composable
internal fun Segment(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            SegmentedButton(
                selected = i == selected, onClick = withFeedback { select(i) },
                shape = SegmentedButtonDefaults.itemShape(i, labels.size), icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = SoftAccent, activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    activeBorderColor = AccentColor.copy(alpha = .45f), inactiveBorderColor = Muted.copy(alpha = .30f),
                    inactiveContentColor = Muted, inactiveContainerColor = Color.White
                )
            ) { Text(label, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal) }
        }
    }
}

@Composable
fun SkillsScreen(
    state: StudyState,
    busy: Boolean,
    bookmark: (String, LessonLine) -> Unit,
    speak: (String) -> Unit,
    player: SentencePlayer,
    write: () -> Unit,
    openExam: () -> Unit = {},
    onResetLessonRandom: () -> Unit = {}
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var article by rememberSaveable(state.today.toEpochDay(), state.dailyLessonIndex) {
        mutableIntStateOf(state.dailyLessonIndex.coerceIn(0, lessons.lastIndex))
    }
    val lesson = lessons[article.coerceIn(0, lessons.lastIndex)]
    val reading = rememberLazyListState()
    var sentence by rememberSaveable { mutableIntStateOf(0) }
    var subtitles by rememberSaveable { mutableIntStateOf(0) }
    var speed by rememberSaveable { mutableIntStateOf(1) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("听说读写", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = withFeedback { player.stop(); write() },
                    contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Icon(Glyphs.Pencil, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("写作/翻译练手", fontWeight = FontWeight.SemiBold)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SoftAccent.copy(alpha = .72f))
                    .clickable(onClick = withFeedback { player.stop(); openExam() })
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${state.level.title}真题模拟考试 & 六大专项训练",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 14.sp, fontWeight = FontWeight.Bold
                    )
                    Text("收录 2023–2025 年 20 套四六级真题，自动阅卷估分", color = Muted, fontSize = 12.sp)
                }
                Text("进入 →", color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Segment(listOf("阅读精读", "听力精听"), mode) {
                if (mode != it) { player.stop(); mode = it }
            }
            if (state.randomOrderEnabled && state.dailyLessonSummary != null && state.dailyLessonSummary.totalCount > 0) {
                val ls = state.dailyLessonSummary
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "今日随机精读 · 第${ls.cycle}轮（已抽 ${ls.drawnCount}/${ls.totalCount} 篇）",
                        color = Muted,
                        fontSize = 11.5.sp
                    )
                    TextButton(
                        onClick = withFeedback { player.stop(); onResetLessonRandom() },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 24.dp)
                    ) { Text("重新随机", fontSize = 11.5.sp) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                lessons.forEachIndexed { i, item ->
                    FilterChip(
                        selected = i == article, onClick = withFeedback {
                            if (i != article) {
                                player.stop()
                                sentence = 0
                                reading.requestScrollToItem(0)
                                article = i
                            }
                        },
                        modifier = Modifier.weight(1f), border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color.White, selectedLabelColor = AccentColor,
                            labelColor = Muted
                        ),
                        label = { Text("0${i + 1}   ${item.name}", fontWeight = FontWeight.SemiBold) }
                    )
                }
            }
        }
        val body = Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f)
        key(article) {
            if (mode == 0) {
                var lookup by remember { mutableStateOf<Pair<String, LessonLine>?>(null) }
                val open = remember { { word: String, line: LessonLine -> lookup = word to line } }
                val title = remember { LessonLine(lesson.title, lesson.translatedTitle) }
                LazyColumn(body.testTag("passage"), state = reading,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                    item {
                        Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                            .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 10.dp)) {
                            Text("四级精读   ·   点词查义", fontSize = 13.sp, color = AccentColor, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            LinkedSentence(title, true, open)
                        }
                    }
                    itemsIndexed(lesson.sentences, key = { i, _ -> i }) { i, line ->
                        val last = i == lesson.sentences.lastIndex
                        val radius = if (last) 22.dp else 0.dp
                        Box(Modifier.fillMaxWidth().background(Color.White,
                            RoundedCornerShape(bottomStart = radius, bottomEnd = radius))
                            .padding(horizontal = 6.dp).padding(bottom = if (last) 16.dp else 0.dp)) {
                            ReadingLine(line, open)
                        }
                    }
                }
                lookup?.let { (word, line) ->
                    val saved = state.mistakes.any { it.word.english.equals(word, true) }
                    WordSheet(word, line, saved, busy, state.level.title,
                        { speak(word) }, { bookmark(word, line) }, { lookup = null; player.stop() })
                }
            } else {
                Listening(body, lesson, player, sentence, { sentence = it }, speed, { speed = it },
                    subtitles, { subtitles = it })
            }
        }
    }
}

@Composable
private fun LinkedSentence(line: LessonLine, heading: Boolean, open: (String, LessonLine) -> Unit) {
    val color = SoftAccent
    val links = remember(line, color, open) {
        buildAnnotatedString {
            var offset = 0
            englishWord.findAll(line.en).forEach { match ->
                append(line.en.substring(offset, match.range.first))
                withLink(LinkAnnotation.Clickable(match.value,
                    styles = TextLinkStyles(pressedStyle = SpanStyle(background = color)),
                    linkInteractionListener = { open(match.value, line) })) { append(match.value) }
                offset = match.range.last + 1
            }
            append(line.en.substring(offset))
        }
    }
    Text(links, fontSize = if (heading) 24.sp else 18.sp, lineHeight = 29.sp,
        fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal)
}

@Composable
private fun ReadingLine(line: LessonLine, open: (String, LessonLine) -> Unit) {
    val parts = line.analysis
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)
        .background(if (parts == null) Color.Transparent else SoftAccent.copy(alpha = .58f), RoundedCornerShape(16.dp))
        .padding(horizontal = 12.dp).padding(top = if (parts == null) 0.dp else 10.dp)) {
        LinkedSentence(line, false, open)
        if (parts != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("长难句", Modifier.weight(1f), fontSize = 13.sp, color = Muted)
                TextButton(onClick = withFeedback { expanded = !expanded }) {
                    Text(if (expanded) "收起" else "拆解", fontWeight = FontWeight.Bold)
                }
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = AccentColor.copy(alpha = .2f))
                    listOf("主语" to parts.subject, "谓语" to parts.verb, "宾语" to parts.objects).forEach { (label, value) ->
                        Row {
                            Text(label, color = AccentColor, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(12.dp))
                            Text(value)
                        }
                    }
                    Coach(com.anonenglish.app.model.CoachFeature.READING,line.en)
                    Text(parts.detail, fontSize = 15.sp, lineHeight = 23.sp, color = Muted)
                    Text(line.zh, lineHeight = 25.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordSheet(word: String, sentence: LessonLine, saved: Boolean, busy: Boolean, level: String,
                      speak: () -> Unit, add: () -> Unit, close: () -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(word, Modifier.weight(1f), fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
                SpeakButton("朗读 $word", speak)
                IconButton(onClick = withFeedback(close)) { Icon(Glyphs.Close, "关闭释义", tint = Muted) }
            }
            Text(glossary.getValue(word.lowercase()), fontSize = 19.sp, color = AccentColor)
            Text(sentence.en, color = Muted, lineHeight = 24.sp)
            Text(sentence.zh, lineHeight = 24.sp)
            Coach(com.anonenglish.app.model.CoachFeature.READING,"$word · ${sentence.en}")
            Button(onClick = withFeedback(add), enabled = !saved && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (saved) "已加入${level}生词本" else "加入生词本")
            }
        }
    }
}
