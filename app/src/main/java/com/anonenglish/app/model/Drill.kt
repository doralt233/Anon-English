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

fun WordEntity.pair() = WordPair(english.trim(), cleanGloss(meaning.removePrefix("$partOfSpeech "), english))

data class DrillQuestion(val word: WordEntity, val options: List<WordPair>) {
    val target = word.pair()
    fun accepts(answer: String) = target.english.equals(answer.trim(), ignoreCase = true)
}

fun questions(
    words: List<WordEntity>,
    alternatives: Map<String, List<WordPair>>,
    random: Random,
    pool: List<WordEntity> = emptyList(),
    mode: DrillMode = DrillMode.ZH_EN
): List<DrillQuestion> = DrillOptionBank(pool.ifEmpty { words }, alternatives).make(words, mode, random)

data class DrillState(
    val mode: DrillMode,
    val group: Int,
    val questions: List<DrillQuestion>,
    val index: Int = 0,
    val draft: String = "",
    val answers: List<String> = emptyList(),
    val retry: Boolean = false,
    val preparing: Boolean = false,
    val randomBatch: Boolean = false
) {
    val current = questions.getOrNull(index)
    val response = answers.getOrNull(index)
    val finished = current == null && !preparing
    val missed = answers.mapIndexedNotNull { i, answer ->
        questions[i].takeUnless { it.accepts(answer) }?.word
    }
    val correct = answers.size - missed.size
    val progress = if (questions.isEmpty()) 0f else answers.size.toFloat() / questions.size
}
