package com.anonenglish.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.data.SkillDrafts
import com.anonenglish.app.data.remote.ChatWritingApi
import com.anonenglish.app.data.remote.WritingFailure
import com.anonenglish.app.viewmodel.buildObjectiveExplainContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.anonenglish.app.data.glossary
import com.anonenglish.app.data.lessons
import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.data.local.WordStatus
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

private val skillCorrectBg: Color @Composable get() = SuccessBg
private val skillCorrectInk: Color @Composable get() = SuccessInk
private val skillWrongBg: Color @Composable get() = DangerBg
private val skillWrongInk: Color @Composable get() = DangerInk

internal fun buildSkillReadingAttempt(
    paper: ExamPaper,
    passage: ExamCarefulPassage,
    answers: Map<Int, String>,
    now: Long = System.currentTimeMillis()
): ExamAttemptEntity? {
    val validByNo = passage.questions.associateBy { it.no }
    val clean = buildMap<Int, String> {
        for ((no, raw) in answers) {
            val q = validByNo[no] ?: continue
            val chosen = raw.trim().uppercase()
            if (chosen.length == 1 && q.options.any { it.key.equals(chosen, ignoreCase = true) }) {
                put(no, chosen)
            }
        }
    }
    if (clean.isEmpty()) return null
    val correctCount = passage.questions.count { clean[it.no]?.equals(it.answer, ignoreCase = true) == true }
    val totalCount = passage.questions.size
    return ExamAttemptEntity(
        paperId = paper.id,
        paperTitle = "${paper.shortPeriod} 第${paper.setNo}套 · ${passage.label}",
        level = paper.examLevel,
        mode = ExamMode.CAREFUL.name,
        correctCount = correctCount,
        totalCount = totalCount,
        estimatedScore = (correctCount * 14.2).roundToInt(),
        maxScore = (totalCount * 14.2).roundToInt(),
        durationSeconds = 0,
        answersJson = Json.encodeToString(ExamAnswersSnapshot(objective = clean, skillPractice = true,
            passageIndex = paper.careful.indexOf(passage).takeIf { it >= 0 })),
        completedAt = now
    )
}

internal fun buildSkillListeningAttempt(
    paper: ExamPaper,
    answers: Map<Int, String>,
    now: Long = System.currentTimeMillis()
): ExamAttemptEntity? {
    val validByNo = paper.listening.allQuestions.associateBy { it.no }
    val clean = buildMap<Int, String> {
        for ((no, raw) in answers) {
            val q = validByNo[no] ?: continue
            val chosen = raw.trim().uppercase()
            if (chosen.length == 1 && q.options.any { it.key.equals(chosen, ignoreCase = true) }) {
                put(no, chosen)
            }
        }
    }
    if (clean.isEmpty()) return null
    val scored = scoreExam(paper, ExamMode.LISTENING, clean)
    return ExamAttemptEntity(
        paperId = paper.id,
        paperTitle = paper.title,
        level = paper.examLevel,
        mode = ExamMode.LISTENING.name,
        correctCount = scored.correctCount,
        totalCount = scored.totalCount,
        estimatedScore = scored.estimatedScore,
        maxScore = scored.maxScore,
        durationSeconds = 0,
        answersJson = Json.encodeToString(ExamAnswersSnapshot(objective = clean, skillPractice = true)),
        completedAt = now
    )
}

private data class ReadingPassageEntry(
    val paper: ExamPaper,
    val passageIndex: Int,
    val passage: ExamCarefulPassage
) {
    val key: String get() = "${paper.id}#$passageIndex"
    val shortTitle: String get() = "${paper.shortPeriod} 第${paper.setNo}套 · ${passage.label}"
}

internal data class LookupResult(
    val word: String,
    val phonetic: String,
    val definition: String,
    val exampleEn: String,
    val exampleZh: String,
    val matchedWordId: Long?,
    val line: LessonLine
)

internal fun lookupWordInStudyPool(
    rawWord: String,
    line: LessonLine,
    words: List<WordStatus>,
    accent: Accent,
    preferGlossary: Boolean = false
): LookupResult {
    val clean = rawWord.trim()
    val lower = clean.lowercase()
    val gloss = glossary[lower]
    if (preferGlossary && !gloss.isNullOrBlank()) {
        return LookupResult(
            word = clean,
            phonetic = "",
            definition = gloss,
            exampleEn = line.en,
            exampleZh = line.zh,
            matchedWordId = null,
            line = line
        )
    }
    val candidates = buildList {
        add(lower)
        if (lower.endsWith("ies") && lower.length > 4) add(lower.dropLast(3) + "y")
        if (lower.endsWith("es") && lower.length > 3) add(lower.dropLast(2))
        if (lower.endsWith("s") && lower.length > 3) add(lower.dropLast(1))
        if (lower.endsWith("ied") && lower.length > 4) add(lower.dropLast(3) + "y")
        if (lower.endsWith("ed") && lower.length > 3) {
            add(lower.dropLast(2))
            add(lower.dropLast(1))
        }
        if (lower.endsWith("ing") && lower.length > 5) {
            val stem = lower.dropLast(3)
            add(stem)
            add(stem + "e")
            if (stem.length >= 2 && stem.last() == stem[stem.lastIndex - 1]) add(stem.dropLast(1))
        }
    }.distinct()

    var matched: WordStatus? = null
    for (cand in candidates) {
        matched = words.firstOrNull { it.word.english.equals(cand, ignoreCase = true) }
        if (matched != null) break
    }
    if (matched != null) {
        val w = matched.word
        val phon = if (accent == Accent.UK) w.ukPhonetic.ifBlank { w.phonetic } else w.phonetic
        return LookupResult(
            word = clean,
            phonetic = phon,
            definition = w.definition.ifBlank { glossary[lower].orEmpty() },
            exampleEn = w.example.ifBlank { line.en },
            exampleZh = w.translation.ifBlank { line.zh },
            matchedWordId = w.id,
            line = line
        )
    }
    return LookupResult(
        word = clean,
        phonetic = "",
        definition = gloss ?: "离线词库未收录该词，可听真人发音或用下方 AI 语境讲解。",
        exampleEn = line.en,
        exampleZh = line.zh,
        matchedWordId = null,
        line = line
    )
}

