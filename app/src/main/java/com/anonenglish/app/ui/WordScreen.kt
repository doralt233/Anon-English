package com.anonenglish.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.data.local.Phase
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState

val WordEntity.definition: String
    get() = if (partOfSpeech.isBlank() || meaning.startsWith(partOfSpeech)) meaning else "$partOfSpeech $meaning"

@Composable
fun WordScreen(
    state: StudyState, accent: Accent, changeAccent: (Accent) -> Unit, speak: (String) -> Unit,
    busy: Boolean, answer: (Turn, Rating) -> Unit, advance: (Turn) -> Unit, dismiss: (Turn) -> Unit,
    drill: () -> Unit, openVocab: () -> Unit = {}, tools: (String) -> Unit = {},
    skipWord: (Long) -> Unit = {}
) {
    val round = state.round
    val card = round.current
    val turn = round.token
    val progress by animateFloatAsState(round.fraction, label = "finishedWords")
    var confirmSkipWord by remember { mutableStateOf<WordEntity?>(null) }
    Column(
        Modifier.fillMaxHeight().widthIn(max = 600.dp).fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 344.dp || LocalDensity.current.fontScale > 1.08f
            val largeText = maxWidth < 266.dp || LocalDensity.current.fontScale > 1.18f
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("背单词", fontSize = if (compact) 22.sp else 25.sp, fontWeight = FontWeight.Bold)
                        if (LocalPink.current && !compact) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Glyphs.Pick, null, Modifier.size(21.dp), tint = Color(0xFFE87CAA))
                        }
                    }
                    FilledTonalButton(onClick = withFeedback(drill), contentPadding = PaddingValues(horizontal = 10.dp)) {
                        if (!compact) {
                            Icon(Glyphs.Pencil, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                        }
                        Text("选词默写", fontWeight = FontWeight.Bold)
                    }
                    if (!largeText) AccentPicker(accent, changeAccent)
                }
                if (largeText) AccentPicker(accent, changeAccent)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(state.level.title + when {
                    round.retries > 0 -> " · 待重练 ${round.retries} 词"
                    card?.last != null && card.last.day < turn.day -> " · 到期复习"
                    state.level == Level.CET4 -> " · 高频核心词"
                    else -> " · 大纲核心词"
                }, color = Muted, fontSize = 14.sp)
                Text(
                    "词库 ${state.activeWordCount}",
                    Modifier.clip(CircleShape).background(SoftAccent)
                        .clickable(onClick = withFeedback(openVocab))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
            }
            Text("已学 ${round.count} / ${round.target}", color = AccentColor,
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Progress(progress)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("阶梯训练", "真题词频", "随身听", "熟词僻义").forEach { title ->
                TextButton(onClick = withFeedback { tools(title) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f)) {
                    Text(title, fontSize = 13.sp)
                }
            }
            Box {
                var more by remember { mutableStateOf(false) }
                TextButton(onClick = withFeedback { more=true }, contentPadding = PaddingValues(0.dp),modifier=Modifier.width(48.dp)) { Text("更多") }
                DropdownMenu(expanded=more,onDismissRequest={more=false}) {
                    listOf("易混词","固定搭配","单词地图","词根词缀","摸底自测","跟读自评").forEach { title ->
                        DropdownMenuItem(text={Text(title)},onClick=withFeedback { more=false; tools(title) })
                    }
                }
            }
        }
        if (card == null) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (round.completed) {
                    item { Subheading("今日已打卡，听一遍再复习") }
                    items(state.studied, key = { it.id }, contentType = { "word" }) { ReviewRow(it, speak) }
                } else if (state.activeWordCount > 0 && state.skippedWordCount >= state.activeWordCount) {
                    item {
                        Panel {
                            Subheading("本级词库已全部设为熟词跳过")
                            Spacer(Modifier.height(6.dp))
                            Text("已跳过的词保留了所有学习历史和生词本记录，随时可在词库或单词地图中恢复。", color = Muted, fontSize = 14.sp)
                            Spacer(Modifier.height(12.dp))
                            MainAction("查看已跳过并恢复", onClick = openVocab)
                        }
                    }
                } else {
                    item { Subheading("今天没有到期的单词") }
                    item { Text("可以先听一遍学过的词，明天再来看看。", color = Muted) }
                    items(round.practiceDeck, key = { it.id }, contentType = { "word" }) { ReviewRow(it, speak) }
                }
            }
        } else {
            // Changing to another turn of the same word must hide the previous explanation.
            val instance = if (round.explanation) turn.number - 1 else turn.number
            key(turn.day, turn.level, turn.wordId, instance) {
                val scroll = rememberScrollState()
                val offset = with(LocalDensity.current) { 165.dp.roundToPx() }
                LaunchedEffect(round.explanation) {
                    // On short screens, bring the translation into view once the reveal has settled.
                    if (round.explanation) {
                        delay(280)
                        if (scroll.value == 0 && scroll.maxValue in 1 until Int.MAX_VALUE) {
                            scroll.animateScrollTo(minOf(scroll.maxValue, offset))
                        }
                    }
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    FlashCard(round, card.word, accent, speak, busy = busy, onRequestSkip = { confirmSkipWord = card.word })
                }
            }
            if (round.explanation) {
                val next = when {
                    round.completed -> "查看本组总结"
                    round.seen.size == round.target && round.retries == 1 &&
                        card.last?.rating == Rating.UNKNOWN -> "再试一次"
                    else -> "下一个"
                }
                MainAction(next, enabled = !busy) { advance(turn) }
            } else {
                RatingButtons(!busy) { answer(turn, it) }
            }
        }
    }
    if (round.phase == Phase.SUMMARY) {
        SummaryDialog(state, onDismiss = { dismiss(turn) })
    }
    confirmSkipWord?.let { targetWord ->
        AlertDialog(
            onDismissRequest = { confirmSkipWord = null },
            title = { Text("暂停复习「${targetWord.english}」？") },
            text = {
                Text("设为已熟悉后，该词不再加入每日背词和随身听今日组，且不会删除原有学习历史和生词本记录。随时可在词库或单词地图的「已跳过」中恢复。")
            },
            confirmButton = {
                TextButton(
                    onClick = withFeedback {
                        confirmSkipWord = null
                        skipWord(targetWord.id)
                    },
                    modifier = Modifier.testTag("confirmSkipWord")
                ) { Text("确认暂停复习") }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { confirmSkipWord = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun FlashCard(
    round: Round,
    word: WordEntity,
    accent: Accent,
    speak: (String) -> Unit,
    busy: Boolean = false,
    onRequestSkip: () -> Unit = {}
) {
    val phonetic = if (accent == Accent.UK) word.ukPhonetic.ifBlank { word.phonetic } else word.phonetic
    val active = AccentColor
    val example = remember(word, active) {
        buildAnnotatedString {
            append(word.example)
            Regex("\\b${Regex.escape(word.english)}s?\\b", RegexOption.IGNORE_CASE).findAll(word.example).forEach {
                addStyle(SpanStyle(color = active, fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1)
            }
        }
    }
    val breathingRoom by animateDpAsState(
        if (round.explanation) 0.dp else 18.dp, animationSpec = tween(240), label = "cardPadding"
    )
    Panel {
        Spacer(Modifier.height(16.dp + breathingRoom))
        Text(word.english, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            fontSize = if (word.english.length > 10) 31.sp else 37.sp, lineHeight = 45.sp)
        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Text(phonetic, fontSize = 17.sp, color = Muted)
            Spacer(Modifier.width(8.dp))
            SpeakButton("朗读单词") { speak(word.english) }
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = Line)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(example, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 25.sp)
            SpeakButton("朗读例句") { speak(word.example) }
        }
        Spacer(Modifier.height(breathingRoom))
        AnimatedVisibility(
            visible = round.explanation,
            enter = expandVertically(tween(260), expandFrom = Alignment.Top) + fadeIn(tween(210))
        ) {
            Column {
                Spacer(Modifier.height(8.dp))
                Text(word.translation, color = Muted, fontSize = 15.sp, lineHeight = 23.sp)
                if (word.source.isNotBlank()) {
                    val label = if (word.source.startsWith("20")) "${word.level.title}真题 · ${word.source}" else word.source
                    Text(label, color = Muted, fontSize = 12.sp)
                }
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = Line)
                Text(word.definition, fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Column(Modifier.fillMaxWidth().background(SoftAccent, RoundedCornerShape(16.dp)).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Glyphs.SparkPick, null, Modifier.size(16.dp), tint = AccentColor)
                        Text("记忆提示", color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(word.tip.ifBlank { "试着把例句里的 ${word.english} 遮住，读到这里再补出这个词。" },
                        fontSize = 15.sp, lineHeight = 23.sp)
                }
                Coach(CoachFeature.WORD,word.english+" · "+word.definition+"\n"+word.example)
                val last = round.current?.last
                val feedback = when (last?.rating) {
                    Rating.UNKNOWN -> "已加入生词本，本组末尾再练一次。"
                    Rating.FUZZY -> "已安排明天优先复习。"
                    Rating.KNOWN -> {
                        val days = schedule(last.proficiency - 1, Rating.KNOWN).days
                        "熟练度 ${last.proficiency} 级 · ${days} 天后复习"
                    }
                    null -> ""
                }
                Text(
                    feedback,
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    color = AccentColor,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = withFeedback(onRequestSkip),
                        border = BorderStroke(1.dp, Line),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 32.dp).testTag("skipCurrentWord")
                    ) {
                        Text("已熟悉，暂停复习", fontSize = 12.sp, color = Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun RatingButtons(enabled: Boolean, rate: (Rating) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Rating.entries.forEach { rating ->
            val (bg, fg) = when (rating) {
                Rating.UNKNOWN -> Color(0xFFFFEAE5) to Color(0xFF9B372D)
                Rating.FUZZY -> Color(0xFFFFF1D5) to Color(0xFF80500B)
                Rating.KNOWN -> AccentColor to Color.White
            }
            Button(onClick = withFeedback { rate(rating) }, enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                shape = RoundedCornerShape(17.dp), contentPadding = PaddingValues(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg)) {
                Text(rating.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SummaryDialog(state: StudyState, onDismiss: () -> Unit) {
    val round = state.round
    val days = streak(state.today.toEpochDay(), state.checkIns + state.today.toEpochDay())
    AlertDialog(onDismissRequest = onDismiss,
        icon = { Icon(Glyphs.Check, null, Modifier.size(36.dp), tint = AccentColor) },
        title = { Text("本组完成，已打卡") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Subheading("${state.level.title}今日掌握 ${round.mastered} 词")
                Text("完成 ${round.count} 词 · 明日重点 ${round.fuzzy} 词")
                Text("连续打卡 $days 天", color = AccentColor, fontWeight = FontWeight.Bold)
                Text(if (round.fuzzy > 0) "能分清哪些词还不熟，就是进步。明天先练它们！"
                    else "这一组都认出来了！明天再试着从例句里回想一遍。")
            }
        },
        confirmButton = { TextButton(onClick = withFeedback(onDismiss)) { Text("回顾本组") } })
}

@Composable
fun AccentPicker(accent: Accent, select: (Accent) -> Unit) {
    Row(Modifier.selectableGroup().background(Track, CircleShape).padding(3.dp)) {
        Accent.entries.forEach { item ->
            val selected = item == accent
            Box(Modifier.clip(CircleShape).background(if (selected) AccentColor else Color.Transparent)
                .selectable(selected, role = Role.RadioButton, onClick = withFeedback { select(item) })
                .sizeIn(minWidth = 56.dp, minHeight = 42.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center) {
                Text(item.label, color = if (selected) Color.White else Muted,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun SettingsDialog(
    style: Style,
    changeStyle: (Style) -> Unit,
    accent: Accent,
    changeAccent: (Accent) -> Unit,
    dailyGoal: Int = DAILY_GOAL,
    changeDailyGoal: (Int) -> Unit = {},
    aiConfig: AiConfig = AiConfig(),
    openAiSettings: () -> Unit = {},
    replayTutorial: () -> Unit = {},
    openLibrary: () -> Unit = {},
    speech: EnglishSpeech? = null,
    state: StudyState? = null,
    setRandomOrderEnabled: (Boolean) -> Unit = {},
    resetRandomPool: (RandomPoolKind) -> Unit = {},
    resetAllRandomPools: () -> Unit = {},
    updateState: com.anonenglish.app.updater.UpdateUiState? = null,
    onCheckUpdate: () -> Unit = {},
    onToggleAutoCheckUpdate: (Boolean) -> Unit = {},
    close: () -> Unit
) {
    AlertDialog(onDismissRequest = close, title = { Text("学习设置") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Subheading("界面风格")
            Column(Modifier.selectableGroup()) {
                Style.entries.forEach { item ->
                    Row(Modifier.fillMaxWidth().selectable(style == item, role = Role.RadioButton,
                        onClick = withFeedback { changeStyle(item) }).heightIn(min = 54.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(28.dp).background(
                                if (item == Style.PINK) Color(0xFFFFEAF2) else Color(0xFFE3F7F1),
                                CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (item == Style.PINK) Glyphs.Ribbon else Glyphs.Guitar,
                                null,
                                Modifier.size(16.dp),
                                tint = if (item == Style.PINK) Color(0xFFE86699) else Color(0xFF2B9C7F)
                            )
                        }
                        Text(item.title, Modifier.weight(1f).padding(start = 12.dp))
                        RadioButton(selected = style == item, onClick = null)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
            OutlinedButton(onClick = withFeedback { close(); openLibrary() },
                modifier = Modifier.fillMaxWidth()) { Text("字体、字色与数据备份") }
            ReminderControl()
            Subheading("英语发音")
            Spacer(Modifier.height(10.dp))
            AccentPicker(accent, changeAccent)
            val context = androidx.compose.ui.platform.LocalContext.current
            val prefs = remember { context.getSharedPreferences("voice",0) }
            var offline by remember { mutableStateOf(prefs.getBoolean("offline",false)) }
            var onlineVoice by remember { mutableStateOf(prefs.getBoolean("online_pronunciation", true)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("联网真人发音（单词英音/美音）", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("联网获取真人英音/美音并自动本地缓存，长句或离线时自动切换系统语音或内置美音。", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                }
                Switch(
                    checked = onlineVoice,
                    onCheckedChange = {
                        onlineVoice = it
                        if (speech != null) speech.setOnlinePronunciationEnabled(it)
                        else prefs.edit().putBoolean("online_pronunciation", it).apply()
                    },
                    modifier = Modifier.testTag("toggleOnlinePronunciation")
                )
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("优先使用内置美音",Modifier.weight(1f))
                Switch(offline,{ offline=it; prefs.edit().putBoolean("offline",it).apply() })
            }
            Text("开启「优先使用内置美音」将跳过联网与系统语音，纯离线统一播放内置美音（不区分英音）。", color = Muted, fontSize = 12.5.sp)
            if (speech != null) {
                val diag by speech.diagnostics.collectAsStateWithLifecycle()
                var showEnginePicker by remember { mutableStateOf(false) }
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier.fillMaxWidth().background(SoftAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val onlineDesc = if (diag.onlineEnabled) "联网真人已开（缓存 ${diag.onlineCacheCount} 词）" else "联网真人已关"
                    val offlineDesc = if (diag.offlineLoaded) "内置美音 ${diag.offlineCount} 段" else "内置美音加载中"
                    val sysDesc = when {
                        diag.ttsFailed -> "系统语音不可用"
                        !diag.ttsReady -> "系统语音待唤醒"
                        diag.usAvailable && diag.ukAvailable -> "系统英音/美音均可用"
                        diag.usAvailable -> "系统仅美音（无英音包）"
                        diag.ukAvailable -> "系统仅英音（无美音包）"
                        diag.genericEnAvailable -> "系统仅通用英语（未分英美）"
                        else -> "系统无英语包"
                    }
                    Text("$onlineDesc · $offlineDesc", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("系统 TTS：$sysDesc", fontSize = 11.5.sp, color = Muted)
                    val engineLabel = if (diag.selectedEngine.isBlank()) "跟随系统默认"
                        else diag.availableEngines.firstOrNull { it.packageName == diag.selectedEngine }?.label ?: diag.selectedEngine
                    Text("当前系统引擎：$engineLabel", fontSize = 11.sp, color = Muted)
                    if (diag.lastSource.isNotBlank()) {
                        Text("最近发音来源：${diag.lastSource}", fontSize = 11.sp, color = Muted)
                    }
                    if (diag.lastErrorCategory.isNotBlank()) {
                        Text("状态提示：${diag.lastErrorCategory}", fontSize = 11.sp, color = Color(0xFF9B372D))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = withFeedback { speech.speak("improve") },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp).testTag("voiceTestImprove")
                        ) { Text("试听 improve", fontSize = 12.sp) }
                        TextButton(
                            onClick = withFeedback { speech.recheckSystemVoice() },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp)
                        ) { Text("重新检测", fontSize = 12.sp) }
                        TextButton(
                            onClick = withFeedback {
                                if (!diag.ttsReady) speech.recheckSystemVoice()
                                showEnginePicker = true
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp).testTag("voiceSelectEngine")
                        ) { Text("切换引擎", fontSize = 12.sp) }
                        if (diag.onlineCacheCount > 0) {
                            TextButton(
                                onClick = withFeedback { speech.clearOnlineCache() },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 28.dp)
                            ) { Text("清缓存", fontSize = 12.sp) }
                        }
                    }
                }
                if (showEnginePicker) {
                    AlertDialog(
                        onDismissRequest = { showEnginePicker = false },
                        title = { Text("手动选择系统 TTS 引擎") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("切换仅影响系统朗读；系统无英语包时仍会自动回退内置离线美音。", color = Muted, fontSize = 12.sp)
                                val options = listOf("" to "跟随系统默认引擎") +
                                    diag.availableEngines.map { it.packageName to "${it.label}（${it.packageName}）" }
                                options.forEach { (pkg, title) ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable(onClick = withFeedback {
                                            speech.selectTtsEngine(pkg)
                                            showEnginePicker = false
                                        }).padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = diag.selectedEngine == pkg, onClick = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(title, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = withFeedback { showEnginePicker = false }) { Text("关闭") } }
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
            val planPrefs = remember { context.getSharedPreferences("plan", android.content.Context.MODE_PRIVATE) }
            var showCompanion by remember { mutableStateOf(planPrefs.getBoolean("anon_companion_enabled", true)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("显示爱音每日陪学总结", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("在首页底部展示今日总结与成就徽章（静态卡片，不影响倒计时与流畅度）", color = Muted, fontSize = 12.sp)
                }
                Switch(
                    checked = showCompanion,
                    onCheckedChange = { on ->
                        showCompanion = on
                        planPrefs.edit().putBoolean("anon_companion_enabled", on).apply()
                    },
                    modifier = Modifier.testTag("toggleAnonCompanion")
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
            Subheading("每日练词数")
            Spacer(Modifier.height(8.dp))
            DailyGoalStepper(goal = dailyGoal, onChange = changeDailyGoal)
            if (state != null) {
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
                Subheading("学习顺序与每日随机抽取")
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("单词、句子与阅读每日随机抽取", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "每日随机抽取并在当天固定，仅将实际背过或提交作答的内容计入已完成；当天未学习不会算作完成（可随时重开新一轮，不影响打卡记录）。",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = state.randomOrderEnabled,
                        onCheckedChange = setRandomOrderEnabled,
                        modifier = Modifier.testTag("toggleRandomOrder")
                    )
                }
                if (state.randomOrderEnabled) {
                    Spacer(Modifier.height(6.dp))
                    val poolRows = listOfNotNull(
                        state.dailyWordsSummary,
                        state.dailySentenceSummary,
                        state.dailyReadingSummary,
                        state.dailyListeningSummary,
                        state.dailyLessonSummary
                    )
                    Column(
                        Modifier.fillMaxWidth().background(SoftAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        poolRows.forEach { sum ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${sum.kind.label} · 第${sum.cycle}轮（已完成 ${sum.drawnCount}/${sum.totalCount}）",
                                    Modifier.weight(1f),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                TextButton(
                                    onClick = withFeedback { resetRandomPool(sum.kind) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 26.dp).testTag("resetPool_${sum.kind.name}")
                                ) { Text("重新开始", fontSize = 11.5.sp) }
                            }
                        }
                        OutlinedButton(
                            onClick = withFeedback(resetAllRandomPools),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("resetAllRandomPools")
                        ) { Text("全部重新开始新一轮随机", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
            Subheading("在线 AI 与学习助手")
            Spacer(Modifier.height(6.dp))
            Text(
                if (aiConfig.isOnlineReady) "已启用 · 模型 ${aiConfig.model}"
                else "当前为离线规则模拟，可自定义 Base URL、Key 与模型",
                color = Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = withFeedback {
                    close()
                    openAiSettings()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("配置 AI 接口与模型", fontWeight = FontWeight.Bold)
            }
            if (updateState != null) {
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
                Subheading("应用更新")
                Spacer(Modifier.height(4.dp))
                Text(
                    "当前版本 ${updateState.currentVersion} · 自动通过多线路加速源检查 GitHub 新版本",
                    color = Muted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("启动时自动检查更新", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("每 6 小时最多静默检查一次，离线或无新版本不打扰", color = Muted, fontSize = 12.sp)
                    }
                    Switch(
                        checked = updateState.autoCheckEnabled,
                        onCheckedChange = onToggleAutoCheckUpdate,
                        modifier = Modifier.testTag("toggleAutoUpdateCheck")
                    )
                }
                if (!updateState.statusText.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        updateState.statusText,
                        color = if (updateState.statusIsError) Color(0xFFA53142) else AccentColor,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        enabled = !updateState.checking,
                        onClick = withFeedback(onCheckUpdate),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("checkAppUpdate")
                    ) {
                        if (updateState.checking) {
                            CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (updateState.checking) "检查中…" else "检查更新", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = withFeedback { openExternalUrl(context, updateState.releasesPageUrl) },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("发布页", fontSize = 13.sp) }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
            Subheading("使用帮助")
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = withFeedback {
                    close()
                    replayTutorial()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("replayTutorial")
            ) {
                Icon(Glyphs.Guitar, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("重新观看使用教程", fontWeight = FontWeight.SemiBold)
            }
        }
    }, confirmButton = { TextButton(onClick = withFeedback(close)) { Text("完成") } })
}
