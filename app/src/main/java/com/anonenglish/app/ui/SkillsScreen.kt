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
        answersJson = Json.encodeToString(ExamAnswersSnapshot(objective = clean)),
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
        answersJson = Json.encodeToString(ExamAnswersSnapshot(objective = clean)),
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
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal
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
    onMarkReadingDone: (String) -> Unit = {},
    onMarkListeningDone: (String) -> Unit = {},
    onMarkLessonDone: (Int) -> Unit = {},
    onSaveSkillAttempt: (ExamAttemptEntity) -> Unit = {},
    openReview: () -> Unit = {}
) {
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0: 真题阅读精读, 1: 真题听力精听, 2: 入门示例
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

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Heading("听说读写")
                FilledTonalButton(
                    onClick = withFeedback { player.stop(); write() },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Glyphs.Pencil, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("写作/翻译练手", fontWeight = FontWeight.SemiBold)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(AppTokens.InnerRadius))
                    .background(SoftAccent.copy(alpha = .76f))
                    .border(1.dp, AccentColor.copy(alpha = 0.22f), RoundedCornerShape(AppTokens.InnerRadius))
                    .clickable(onClick = withFeedback { player.stop(); openExam() })
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${state.level.title}真题模拟考试 & 六大专项训练",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text("2023–2025 年 20 套四六级真题，自动阅卷与估分", color = Muted, fontSize = 11.5.sp)
                }
                Text("进入 →", color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Segment(listOf("阅读精读", "听力精听", "入门示例"), mode) {
                if (mode != it) {
                    player.stop()
                    mode = it
                }
            }
        }

        val body = Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f)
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
                onMarkReadingDone = onMarkReadingDone,
                onSaveSkillAttempt = onSaveSkillAttempt,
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
                onMarkListeningDone = onMarkListeningDone,
                onSaveSkillAttempt = onSaveSkillAttempt,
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
    onMarkReadingDone: (String) -> Unit,
    onSaveSkillAttempt: (ExamAttemptEntity) -> Unit,
    openReview: () -> Unit
) {
    if (loading) {
        Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (passages.isEmpty()) {
        Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Text("当前暂无真题阅读材料。", color = Muted)
        }
        return
    }

    val defaultIndex = remember(passages, state.dailyReadingPaper?.id) {
        val targetId = state.dailyReadingPaper?.id
        passages.indexOfFirst { it.paper.id == targetId }.takeIf { it >= 0 } ?: 0
    }
    val appContext = LocalContext.current.applicationContext
    val drafts = remember(state.level) {
        SkillDrafts(appContext.getSharedPreferences("skill_drafts", 0), state.level.name, "reading")
    }
    var selectedIdx by rememberSaveable(state.level.name, state.today.toEpochDay(), defaultIndex) {
        mutableIntStateOf(drafts.resumeIndex(passages.map { it.key }, defaultIndex))
    }
    val safeIdx = selectedIdx.coerceIn(0, passages.lastIndex)
    val entry = passages[safeIdx]
    val listState = rememberLazyListState()
    var showPicker by remember { mutableStateOf(false) }
    var showPassageText by rememberSaveable(entry.key) { mutableStateOf(true) }
    var answers by rememberSaveable(entry.key) { mutableStateOf(drafts.read(entry.key, entry.passage.questions)) }
    fun updateAnswers(next: Map<Int, String>) {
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
    val paperDone = entry.paper.id in state.completedReadingIds
    val paragraphs = remember(entry.passage.passage) {
        entry.passage.passage.split(Regex("\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
    }

    Column(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            if (state.randomOrderEnabled && state.dailyReadingSummary != null && state.dailyReadingSummary.totalCount > 0) {
                val rs = state.dailyReadingSummary
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "今日随机阅读 · 第${rs.cycle}轮（已完成 ${rs.drawnCount}/${rs.totalCount} 套）",
                        color = Muted,
                        fontSize = 11.5.sp
                    )
                    TextButton(
                        onClick = withFeedback(onResetRandom),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 24.dp)
                    ) { Text("重开一轮", fontSize = 11.5.sp) }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    enabled = safeIdx > 0,
                    onClick = withFeedback { selectedIdx = safeIdx - 1 },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 34.dp)
                ) { Text("上一篇", fontSize = 12.sp) }
                Surface(
                    onClick = withFeedback { showPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    color = CardSurface,
                    modifier = Modifier.weight(1f).heightIn(min = 34.dp).testTag("skillReadingPicker")
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "${entry.shortTitle} (${safeIdx + 1}/${passages.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!submitted && answeredCount > 0) {
                            Text("  已存 $answeredCount", fontSize = 11.sp, color = skillCorrectInk)
                        } else if (paperDone) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "已做",
                                Modifier.background(skillCorrectBg, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
                                color = skillCorrectInk,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                OutlinedButton(
                    enabled = safeIdx < passages.lastIndex,
                    onClick = withFeedback { selectedIdx = safeIdx + 1 },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 34.dp).testTag("skillReadingNext")
                ) { Text("下一篇", fontSize = 12.sp) }
            }
        }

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
                                    drafts.save(entry.key, emptyMap())
                                    submitted = true
                                    countedAsDone = true
                                    onMarkReadingDone(entry.paper.id)
                                    buildSkillReadingAttempt(entry.paper, entry.passage, answers)?.let(onSaveSkillAttempt)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("skillReadingSubmit"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                if (answeredCount > 0) "提交核对答案（$answeredCount/${qs.size}）" else "提交核对答案",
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
                    itemsIndexed(passages) { idx, item ->
                        val isToday = item.paper.id == state.dailyReadingPaper?.id
                        val done = item.paper.id in state.completedReadingIds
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
    onMarkListeningDone: (String) -> Unit,
    onSaveSkillAttempt: (ExamAttemptEntity) -> Unit,
    openReview: () -> Unit
) {
    if (loading) {
        Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (listeningPapers.isEmpty()) {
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
        mutableIntStateOf(drafts.resumeIndex(listeningPapers.map { it.id }, defaultIndex))
    }
    val safeIdx = selectedIdx.coerceIn(0, listeningPapers.lastIndex)
    val paper = listeningPapers[safeIdx]
    val context = LocalContext.current
    val audioPlayer = remember(paper.id) { ExamAudioPlayer(context) }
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
    fun updateAnswers(next: Map<Int, String>) {
        answers = next
        drafts.save(paper.id, next)
    }
    var submitted by rememberSaveable(paper.id) { mutableStateOf(false) }
    var countedAsDone by rememberSaveable(paper.id) { mutableStateOf(false) }
    var onlyWrong by remember(paper.id) { mutableStateOf(false) }
    val explain = rememberSkillExplanation(paper, paper.id, submitted, aiConfig, openAiSettings)
    var showEmptyConfirm by remember(paper.id) { mutableStateOf(false) }

    val allQs = paper.listening.allQuestions
    val listState = rememberLazyListState()
    LaunchedEffect(submitted) { if (submitted) listState.animateScrollToItem(0) }
    val answeredCount = allQs.count { !answers[it.no].isNullOrBlank() }
    val result = remember(paper.id, answers, submitted) {
        if (submitted) scoreExam(paper, ExamMode.LISTENING, answers) else null
    }
    val paperDone = paper.id in state.completedListeningIds
    val url = paper.listening.audioUrl

    Column(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            if (state.randomOrderEnabled && state.dailyListeningSummary != null && state.dailyListeningSummary.totalCount > 0) {
                val ls = state.dailyListeningSummary
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "今日随机听力 · 第${ls.cycle}轮（已完成 ${ls.drawnCount}/${ls.totalCount} 套）",
                        color = Muted,
                        fontSize = 11.5.sp
                    )
                    TextButton(
                        onClick = withFeedback { audioPlayer.pause(); onResetRandom() },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 24.dp)
                    ) { Text("重开一轮", fontSize = 11.5.sp) }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    enabled = safeIdx > 0,
                    onClick = withFeedback { audioPlayer.pause(); selectedIdx = safeIdx - 1 },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 34.dp)
                ) { Text("上一套", fontSize = 12.sp) }
                Surface(
                    onClick = withFeedback { showPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    color = CardSurface,
                    modifier = Modifier.weight(1f).heightIn(min = 34.dp).testTag("skillListeningPicker")
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "${paper.shortPeriod} 第${paper.setNo}套 (${safeIdx + 1}/${listeningPapers.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!submitted && answeredCount > 0) {
                            Text("  已存 $answeredCount", fontSize = 11.sp, color = skillCorrectInk)
                        } else if (paperDone) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "已做",
                                Modifier.background(skillCorrectBg, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
                                color = skillCorrectInk,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                OutlinedButton(
                    enabled = safeIdx < listeningPapers.lastIndex,
                    onClick = withFeedback { audioPlayer.pause(); selectedIdx = safeIdx + 1 },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 34.dp).testTag("skillListeningNext")
                ) { Text("下一套", fontSize = 12.sp) }
            }
        }

        // Isolated sticky audio player card so 400ms progress updates do not recompose the 25 questions below.
        SkillListeningAudioCard(
            audioPlayer = audioPlayer,
            url = url,
            paperPeriod = paper.shortPeriod,
            questionCount = allQs.size
        )

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("skillListeningList"),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = onlyWrong,
                                onClick = withFeedback { onlyWrong = !onlyWrong },
                                label = { Text(if (onlyWrong) "显示全部" else "只看错题", fontSize = 12.sp) }
                            )
                            OutlinedButton(
                                onClick = withFeedback {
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
                            modifier = Modifier.weight(1f)
                        ) { Text(if (showTranscript) "收起双语原文" else "展开原声逐句精听", fontSize = 12.5.sp) }
                        OutlinedButton(
                            onClick = withFeedback { audioPlayer.pause(); openExamPaper(paper.id, ExamMode.LISTENING) },
                            modifier = Modifier.weight(1f)
                        ) { Text("计时模考模式", fontSize = 12.5.sp) }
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
                                    drafts.save(paper.id, emptyMap())
                                    submitted = true
                                    countedAsDone = true
                                    onMarkListeningDone(paper.id)
                                    buildSkillListeningAttempt(paper, answers)?.let(onSaveSkillAttempt)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("skillListeningSubmit"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                if (answeredCount > 0) "提交核对答案（$answeredCount/${allQs.size}）" else "提交核对答案",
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
                        .clickable(enabled = !submitted, onClick = withFeedback { onChoose(opt.key) })
                        .padding(horizontal = 11.dp, vertical = 10.dp)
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
private fun SkillListeningAudioCard(
    audioPlayer: ExamAudioPlayer,
    url: String,
    paperPeriod: String,
    questionCount: Int
) {
    val audioState by audioPlayer.state.collectAsStateWithLifecycle()
    val rates = remember { listOf(0.75f, 1f, 1.25f) }
    Surface(
        color = CardSurface,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
        shape = RoundedCornerShape(AppTokens.CardRadius),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(
                    onClick = withFeedback { audioPlayer.playOrToggle(url) },
                    modifier = Modifier.size(42.dp)
                ) {
                    if (audioState.status == AudioStatus.PREPARING) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(
                            if (audioState.status == AudioStatus.PLAYING) Glyphs.Stop else Glyphs.Play,
                            if (audioState.status == AudioStatus.PLAYING) "暂停听力" else "播放真题听力",
                            Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (audioState.status) {
                            AudioStatus.PREPARING -> "缓冲中 · 点击暂停"
                            AudioStatus.PLAYING -> "真题原声播放中"
                            AudioStatus.PAUSED -> "已暂停 · 点击继续"
                            AudioStatus.ERROR -> "音频加载失败"
                            AudioStatus.IDLE -> "播放${paperPeriod}真题听力"
                        },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val posText = formatDuration(audioState.positionMs / 1000)
                    val durText = if (audioState.durationMs > 0) formatDuration(audioState.durationMs / 1000) else "--:--"
                    val cacheLabel = if (audioState.isOfflineCached) "已离线缓存" else "在线原声"
                    Text("$posText / $durText · 共 $questionCount 题 · $cacheLabel", color = Muted, fontSize = 11.5.sp)
                }
                Box {
                    var expanded by remember { mutableStateOf(false) }
                    TextButton(onClick = withFeedback { expanded = true }) {
                        Text("${audioState.rate}× ▾", maxLines = 1)
                    }
                    DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                        rates.forEach { rate ->
                            DropdownMenuItem(
                                text = { Text("$rate×") },
                                onClick = withFeedback {
                                    audioPlayer.setRate(rate)
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }
            NoiseSelector(audioState.noise, audioPlayer::setNoise)
            if (audioState.durationMs > 0) {
                var dragging by remember { mutableStateOf<Float?>(null) }
                Slider(
                    value = dragging ?: audioState.positionMs.toFloat().coerceIn(0f, audioState.durationMs.toFloat()),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { audioPlayer.seekTo(it.toInt()) }
                        dragging = null
                    },
                    valueRange = 0f..audioState.durationMs.toFloat(),
                    modifier = Modifier.fillMaxWidth().height(26.dp)
                )
            }
            if (audioState.error != null) {
                Text(audioState.error.orEmpty(), color = skillWrongInk, fontSize = 12.sp)
            }
        }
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
