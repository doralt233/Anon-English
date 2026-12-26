package com.anonenglish.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.CHINA)
private val fullDate = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)

@Composable
fun TodayScreen(
    state: StudyState,
    onSelect: (Level) -> Unit,
    setTarget: (LocalDate) -> Unit,
    review: @Composable () -> Unit = {},
    setDailyGoal: (Int) -> Unit = {},
    start: () -> Unit,
    speak: (String) -> Unit,
    openExam: () -> Unit = {},
    openDailyReading: (ExamPaper) -> Unit = {},
    openDailyListening: (ExamPaper) -> Unit = {},
    onSpeakDailySentence: () -> Unit = {},
    resetRandomPool: (RandomPoolKind) -> Unit = {},
    openAdaptivePlan: () -> Unit = {},
    openPlacement: () -> Unit = {},
    openPractice: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val planPrefs = remember { context.getSharedPreferences("plan", android.content.Context.MODE_PRIVATE) }
    var showCompanion by remember { mutableStateOf(planPrefs.getBoolean("anon_companion_enabled", true)) }
    DisposableEffect(planPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "anon_companion_enabled") showCompanion = p.getBoolean("anon_companion_enabled", true)
        }
        planPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { planPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var picking by rememberSaveable { mutableStateOf(false) }
    var editingGoal by rememberSaveable { mutableStateOf(false) }
    Page {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val large = maxWidth < 266.dp || LocalDensity.current.fontScale > 1.42f
            val title = @Composable {
                Column {
                    Heading("今日学习")
                    Text(shortDate.format(state.today), color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
            if (large) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    title()
                    LevelSelector(state.level, onSelect)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { title() }
                    LevelSelector(state.level, onSelect)
                }
            }
        }
        // Match the original card until the reader explicitly chooses a typeface.
        val customFace = LocalCustomCountdownFace.current
        val baseStyle = LocalTextStyle.current
        val cardStyle = remember(customFace, baseStyle) {
            if (customFace) baseStyle else baseStyle.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Default)
        }
        ProvideTextStyle(cardStyle) { Countdown(state) { picking = true } }
        DailyPlan(state, start, editGoal = { editingGoal = true })
        val library = LocalLibrary.current
        val recent by remember(state.level) { library.recentPractice(state.level) }
            .collectAsStateWithLifecycle(initialValue = null)
        recent?.let { pending ->
            Surface(
                onClick = withFeedback { openPractice(pending.path) },
                color = SoftAccent, shape = RoundedCornerShape(AppTokens.CardRadius),
                modifier = Modifier.fillMaxWidth().testTag("recentPractice")
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (pending.path.startsWith("listening")) Glyphs.Audio else Glyphs.Book,
                        contentDescription = null, tint = AccentColor)
                    Column(Modifier.weight(1f)) {
                        Text("继续上次练习 · ${pending.title}", color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 22.sp)
                        Text(pending.detail, color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
                    }
                    Icon(Glyphs.ChevronRight, null, tint = AccentColor)
                }
            }
        }
        ExamShortcutCard(state, openExam, openDailyReading, openDailyListening)
        review()
        DailySentence(
            sentence = state.dailySentence,
            speak = {
                onSpeakDailySentence()
                speak(it)
            },
            randomSummary = if (state.randomOrderEnabled) state.dailySentenceSummary else null,
            onResetRandom = if (state.randomOrderEnabled) ({ resetRandomPool(RandomPoolKind.SENTENCES) }) else null
        )
        if (showCompanion) {
            AnonCompanionCard(
                state = state,
                openAdaptivePlan = openAdaptivePlan,
                openPlacement = openPlacement
            )
        }
    }
    if (picking) {
        TargetDialog(state, onDismiss = { picking = false }) {
            setTarget(it)
            picking = false
        }
    }
    if (editingGoal) {
        DailyGoalDialog(
            currentGoal = state.dailyGoal,
            onDismiss = { editingGoal = false },
            onSave = {
                setDailyGoal(it)
                editingGoal = false
            }
        )
    }
}

