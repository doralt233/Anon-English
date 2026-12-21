package com.anonenglish.app.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

data class AdaptivePlanInput(
    val today: LocalDate,
    val targetDate: LocalDate,
    val dailyMinutes: Int,
    val activeWordCount: Int,
    val learnedWordCount: Int,
    val skippedWordCount: Int,
    val dueTodayCount: Int,
    val currentDailyGoal: Int,
    val recentMasteryRate: Float?, // 0f..1f from trailing 14 days, null if no data
    val recentMistakeCount: Int
)

data class AdaptivePlanRecommendation(
    val recommendedGoal: Int,
    val remainingWords: Int,
    val daysUntilTarget: Long,
    val targetPassed: Boolean,
    val deckCompleted: Boolean,
    val estimatedMinutes: Int,
    val reviewShareMinutes: Int,
    val newWordsShareMinutes: Int,
    val summaryTitle: String,
    val reasons: List<String>
)

val adaptiveMinuteOptions = listOf(10, 20, 30, 45, 60)

/**
 * Pure recommendation engine for adaptive daily vocabulary planning.
 * Always produces a preview first; callers must require explicit user confirmation before applying.
 */
fun computeAdaptivePlan(input: AdaptivePlanInput): AdaptivePlanRecommendation {
    val minutes = input.dailyMinutes.coerceIn(10, 90)
    val daysRaw = ChronoUnit.DAYS.between(input.today, input.targetDate)
    val targetPassed = daysRaw <= 0
    val remainingWords = (input.activeWordCount - input.learnedWordCount - input.skippedWordCount).coerceAtLeast(0)
    val deckCompleted = input.activeWordCount > 0 && remainingWords == 0

    // Reserve roughly 0.4 min per due review word (capped at 60% of session), rest for new/daily cards (~1.1 min/word).
    val reviewMinutes = (input.dueTodayCount * 0.4f).roundToInt().coerceIn(0, (minutes * 0.6f).roundToInt())
    val newMinutes = (minutes - reviewMinutes).coerceAtLeast(4)
    val timeBudgetGoal = (newMinutes / 0.9f).roundToInt().coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)

    val reasons = mutableListOf<String>()
    var recommended: Int
    val title: String

    when {
        deckCompleted -> {
            // Entire active deck learned/skipped: shift to consolidation rhythm without forcing new words.
            recommended = maxOf(MIN_DAILY_GOAL, minOf(20, maxOf(input.dueTodayCount, 10)))
                .coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
            title = "词库已覆盖完毕 · 进入轻量巩固节奏"
            reasons += "当前级别剩余未学新词为 0，重点放在到期复习、真题刷题与错题复盘。"
            if (input.dueTodayCount > 0) reasons += "今天有 ${input.dueTodayCount} 个到期复习词，建议维持每日 $recommended 词巩固手感。"
        }
        targetPassed -> {
            recommended = minOf(timeBudgetGoal, 20).coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
            title = "目标日已过 · 温和恢复节奏"
            reasons += "当前设定的目标日已过去，建议先在首页倒计时卡片重设下一考期。"
            reasons += "按每日可用 $minutes 分钟，先以每天 $recommended 词平稳推进，避免压力过大。"
        }
        else -> {
            // Aim to cover remaining core words with a 15-day buffer before exam (capped by realistic daily time).
            val effectiveStudyDays = (daysRaw - 15).coerceAtLeast(14)
            val paceGoal = ((remainingWords.toFloat() / effectiveStudyDays).roundToInt())
                .coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
            // Blend pace needed and user's daily time budget so plan stays realistic.
            var blended = minOf(timeBudgetGoal, maxOf(paceGoal, (timeBudgetGoal * 0.75f).roundToInt()))

            // Adjust by recent mastery rate & mistake pressure when real history exists.
            val mastery = input.recentMasteryRate
            if (mastery != null && mastery < 0.65f) {
                blended = (blended * 0.8f).roundToInt()
                reasons += "近 14 天掌握率约 ${(mastery * 100).roundToInt()}%，适当下调新词增速，先稳住复习留存。"
            } else if (mastery != null && mastery >= 0.88f && input.dueTodayCount <= 10) {
                blended = (blended * 1.15f).roundToInt()
                reasons += "近 14 天掌握率约 ${(mastery * 100).roundToInt()}% 且到期堆积很少，可稳步提速。"
            }
            if (input.recentMistakeCount >= 12) {
                blended = minOf(blended, maxOf(MIN_DAILY_GOAL, blended - 5))
                reasons += "近 7 天未解决错因偏多（${input.recentMistakeCount} 条），建议留出时间做错题针对练。"
            }
            if (input.dueTodayCount >= 25) {
                blended = minOf(blended, maxOf(MIN_DAILY_GOAL, blended - 5))
                reasons += "今天到期复习较多（${input.dueTodayCount} 词），优先消化旧词防止滚雪球。"
            }

            recommended = ((blended + 2) / 5 * 5).coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
            title = when {
                recommended > input.currentDailyGoal -> "建议小幅提速：每日 $recommended 词"
                recommended < input.currentDailyGoal -> "建议适度减负：每日 $recommended 词"
                else -> "当前每日 $recommended 词节奏刚好"
            }
            reasons.add(0, "距离目标日还有 $daysRaw 天，剩余未学约 $remainingWords 词，每日可用 $minutes 分钟。")
        }
    }

    val estTotal = (reviewMinutes + (recommended * 0.85f).roundToInt()).coerceAtLeast(5)
    return AdaptivePlanRecommendation(
        recommendedGoal = recommended,
        remainingWords = remainingWords,
        daysUntilTarget = daysRaw.coerceAtLeast(0),
        targetPassed = targetPassed,
        deckCompleted = deckCompleted,
        estimatedMinutes = estTotal,
        reviewShareMinutes = reviewMinutes,
        newWordsShareMinutes = (estTotal - reviewMinutes).coerceAtLeast(3),
        summaryTitle = title,
        reasons = reasons
    )
}
