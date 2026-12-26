package com.anonenglish.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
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
    skipWord: (Long) -> Unit = {},
    prefetchPronunciation: (List<String>) -> Unit = {}
) {
    val round = state.round
    val card = round.current
    val turn = round.token
    val progress by animateFloatAsState(round.fraction, label = "finishedWords")
    var confirmSkipWord by remember { mutableStateOf<WordEntity?>(null) }
    LaunchedEffect(card?.word?.id, accent, round.upcomingWords.map { it.id }) {
        val toPrefetch = buildList {
            card?.word?.english?.let { add(it) }
            round.upcomingWords.forEach { add(it.english) }
        }
        if (toPrefetch.isNotEmpty()) prefetchPronunciation(toPrefetch)
    }
    val config = LocalConfiguration.current
    val short = config.screenHeightDp < 670 || LocalDensity.current.fontScale > 1.15f
    val landscape = config.screenHeightDp < 460
    Column(
        Modifier.fillMaxHeight().widthIn(max = if (landscape) 760.dp else 600.dp).fillMaxWidth()
            .padding(horizontal = if (short) 12.dp else 18.dp, vertical = if (short) 4.dp else 10.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 344.dp || LocalDensity.current.fontScale > 1.08f
            val largeText = maxWidth < 318.dp || LocalDensity.current.fontScale > 1.18f
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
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
                if (largeText) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        AccentPicker(accent, changeAccent)
                        TextButton(onClick = withFeedback(openVocab)) {
                            Text("词库 ${state.activeWordCount}", fontSize = 12.sp)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = if (short) 2.dp else 6.dp),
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
                        }, modifier = Modifier.weight(1f, fill = false), color = Muted, fontSize = 14.sp)
                        if (!largeText) Text(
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
            }
        }
        Progress(progress)
        Row(
            Modifier.fillMaxWidth().padding(top = if (short) 2.dp else 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("阶梯训练", "真题词频", "随身听", "熟词僻义").forEach { title ->
                    Surface(
                        onClick = withFeedback { tools(title) },
                        shape = CircleShape,
                        color = CardSurface,
                        border = BorderStroke(1.dp, Line),
                        modifier = Modifier.heightIn(min = 42.dp)
                    ) {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            Box {
                var more by remember { mutableStateOf(false) }
                Surface(
                    onClick = withFeedback { more = true },
                    shape = CircleShape,
                    color = SoftAccent,
                    border = BorderStroke(1.dp, AccentColor.copy(alpha = 0.22f)),
                    modifier = Modifier.heightIn(min = 42.dp)
                ) {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text("更多", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = AccentColor)
                    }
                }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    listOf("易混词", "固定搭配", "单词地图", "词根词缀", "摸底自测", "跟读自评").forEach { title ->
                        DropdownMenuItem(text = { Text(title) }, onClick = withFeedback { more = false; tools(title) })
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
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = if (short) 6.dp else 16.dp),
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
    val compact = LocalConfiguration.current.screenHeightDp < 680 || LocalDensity.current.fontScale > 1.15f
    val breathingRoom = if (compact || round.explanation) 0.dp else 22.dp
    Panel {
        Spacer(Modifier.height(if (compact) 0.dp else 16.dp + breathingRoom))
        val headSize = when {
            word.english.length > 14 -> 23.sp
            word.english.length > 10 || compact -> 30.sp
            else -> 39.sp
        }
        Text(word.english, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = "朗读当前单词", onClick = withFeedback { speak(word.english) }),
            textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            fontSize = headSize, lineHeight = headSize * 1.22f, letterSpacing = (-0.5).sp)
        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Text(phonetic, Modifier.weight(1f, fill = false), fontSize = 16.sp, color = Muted)
            Spacer(Modifier.width(8.dp))
            SpeakButton("朗读单词") { speak(word.english) }
        }
        if (word.example.isNotBlank()) {
            Spacer(Modifier.height(if (compact) 4.dp else 14.dp))
            Row(Modifier.fillMaxWidth().background(CardSubtle, RoundedCornerShape(16.dp))
                .padding(start = 14.dp, end = 4.dp, top = if (compact) 8.dp else 14.dp, bottom = if (compact) 8.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(example, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 26.sp)
                SpeakButton("朗读例句") { speak(word.example) }
            }
        }
        Spacer(Modifier.height(if (round.explanation) 0.dp else breathingRoom))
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
                Text(word.definition, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Rating.entries.forEach { rating ->
            val (bg, fg) = when (rating) {
                Rating.UNKNOWN -> DangerBg to DangerInk
                Rating.FUZZY -> WarningBg to WarningInk
                Rating.KNOWN -> AccentColor to MaterialTheme.colorScheme.onPrimary
            }
            val interaction = remember { MutableInteractionSource() }
            Button(
                onClick = withFeedback { rate(rating) },
                enabled = enabled,
                interactionSource = interaction,
                modifier = Modifier.weight(1f).heightIn(min = 58.dp).pressScale(interaction, 0.96f),
                shape = RoundedCornerShape(AppTokens.ButtonRadius),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                border = if (rating != Rating.KNOWN) BorderStroke(1.dp, fg.copy(alpha = 0.22f)) else null,
                contentPadding = PaddingValues(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg)
            ) {
                Text(rating.label, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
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
    Row(
        Modifier
            .selectableGroup()
            .clip(CircleShape)
            .background(Track)
            .border(1.dp, Line.copy(alpha = 0.7f), CircleShape)
            .padding(3.dp)
    ) {
        Accent.entries.forEach { item ->
            val selected = item == accent
            val pillBg by animateColorAsState(
                targetValue = if (selected) AccentColor else Color.Transparent,
                animationSpec = tween(180),
                label = "accentBg"
            )
            val pillFg by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else Muted,
                animationSpec = tween(180),
                label = "accentFg"
            )
            Box(Modifier.clip(CircleShape).background(pillBg)
                .selectable(selected, role = Role.RadioButton, onClick = withFeedback { select(item) })
                .sizeIn(minWidth = 54.dp, minHeight = 38.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center) {
                Text(item.label, color = pillFg,
                    fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