@Composable
private fun LevelSelector(level: Level, select: (Level) -> Unit) {
    Row(
        Modifier
            .selectableGroup()
            .clip(CircleShape)
            .background(Track)
            .border(1.dp, Line.copy(alpha = 0.7f), CircleShape)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Level.entries.forEach { item ->
            val selected = level == item
            val pillBg by animateColorAsState(
                targetValue = if (selected) AccentColor else Color.Transparent,
                animationSpec = tween(180),
                label = "levelBg"
            )
            val pillFg by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else Muted,
                animationSpec = tween(180),
                label = "levelFg"
            )
            Box(
                Modifier.clip(CircleShape).background(pillBg)
                    .selectable(selected, role = Role.RadioButton, onClick = withFeedback { select(item) })
                    .sizeIn(minWidth = 56.dp, minHeight = 42.dp).padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(item.title, color = pillFg,
                    fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Countdown(state: StudyState, edit: () -> Unit) {
    val days = daysLeft(state.today, state.target)
    val foreground = MaterialTheme.colorScheme.onPrimaryContainer
    val shape = remember { RoundedCornerShape(AppTokens.CardRadius) }
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .clip(shape)
            .border(1.dp, if (LocalDark.current) Line else Color.White.copy(alpha = .76f), shape)
            .clickable(
                role = Role.Button,
                onClickLabel = "修改目标日",
                onClick = withFeedback(edit)
            )
    ) {
        val compact = maxWidth < 315.dp || LocalDensity.current.fontScale > 1.10f
        ReadingScene(Modifier.matchParentSize(), compact)
        Column(
            Modifier.heightIn(min = if (compact) 144.dp else 172.dp)
                .padding(horizontal = if (compact) 14.dp else 18.dp, vertical = if (compact) 10.dp else 15.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("${state.level.title}备考倒计时", color = foreground, fontSize = if (compact) 14.sp else 16.sp,
                fontWeight = FontWeight.SemiBold)
            if (days > 0) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$days", Modifier.drawWithCache {
                        val w = size.width
                        val h = size.height
                        val underline = Path().apply {
                            moveTo(w * .03f, h * .91f)
                            quadraticTo(w * .49f, h * .82f, w * 1.02f, h * .86f)
                        }
                        val stroke = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                        onDrawBehind { drawPath(underline, Color(0xFFFFD47B), style = stroke) }
                    }, color = foreground, fontWeight = FontWeight.ExtraBold,
                        fontSize = when {
                            days > 999 && compact -> 36.sp
                            days > 999 -> 44.sp
                            compact -> 43.sp
                            else -> 56.sp
                        }, lineHeight = if (compact) 50.sp else 64.sp, letterSpacing = (-2).sp)
                    Text("天", Modifier.padding(start = 7.dp, bottom = 7.dp), color = foreground,
                        fontWeight = FontWeight.Medium, fontSize = if (compact) 17.sp else 19.sp)
                }
            } else {
                Text(if (state.today == state.target) "就是今天" else "目标日已过",
                    Modifier.padding(vertical = 10.dp), color = foreground, fontSize = 23.sp,
                    fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.clip(CircleShape).background(CardSurface.copy(alpha = if (LocalDark.current) .85f else .89f))
                .padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Glyphs.CountdownCalendar, null, Modifier.size(15.dp), tint = AccentColor)
                Spacer(Modifier.width(5.dp))
                Text("目标日  " + fullDate.format(state.target), color = foreground, fontSize = if (compact) 11.sp else 12.sp,
                    lineHeight = 18.sp)
                Spacer(Modifier.width(6.dp))
                Icon(Glyphs.CountdownPencil, null, Modifier.size(14.dp), tint = foreground)
            }
        }
    }
}

