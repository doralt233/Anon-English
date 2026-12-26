package com.anonenglish.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.*
import com.anonenglish.app.data.local.MistakeReason
import com.anonenglish.app.data.local.MistakeReasonEntity
import com.anonenglish.app.data.local.ReviewMark
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.data.remote.ChatWritingApi
import com.anonenglish.app.data.remote.extractJsonObject
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Composable
private fun reviewQueue(state: StudyState, vm: StudyViewModel): Pair<List<ReviewItem>, List<ReviewItem>> {
    val marks by LocalLibrary.current.marks.collectAsStateWithLifecycle(emptyList())
    var all by remember { mutableStateOf(emptyList<ReviewItem>()) }
    LaunchedEffect(state.examAttempts, marks, state.level) {
        all = if (state.examAttempts.isEmpty()) emptyList() else withContext(Dispatchers.Default) {
            reviewItems(state.examAttempts, vm.examPapers(state.level), marks)
        }
    }
    return all to remember(all, marks, state.today) { dailyItems(all, marks, state.today.toEpochDay()) }
}

@Composable
fun DailyReviewCard(state: StudyState, vm: StudyViewModel, open: () -> Unit) {
    val (all, daily) = reviewQueue(state, vm)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyphs.Guitar, null, tint = AccentColor)
            Spacer(Modifier.width(8.dp))
            Subheading("爱音的每日练习", Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Text(when {
            daily.isNotEmpty() -> "今天有 ${daily.size} 道错题可以再试。先独立做一遍，再看解析吧！"
            state.checkedIn -> "今天的练习完成啦，明天继续合奏！"
            state.count > 0 -> "已经记了 ${state.count} 个词，保持自己的节奏就好。"
            else -> "今天也从一个小小的单词开始吧。"
        }, lineHeight = 22.sp)
        TextButton(onClick = withFeedback(open)) {
            Text(if (daily.isEmpty()) "查看错题本 · ${all.size} 题" else "去重练 · ${daily.size} 题")
        }
    }
}

private sealed interface TargetedSession {
    data class WordDrill(val reason: MistakeReason, val mode: DrillMode, val words: List<WordEntity>) : TargetedSession
    data class ExtraTool(val reason: MistakeReason, val toolTitle: String) : TargetedSession
}

