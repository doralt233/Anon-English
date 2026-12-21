package com.anonenglish.app.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Level(val title: String) { CET4("四级"), CET6("六级") }

const val DAILY_GOAL = 10
const val MIN_DAILY_GOAL = 5
const val MAX_DAILY_GOAL = 100
val dailyGoalPresets = listOf(5, 10, 15, 20, 30, 50)

/** A study milestone, never presented as an announced exam date. */
fun suggestedTarget(today: LocalDate): LocalDate {
    val june = LocalDate.of(today.year, 6, 1)
    val december = june.plusMonths(6)
    return when {
        today < june -> june
        today < december -> december
        else -> june.plusYears(1)
    }
}

fun daysLeft(today: LocalDate, target: LocalDate): Long =
    ChronoUnit.DAYS.between(today, target).coerceAtLeast(0)

/** The streak remains active until the end of the day after the last check-in. */
fun streak(today: Long, days: List<Long>): Int {
    val completed = days.toHashSet()
    var day = if (today in completed) today else today - 1
    var total = 0
    while (day in completed) {
        total++
        day--
    }
    return total
}

data class Sentence(val english: String, val chinese: String)

val dailySentences: List<Pair<String, Sentence>> = listOf(
    "s01" to Sentence("A little practice every day adds up.", "每天练一点，日积月累就有收获。"),
    "s02" to Sentence("Take your time and try again.", "慢慢来，再试一次。"),
    "s03" to Sentence("You can learn a lot from a mistake.", "一次失误也能教会你很多。"),
    "s04" to Sentence("Small steps can take you a long way.", "一步一步，也能走很远。"),
    "s05" to Sentence("Read one sentence out loud today.", "今天试着大声读出一个句子。"),
    "s06" to Sentence("A new word opens a new door.", "学会一个新词，就打开了一扇新门。"),
    "s07" to Sentence("Make time for what matters to you.", "为你在意的事留出时间。"),
    "s08" to Sentence("Consistency beats intensity over the long run.", "从长远来看，持之以恒胜过一时猛攻。"),
    "s09" to Sentence("Every passage you finish sharpens your reading instinct.", "你读完的每一篇文章，都在打磨语感。"),
    "s10" to Sentence("Fluency grows out of patience, not perfection.", "流利来自耐心积累，而不是苛求完美。"),
    "s11" to Sentence("Reviewing yesterday's mistakes saves tomorrow's points.", "复盘昨天的错题，就能稳住明天的分数。"),
    "s12" to Sentence("Curiosity turns heavy study into quiet enjoyment.", "保持好奇心，繁重的复习也会变得轻松。"),
    "s13" to Sentence("A clear outline makes every essay easier to write.", "清晰的提纲，会让每一篇作文更好落笔。"),
    "s14" to Sentence("Listening closely once is worth more than rushing twice.", "专注精听一遍，胜过匆忙泛听两遍。"),
    "s15" to Sentence("Progress is often quiet before it becomes obvious.", "进步在显露之前，往往都在静悄悄地发生。"),
    "s16" to Sentence("Context is the best memory hook for any new vocabulary.", "语境是记住每一个生词最好的抓手。"),
    "s17" to Sentence("Start where you are and use the minutes you have.", "从当下出发，用好手里已有的每一分钟。"),
    "s18" to Sentence("Good habits carry you forward even on tired days.", "好习惯会在疲惫的日子里推着你向前。"),
    "s19" to Sentence("Understanding the structure unlocks the whole sentence.", "看懂句子结构，整句话的意思就会豁然开朗。"),
    "s20" to Sentence("Confidence in the exam room is built weeks earlier.", "考场上的从容，是在几周前的日常里攒出来的。"),
    "s21" to Sentence("Translate meaning first, then polish the wording.", "翻译先准确传达意思，再打磨英文表达。"),
    "s22" to Sentence("One focused session is better than an hour of distraction.", "一次专注的练习，胜过心不在焉的一小时。"),
    "s23" to Sentence("Notice the signal words and the logic will follow.", "留意转折和因果信号词，文章逻辑自然清晰。"),
    "s24" to Sentence("Steady effort today becomes ease on test day.", "今天稳稳的积累，会变成考场上的游刃有余。"),
    "s25" to Sentence("Do not fear unfamiliar words; look for clues around them.", "遇到生词别慌，先在上下文里找线索。"),
    "s26" to Sentence("Speaking a phrase aloud helps your ear remember it.", "把词组念出声，耳朵也会帮你一起记住它。"),
    "s27" to Sentence("Rest well so your memory can settle overnight.", "好好休息，让记住的词汇在睡眠中沉淀下来。"),
    "s28" to Sentence("Keep the goal visible and the daily load manageable.", "目标看得见，每天的任务量才好坚持。"),
    "s29" to Sentence("Every check-in is proof that you kept your promise.", "每一次打卡，都是你兑现给自己承诺的证明。"),
    "s30" to Sentence("You are closer to your target than you were yesterday.", "今天的你，比昨天离目标又近了一步。")
)

fun sentenceOfDay(today: LocalDate): Sentence = dailySentences[today.dayOfWeek.value - 1].second
