package com.anonenglish.app.model

import com.anonenglish.app.data.local.WordEntity
import kotlin.random.Random

enum class DrillMode(val label: String, val instruction: String) {
    EN_ZH("英选中", "选出对应的中文意思"),
    ZH_EN("中选英", "选出对应的英文单词"),
    SPELL("默写", "根据中文拼写英文单词"),
    DICTATION("听写", "先听发音，再拼写英文单词");
    val typing get() = this == SPELL || this == DICTATION
}

data class WordPair(val english: String, val chinese: String) {
    fun label(mode: DrillMode) = if (mode == DrillMode.EN_ZH) chinese else english
}

fun WordEntity.pair() = WordPair(english, meaning.removePrefix("$partOfSpeech "))

data class DrillQuestion(val word: WordEntity, val options: List<WordPair>) {
    val target = word.pair()
    fun accepts(answer: String) = target.english.equals(answer.trim(), ignoreCase = true)
}

private fun meaningTokens(text: String): Set<String> =
    text.split('，', '；', '、', '：', ',', ';', '/', ' ', '（', '）', '(', ')')
        .map { it.trim() }.filter { it.length >= 2 }.toSet()

fun questions(
    words: List<WordEntity>,
    alternatives: Map<String, List<WordPair>>,
    random: Random,
    pool: List<WordEntity> = emptyList()
): List<DrillQuestion> {
    val activePool = if (pool.isNotEmpty()) pool else words
    val byPos = activePool.groupBy { it.partOfSpeech }
    return words.map { word ->
        val target = word.pair()
        val distractors = alternatives[word.english] ?: buildDistractors(word, target, byPos, activePool, random)
        DrillQuestion(word, (distractors + target).shuffled(random))
    }
}

private fun buildDistractors(
    word: WordEntity,
    target: WordPair,
    byPos: Map<String, List<WordEntity>>,
    pool: List<WordEntity>,
    random: Random
): List<WordPair> {
    val targetTokens = meaningTokens(target.chinese)
    val usedEn = hashSetOf(target.english.lowercase())
    val usedZh = hashSetOf(target.chinese)
    val picked = mutableListOf<WordPair>()

    fun tryCollect(candidates: List<WordEntity>, strictTokens: Boolean) {
        if (picked.size >= 3 || candidates.isEmpty()) return
        // Sample deterministically without shuffling the entire 4,500-word pool per question
        val maxAttempts = minOf(candidates.size * 2, 160)
        var attempts = 0
        while (picked.size < 3 && attempts < maxAttempts) {
            attempts++
            val cand = candidates[random.nextInt(candidates.size)]
            val pair = cand.pair()
            val enKey = pair.english.lowercase()
            if (enKey in usedEn || pair.chinese in usedZh || pair.chinese.isBlank()) continue
            if (strictTokens && targetTokens.isNotEmpty()) {
                val candTokens = meaningTokens(pair.chinese)
                if (candTokens.any { it in targetTokens }) continue
            }
            usedEn += enKey
            usedZh += pair.chinese
            picked += pair
        }
    }

    val samePos = byPos[word.partOfSpeech].orEmpty()
    tryCollect(samePos, strictTokens = true)
    tryCollect(pool, strictTokens = true)
    tryCollect(pool, strictTokens = false)
    // Ultra-safe fallback if test passed a tiny pool (< 4 words)
    val fallback = listOf(
        WordPair("aspect", "方面，层面"),
        WordPair("feature", "特征，特点"),
        WordPair("method", "方法，办法")
    )
    for (fb in fallback) {
        if (picked.size >= 3) break
        if (fb.english !in usedEn && fb.chinese !in usedZh) {
            usedEn += fb.english
            usedZh += fb.chinese
            picked += fb
        }
    }
    return picked
}

data class DrillState(
    val mode: DrillMode,
    val group: Int,
    val questions: List<DrillQuestion>,
    val index: Int = 0,
    val draft: String = "",
    val answers: List<String> = emptyList(),
    val retry: Boolean = false
) {
    val current = questions.getOrNull(index)
    val response = answers.getOrNull(index)
    val finished = current == null
    val missed = answers.mapIndexedNotNull { i, answer ->
        questions[i].takeUnless { it.accepts(answer) }?.word
    }
    val correct = answers.size - missed.size
    val progress = if (questions.isEmpty()) 0f else answers.size.toFloat() / questions.size
}