@Composable
internal fun Segment(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            SegmentedButton(
                selected = i == selected, onClick = withFeedback { select(i) },
                shape = SegmentedButtonDefaults.itemShape(i, labels.size), icon = {},
                modifier = Modifier.heightIn(min = 46.dp),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = SoftAccent, activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    activeBorderColor = AccentColor.copy(alpha = .45f), inactiveBorderColor = Muted.copy(alpha = .30f),
                    inactiveContentColor = Muted, inactiveContainerColor = CardSurface
                )
            ) {
                Text(
                    label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun SkillsScreen(
    aiConfig: AiConfig,
    openAiSettings: () -> Unit,
    state: StudyState,
    accent: Accent = Accent.US,
    busy: Boolean,
    bookmark: (String, LessonLine) -> Unit,
    bookmarkWord: (Long) -> Unit = {},
    speak: (String) -> Unit,
    player: SentencePlayer,
    loadExamPapers: (Level) -> List<ExamPaper> = { emptyList() },
    write: () -> Unit,
    openExam: () -> Unit = {},
    openExamPaper: (String, ExamMode) -> Unit = { _, _ -> },
    onResetLessonRandom: () -> Unit = {},
    onResetReadingRandom: () -> Unit = {},
    onResetListeningRandom: () -> Unit = {},
    onMarkLessonDone: (Int) -> Unit = {},
    onSaveSkillAttempt: (ExamAttemptEntity, (Boolean) -> Unit) -> Unit = { _, done -> done(false) },
    openReview: () -> Unit = {},
    requestedSkill: String? = null,
    requestedToken: Int = 0,
    handled: () -> Unit = {}
) {
    val requestedMode = if (requestedSkill?.startsWith("listening/") == true) 1 else 0
    var mode by rememberSaveable { mutableIntStateOf(requestedMode) }
    LaunchedEffect(requestedSkill, requestedToken) {
        if (requestedSkill != null) mode = requestedMode
    }
    var papers by remember(state.level) { mutableStateOf<List<ExamPaper>?>(null) }
    LaunchedEffect(state.level) {
        papers = withContext(Dispatchers.IO) { runCatching { loadExamPapers(state.level) }.getOrDefault(emptyList()) }
    }
    val allPassages = remember(papers) {
        papers.orEmpty().flatMap { paper ->
            paper.careful.mapIndexed { idx, p -> ReadingPassageEntry(paper, idx, p) }
        }
    }
    val listeningPapers = remember(papers) {
        papers.orEmpty().distinctBy { it.listening.audioUrl.ifBlank { it.id } }
    }

    val compactHeight = LocalConfiguration.current.screenHeightDp < 480
    val narrow = LocalConfiguration.current.screenWidthDp < 355 || LocalDensity.current.fontScale > 1.16f
    val tabState = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 14.dp)) {
            if (!compactHeight) Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!narrow) Heading("听说读写")
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = withFeedback { player.stop(); openExam() },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text("真题中心", fontWeight = FontWeight.Bold) }
                FilledTonalButton(
                    onClick = withFeedback { player.stop(); write() },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    if (!narrow) {
                        Icon(Glyphs.Pencil, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text("写作/翻译练手", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (compactHeight) {
                    IconButton(onClick = withFeedback { player.stop(); openExam() }) {
                        Icon(Glyphs.Book, "真题中心", tint = AccentColor)
                    }
                    IconButton(onClick = withFeedback { player.stop(); write() }) {
                        Icon(Glyphs.Pencil, "写作/翻译练手", tint = AccentColor)
                    }
                }
            Segment(listOf("阅读精读", "听力精听", "入门示例"), mode) {
                if (mode != it) {
                    player.stop()
                    if (requestedSkill != null) handled()
                    mode = it
                }
            }
        }

        }
        val body = Modifier.widthIn(max = 660.dp).fillMaxWidth().weight(1f)
        tabState.SaveableStateProvider("${state.level.name}-$mode") {
        when (mode) {
            0 -> RealReadingSkillTab(
                aiConfig = aiConfig, openAiSettings = openAiSettings,
                modifier = body,
                state = state,
                accent = accent,
                busy = busy,
                passages = allPassages,
                loading = papers == null,
                speak = speak,
                bookmark = bookmark,
                bookmarkWord = bookmarkWord,
                openExamPaper = openExamPaper,
                onResetRandom = onResetReadingRandom,
                onSaveSkillAttempt = onSaveSkillAttempt,
                requestedKey = requestedSkill?.takeIf { mode == requestedMode }?.substringAfter('/'),
                requestedToken = requestedToken,
                handled = handled,
                openReview = openReview
            )
            1 -> RealListeningSkillTab(
                aiConfig = aiConfig, openAiSettings = openAiSettings,
                modifier = body,
                state = state,
                listeningPapers = listeningPapers,
                loading = papers == null,
                openExamPaper = openExamPaper,
                onResetRandom = onResetListeningRandom,
                onSaveSkillAttempt = onSaveSkillAttempt,
                requestedKey = requestedSkill?.takeIf { mode == requestedMode }?.substringAfter('/'),
                requestedToken = requestedToken,
                handled = handled,
                openReview = openReview
            )
            else -> StarterLessonsTab(
                modifier = body,
                state = state,
                accent = accent,
                busy = busy,
                bookmark = bookmark,
                bookmarkWord = bookmarkWord,
                speak = speak,
                player = player,
                onResetLessonRandom = onResetLessonRandom,
                onMarkLessonDone = onMarkLessonDone
            )
        }
        }
    }
}

@Composable
private fun PracticePicker(
    title: String, index: Int, count: Int, reading: Boolean,
    answered: Int, total: Int, done: Boolean, saving: Boolean,
    open: () -> Unit, move: (Int) -> Unit
) {
    val tag = if (reading) "skillReading" else "skillListening"
    val unit = if (reading) "篇" else "套"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(enabled = index > 0 && !saving, onClick = withFeedback { move(index - 1) }) {
            Icon(Glyphs.ChevronRight, "上一$unit", Modifier.rotate(180f))
        }
        Surface(
            onClick = withFeedback(open), enabled = !saving, color = Color.Transparent,
            shape = RoundedCornerShape(AppTokens.InnerRadius),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("${tag}Picker")
        ) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${index + 1}/$count", fontWeight = FontWeight.Bold, color = AccentColor, fontSize = 13.sp)
                Text(title, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (answered > 0) {
                    Text("已存 $answered/$total", color = SuccessInk, fontSize = 12.sp, maxLines = 1)
                } else if (done) {
                    Text("已做", color = SuccessInk, fontSize = 12.sp)
                }
                Icon(Glyphs.ChevronRight, "选择篇目", Modifier.rotate(90f).size(16.dp), tint = Muted)
            }
        }
        IconButton(enabled = index < count - 1 && !saving,
            modifier = Modifier.testTag("${tag}Next"), onClick = withFeedback { move(index + 1) }) {
            Icon(Glyphs.ChevronRight, "下一$unit")
        }
    }
}

