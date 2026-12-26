package com.anonenglish.app.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdaptivePlanScreen(
    state: StudyState,
    initialSuggestedGoal: Int? = null,
    applyDailyGoal: (Int) -> Unit,
    openPlacement: () -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    val library = LocalLibrary.current
    val prefs = remember { context.getSharedPreferences("plan", Context.MODE_PRIVATE) }
    var dailyMinutes by remember { mutableIntStateOf(prefs.getInt("adaptive_daily_minutes", 20).coerceIn(10, 60)) }
    var applied by remember { mutableStateOf(false) }

    val days by remember(state.level) { library.days(state.level) }.collectAsStateWithLifecycle(emptyList())
    val reasons by remember(state.level) { library.mistakeReasons(state.level) }.collectAsStateWithLifecycle(emptyList())

    val recentMasteryRate = remember(days, state.today) {
        val cutoff = state.today.minusDays(14).toEpochDay()
        val recent = days.filter { it.day >= cutoff && it.total > 0 }
        val total = recent.sumOf { it.total }
        if (total == 0) null else recent.sumOf { it.known }.toFloat() / total.toFloat()
    }
    val activeMistakeCount = remember(reasons, state.today) {
        summarizeRecentMistakeReasons(reasons, System.currentTimeMillis(), windowDays = 7).sumOf { it.count }
    }
    val dueTodayCount = remember(state.words, state.today) {
        val day = state.today.toEpochDay()
        val tomorrow = state.today.plusDays(1).startMillis()
        state.words.count {
            it.word.active && !it.skipped && it.last != null && it.last.day != day && it.last.nextReviewTime < tomorrow
        }
    }

    val recommendation = remember(
        state.today,
        state.target,
        dailyMinutes,
        state.activeWordCount,
        state.learnedWordCount,
        state.skippedWordCount,
        dueTodayCount,
        state.dailyGoal,
        recentMasteryRate,
        activeMistakeCount
    ) {
        computeAdaptivePlan(
            AdaptivePlanInput(
                today = state.today,
                targetDate = state.target,
                dailyMinutes = dailyMinutes,
                activeWordCount = state.activeWordCount,
                learnedWordCount = state.learnedWordCount,
                skippedWordCount = state.skippedWordCount,
                dueTodayCount = dueTodayCount,
                currentDailyGoal = state.dailyGoal,
                recentMasteryRate = recentMasteryRate,
                recentMistakeCount = activeMistakeCount
            )
        )
    }

    StudyPage("自适应备考计划", back) {
        Panel {
            Subheading("选择每日可用时间")
            Spacer(Modifier.height(4.dp))
            Text(
                "结合你的目标日、剩余词数、今日到期复习和近 14 天掌握率动态生成建议，先预览再决定是否应用，绝不静默修改目标。",
                color = Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                adaptiveMinuteOptions.forEach { mins ->
                    val selected = dailyMinutes == mins
                    FilterChip(
                        selected = selected,
                        onClick = withFeedback {
                            dailyMinutes = mins
                            applied = false
                            prefs.edit().putInt("adaptive_daily_minutes", mins).apply()
                        },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentColor,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = Track,
                            labelColor = Muted
                        ),
                        modifier = Modifier.testTag("adaptiveMinutes_$mins"),
                        label = { Text("${mins} 分钟/天", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                    )
                }
            }
        }

        Panel {
            Subheading("计划预览 · ${state.level.title}")
            Spacer(Modifier.height(8.dp))
            Text(recommendation.summaryTitle, color = AccentColor, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardSubtle,
                    border = BorderStroke(1.dp, Line),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("当前每日目标", color = Muted, fontSize = 12.sp)
                        Text("${state.dailyGoal} 词/天", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SoftAccent.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, AccentColor.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("建议每日目标", color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${recommendation.recommendedGoal} 词/天",
                            color = AccentColor,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val formatter = remember { DateTimeFormatter.ofPattern("yyyy年M月d日") }
            Text(
                "目标日：${state.target.format(formatter)} · 预计每日投入约 ${recommendation.estimatedMinutes} 分钟（复习 ${recommendation.reviewShareMinutes} 分 + 新词 ${recommendation.newWordsShareMinutes} 分）",
                color = Muted,
                fontSize = 12.5.sp,
                lineHeight = 19.sp
            )
            if (initialSuggestedGoal != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "注：你刚完成的摸底自测参考建议为每日 $initialSuggestedGoal 词，可结合自身日程一起权衡。",
                    color = AccentColor,
                    fontSize = 12.sp
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
            Text("计算依据", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))
            recommendation.reasons.forEach { reason ->
                Text("• $reason", color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
            }
            Spacer(Modifier.height(14.dp))
            if (applied) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SuccessBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "已应用新的每日目标：${recommendation.recommendedGoal} 词/天（若今日已学部分单词，本轮待重练不受影响）。",
                        color = SuccessInk,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = withFeedback(back),
                    modifier = Modifier.weight(1f)
                ) { Text("保持原计划") }
                Button(
                    enabled = recommendation.recommendedGoal != state.dailyGoal || !applied,
                    onClick = withFeedback {
                        applyDailyGoal(recommendation.recommendedGoal)
                        applied = true
                    },
                    modifier = Modifier.weight(1f).testTag("applyAdaptivePlan")
                ) {
                    Text(if (applied) "已应用" else "应用每日 ${recommendation.recommendedGoal} 词")
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = withFeedback(openPlacement), modifier = Modifier.align(Alignment.End)) {
                Text("还没摸底？去做阅读/听力摸底测 →", fontSize = 12.sp)
            }
        }
    }
}
