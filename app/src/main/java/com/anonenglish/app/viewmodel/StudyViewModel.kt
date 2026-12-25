package com.anonenglish.app.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anonenglish.app.data.StudyRepository
import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.model.*
import com.anonenglish.app.data.local.WordStatus
import com.anonenglish.app.model.Level
import com.anonenglish.app.model.streak
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class StudyState(
    val level: Level,
    val today: LocalDate,
    val target: LocalDate,
    val dailyGoal: Int = DAILY_GOAL,
    val words: List<WordStatus> = emptyList(),
    val checkIns: List<Long> = emptyList(),
    val examAttempts: List<ExamAttemptEntity> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val pinnedNewWordIds: List<Long> = emptyList(),
    val randomOrderEnabled: Boolean = true,
    val dailySentence: Sentence = sentenceOfDay(today),
    val dailySentenceSummary: DailyRandomSummary? = null,
    val dailyLessonIndex: Int = 0,
    val dailyLessonSummary: DailyRandomSummary? = null,
    val dailyReadingPaper: ExamPaper? = null,
    val dailyReadingSummary: DailyRandomSummary? = null,
    val dailyListeningPaper: ExamPaper? = null,
    val dailyListeningSummary: DailyRandomSummary? = null,
    val completedReadingIds: Set<String> = emptySet(),
    val completedListeningIds: Set<String> = emptySet(),
    val dailyWordsSummary: DailyRandomSummary? = null
) {
    private val day = today.toEpochDay()
    val round = Round(level, today, words, dailyGoal, pinnedNewWordIds)
    val studied = round.seen.map { it.word }
    val count = round.count
    val done = round.completed
    val mistakes = words.filter { it.missed != null }.sortedByDescending { it.missed }
    val activeWordCount = words.count { it.word.active }
    val skippedWordCount = words.count { it.word.active && it.skipped }
    val learnedWordCount = words.count { it.word.active && it.last != null }
    val masteredWordCount = words.count { it.word.active && (it.last?.proficiency ?: 0) >= 1 }
    val streakDays = streak(day, checkIns)
    val checkedIn = day in checkIns
}