@Composable
private fun DailyPlan(state: StudyState, start: () -> Unit, editGoal: () -> Unit) {
    val fraction by animateFloatAsState(state.round.fraction, label = "daily")
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 670 ||
        LocalDensity.current.fontScale > 1.18f
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(if (compact) 64.dp else 76.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { fraction }, modifier = Modifier.fillMaxSize(), strokeWidth = 6.dp,
                    color = AccentColor, trackColor = Track, strokeCap = StrokeCap.Round
                )
                Text("${(state.round.fraction * 100).toInt()}%", color = AccentColor,
                    fontWeight = FontWeight.Bold, fontSize = if (compact) 14.sp else 17.sp)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("今日背词", fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                    Icon(Glyphs.Flame, null, Modifier.size(15.dp), tint = WarningInk)
                    Text("连续打卡 ${state.streakDays} 天", fontSize = 11.sp, lineHeight = 17.sp, color = WarningInk)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${state.count}", fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" / ${state.round.target} 词", Modifier.weight(1f).testTag("dailyGoalValue"), fontSize = 14.sp, lineHeight = 20.sp, color = Muted)
                    TextButton(onClick = withFeedback(editGoal), modifier = Modifier.testTag("editDailyGoal"),
                        contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text("修改目标", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
        if (state.round.target > state.dailyGoal) {
            Text("今天已开始 ${state.round.target} 词，明天起每天 ${state.dailyGoal} 词。", color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
        MainAction(when {
            state.round.explanation -> "继续背词"
            state.round.target == 0 -> "查看复习安排"
            state.done -> "复习今日单词"
            state.studied.isNotEmpty() -> "继续背词"
            else -> "开始背词"
        }, onClick = start)
        if (!compact && state.activeWordCount > 0) {
            Spacer(Modifier.height(10.dp))
            val label = if (state.randomOrderEnabled) "每日随机 · 第 ${state.dailyWordsSummary?.cycle ?: 1} 轮" else "按词频学习"
            Text("${state.level.title}已学 ${state.learnedWordCount} / ${state.activeWordCount} 词  ·  $label",
                Modifier.fillMaxWidth(), color = Muted, fontSize = 12.sp, lineHeight = 18.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun ExamShortcutCard(
    state: StudyState,
    openExam: () -> Unit,
    openDailyReading: (ExamPaper) -> Unit = {},
    openDailyListening: (ExamPaper) -> Unit = {}
) {
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Subheading("真题模考与专项")
                Spacer(Modifier.height(4.dp))
                Text(
                    "${state.level.title} · 10 套试卷 · 6 类专项",
                    color = Muted, fontSize = 13.sp, lineHeight = 19.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(
                onClick = withFeedback(openExam),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("去刷真题", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        state.dailyReadingPaper?.let { paper ->
            val index = state.dailyReadingSummary?.lockedId?.substringAfter('#')?.toIntOrNull() ?: 0
            DailyExerciseRow(
                label = "练今日阅读", title = "${paper.shortPeriod} 第${paper.setNo}套 · 第${index + 1}篇",
                done = paper.readingKey(index) in state.completedReadingIds, reading = true,
                onClick = { openDailyReading(paper) }
            )
        }
        state.dailyListeningPaper?.let { paper ->
            DailyExerciseRow(
                label = "练今日听力", title = "${paper.shortPeriod} 第${paper.setNo}套 · ${paper.listening.allQuestions.size} 题",
                done = paper.id in state.completedListeningIds, reading = false,
                onClick = { openDailyListening(paper) }
            )
        }
    }
}

@Composable
private fun DailyExerciseRow(label: String, title: String, done: Boolean, reading: Boolean, onClick: () -> Unit) {
    Spacer(Modifier.height(10.dp))
    Surface(onClick = withFeedback(onClick), color = CardSubtle, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag(if (reading) "openDailyReading" else "openDailyListening")) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(SoftAccent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (reading) Glyphs.Book else Glyphs.Audio, null, tint = AccentColor, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(title, fontSize = 12.sp, lineHeight = 18.sp, color = Muted)
            }
            if (done) Icon(Glyphs.Check, "已完成", tint = SuccessInk)
            else Icon(Glyphs.ChevronRight, null, tint = Muted)
        }
    }
}

@Composable
fun DailySentence(
    sentence: Sentence,
    speak: (String) -> Unit,
    randomSummary: DailyRandomSummary? = null,
    onResetRandom: (() -> Unit)? = null
) {
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyphs.Quote, null, Modifier.size(23.dp), tint = AccentColor)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Subheading("每日一句")
                if (randomSummary != null && randomSummary.totalCount > 0) {
                    Text(
                        "今日随机固定 · 第${randomSummary.cycle}轮（已完成 ${randomSummary.drawnCount}/${randomSummary.totalCount}）",
                        color = Muted,
                        fontSize = 11.sp
                    )
                }
            }
            if (onResetRandom != null) {
                TextButton(
                    onClick = withFeedback(onResetRandom),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 28.dp).testTag("resetSentenceRandom")
                ) { Text("重开", fontSize = 12.sp) }
            }
            SpeakButton("朗读每日一句") { speak(sentence.english) }
        }
        Spacer(Modifier.height(6.dp))
        Text(sentence.english, fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(5.dp))
        Text(sentence.chinese, color = Muted, fontSize = 14.sp, lineHeight = 21.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetDialog(state: StudyState, onDismiss: () -> Unit, save: (LocalDate) -> Unit) {
    // Material date pickers encode calendar dates at midnight UTC, independent of phone time zone.
    val minDate = state.today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = maxOf(
            minDate, state.target.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        ),
        yearRange = state.today.year..state.today.year + 5,
        selectableDates = remember(minDate) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= minDate
            }
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = withFeedback {
                picker.selectedDateMillis?.let { save(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = withFeedback(onDismiss)) { Text("取消") } }
    ) {
        DatePicker(state = picker, title = {
            Text("设置${state.level.title}备考目标日", Modifier.padding(start = 24.dp, top = 16.dp))
        })
    }
}

@Composable
fun DailyGoalStepper(goal: Int, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("当前每日目标", color = Muted, fontSize = 13.sp)
            Text("$goal 词 / 天", color = AccentColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        dailyGoalPresets.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { preset ->
                    val selected = goal == preset
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) AccentColor else Track)
                            .clickable(onClick = withFeedback { onChange(preset) })
                            .padding(vertical = 8.dp)
                            .testTag("dailyGoalPreset_$preset"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "$preset 词",
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else Muted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(-5 to "-5", -1 to "-1", 1 to "+1", 5 to "+5").forEach { (delta, label) ->
                val next = (goal + delta).coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
                OutlinedButton(
                    onClick = withFeedback { onChange(next) },
                    enabled = next != goal,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 34.dp)
                ) {
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DailyGoalDialog(currentGoal: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var draft by remember(currentGoal) { mutableIntStateOf(currentGoal) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改每日练词数") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "可自由选择 $MIN_DAILY_GOAL–$MAX_DAILY_GOAL 词，四六级背词与当日打卡目标将立即生效。",
                    color = Muted, fontSize = 13.sp, lineHeight = 19.sp
                )
                DailyGoalStepper(goal = draft, onChange = { draft = it })
            }
        },
        dismissButton = {
            TextButton(onClick = withFeedback(onDismiss)) { Text("取消") }
        },
        confirmButton = {
            TextButton(onClick = withFeedback { onSave(draft) }) { Text("保存") }
        }
    )
}
