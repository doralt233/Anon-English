package com.anonenglish.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import kotlin.math.roundToInt

data class CompanionSummary(
    val headline: String,
    val body: String,
    val badgeTitle: String,
    val badgeNote: String
)

private val anonCheers = listOf(
    "先把今天这一小节弹顺手，剩下的慢慢来也没关系！",
    "每天记稳几个词，考前翻开生词本会感谢现在的自己。",
    "不用和别人比进度，按自己的节拍走完今天这组就超棒。",
    "遇到记不住的词就丢进生词本，多见两面自然就熟啦！"
)

fun buildCompanionSummary(
    state: StudyState,
    cheerIndex: Int = 0
): CompanionSummary {
    val pct = (state.round.fraction * 100f).roundToInt().coerceIn(0, 100)
    val headline = when {
        state.checkedIn && state.round.mastered >= state.round.target && state.round.target > 0 ->
            "今日满格打卡 · ${state.level.title}掌握 ${state.round.mastered} 词"
        state.checkedIn ->
            "今日已打卡 · 连续坚持 ${state.streakDays} 天"
        state.count > 0 ->
            "今日推进中 · 已完成 ${state.count}/${state.round.target} 词（$pct%）"
        else ->
            "新的一天 · 准备好和爱音一起合奏了吗"
    }
    val body = buildString {
        append(anonCheers[cheerIndex.mod(anonCheers.size)])
        if (state.mistakes.isNotEmpty()) {
            append("\n当前${state.level.title}生词本有 ${state.mistakes.size} 词可抽空回看。")
        }
        if (state.examAttempts.isNotEmpty()) {
            append(" 已累计完成 ${state.examAttempts.size} 次真题练习。")
        }
    }
    val (badgeTitle, badgeNote) = when {
        state.streakDays >= 14 -> "双周主音吉他手" to "连续打卡已满 14 天，节奏稳得很！"
        state.streakDays >= 7 -> "七日合奏达人" to "连续 7 天完成打卡，习惯已经成型。"
        state.learnedWordCount >= 100 -> "百词积木收藏家" to "累计学习达到 ${state.learnedWordCount} 词。"
        state.examAttempts.isNotEmpty() -> "考场实战新星" to "已经迈出真题模拟第一步。"
        else -> "初登排练室" to "背下第一组词即可解锁今日打卡成就。"
    }
    return CompanionSummary(headline, body, badgeTitle, badgeNote)
}

/**
 * Lightweight, zero-continuous-animation companion summary & achievement card.
 * Controlled by Settings toggle ("显示爱音每日陪学总结") and placed below existing cards.
 */
@Composable
fun AnonCompanionCard(
    state: StudyState,
    openAdaptivePlan: () -> Unit,
    openPlacement: () -> Unit
) {
    var cheerIndex by remember { mutableIntStateOf((state.today.dayOfYear).coerceAtLeast(0)) }
    val summary = remember(state.today, state.count, state.round.target, state.round.mastered, state.checkedIn, state.streakDays, state.mistakes.size, state.examAttempts.size, state.learnedWordCount, cheerIndex) {
        buildCompanionSummary(state, cheerIndex)
    }

    Box(Modifier.testTag("anonCompanionCard")) {
    Panel {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Glyphs.Pick, null, Modifier.size(18.dp), tint = AccentColor)
                Subheading("爱音陪学总结")
            }
            Text(
                summary.badgeTitle,
                Modifier.background(SoftAccent, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
                color = AccentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(summary.headline, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(summary.body, color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SoftAccent.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, Line),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("主题成就 · ${summary.badgeTitle}", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = AccentColor)
                    Text(summary.badgeNote, color = Muted, fontSize = 11.5.sp)
                }
                TextButton(
                    onClick = withFeedback { cheerIndex++ },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 28.dp)
                ) { Text("换一句", fontSize = 12.sp) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = withFeedback(openAdaptivePlan), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Text("调整自适应计划", fontSize = 12.5.sp)
            }
            TextButton(onClick = withFeedback(openPlacement), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Text("阅读/听力摸底", fontSize = 12.5.sp)
            }
        }
    }
    }
}