private data class Plan(
    val level: Level,
    val today: LocalDate,
    val target: LocalDate,
    val dailyGoal: Int = DAILY_GOAL,
    val revision: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
class StudyViewModel(private val repository: StudyRepository) : ViewModel() {
    private fun planFor(level: Level, today: LocalDate = LocalDate.now()) =
        Plan(level, today, repository.target(level, today), repository.dailyGoal())

    private val plan = MutableStateFlow(planFor(repository.activeLevel()))
    private val saving = MutableStateFlow(false)
    private val _style = MutableStateFlow(repository.style())
    private val _themeMode = MutableStateFlow(repository.themeMode())
    private val _accent = MutableStateFlow(repository.accent())
    private val _aiConfig = MutableStateFlow(repository.aiConfig())
    private val _showTutorial = MutableStateFlow(!repository.tutorialSeen())
    val style = _style.asStateFlow()
    val themeMode = _themeMode.asStateFlow()
    val accent = _accent.asStateFlow()
    val aiConfig = _aiConfig.asStateFlow()
    val showTutorial = _showTutorial.asStateFlow()
    val busy = saving.asStateFlow()
    private val message = MutableStateFlow<String?>(null)

    private val content = plan.flatMapLatest { current ->
        val (level, today, target, dailyGoal) = current
        val day = today.toEpochDay()
        flow {
            repository.initialize()
            repository.checkGoal(level, day, dailyGoal)
            emit(Unit)
        }.flatMapLatest {
            combine(
                repository.words(level, day),
                repository.checkIns(),
                repository.examAttempts(level)
            ) { words, days, attempts ->
                val randOn = repository.randomOrderEnabled()
                val (pinnedWords, wordSummary) = repository.dailyPinnedWordIds(level, today, words, dailyGoal)
                val (sentence, sentenceSummary) = repository.dailySentence(today)
                val (lessonIdx, lessonSummary) = repository.dailyLessonIndex(today)
                val (readingPaper, readingSummary) = repository.dailyReadingPaper(level, today)
                val (listeningPaper, listeningSummary) = repository.dailyListeningPaper(level, today)
                val doneReading = repository.completedPoolIds(RandomPoolKind.readingFor(level))
                val doneListening = repository.completedPoolIds(RandomPoolKind.listeningFor(level))
                StudyState(
                    level = level,
                    today = today,
                    target = target,
                    dailyGoal = dailyGoal,
                    words = words,
                    checkIns = days,
                    examAttempts = attempts,
                    pinnedNewWordIds = pinnedWords,
                    randomOrderEnabled = randOn,
                    dailySentence = sentence,
                    dailySentenceSummary = sentenceSummary,
                    dailyLessonIndex = lessonIdx,
                    dailyLessonSummary = lessonSummary,
                    dailyReadingPaper = readingPaper,
                    dailyReadingSummary = readingSummary,
                    dailyListeningPaper = listeningPaper,
                    dailyListeningSummary = listeningSummary,
                    completedReadingIds = doneReading,
                    completedListeningIds = doneListening,
                    dailyWordsSummary = wordSummary
                )
            }
        }.catch { error ->
            Log.e("Study", "Cannot read study data", error)
            emit(StudyState(level, today, target, dailyGoal, error = "暂时无法读取学习记录"))
        }
    }

    // Build the deck off the main thread. Keep the final UI publication in viewModelScope:
    // placing flowOn directly before stateIn can fuse the sharing coroutine onto the worker.
    val state = combine(content.flowOn(Dispatchers.Default), message) { data, notice ->
        if (notice == null || data.error != null) data
        else kotlinx.coroutines.withContext(Dispatchers.Default) { data.copy(error = notice) }
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        plan.value.run { StudyState(level, today, target, dailyGoal, loading = true) }
    )

    fun retry() {
        message.value = null
        plan.value = plan.value.copy(revision = plan.value.revision + 1)
    }

    fun refreshDate() {
        val today = LocalDate.now()
        if (today != plan.value.today) plan.value = plan.value.copy(today = today)
    }

    fun select(level: Level) {
        repository.select(level)
        plan.value = planFor(level)
    }

    fun changeTarget(date: LocalDate) {
        repository.setTarget(plan.value.level, date)
        plan.value = plan.value.copy(target = date)
    }

    fun changeStyle(style: Style) {
        repository.style(style)
        _style.value = style
    }

    fun changeThemeMode(mode: ThemeMode) {
        repository.themeMode(mode)
        _themeMode.value = mode
    }

    /** Refreshes in-memory preference flows after restoring an extended local backup. */
    fun reloadPreferencesFromRepository() {
        _style.value = repository.style()
        _themeMode.value = repository.themeMode()
        _accent.value = repository.accent()
        _aiConfig.value = repository.aiConfig()
        plan.value = planFor(plan.value.level, plan.value.today).copy(revision = plan.value.revision + 1)
    }

    fun changeAccent(accent: Accent) {
        repository.accent(accent)
        _accent.value = accent
    }

    fun changeDailyGoal(goal: Int) {
        val clean = goal.coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
        repository.dailyGoal(clean)
        plan.value = plan.value.copy(dailyGoal = clean)
    }

    fun setRandomOrderEnabled(enabled: Boolean) {
        repository.setRandomOrderEnabled(enabled)
        plan.value = plan.value.copy(revision = plan.value.revision + 1)
    }

    fun markRandomCompleted(kind: RandomPoolKind, id: String) {
        if (id.isBlank()) return
        repository.markRandomCompleted(kind, id)
        plan.value = plan.value.copy(revision = plan.value.revision + 1)
    }

    fun markSentenceStudied(sentence: Sentence) {
        val id = dailySentences.firstOrNull { it.second.english == sentence.english }?.first ?: return
        markRandomCompleted(RandomPoolKind.SENTENCES, id)
    }

    fun markLessonStudied(index: Int) {
        if (index < 0) return
        markRandomCompleted(RandomPoolKind.LESSONS, "lesson_$index")
    }

    fun markSkillReadingCompleted(paperId: String) {
        markRandomCompleted(RandomPoolKind.readingFor(plan.value.level), paperId)
    }

    fun markSkillListeningCompleted(paperId: String) {
        markRandomCompleted(RandomPoolKind.listeningFor(plan.value.level), paperId)
    }

    fun resetRandomPool(kind: RandomPoolKind) {
        repository.resetRandomPool(kind)
        plan.value = plan.value.copy(revision = plan.value.revision + 1)
    }

    fun resetAllRandomPools() {
        repository.resetAllRandomPools(plan.value.level)
        plan.value = plan.value.copy(revision = plan.value.revision + 1)
    }

    fun changeAiConfig(config: AiConfig) {
        val clean = config.sanitized()
        repository.aiConfig(clean)
        _aiConfig.value = clean
    }

    fun completeTutorial() {
        repository.setTutorialSeen(true)
        _showTutorial.value = false
    }

    fun replayTutorial() {
        _showTutorial.value = true
    }

    private fun valid(turn: Turn): Boolean {
        refreshDate()
        return turn.day == plan.value.today.toEpochDay() && turn.level == plan.value.level &&
            turn == state.value.round.token
    }

    fun answer(turn: Turn, rating: Rating) {
        if (valid(turn)) save { repository.answer(turn, rating) }
    }

    fun advance(turn: Turn) {
        if (valid(turn)) save { repository.advance(turn) }
    }

    fun dismissSummary(turn: Turn) {
        if (valid(turn)) save { repository.dismissSummary(turn.day, turn.level) }
    }

    fun bookmark(word: String, sentence: LessonLine) {
        val level = plan.value.level
        save { repository.bookmark(level, word, sentence) }
    }

    fun bookmarkWord(wordId: Long) = save { repository.bookmarkWord(wordId) }

    fun importNotebookWords(
        entries: List<Pair<String, String>>,
        source: String = "批量导入",
        onImported: (List<Long>) -> Unit = {}
    ) {
        if (entries.isEmpty()) return
        val level = plan.value.level
        save {
            val ids = repository.importNotebookWords(level, entries, source)
            onImported(ids)
        }
    }

    fun savePhrase(phrase: Phrase) {
        val level = plan.value.level
        save { repository.savePhrase(level, phrase) }
    }

    fun examPapers(level: Level): List<ExamPaper> = repository.examPapers(level)

    fun examPaper(id: String): ExamPaper? = repository.examPaper(id)

    fun saveExamAttempt(attempt: ExamAttemptEntity) {
        // Saving a phrase at the same time must not discard a submitted exam.
        viewModelScope.launch {
            try {
                val id = repository.saveExamAttempt(attempt)
                if (id > 0L) {
                    plan.value = plan.value.copy(revision = plan.value.revision + 1)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("Study", "Cannot store exam", error)
                message.value = "成绩保存失败，请检查可用空间并重新读取"
            }
        }
    }

    fun deleteExamAttempt(id: Long) = save { repository.deleteExamAttempt(id) }

    fun drillMiss(id: Long) = save { repository.recordDrillMiss(id) }

    fun removeMistake(id: Long) = save { repository.removeMistake(id) }

    fun skipWord(wordId: Long) {
        val current = plan.value
        save { repository.skipWord(wordId, current.level, current.today.toEpochDay()) }
    }

    fun skipWords(wordIds: List<Long>) {
        if (wordIds.isEmpty()) return
        val current = plan.value
        save { repository.skipWords(current.level, wordIds, current.today.toEpochDay()) }
    }

    fun unskipWord(wordId: Long) = save { repository.unskipWord(wordId) }

    fun unskipWords(wordIds: List<Long>) {
        if (wordIds.isEmpty()) return
        save { repository.unskipWords(wordIds) }
    }

    private fun save(block: suspend () -> Unit) {
        if (!saving.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("Study", "Cannot update study data", error)
                message.value = "本次操作未保存，请重新读取后再试"
            } finally {
                saving.value = false
            }
        }
    }
}
