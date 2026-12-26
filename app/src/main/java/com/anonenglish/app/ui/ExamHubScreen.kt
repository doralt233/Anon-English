package com.anonenglish.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val attemptTimeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm")

@Composable
fun ExamHubScreen(
    state: StudyState,
    papers: List<ExamPaper>,
    drafts: List<com.anonenglish.app.data.local.ExamDraft>,
    openReview: () -> Unit,
    onSelectLevel: (Level) -> Unit,
    onStartExam: (paperId: String, mode: ExamMode) -> Unit,
    onReviewAttempt: (attemptId: Long) -> Unit,
    onDeleteAttempt: (attemptId: Long) -> Unit,
    back: () -> Unit
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var expandedSection by rememberSaveable { mutableStateOf<String?>(ExamMode.CAREFUL.name) }
    var deleting by remember { mutableStateOf<ExamAttemptEntity?>(null) }

    val attempts = state.examAttempts
    val bestMockScore = remember(attempts) {
        attempts.filter { it.mode == ExamMode.MOCK_FULL.name }.maxOfOrNull { it.estimatedScore }
    }
    val bestByPaperAndMode = remember(attempts) {
        attempts.filterNot { it.mode == ExamMode.CAREFUL.name && it.totalCount < 10 }
            .groupBy { it.paperId to it.mode }
            .mapValues { (_, list) -> list.maxBy { it.estimatedScore } }
    }
    val periodRange = remember(papers) {
        if (papers.isEmpty()) ""
        else "${papers.last().shortPeriod} – ${papers.first().shortPeriod}"
    }
    val papersById = remember(papers) { papers.associateBy { it.id } }
    val visibleDrafts = remember(drafts, papersById) { drafts.filter { it.paperId in papersById } }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppTopBar(
            title = "真题模考与专项",
            maxWidth = 640.dp,
            back = back,
            trailing = {
                Box(Modifier.padding(end = 6.dp)) {
                    LevelPillSwitch(state.level, onSelectLevel)
                }
            }
        )
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Segment(listOf("模拟考试", "专项练习", "练习记录"), tab) { tab = it }
        }

        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f).testTag("examHubList"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "hub-summary", contentType = "summary") {
                Panel {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${state.level.title}近年真题库 · 共 ${papers.size} 套",
                                fontSize = 17.sp, fontWeight = FontWeight.Bold
                            )
                            if (periodRange.isNotBlank()) {
                                Text("$periodRange · 公开整理版", color = Muted, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                if (bestMockScore != null) "$bestMockScore 分" else "${attempts.size} 次",
                                color = AccentColor, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                if (bestMockScore != null) "全真最高估分" else "累计完成",
                                color = Muted, fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            if (state.level == Level.CET6 && tab != 2) item(key = "cet6-note", contentType = "note") {
                Text("2025 年 6 月第 2、3 套的阅读和翻译在底本中重复，套次待核实。练过一套可跳过另一套的相同部分。",
                    color = Muted, fontSize = 13.sp)
            }
            if (tab == 0) {
                items(
                    visibleDrafts,
                    key = { "draft-${it.paperId}-${it.mode}" },
                    contentType = { "draft" }
                ) { d ->
                    papersById[d.paperId]?.let { ResumeCard(d, it, onStartExam) }
                }
            }
            if (tab == 2) item(key = "open-review", contentType = "action") { MainAction("打开错题本", onClick = openReview) }
            when (tab) {
                0 -> {
                    item(key = "mock-hint", contentType = "note") {
                        Text(
                            "全真模考含听力原声与写作翻译（125分钟）；笔试阅读模考含选词+匹配+仔细阅读（70分钟，纯离线随时刷）。",
                            color = Muted, fontSize = 13.sp, lineHeight = 20.sp
                        )
                    }
                    items(papers, key = { it.id }, contentType = { "mockPaper" }) { paper ->
                        val fullBest = bestByPaperAndMode[paper.id to ExamMode.MOCK_FULL.name]
                        val readBest = bestByPaperAndMode[paper.id to ExamMode.MOCK_READING.name]
                        MockPaperCard(
                            paper = paper,
                            fullBest = fullBest,
                            readBest = readBest,
                            onStartFull = { onStartExam(paper.id, ExamMode.MOCK_FULL) },
                            onStartReading = { onStartExam(paper.id, ExamMode.MOCK_READING) }
                        )
                    }
                }
                1 -> {
                    item(key = "section-hint", contentType = "note") {
                        Text(
                            "点击任意题型展开近年真题列表，聚焦薄弱题型逐项突破。",
                            color = Muted, fontSize = 13.sp, lineHeight = 20.sp
                        )
                    }
                    items(ExamMode.practiceSections, key = { it.name }, contentType = { "section" }) { sectionMode ->
                        val isOpen = expandedSection == sectionMode.name
                        SectionCategoryCard(
                            mode = sectionMode,
                            papers = papers,
                            expanded = isOpen,
                            bestLookup = { pid -> bestByPaperAndMode[pid to sectionMode.name] },
                            onToggle = {
                                expandedSection = if (isOpen) null else sectionMode.name
                            },
                            onPickPaper = { pid -> onStartExam(pid, sectionMode) }
                        )
                    }
                }
                else -> {
                    if (attempts.isEmpty()) {
                        item(key = "history-empty", contentType = "empty") {
                            Panel {
                                Subheading("还没有练习记录")
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "完成任意一场模拟考试或专项练习后，成绩与错题复盘会保存在本机。",
                                    color = Muted, fontSize = 14.sp, lineHeight = 22.sp
                                )
                            }
                        }
                    } else {
                        items(attempts, key = { it.id }, contentType = { "attempt" }) { item ->
                            AttemptHistoryCard(
                                attempt = item,
                                onReview = { onReviewAttempt(item.id) },
                                onDelete = { deleting = item }
                            )
                        }
                    }
                }
            }
        }
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这条记录？") },
            text = { Text("${target.paperTitle} · ${ExamMode.fromName(target.mode).title}") },
            confirmButton = {
                TextButton(onClick = withFeedback { onDeleteAttempt(target.id); deleting = null }) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { deleting = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun LevelPillSwitch(current: Level, onSelect: (Level) -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Track).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Level.entries.forEach { lvl ->
            val selected = lvl == current
            Box(
                Modifier.clip(CircleShape)
                    .background(if (selected) AccentColor else Color.Transparent)
                    .clickable(onClick = withFeedback { onSelect(lvl) })
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    lvl.title,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else Muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun MockPaperCard(
    paper: ExamPaper,
    fullBest: ExamAttemptEntity?,
    readBest: ExamAttemptEntity?,
    onStartFull: () -> Unit,
    onStartReading: () -> Unit
) {
    Panel {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        paper.shortPeriod,
                        Modifier.background(SoftAccent, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
                        color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold
                    )
                    Text("第 ${paper.setNo} 套真题", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "翻译主题：${paper.translation.chinese.take(26)}…",
                    color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (fullBest != null || readBest != null) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (fullBest != null) {
                    Text(
                        "全真最佳 ${fullBest.estimatedScore}/${fullBest.maxScore}",
                        Modifier.background(SuccessBg, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
                        color = SuccessInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                }
                if (readBest != null) {
                    Text(
                        "阅读最佳 ${readBest.correctCount}/${readBest.totalCount}题",
                        Modifier.background(SuccessBg, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
                        color = SuccessInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = withFeedback(onStartFull),
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("全真模考", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            FilledTonalButton(
                onClick = withFeedback(onStartReading),
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("阅读笔试", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun SectionCategoryCard(
    mode: ExamMode,
    papers: List<ExamPaper>,
    expanded: Boolean,
    bestLookup: (String) -> ExamAttemptEntity?,
    onToggle: () -> Unit,
    onPickPaper: (String) -> Unit
) {
    val doneCount = remember(papers, mode, bestLookup) {
        papers.count { bestLookup(it.id) != null }
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = CardSurface,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClick = withFeedback(onToggle))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).background(SoftAccent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    val icon = when (mode) {
                        ExamMode.LISTENING -> Glyphs.Audio
                        ExamMode.WRITING, ExamMode.TRANSLATION -> Glyphs.Pencil
                        else -> Glyphs.Book
                    }
                    Icon(icon, null, Modifier.size(20.dp), tint = AccentColor)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(mode.title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        if (doneCount > 0) {
                            Text(
                                "已练 $doneCount/${papers.size}",
                                color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Text(mode.subtitle, color = Muted, fontSize = 13.sp)
                }
                Text(if (expanded) "收起" else "选题", color = AccentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                    HorizontalDivider(color = Line)
                    Spacer(Modifier.height(6.dp))
                    papers.forEach { paper ->
                        val sameAudio = papers.firstOrNull { it.listening.audioUrl == paper.listening.audioUrl }
                        val best = bestLookup(paper.id)
                        val preview = when (mode) {
                            ExamMode.TRANSLATION -> paper.translation.chinese.take(28) + "…"
                            ExamMode.WRITING -> paper.writing.directions.removePrefix("Directions:").trim().take(46) + "…"
                            ExamMode.CAREFUL -> paper.careful.firstOrNull()?.passage?.take(46).orEmpty() + "…"
                            ExamMode.BANKED -> paper.banked.passage.take(46) + "…"
                            ExamMode.MATCHING -> paper.matching.paragraphs.firstOrNull()?.text?.take(46).orEmpty() + "…"
                            else -> if (sameAudio != null && sameAudio.id != paper.id)
                                "与同月第 ${sameAudio.setNo} 套共用听力和题目" else "25 题真题原声 · 分组精听作答"
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = withFeedback { onPickPaper(paper.id) })
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(paper.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    preview,
                                    color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (best != null) {
                                Text(
                                    "${best.correctCount}/${best.totalCount}",
                                    Modifier.background(SuccessBg, CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    color = SuccessInk, fontSize = 12.sp, fontWeight = FontWeight.Bold
                                )
                            } else {
                                Text("练习", color = AccentColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttemptHistoryCard(
    attempt: ExamAttemptEntity,
    onReview: () -> Unit,
    onDelete: () -> Unit
) {
    val mode = ExamMode.fromName(attempt.mode)
    val timeText = remember(attempt.completedAt) {
        Instant.ofEpochMilli(attempt.completedAt).atZone(ZoneId.systemDefault()).format(attemptTimeFmt)
    }
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        mode.title,
                        Modifier.background(SoftAccent, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
                        color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold
                    )
                    Text(timeText, color = Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(attempt.paperTitle, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    (if (mode == ExamMode.WRITING || mode == ExamMode.TRANSLATION) "估分" else "答对") +
                        " ${attempt.correctCount}/${attempt.totalCount}" +
                        if (attempt.durationSeconds > 0) " · 用时 ${formatDuration(attempt.durationSeconds)}" else " · 自主练习",
                    color = Muted, fontSize = 13.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${attempt.estimatedScore}",
                    color = AccentColor, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold
                )
                Text("/ ${attempt.maxScore} 分", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = withFeedback(onDelete)) {
                Text("删除", color = Muted)
            }
            Spacer(Modifier.width(4.dp))
            FilledTonalButton(
                onClick = withFeedback(onReview),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Text("复盘答案", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