@Composable
private fun RandomRoundRow(summary: DailyRandomSummary, reset: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("第 ${summary.cycle} 轮 · 已做 ${summary.drawnCount}/${summary.totalCount}",
            Modifier.weight(1f), color = Muted, fontSize = 13.sp)
        TextButton(onClick = withFeedback(reset)) { Text("重开一轮") }
    }
}

@Composable
private fun RealReadingSkillTab(
    aiConfig: AiConfig,
    openAiSettings: () -> Unit,
    modifier: Modifier,
    state: StudyState,
    accent: Accent,
    busy: Boolean,
    passages: List<ReadingPassageEntry>,
    loading: Boolean,
    speak: (String) -> Unit,
    bookmark: (String, LessonLine) -> Unit,
    bookmarkWord: (Long) -> Unit,
    openExamPaper: (String, ExamMode) -> Unit,
    onResetRandom: () -> Unit,
    onSaveSkillAttempt: (ExamAttemptEntity, (Boolean) -> Unit) -> Unit,
    requestedKey: String?,
    requestedToken: Int,
    handled: () -> Unit,
    openReview: () -> Unit
) {
    if (loading) {
        Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (passages.isEmpty()) {
        if (requestedKey != null) LaunchedEffect(requestedKey, requestedToken) { handled() }
        Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Text("当前暂无真题阅读材料。", color = Muted)
        }
        return
    }

    val todayKey = state.dailyReadingSummary?.lockedId ?: state.dailyReadingPaper?.readingKey(0)
    val defaultIndex = remember(passages, todayKey) {
        passages.indexOfFirst { it.key == todayKey }.takeIf { it >= 0 } ?: 0
    }
    val appContext = LocalContext.current.applicationContext
    val drafts = remember(state.level) {
        SkillDrafts(appContext.getSharedPreferences("skill_drafts", 0), state.level.name, "reading")
    }
    var selectedIdx by rememberSaveable(state.level.name, state.today.toEpochDay(), defaultIndex) {
        mutableIntStateOf(passages.indexOfFirst { it.key == requestedKey }.takeIf { it >= 0 }
            ?: drafts.resumeIndex(passages.map { it.key }, defaultIndex))
    }
    val safeIdx = selectedIdx.coerceIn(0, passages.lastIndex)
    val entry = passages[safeIdx]
    val listState = key(entry.key) { rememberLazyListState() }
    var showPicker by remember { mutableStateOf(false) }
    var showPassageText by rememberSaveable(entry.key) { mutableStateOf(true) }
    var answers by rememberSaveable(entry.key) { mutableStateOf(drafts.read(entry.key, entry.passage.questions)) }
    var saving by remember(entry.key) { mutableStateOf(false) }
    fun updateAnswers(next: Map<Int, String>) {
        if (saving) return
        answers = next
        drafts.save(entry.key, next)
    }
    var submitted by rememberSaveable(entry.key) { mutableStateOf(false) }
    var countedAsDone by rememberSaveable(entry.key) { mutableStateOf(false) }
    val explain = rememberSkillExplanation(entry.paper, entry.key, submitted, aiConfig, openAiSettings)
    var showEmptyConfirm by remember(entry.key) { mutableStateOf(false) }
    var lookup by remember(entry.key) { mutableStateOf<LookupResult?>(null) }
    LaunchedEffect(submitted) { if (submitted) listState.animateScrollToItem(0) }

    val qs = entry.passage.questions
    val answeredCount = qs.count { !answers[it.no].isNullOrBlank() }
    val correctCount = qs.count { answers[it.no]?.equals(it.answer, ignoreCase = true) == true }
    val paperDone = entry.key in state.completedReadingIds
    val paragraphs = remember(entry.passage.passage) {
        entry.passage.passage.split(Regex("\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
    }

    LaunchedEffect(requestedKey, requestedToken, entry.key) {
        if (requestedKey == null) return@LaunchedEffect
        val idx = passages.indexOfFirst { it.key == requestedKey }
        if (idx >= 0 && idx != safeIdx) { selectedIdx = idx; return@LaunchedEffect }
        if (answers.isNotEmpty() && !submitted) {
            val next = qs.indexOfFirst { it.no !in answers }.let { if (it < 0) qs.size else it }
            listState.scrollToItem(1 + (if (showPassageText) paragraphs.size else 0) + next)
        } else listState.scrollToItem(0)
        handled()
    }

    Column(modifier) {
        PracticePicker(
            title = "${entry.paper.shortPeriod} · 第${entry.paper.setNo}套 · 第${entry.passageIndex + 1}篇",
            index = safeIdx, count = passages.size, reading = true,
            answered = if (submitted) 0 else answeredCount, total = qs.size, done = paperDone, saving = saving,
            open = { showPicker = true }, move = { selectedIdx = it }
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("skillReadingList"),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (submitted) {
                item(key = "score-${entry.key}", contentType = "score") {
                    val wrongAnswered = qs.count { !answers[it.no].isNullOrBlank() && !answers[it.no].equals(it.answer, ignoreCase = true) }
                    Panel {
                        Text(
                            if (countedAsDone) "本篇核对完成 · 已记入已完成" else "仅预览解析 · 未作答不计入已完成",
                            color = if (countedAsDone) skillCorrectInk else skillWrongInk,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "答对 $correctCount / ${qs.size} 题（已作答 $answeredCount 题）",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = AccentColor
                        )
                        if (countedAsDone && wrongAnswered > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "已将 $wrongAnswered 道答错题自动同步至全局「错题本」",
                                color = Muted,
                                fontSize = 12.5.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = withFeedback {
                                    updateAnswers(emptyMap())
                                    submitted = false
                                    countedAsDone = false
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("重做本篇", fontSize = 12.5.sp) }
                            if (countedAsDone && wrongAnswered > 0) {
                                FilledTonalButton(
                                    onClick = withFeedback(openReview),
                                    modifier = Modifier.weight(1f).testTag("skillReadingOpenReview")
                                ) { Text("去错题本", fontSize = 12.5.sp) }
                            } else {
                                FilledTonalButton(
                                    onClick = withFeedback { openExamPaper(entry.paper.id, ExamMode.CAREFUL) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("做整套阅读", fontSize = 12.5.sp) }
                            }
                        }
                    }
                }
            }

            item(key = "passage-header-${entry.key}", contentType = "passageHeader") {
                Panel {
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = withFeedback { showPassageText = !showPassageText }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${state.level.title}真题精读 · 点词查义/发音",
                                color = AccentColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(entry.shortTitle, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(if (showPassageText) "收起原文" else "展开原文", color = AccentColor, fontSize = 12.5.sp)
                    }
                }
            }

            if (showPassageText) {
                itemsIndexed(
                    paragraphs,
                    key = { idx, _ -> "para-${entry.key}-$idx" },
                    contentType = { _, _ -> "para" }
                ) { _, para ->
                    val line = remember(para) { LessonLine(para, "") }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = CardSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                            LinkedSentence(line, heading = false) { clickedWord, clickedLine ->
                                lookup = lookupWordInStudyPool(clickedWord, clickedLine, state.words, accent)
                            }
                        }
                    }
                }
            }

            items(qs, key = { "srq-${entry.key}-${it.no}" }, contentType = { "question" }) { q ->
                SkillChoiceCard(
                    explain = explain,
                    question = q,
                    selected = answers[q.no],
                    submitted = submitted,
                    tagPrefix = "skill_r",
                    onChoose = { opt -> updateAnswers(answers + (q.no to opt)) }
                )
            }

            item(key = "submit-${entry.key}", contentType = "submit") {
                if (!submitted) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "本篇已作答 $answeredCount / ${qs.size} 题 · 提交后自动核对并显示离线解析",
                            color = Muted,
                            fontSize = 12.sp
                        )
                        Button(
                            onClick = withFeedback {
                                if (answeredCount == 0) {
                                    showEmptyConfirm = true
                                } else {
                                    if (saving) return@withFeedback
                                    val attempt = buildSkillReadingAttempt(entry.paper, entry.passage, answers) ?: return@withFeedback
                                    val savedAnswers = answers
                                    saving = true
                                    onSaveSkillAttempt(attempt) { success ->
                                        saving = false
                                        if (success && drafts.read(entry.key, entry.passage.questions) == savedAnswers) {
                                            drafts.save(entry.key, emptyMap())
                                            submitted = true
                                            countedAsDone = true
                                        }
                                    }
                                }
                            },
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("skillReadingSubmit"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                if (saving) "正在保存…" else if (answeredCount > 0) "提交核对答案（$answeredCount/${qs.size}）" else "提交核对答案",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else if (safeIdx < passages.lastIndex) {
                    MainAction("下一篇真题精读 →") { selectedIdx = safeIdx + 1 }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("尚未作答任何题目") },
            text = { Text("本篇阅读还没有选择任何答案。直接看解析不会计入「已完成」记录，避免未学习的日期误算完成。") },
            confirmButton = {
                TextButton(onClick = withFeedback {
                    showEmptyConfirm = false
                    submitted = true
                    countedAsDone = false
                }) { Text("仅看解析") }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { showEmptyConfirm = false }) { Text("继续作答") }
            }
        )
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("选择${state.level.title}真题阅读（${passages.size} 篇）") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.randomOrderEnabled && state.dailyReadingSummary != null) {
                        item { RandomRoundRow(state.dailyReadingSummary) { showPicker = false; onResetRandom() } }
                    }
                    itemsIndexed(passages) { idx, item ->
                        val isToday = item.key == todayKey
                        val done = item.key in state.completedReadingIds
                        val current = idx == safeIdx
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (current) SoftAccent else CardSubtle)
                                .clickable(onClick = withFeedback {
                                    selectedIdx = idx
                                    showPicker = false
                                })
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${idx + 1}. ${item.shortTitle}",
                                Modifier.weight(1f),
                                fontSize = 13.sp,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                color = if (current) AccentColor else MaterialTheme.colorScheme.onSurface
                            )
                            if (drafts.hasDraft(item.key)) {
                                Text("待续  ", color = AccentColor, fontSize = 11.sp)
                            }
                            if (isToday) {
                                Text(
                                    "今日",
                                    Modifier.background(SoftAccent, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = AccentColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            if (done) {
                                Text(
                                    "已做",
                                    Modifier.background(skillCorrectBg, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = skillCorrectInk,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = withFeedback { showPicker = false }) { Text("关闭") } }
        )
    }

    lookup?.let { info ->
        val saved = state.mistakes.any { it.word.english.equals(info.word, true) } ||
            (info.matchedWordId != null && state.mistakes.any { it.word.id == info.matchedWordId })
        SkillWordSheet(
            info = info,
            saved = saved,
            busy = busy,
            level = state.level.title,
            speak = { speak(info.word) },
            add = {
                if (info.matchedWordId != null) bookmarkWord(info.matchedWordId)
                else bookmark(info.word, info.line)
            },
            close = { lookup = null }
        )
    }
}

@Composable
private fun RealListeningSkillTab(
    aiConfig: AiConfig,
    openAiSettings: () -> Unit,
    modifier: Modifier,
    state: StudyState,
    listeningPapers: List<ExamPaper>,
    loading: Boolean,
    openExamPaper: (String, ExamMode) -> Unit,
    onResetRandom: () -> Unit,
    onSaveSkillAttempt: (ExamAttemptEntity, (Boolean) -> Unit) -> Unit,
    requestedKey: String?,
    requestedToken: Int,
    handled: () -> Unit,
    openReview: () -> Unit
) {
    if (loading) {
        Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (listeningPapers.isEmpty()) {
        if (requestedKey != null) LaunchedEffect(requestedKey, requestedToken) { handled() }
        Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Text("当前暂无真题听力材料。", color = Muted)
        }
        return
    }

    val defaultIndex = remember(listeningPapers, state.dailyListeningPaper?.id) {
        val targetId = state.dailyListeningPaper?.id
        listeningPapers.indexOfFirst { it.id == targetId }.takeIf { it >= 0 } ?: 0
    }
    val appContext = LocalContext.current.applicationContext
    val drafts = remember(state.level) {
        SkillDrafts(appContext.getSharedPreferences("skill_drafts", 0), state.level.name, "listening")
    }
    var selectedIdx by rememberSaveable(state.level.name, state.today.toEpochDay(), defaultIndex) {
        mutableIntStateOf(listeningPapers.indexOfFirst { it.id == requestedKey }.takeIf { it >= 0 }
            ?: drafts.resumeIndex(listeningPapers.map { it.id }, defaultIndex))
    }
    val safeIdx = selectedIdx.coerceIn(0, listeningPapers.lastIndex)
    val paper = listeningPapers[safeIdx]
    val context = LocalContext.current
    val audioPlayer = remember(paper.id) { ExamAudioPlayer(context, practiceId = paper.id) }
    LaunchedEffect(paper.listening.audioUrl) {
        audioPlayer.refreshCacheStatus(paper.listening.audioUrl)
    }
    DisposableEffect(audioPlayer) {
        onDispose { audioPlayer.release() }
    }
    LifecycleStartEffect(audioPlayer) {
        onStopOrDispose { audioPlayer.pause() }
    }

    var showPicker by remember { mutableStateOf(false) }
    var showTranscript by rememberSaveable(paper.id) { mutableStateOf(false) }
    var answers by rememberSaveable(paper.id) { mutableStateOf(drafts.read(paper.id, paper.listening.allQuestions)) }
    var saving by remember(paper.id) { mutableStateOf(false) }
    fun updateAnswers(next: Map<Int, String>) {
        if (saving) return
        answers = next
        drafts.save(paper.id, next)
    }
    var submitted by rememberSaveable(paper.id) { mutableStateOf(false) }
    var countedAsDone by rememberSaveable(paper.id) { mutableStateOf(false) }
    var onlyWrong by remember(paper.id) { mutableStateOf(false) }
    val explain = rememberSkillExplanation(paper, paper.id, submitted, aiConfig, openAiSettings)
    var showEmptyConfirm by remember(paper.id) { mutableStateOf(false) }

    val allQs = paper.listening.allQuestions
    val listState = key(paper.id) { rememberLazyListState() }
    LaunchedEffect(submitted) { if (submitted) listState.animateScrollToItem(0) }
    val answeredCount = allQs.count { !answers[it.no].isNullOrBlank() }
    val result = remember(paper.id, answers, submitted) {
        if (submitted) scoreExam(paper, ExamMode.LISTENING, answers) else null
    }
    val paperDone = paper.id in state.completedListeningIds
    val url = paper.listening.audioUrl

    LaunchedEffect(requestedKey, requestedToken, paper.id) {
        if (requestedKey == null) return@LaunchedEffect
        val idx = listeningPapers.indexOfFirst { it.id == requestedKey }
        if (idx >= 0 && idx != safeIdx) { selectedIdx = idx; return@LaunchedEffect }
        if (answers.isNotEmpty() && !submitted) {
            // Controls and transcript precede one header per question group.
            var item = 2
            for (group in paper.listening.groups.filter { it.questions.isNotEmpty() }) {
                item++
                val firstEmpty = group.questions.indexOfFirst { it.no !in answers }
                if (firstEmpty >= 0) { item += firstEmpty; break }
                item += group.questions.size
            }
            listState.scrollToItem(item)
        } else listState.scrollToItem(0)
        handled()
    }

    Column(modifier) {
        PracticePicker(
            title = "${paper.shortPeriod} · 第${paper.setNo}套",
            index = safeIdx, count = listeningPapers.size, reading = false,
            answered = if (submitted) 0 else answeredCount, total = allQs.size, done = paperDone, saving = saving,
            open = { showPicker = true }, move = { audioPlayer.pause(); selectedIdx = it }
        )
        SkillListeningAudioCard(audioPlayer, url)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("skillListeningList"),
            state = listState,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "controls-${paper.id}", contentType = "controls") {
                ListeningAdjustments(audioPlayer)
            }
            if (submitted && result != null) {
                item(key = "lscore-${paper.id}", contentType = "score") {
                    val wrongAnswered = allQs.count { !answers[it.no].isNullOrBlank() && !answers[it.no].equals(it.answer, ignoreCase = true) }
                    Panel {
                        Text(
                            if (countedAsDone) "本套听力核对完成 · 已记入已完成" else "仅预览解析 · 未作答不计入已完成",
                            color = if (countedAsDone) skillCorrectInk else skillWrongInk,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "答对 ${result.correctCount} / ${result.totalCount} 题 · 估分 ${result.estimatedScore} / ${result.maxScore}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = AccentColor
                        )
                        if (countedAsDone && wrongAnswered > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "已将 $wrongAnswered 道答错题自动同步至全局「错题本」",
                                color = Muted,
                                fontSize = 12.5.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = onlyWrong,
                                onClick = withFeedback { onlyWrong = !onlyWrong },
                                label = { Text(if (onlyWrong) "显示全部" else "只看错题", fontSize = 12.sp) }
                            )
                            OutlinedButton(
                                onClick = withFeedback {
                                    audioPlayer.pause()
                                    audioPlayer.clearLoop()
                                    updateAnswers(emptyMap())
                                    submitted = false
                                    countedAsDone = false
                                    onlyWrong = false
                                }
                            ) { Text("重做本套", fontSize = 12.sp) }
                            if (countedAsDone && wrongAnswered > 0) {
                                FilledTonalButton(
                                    onClick = withFeedback { audioPlayer.pause(); openReview() },
                                    modifier = Modifier.testTag("skillListeningOpenReview")
                                ) { Text("去错题本", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }

            item(key = "transcript-toggle-${paper.id}", contentType = "transcriptToggle") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = withFeedback { showTranscript = !showTranscript },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text(if (showTranscript) "收起双语原文" else "逐句精听", fontSize = 13.sp) }
                        OutlinedButton(
                            onClick = withFeedback { audioPlayer.pause(); openExamPaper(paper.id, ExamMode.LISTENING) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("计时模考", fontSize = 13.sp) }
                    }
                    AnimatedVisibility(showTranscript) {
                        TranscriptPanel(paper, audioPlayer) { sec -> audioPlayer.playFrom(url, sec) }
                    }
                }
            }

            paper.listening.groups.forEach { grp ->
                val visibleQs = if (submitted && onlyWrong) {
                    grp.questions.filter { answers[it.no] != it.answer }
                } else grp.questions
                if (visibleQs.isNotEmpty()) {
                    item(key = "slgrp-${paper.id}-${grp.title}-${grp.startSec}", contentType = "groupHeader") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(grp.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = withFeedback { audioPlayer.playFrom(url, grp.startSec) }) {
                                Text("▶ ${formatDuration(grp.startSec.toInt())}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    items(visibleQs, key = { "slq-${paper.id}-${it.no}" }, contentType = { "question" }) { q ->
                        SkillChoiceCard(
                            explain = explain,
                            question = q,
                            selected = answers[q.no],
                            submitted = submitted,
                            tagPrefix = "skill_l",
                            onChoose = { opt -> updateAnswers(answers + (q.no to opt)) }
                        )
                    }
                }
            }

            item(key = "lsubmit-${paper.id}", contentType = "submit") {
                if (!submitted) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "本套已作答 $answeredCount / ${allQs.size} 题 · 点题组旁的 ▶ 可直接跳听原声",
                            color = Muted,
                            fontSize = 12.sp
                        )
                        Button(
                            onClick = withFeedback {
                                if (answeredCount == 0) {
                                    showEmptyConfirm = true
                                } else {
                                    if (saving) return@withFeedback
                                    val attempt = buildSkillListeningAttempt(paper, answers) ?: return@withFeedback
                                    val savedAnswers = answers
                                    saving = true
                                    onSaveSkillAttempt(attempt) { success ->
                                        saving = false
                                        if (success && drafts.read(paper.id, paper.listening.allQuestions) == savedAnswers) {
                                            drafts.save(paper.id, emptyMap())
                                            submitted = true
                                            countedAsDone = true
                                        }
                                    }
                                }
                            },
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("skillListeningSubmit"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                if (saving) "正在保存…" else if (answeredCount > 0) "提交核对答案（$answeredCount/${allQs.size}）" else "提交核对答案",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("尚未作答任何题目") },
            text = { Text("这套听力还没有选择任何答案。直接看答案与解析不会计入「已完成」记录。") },
            confirmButton = {
                TextButton(onClick = withFeedback {
                    showEmptyConfirm = false
                    submitted = true
                    countedAsDone = false
                }) { Text("仅看解析") }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { showEmptyConfirm = false }) { Text("继续作答") }
            }
        )
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("选择${state.level.title}真题听力（${listeningPapers.size} 套）") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.randomOrderEnabled && state.dailyListeningSummary != null) {
                        item { RandomRoundRow(state.dailyListeningSummary) { showPicker = false; audioPlayer.pause(); onResetRandom() } }
                    }
                    itemsIndexed(listeningPapers) { idx, item ->
                        val isToday = item.id == state.dailyListeningPaper?.id
                        val done = item.id in state.completedListeningIds
                        val current = idx == safeIdx
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (current) SoftAccent else CardSubtle)
                                .clickable(onClick = withFeedback {
                                    audioPlayer.pause()
                                    selectedIdx = idx
                                    showPicker = false
                                })
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${idx + 1}. ${item.title}",
                                Modifier.weight(1f),
                                fontSize = 13.sp,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                color = if (current) AccentColor else MaterialTheme.colorScheme.onSurface
                            )
                            if (drafts.hasDraft(item.id)) {
                                Text("待续  ", color = AccentColor, fontSize = 11.sp)
                            }
                            if (isToday) {
                                Text(
                                    "今日",
                                    Modifier.background(SoftAccent, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = AccentColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            if (done) {
                                Text(
                                    "已做",
                                    Modifier.background(skillCorrectBg, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = skillCorrectInk,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = withFeedback { showPicker = false }) { Text("关闭") } }
        )
    }
}

@Composable
private fun SkillChoiceCard(
    explain: SkillExplanation,
    question: ChoiceQuestion,
    selected: String?,
    submitted: Boolean,
    tagPrefix: String,
    onChoose: (String) -> Unit
) {
    Panel {
        Text(
            if (question.stem.isBlank()) "第 ${question.no} 题 · 请听录音选择答案" else "${question.no}. ${question.stem}",
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 23.sp
        )
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            question.options.forEach { opt ->
                val isSelected = selected == opt.key
                val isAnswer = opt.key.equals(question.answer, ignoreCase = true)
                val bg = when {
                    submitted && isAnswer -> skillCorrectBg
                    submitted && isSelected && !isAnswer -> skillWrongBg
                    isSelected -> SoftAccent
                    else -> CardSubtle
                }
                val ink = when {
                    submitted && isAnswer -> skillCorrectInk
                    submitted && isSelected && !isAnswer -> skillWrongInk
                    isSelected -> AccentColor
                    else -> MaterialTheme.colorScheme.onSurface
                }
                val borderColor = when {
                    submitted && isAnswer -> skillCorrectInk.copy(alpha = .4f)
                    submitted && isSelected && !isAnswer -> skillWrongInk.copy(alpha = .4f)
                    isSelected -> AccentColor
                    else -> Line
                }
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(bg)
                        .border(1.dp, borderColor, RoundedCornerShape(13.dp))
                        .selectable(selected = isSelected, enabled = !submitted, role = Role.RadioButton,
                            onClick = withFeedback { onChoose(opt.key) })
                        .heightIn(min = 52.dp).padding(horizontal = 11.dp, vertical = 10.dp)
                        .testTag("${tagPrefix}_${question.no}_${opt.key}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(26.dp).background(
                            if (isSelected || (submitted && isAnswer)) CardSurface else SoftAccent,
                            CircleShape
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(opt.key, color = ink, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(opt.text, Modifier.weight(1f), fontSize = 14.5.sp, lineHeight = 21.sp, color = ink)
                    if (submitted && isAnswer) Icon(Glyphs.Check, "正确答案", tint = skillCorrectInk, modifier = Modifier.size(17.dp))
                    if (submitted && isSelected && !isAnswer) Icon(Glyphs.Close, "误选", tint = skillWrongInk, modifier = Modifier.size(17.dp))
                }
            }
        }
        if (submitted) {
            Spacer(Modifier.height(8.dp))
            val right = selected?.equals(question.answer, ignoreCase = true) == true
            Text(
                if (right) "答对了 · 正确答案 ${question.answer}"
                else "你的选择：${selected ?: "未作答"} · 正确答案：${question.answer}",
                color = if (right) skillCorrectInk else skillWrongInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            val result = explain.results[question.no]
            TextButton(
                onClick = withFeedback { explain.request(question.no, selected) },
                enabled = result?.loading != true,
                modifier = Modifier.testTag("skillExplain_${question.no}")
            ) {
                Text(when {
                    !explain.ready -> "配置 AI 一键解析"
                    result?.loading == true -> "正在解析…"
                    result?.error != null -> "重新尝试解析"
                    result?.text != null -> "重新解析"
                    else -> "AI 一键解析"
                })
            }
            result?.error?.let { Text(it, color = skillWrongInk, fontSize = 13.sp) }
            result?.text?.let { AiFormattedContent(it, compact = true) }
            if (question.explanation.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    question.explanation,
                    Modifier.fillMaxWidth()
                        .background(SoftAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun StarterLessonsTab(
    modifier: Modifier,
    state: StudyState,
    accent: Accent,
    busy: Boolean,
    bookmark: (String, LessonLine) -> Unit,
    bookmarkWord: (Long) -> Unit,
    speak: (String) -> Unit,
    player: SentencePlayer,
    onResetLessonRandom: () -> Unit,
    onMarkLessonDone: (Int) -> Unit
) {
    var subMode by rememberSaveable { mutableIntStateOf(0) } // 0: 示例精读, 1: 示例精听
    var article by rememberSaveable(state.today.toEpochDay(), state.dailyLessonIndex) {
        mutableIntStateOf(state.dailyLessonIndex.coerceIn(0, lessons.lastIndex))
    }
    val lesson = lessons[article.coerceIn(0, lessons.lastIndex)]
    val reading = rememberLazyListState()
    var sentence by rememberSaveable { mutableIntStateOf(0) }
    var subtitles by rememberSaveable { mutableIntStateOf(0) }
    var speed by rememberSaveable { mutableIntStateOf(1) }

    Column(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = subMode == 0,
                    onClick = withFeedback { if (subMode != 0) { player.stop(); subMode = 0 } },
                    label = { Text("示例双语精读", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = subMode == 1,
                    onClick = withFeedback { if (subMode != 1) { player.stop(); subMode = 1 } },
                    label = { Text("离线逐句精听", fontSize = 12.sp) }
                )
                Spacer(Modifier.weight(1f))
                if (state.randomOrderEnabled && state.dailyLessonSummary != null && state.dailyLessonSummary.totalCount > 0) {
                    TextButton(
                        onClick = withFeedback { player.stop(); onResetLessonRandom() },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 24.dp)
                    ) { Text("重开", fontSize = 11.5.sp) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                lessons.forEachIndexed { i, item ->
                    FilterChip(
                        selected = i == article,
                        onClick = withFeedback {
                            if (i != article) {
                                player.stop()
                                sentence = 0
                                reading.requestScrollToItem(0)
                                article = i
                            }
                        },
                        modifier = Modifier.weight(1f),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CardSurface,
                            selectedLabelColor = AccentColor,
                            labelColor = Muted
                        ),
                        label = { Text("0${i + 1}   ${item.name}", fontWeight = FontWeight.SemiBold) }
                    )
                }
            }
        }
        val body = Modifier.fillMaxWidth().weight(1f)
        key(article) {
            if (subMode == 0) {
                var lookup by remember { mutableStateOf<LookupResult?>(null) }
                val open = remember(state.words, accent, article) {
                    { word: String, line: LessonLine ->
                        onMarkLessonDone(article)
                        lookup = lookupWordInStudyPool(word, line, state.words, accent, preferGlossary = true)
                    }
                }
                val title = remember(lesson) { LessonLine(lesson.title, lesson.translatedTitle) }
                LazyColumn(
                    body.testTag("passage"),
                    state = reading,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
                ) {
                    item {
                        Column(
                            Modifier.fillMaxWidth()
                                .background(CardSurface, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                                .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 10.dp)
                        ) {
                            Text("入门示例精读   ·   点词查义 & 长难句拆解", fontSize = 13.sp, color = AccentColor, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            LinkedSentence(title, true, open)
                        }
                    }
                    itemsIndexed(lesson.sentences, key = { i, _ -> i }) { i, line ->
                        val last = i == lesson.sentences.lastIndex
                        val radius = if (last) 22.dp else 0.dp
                        Box(
                            Modifier.fillMaxWidth()
                                .background(CardSurface, RoundedCornerShape(bottomStart = radius, bottomEnd = radius))
                                .padding(horizontal = 6.dp)
                                .padding(bottom = if (last) 16.dp else 0.dp)
                        ) {
                            ReadingLine(line, open, onExpandAnalysis = { onMarkLessonDone(article) })
                        }
                    }
                }
                lookup?.let { info ->
                    val saved = state.mistakes.any { it.word.english.equals(info.word, true) }
                    SkillWordSheet(
                        info = info,
                        saved = saved,
                        busy = busy,
                        level = state.level.title,
                        speak = { speak(info.word) },
                        add = {
                            if (info.matchedWordId != null && info.word.equals(
                                    state.words.firstOrNull { it.word.id == info.matchedWordId }?.word?.english,
                                    ignoreCase = true
                                )
                            ) bookmarkWord(info.matchedWordId)
                            else bookmark(info.word, info.line)
                        },
                        close = { lookup = null; player.stop() }
                    )
                }
            } else {
                Listening(
                    body,
                    lesson,
                    player,
                    sentence,
                    { sentence = it; onMarkLessonDone(article) },
                    speed,
                    { speed = it },
                    subtitles,
                    { subtitles = it }
                )
            }
        }
    }
}

@Composable
private fun SkillListeningAudioCard(audioPlayer: ExamAudioPlayer, url: String) {
    // Only this small row observes the playback clock while the questions scroll.
    val audio by audioPlayer.state.collectAsStateWithLifecycle()
    val playing = audio.status == AudioStatus.PLAYING || audio.status == AudioStatus.PREPARING
    val position = formatDuration(audio.positionMs / 1000)
    val duration = if (audio.durationMs > 0) formatDuration(audio.durationMs / 1000) else "--:--"
    var speedMenu by remember { mutableStateOf(false) }
    var showSeek by remember(audioPlayer) { mutableStateOf(false) }
    val from = audio.loopStart
    val to = audio.loopEnd
    Surface(
        color = CardSurface, shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(
                onClick = withFeedback { audioPlayer.playOrToggle(url) },
                modifier = Modifier.size(48.dp)
            ) {
                if (audio.status == AudioStatus.PREPARING) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(if (playing) Glyphs.Pause else Glyphs.Play, if (playing) "暂停听力" else "播放真题听力")
                }
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .clickable(onClickLabel = "调整播放进度与循环", onClick = withFeedback { showSeek = true })
                    .heightIn(min = 48.dp).padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.Center
            ) {
                val label = when {
                    audio.error != null -> "加载失败 · 重试"
                    to != null -> "A–B 循环中"
                    audio.status == AudioStatus.PREPARING -> "正在缓冲"
                    audio.status == AudioStatus.PAUSED && audio.positionMs > 0 -> "继续精听"
                    audio.isOfflineCached -> "离线原声"
                    else -> "真题原声"
                }
                Text(label, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("$position / $duration", color = Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1)
                if (audio.durationMs > 0) {
                    LinearProgressIndicator(
                        progress = { (audio.positionMs.toFloat() / audio.durationMs).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                        trackColor = SoftAccent,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                }
            }
            Box {
                TextButton(onClick = withFeedback { speedMenu = true },
                    contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("${audio.rate}×", maxLines = 1, fontSize = 13.sp)
                }
                DropdownMenu(speedMenu, onDismissRequest = { speedMenu = false }) {
                    listOf(0.75f, 1f, 1.25f).forEach { rate ->
                        DropdownMenuItem(text = { Text("$rate×") }, onClick = withFeedback {
                            audioPlayer.setRate(rate)
                            speedMenu = false
                        })
                    }
                }
            }
            IconButton(modifier = Modifier.testTag("listeningAdjust"),
                onClick = withFeedback { showSeek = true }) {
                Icon(Glyphs.Sliders, "调整进度与循环", tint = AccentColor, modifier = Modifier.size(21.dp))
            }
        }
    }
    if (showSeek) {
        var drag by remember { mutableStateOf<Float?>(null) }
        AlertDialog(
            onDismissRequest = { showSeek = false },
            title = { Text("播放与循环") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Text("${drag?.let { formatDuration(it.toInt() / 1000) } ?: position} / $duration",
                        color = AccentColor, fontWeight = FontWeight.Bold)
                    if (audio.durationMs > 0) {
                        Slider(
                            value = drag ?: audio.positionMs.toFloat().coerceIn(0f, audio.durationMs.toFloat()),
                            onValueChange = { drag = it },
                            onValueChangeFinished = { drag?.let { audioPlayer.seekTo(it.toInt()) }; drag = null },
                            valueRange = 0f..audio.durationMs.toFloat()
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = withFeedback { audioPlayer.seekTo(audio.positionMs - 10000) }) { Text("退 10 秒") }
                        FilledIconButton(onClick = withFeedback { audioPlayer.playOrToggle(url) }) {
                            Icon(if (playing) Glyphs.Pause else Glyphs.Play, if (playing) "暂停" else "播放")
                        }
                        TextButton(enabled = audio.durationMs > 0,
                            onClick = withFeedback { audioPlayer.seekTo(audio.positionMs + 10000) }) { Text("进 10 秒") }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
                    Text("片段循环", fontWeight = FontWeight.Bold)
                    Text(when {
                        from != null && to != null -> "${formatDuration(from / 1000)} 至 ${formatDuration(to / 1000)}，跳出片段将结束循环。"
                        from != null -> "起点 ${formatDuration(from / 1000)}，至少间隔一秒后设置终点。"
                        else -> "播放时标记起点和终点，反复听这一小段。"
                    }, color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
                    Row {
                        OutlinedButton(
                            enabled = audio.canMarkLoop,
                            onClick = withFeedback(audioPlayer::markLoop)
                        ) { Text(if (from == null) "设起点 A" else if (to == null) "设终点 B" else "关闭循环") }
                        if (from != null && to == null) TextButton(onClick = withFeedback(audioPlayer::clearLoop)) { Text("重置") }
                    }
                    NoiseSelector(audio.noise, audioPlayer::setNoise)
                    audio.error?.let { Text(it, color = DangerInk) }
                }
            },
            confirmButton = { TextButton(onClick = { showSeek = false }) { Text("完成") } }
        )
    }
}

@Composable
private fun ListeningAdjustments(audioPlayer: ExamAudioPlayer) {
    val state = audioPlayer.state.collectAsStateWithLifecycle()
    val noise by remember(audioPlayer) { derivedStateOf { state.value.noise } }
    val error by remember(audioPlayer) { derivedStateOf { state.value.error } }
    Column {
        NoiseSelector(noise, audioPlayer::setNoise)
        error?.let { Text(it, color = DangerInk, fontSize = 13.sp) }
    }
}

@Composable
private fun LinkedSentence(line: LessonLine, heading: Boolean, open: (String, LessonLine) -> Unit) {
    val color = SoftAccent
    val currentOpen by rememberUpdatedState(open)
    val currentLine by rememberUpdatedState(line)
    val links = remember(line.en, color) {
        buildAnnotatedString {
            var offset = 0
            englishWord.findAll(line.en).forEach { match ->
                append(line.en.substring(offset, match.range.first))
                withLink(
                    LinkAnnotation.Clickable(
                        match.value,
                        styles = TextLinkStyles(pressedStyle = SpanStyle(background = color)),
                        linkInteractionListener = { currentOpen(match.value, currentLine) }
                    )
                ) { append(match.value) }
                offset = match.range.last + 1
            }
            append(line.en.substring(offset))
        }
    }
    Text(
        links,
        fontSize = if (heading) 24.sp else 17.sp,
        lineHeight = if (heading) 31.sp else 27.sp,
        fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal
    )
}

@Composable
private fun ReadingLine(line: LessonLine, open: (String, LessonLine) -> Unit, onExpandAnalysis: () -> Unit = {}) {
    val parts = line.analysis
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .background(if (parts == null) Color.Transparent else SoftAccent.copy(alpha = .58f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp).padding(top = if (parts == null) 0.dp else 10.dp)
    ) {
        LinkedSentence(line, false, open)
        if (parts != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("长难句", Modifier.weight(1f), fontSize = 13.sp, color = Muted)
                TextButton(onClick = withFeedback {
                    expanded = !expanded
                    if (expanded) onExpandAnalysis()
                }) {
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
                    Coach(CoachFeature.READING, line.en)
                    Text(parts.detail, fontSize = 15.sp, lineHeight = 23.sp, color = Muted)
                    Text(line.zh, lineHeight = 25.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkillWordSheet(
    info: LookupResult,
    saved: Boolean,
    busy: Boolean,
    level: String,
    speak: () -> Unit,
    add: () -> Unit,
    close: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardSurface
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(info.word, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
                    if (info.phonetic.isNotBlank()) {
                        Text(info.phonetic, color = Muted, fontSize = 14.sp)
                    }
                }
                SpeakButton("朗读 ${info.word}", speak)
                IconButton(onClick = withFeedback(close)) { Icon(Glyphs.Close, "关闭释义", tint = Muted) }
            }
            Text(info.definition, fontSize = 18.sp, color = AccentColor, lineHeight = 25.sp)
            if (info.exampleEn.isNotBlank()) Text(info.exampleEn, color = Muted, lineHeight = 24.sp)
            if (info.exampleZh.isNotBlank()) Text(info.exampleZh, lineHeight = 24.sp)
            Coach(CoachFeature.READING, "${info.word} · ${info.line.en}")
            Button(
                onClick = withFeedback(add),
                enabled = !saved && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Text(if (saved) "已加入${level}生词本" else "加入生词本")
            }
        }
    }
}

private data class ExplanationResult(val loading: Boolean = false, val text: String? = null, val error: String? = null)
private class SkillExplanation(
    val ready: Boolean,
    val results: Map<Int, ExplanationResult>,
    val request: (Int, String?) -> Unit
)

// Own requests above LazyColumn so scrolling does not cancel or duplicate a paid call.
@Composable
private fun rememberSkillExplanation(
    paper: ExamPaper, id: String, submitted: Boolean, config: AiConfig, settings: () -> Unit
): SkillExplanation = key(id, submitted, config) {
    val scope = rememberCoroutineScope()
    val results = remember { mutableStateMapOf<Int, ExplanationResult>() }
    val clean = remember { config.sanitized() }
    SkillExplanation(clean.isOnlineReady, results) { no, selected ->
        if (!clean.isOnlineReady) settings()
        else if (submitted && results[no]?.loading != true) {
            results[no] = ExplanationResult(loading = true)
            scope.launch {
                results[no] = try {
                    val context = requireNotNull(buildObjectiveExplainContext(paper, no, selected, clean))
                    val reply = ChatWritingApi.from(clean).explainQuestion(context, clean.customExplainInstruction)
                    ExplanationResult(text = reply)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ExplanationResult(error = (e as? WritingFailure)?.messageForUser ?: "解析失败，请检查网络或模型设置后重试。")
                }
            }
        }
    }
}