@Composable
fun ReviewScreen(
    state: StudyState,
    vm: StudyViewModel,
    ai: AiConfig,
    speech: EnglishSpeech,
    accent: Accent = Accent.US,
    busy: Boolean = false,
    openDrill: () -> Unit = {},
    openTool: (String) -> Unit = {},
    openExam: () -> Unit = {},
    back: () -> Unit
) {
    val library = LocalLibrary.current
    val (all, daily) = reviewQueue(state, vm)
    val reasons by remember(state.level) { library.mistakeReasons(state.level) }.collectAsStateWithLifecycle(emptyList())
    val topInsights = remember(reasons, state.today) {
        summarizeRecentMistakeReasons(reasons, System.currentTimeMillis(), windowDays = 7)
    }
    var queue by remember { mutableStateOf(emptyList<ReviewItem>()) }
    var targeted by remember { mutableStateOf<TargetedSession?>(null) }

    targeted?.let { session ->
        val close = { targeted = null }
        BackHandler(onBack = close)
        when (session) {
            is TargetedSession.WordDrill -> DrillScreen(
                study = state,
                accent = accent,
                speech = speech,
                busy = busy,
                onMiss = vm::drillMiss,
                focusedWords = session.words,
                initialMode = session.mode,
                focusedTitle = "针对练 · ${session.reason.label}",
                focusedReason = session.reason,
                onFocusedComplete = { passedIds ->
                    library.resolveWordMistakeReasons(state.level, session.reason, passedIds)
                },
                back = close
            )
            is TargetedSession.ExtraTool -> StudyPage("针对练 · ${session.reason.label}", close) {
                when (session.toolTitle) {
                    "熟词僻义" -> Ladder(
                        state = state,
                        special = true,
                        speak = speech::speak,
                        miss = vm::drillMiss,
                        focusedLimit = 5,
                        onFocusedFinished = { library.resolveExtraMistakeReasons(state.level, session.reason) }
                    )
                    else -> ExtraPractice(
                        title = session.toolTitle,
                        speak = speech::speak,
                        level = state.level,
                        focusedLimit = 5,
                        targetReason = session.reason
                    )
                }
            }
        }
        return
    }

    val item = queue.firstOrNull()
    if (item != null) {
        val close = { queue = emptyList<ReviewItem>() }
        BackHandler(onBack = close)
        key(item.id) { RetryItem(item, state.level, queue.size, ai, speech, close) { queue = queue.drop(1) } }
        return
    }

    fun pickWordsForInsight(insight: TopMistakeInsight): List<WordEntity> {
        val byId = state.words.associateBy { it.word.id }
        val tagged = insight.wordIds.mapNotNull { byId[it]?.word }.filter { it.active }
        if (tagged.size >= 5) return tagged.take(5)
        val fallback = (state.mistakes.map { it.word } + state.round.practiceDeck)
            .filter { it.active }
            .distinctBy { it.id }
            .filter { w -> tagged.none { it.id == w.id } }
        return (tagged + fallback).take(5)
    }

    fun launchInsight(insight: TopMistakeInsight) {
        when (insight.reason) {
            MistakeReason.SPELLING -> {
                val words = pickWordsForInsight(insight)
                if (words.isNotEmpty()) targeted = TargetedSession.WordDrill(insight.reason, DrillMode.SPELL, words)
                else openDrill()
            }
            MistakeReason.LISTENING -> {
                val words = pickWordsForInsight(insight)
                if (words.isNotEmpty()) targeted = TargetedSession.WordDrill(insight.reason, DrillMode.DICTATION, words)
                else openDrill()
            }
            MistakeReason.MEANING -> {
                val words = pickWordsForInsight(insight)
                if (words.isNotEmpty()) targeted = TargetedSession.WordDrill(insight.reason, DrillMode.EN_ZH, words)
                else openDrill()
            }
            MistakeReason.CONFUSABLE -> targeted = TargetedSession.ExtraTool(insight.reason, "易混词")
            MistakeReason.COLLOCATION -> targeted = TargetedSession.ExtraTool(insight.reason, "固定搭配")
            MistakeReason.RARE_SENSE -> targeted = TargetedSession.ExtraTool(insight.reason, "熟词僻义")
            MistakeReason.SENTENCE -> {
                val matched = all.filter { q ->
                    "${q.paper.id}#${q.no}" in insight.examItemIds || q.category in listOf("阅读", "匹配")
                }.take(5)
                if (matched.isNotEmpty()) queue = matched
                else openExam()
            }
        }
    }

    val categories = listOf("全部", "听力", "选词", "匹配", "阅读")
    var filter by remember { mutableIntStateOf(0) }
    val visible = remember(all, filter) { all.filter { filter == 0 || it.category == categories[filter] } }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppTopBar(
            title = "${state.level.title}错题本 · ${all.size} 题",
            subtitle = "自动汇总模考、专项与听说读写答错的客观题",
            back = back
        )
        LazyColumn(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
        ) {
            item(key = "insights", contentType = "insights") {
                Panel {
                    Subheading("近 7 天薄弱点 · 针对性复习")
                    Spacer(Modifier.height(4.dp))
                    if (topInsights.isEmpty()) {
                        Text(
                            "近 7 天还没有记录错因。在选词默写、听写或错题重练答错后可随手标记错因，这里会自动整理最常见的两类问题。",
                            color = Muted,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = withFeedback(openDrill),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) { Text("选词默写", fontSize = 13.sp) }
                            OutlinedButton(
                                onClick = withFeedback { openTool("固定搭配") },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) { Text("固定搭配", fontSize = 13.sp) }
                            OutlinedButton(
                                onClick = withFeedback(openExam),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) { Text("去刷真题", fontSize = 13.sp) }
                        }
                    } else {
                        Text(
                            "基于近 7 天你记录的真实错因，每次针对练最多 5 题，答对后更新该错因状态且不影响主线熟练度。",
                            color = Muted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        topInsights.forEach { insight ->
                            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        "${insight.reason.label} · 近 7 天 ${insight.count} 次",
                                        fontWeight = FontWeight.Bold,
                                        color = AccentColor,
                                        fontSize = 15.sp
                                    )
                                    Text(insight.reason.hint, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                                }
                                FilledTonalButton(
                                    onClick = withFeedback { launchInsight(insight) },
                                    modifier = Modifier.testTag("targetedPractice_${insight.reason.name}"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("针对练 5 题", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            item(key = "daily", contentType = "daily") {
                Panel {
                    Subheading("每日重练")
                    Text("答错的客观题从次日开始复习，每天推荐最多 5 题。答对后移出，未答题可在原卷复盘。", color = Muted)
                    Spacer(Modifier.height(10.dp))
                    MainAction(
                        if (daily.isEmpty()) "今天没有待复习题" else "开始重练 · ${daily.size} 题",
                        daily.isNotEmpty()
                    ) { queue = daily }
                }
            }
            item(key = "segment", contentType = "segment") { Segment(categories, filter) { filter = it } }
            if (visible.isEmpty()) item(key = "empty", contentType = "empty") { Text("这里暂时没有错题。", color = Muted) }
            items(visible, key = { it.id }, contentType = { "reviewItem" }) { q ->
                Panel {
                    Text("${q.paper.title} · ${q.category} ${q.no}", color = AccentColor, fontWeight = FontWeight.Bold)
                    Text(q.question, maxLines = 3)
                    TextButton(onClick = withFeedback { queue = listOf(q) }) { Text("重做这道题") }
                }
            }
        }
    }
}

@Composable
private fun RetryItem(
    q: ReviewItem,
    level: Level,
    left: Int,
    ai: AiConfig,
    speech: EnglishSpeech,
    back: () -> Unit,
    next: () -> Unit
) {
    val vm = LocalLibrary.current
    val existingReasons by remember(level) { vm.mistakeReasons(level) }.collectAsStateWithLifecycle(emptyList())
    val recKey = remember(q.id, q.submitted) { examMistakeKey(q.id, q.submitted) }
    val savedReason = remember(existingReasons, recKey) {
        existingReasons.firstOrNull { it.recordKey == recKey }?.reason
    }
    val suggested = remember(q.category) {
        when (q.category) {
            "听力" -> MistakeReason.LISTENING
            "选词" -> MistakeReason.COLLOCATION
            else -> MistakeReason.SENTENCE
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val audio = remember(q.id) { ExamAudioPlayer(context) }
    val sound by audio.state.collectAsStateWithLifecycle()
    DisposableEffect(audio) { onDispose { audio.release(); speech.stop() } }
    LifecycleStartEffect(audio) { onStopOrDispose { audio.pause() } }
    var chosen by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    StudyPage("${q.category} · 第 ${q.no} 题", back) {
        Panel {
            Text(q.paper.title, color = Muted)
            Subheading(q.question)
            if (q.passage.isNotBlank()) Text(q.passage, lineHeight = 26.sp)
            q.audioStart?.let { start ->
                OutlinedButton(onClick = {
                    if (sound.status == AudioStatus.PLAYING || sound.status == AudioStatus.PREPARING) audio.pause() else audio.playFrom(q.paper.listening.audioUrl, start)
                }) { Text(if (sound.status == AudioStatus.PLAYING || sound.status == AudioStatus.PREPARING) "暂停" else "从这组开头播放") }
                NoiseSelector(sound.noise, audio::setNoise)
                sound.error?.let { Text(it) }
            }
        }
        q.options.forEach { opt ->
            OutlinedButton(enabled = !tried, onClick = withFeedback { chosen = opt.key }, modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = if (opt.key == chosen) SoftAccent else CardSurface)) {
                Text("${opt.key}   ${opt.text}", Modifier.fillMaxWidth(), lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (!tried) MainAction("核对答案", chosen.isNotEmpty()) {
            tried = true
            audio.pause()
            val ok = chosen == q.key
            vm.review(ReviewMark(q.id, LocalDate.now().toEpochDay(), ok, System.currentTimeMillis()))
            if (ok) vm.resolveExamMistakeReasons(q.paper.id, q.no)
        }
        if (tried) {
            Panel {
                Subheading(if (chosen == q.key) "答对啦，已经移出错题本" else "正确答案 ${q.key} · 明天再试")
                Text("上次选了 ${q.chosen}，这次选了 $chosen。", color = Muted)
                Text(q.reason, lineHeight = 24.sp)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
                MistakeReasonPicker(
                    selected = savedReason,
                    suggested = suggested,
                    onSelect = { reason ->
                        if (savedReason == reason) {
                            vm.removeMistakeReason(recKey)
                        } else {
                            vm.recordMistakeReason(
                                MistakeReasonEntity(
                                    recordKey = recKey,
                                    sourceType = "EXAM",
                                    level = level,
                                    paperId = q.paper.id,
                                    questionNo = q.no,
                                    attemptId = q.submitted,
                                    mode = q.category,
                                    reason = reason,
                                    createdAt = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                )
            }
            if (ai.isOnlineReady && CoachFeature.REVIEW in ai.coaches) {
                Coach(CoachFeature.REVIEW, buildObjectiveExplainContext(q.paper, q.no,
                    chosen.takeIf { ai.includeExplainUserAnswer }, ai).orEmpty())
            }
            SimilarCard(q, ai, speech)
            MainAction(if (left > 1) "下一题" else "回到错题本", onClick = next)
        }
    }
}

@Composable
private fun SimilarCard(q: ReviewItem, ai: AiConfig, speech: EnglishSpeech) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var exercise by remember { mutableStateOf<SimilarExercise?>(null) }
    var chosen by remember { mutableStateOf("") }
    Panel {
        Subheading("举一反三")
        if (ai.isOnlineReady) {
            Text("将题型、题干、选项、已允许的阅读材料和正确答案发给 ${ai.model}，生成一道同类练习。不会发送你的答案。生成内容仅供练习。", color = Muted, fontSize = 13.sp)
            OutlinedButton(enabled = !busy, onClick = withFeedback {
                busy = true
                errorMsg = null
                scope.launch {
                    try {
                        exercise = withContext(Dispatchers.IO) {
                            val source = buildObjectiveExplainContext(q.paper, q.no, null,
                                ai.copy(includeExplainUserAnswer = false, includeExplainHint = false)).orEmpty()
                            val prompt = """根据材料为四六级学习者原创一道同考点的${q.category}单选题，不要复用原题。四个英文选项只有一个正确，不加字母前缀，正确答案字母在 A/B/C/D 中自然分布不要总放在 A。用英文给出独立完整题干与必要阅读材料。听力题把供朗读的短文单独放在 listeningText，其他题此字段留空。只输出一个合法 JSON 对象，禁止 Markdown 代码块，格式为 {"question":"...","options":["...","...","...","..."],"answer":"B","explanation":"中文解析","listeningText":""}。"""
                            val raw = ChatWritingApi.from(ai).generateJson(source, prompt)
                            Json.decodeFromString<SimilarExercise>(extractJsonObject(raw)).also { it.validate(q.no <= 25) }
                        }
                        chosen = ""
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (e: com.anonenglish.app.data.remote.WritingFailure) { errorMsg = e.messageForUser }
                    catch (_: Exception) { errorMsg = "生成失败，请重试或检查模型配置。" }
                    finally { busy = false }
                }
            }) { Text(if (busy) "正在出题…" else "AI 出一道同类题") }
            errorMsg?.let { Text(it, color = DangerInk, fontSize = 13.sp) }
        } else Text("开启「我的 → 设置 → AI 服务与学习助手」后，可根据本题生成一道新练习。", color = Muted)
        exercise?.let { e ->
            if (e.listeningText.isNotBlank()) SpeakButton("听练习材料") { speech.speak(e.listeningText) }
            Text(e.question)
            e.options.forEachIndexed { i, text ->
                val letter = ('A' + i).toString()
                OutlinedButton(enabled = chosen.isEmpty(), onClick = { chosen = letter }) { Text("$letter  $text") }
            }
            if (chosen.isNotEmpty()) {
                Text("你选了 $chosen · 参考答案 ${e.answer}", color = AccentColor)
                Text(e.explanation)
                if (e.listeningText.isNotBlank()) Text(e.listeningText)
            }
        }
    }
}
