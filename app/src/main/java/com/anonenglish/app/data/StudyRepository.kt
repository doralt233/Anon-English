package com.anonenglish.app.data

import android.content.SharedPreferences
import android.content.res.AssetManager
import com.anonenglish.app.data.local.ExamAttemptEntity
import com.anonenglish.app.data.local.StudyDao
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.data.local.WordStatus
import com.anonenglish.app.data.local.starterWords
import com.anonenglish.app.data.remote.WordApi
import com.anonenglish.app.model.*
import com.anonenglish.app.model.suggestedTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

interface StudyRepository {
    suspend fun initialize()
    suspend fun rebuildPracticeProgress() {}
    fun activeLevel(): Level
    fun select(level: Level)
    fun target(level: Level, today: LocalDate): LocalDate
    fun setTarget(level: Level, date: LocalDate)
    fun words(level: Level, day: Long): Flow<List<WordStatus>>
    suspend fun checkGoal(level: Level, day: Long, goal: Int)
    fun checkIns(): Flow<List<Long>>
    fun style(): Style
    fun style(style: Style)
    fun themeMode(): ThemeMode
    fun themeMode(mode: ThemeMode)
    fun accent(): Accent
    fun accent(accent: Accent)
    fun dailyGoal(): Int
    fun dailyGoal(goal: Int)
    fun tutorialSeen(): Boolean
    fun setTutorialSeen(seen: Boolean)
    fun aiConfig(): AiConfig
    fun aiConfig(config: AiConfig)
    suspend fun answer(turn: Turn, rating: Rating)
    suspend fun advance(turn: Turn)
    suspend fun dismissSummary(day: Long, level: Level)
    suspend fun bookmark(level: Level, word: String, sentence: LessonLine)
    suspend fun bookmarkWord(wordId: Long)
    suspend fun importNotebookWords(level: Level, entries: List<Pair<String, String>>, source: String = "批量导入"): List<Long>
    suspend fun savePhrase(level: Level, phrase: Phrase)
    suspend fun recordDrillMiss(id: Long)
    suspend fun removeMistake(id: Long)
    suspend fun skipWord(wordId: Long, level: Level, day: Long? = null)
    suspend fun skipWords(level: Level, wordIds: List<Long>, day: Long? = null)
    suspend fun unskipWord(wordId: Long)
    suspend fun unskipWords(wordIds: List<Long>)
    fun examPapers(level: Level): List<ExamPaper>
    fun examPaper(id: String): ExamPaper?
    fun examAttempts(level: Level): Flow<List<ExamAttemptEntity>>
    suspend fun saveExamAttempt(attempt: ExamAttemptEntity): Long
    suspend fun deleteExamAttempt(id: Long)
    fun randomOrderEnabled(): Boolean
    fun setRandomOrderEnabled(enabled: Boolean)
    fun dailyPinnedWordIds(level: Level, today: LocalDate, words: List<WordStatus>, goal: Int): Pair<List<Long>, DailyRandomSummary>
    fun dailySentence(today: LocalDate): Pair<Sentence, DailyRandomSummary>
    fun dailyLessonIndex(today: LocalDate): Pair<Int, DailyRandomSummary>
    fun dailyReadingPaper(level: Level, today: LocalDate): Pair<ExamPaper?, DailyRandomSummary>
    fun dailyListeningPaper(level: Level, today: LocalDate): Pair<ExamPaper?, DailyRandomSummary>
    fun completedPoolIds(kind: RandomPoolKind): Set<String>
    fun markRandomCompleted(kind: RandomPoolKind, id: String)
    fun resetRandomPool(kind: RandomPoolKind)
    fun resetAllRandomPools(level: Level)
}

class RoomStudyRepository(
    private val dao: StudyDao,
    private val preferences: SharedPreferences,
    private val api: WordApi? = null,
    private val assets: AssetManager? = null
) : StudyRepository {
    private val initMutex = Mutex()
    private val exams = ExamCatalog(assets)
    private val randomStore = DailyRandomStore(preferences)
    @Volatile private var initialized = false

    override suspend fun initialize() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            dao.seed(starterWords)
            if (assets != null) {
                if (preferences.getInt("exam_keys", 0) < 7) {
                    withContext(Dispatchers.IO) {
                        val updated = Level.entries.flatMap { dao.snapshotAttempts(it) }.mapNotNull { row ->
                            val answers = runCatching {
                                providerJson.decodeFromString<ExamAnswersSnapshot>(row.answersJson)
                            }.getOrNull() ?: return@mapNotNull null
                            if (answers.objective.isEmpty()) return@mapNotNull null
                            val paper = exams.paper(row.paperId) ?: return@mapNotNull null
                            val score = scoreExam(paper.scopedTo(paper.passageFor(row, answers)), ExamMode.fromName(row.mode), answers.objective,
                                answers.writingReport?.score, answers.translationReport?.score)
                            row.copy(correctCount = score.correctCount, estimatedScore = score.estimatedScore)
                                .takeIf { it != row }
                        }
                        if (updated.isNotEmpty()) dao.refreshResults(updated)
                        preferences.edit().putInt("exam_keys", 7).apply()
                    }
                }
                val seededVersion = preferences.getInt("vocab_catalog_ver", 0)
                if (seededVersion < VocabCatalog.CATALOG_VERSION || dao.catalogCount() == 0) {
                    val catalog = withContext(Dispatchers.IO) { VocabCatalog.loadAll(assets) }
                    dao.seedCatalog(catalog)
                    preferences.edit().putInt("vocab_catalog_ver", VocabCatalog.CATALOG_VERSION).apply()
                }
            }
            val previous = preferences.getInt("completion_guard_ver", 0)
            if (previous < 2) {
                rebuildPracticeProgress()
                if (previous < 1) {
                    randomStore.replaceCompleted(RandomPoolKind.SENTENCES, emptyList())
                    randomStore.replaceCompleted(RandomPoolKind.LESSONS, emptyList())
                    randomStore.replaceCompleted(RandomPoolKind.SHADOWING, emptyList())
                }
                preferences.edit().putInt("completion_guard_ver", 2).apply()
            }
            initialized = true
        }
    }

    override suspend fun rebuildPracticeProgress() = withContext(Dispatchers.IO) {
        for (level in Level.entries) {
            val rows = dao.snapshotAttempts(level)
            val papers = if (rows.isEmpty()) emptyList() else exams.papers(level)
            val sections = rows.mapNotNull { row ->
                val snapshot = row.snapshotOrNull() ?: return@mapNotNull null
                papers.firstOrNull { it.id == row.paperId }?.completedSections(row, snapshot, papers)
            }
            randomStore.replaceCompleted(RandomPoolKind.readingFor(level), sections.flatMap { it.passages })
            randomStore.replaceCompleted(RandomPoolKind.listeningFor(level), sections.mapNotNull { it.listening })
        }
    }

    // Reserved for an explicit future sync. Local study never waits for the network.
    suspend fun importNewWords(level: Level) {
        val incoming = api?.fetchWords(level) ?: return
        dao.seed(incoming.map {
            WordEntity(it.id, level, it.english, it.phonetic, it.meaning, it.example, it.translation)
        })
    }

    override fun activeLevel() = Level.entries.firstOrNull {
        it.name == preferences.getString("level", null)
    } ?: Level.CET4

    override fun select(level: Level) {
        preferences.edit().putString("level", level.name).apply()
    }

    override fun target(level: Level, today: LocalDate): LocalDate {
        val key = "target_" + level.name
        if (!preferences.contains(key)) setTarget(level, suggestedTarget(today))
        return LocalDate.ofEpochDay(preferences.getLong(key, today.toEpochDay()))
    }

    override fun setTarget(level: Level, date: LocalDate) {
        preferences.edit().putLong("target_" + level.name, date.toEpochDay()).apply()
    }

    override fun words(level: Level, day: Long) =
        combine(dao.observeCatalog(level), dao.observeChanges(level, day)) { words, changes ->
            val byId = changes.associateBy { it.changedId }
            words.map { word ->
                val delta = byId[word.id]
                WordStatus(word, delta?.last, delta?.missed, delta?.skippedAt)
            }
        }.flowOn(Dispatchers.Default)
    override suspend fun checkGoal(level: Level, day: Long, goal: Int) = dao.checkGoal(level, day, goal)
    override fun checkIns() = dao.observeCheckIns()
    override fun style() = if (preferences.getString("style", null) == "MINT") Style.MINT else Style.PINK
    override fun style(style: Style) { preferences.edit().putString("style", style.name).apply() }
    override fun themeMode(): ThemeMode = ThemeMode.entries.firstOrNull {
        it.name == preferences.getString("theme_mode", null)
    } ?: ThemeMode.SYSTEM
    override fun themeMode(mode: ThemeMode) { preferences.edit().putString("theme_mode", mode.name).apply() }
    override fun accent() = if (preferences.getString("accent", null) == "UK") Accent.UK else Accent.US
    override fun accent(accent: Accent) { preferences.edit().putString("accent", accent.name).apply() }
    override fun dailyGoal(): Int = preferences.getInt("daily_goal", DAILY_GOAL).coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
    override fun dailyGoal(goal: Int) {
        preferences.edit().putInt("daily_goal", goal.coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)).apply()
    }
    override fun tutorialSeen(): Boolean = preferences.getBoolean("tutorial_seen", false)
    override fun setTutorialSeen(seen: Boolean) {
        preferences.edit().putBoolean("tutorial_seen", seen).apply()
    }
    private val providerJson = Json { ignoreUnknownKeys = true }

    override fun aiConfig(): AiConfig {
        val defaults = AiConfig()
        val saveLocal = preferences.getBoolean("ai_save_provider_keys", defaults.saveProviderKeysLocally)
        val savedMap = if (saveLocal) {
            preferences.getString("ai_saved_providers_json", null)?.let { raw ->
                runCatching {
                    providerJson.decodeFromString<Map<String, SavedProviderProfile>>(raw)
                }.getOrDefault(emptyMap())
            }.orEmpty()
        } else emptyMap()
        val savedCustomProviders = preferences.getString("ai_custom_providers_json", null)?.let { raw ->
            runCatching {
                providerJson.decodeFromString<List<CustomAiProvider>>(raw)
            }.getOrDefault(emptyList())
        }.orEmpty()
        val savedCustomModels = preferences.getString("ai_custom_models_json", null)?.let { raw ->
            runCatching {
                providerJson.decodeFromString<Map<String, List<CustomAiModel>>>(raw)
            }.getOrDefault(emptyMap())
        }.orEmpty()
        val savedModelOverrides = preferences.getString("ai_model_overrides_json", null)?.let { raw ->
            runCatching {
                providerJson.decodeFromString<Map<String, ModelParamOverride>>(raw)
            }.getOrDefault(emptyMap())
        }.orEmpty()
        val defaultTemp = preferences.getString("ai_default_temperature", null)?.toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0, 2.0)
        val defaultTopP = preferences.getString("ai_default_top_p", null)?.toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.05, 1.0)
        return AiConfig(
            enabled = preferences.getBoolean("ai_enabled", defaults.enabled),
            baseUrl = preferences.getString("ai_base_url", null) ?: defaults.baseUrl,
            apiKey = preferences.getString("ai_api_key", null) ?: defaults.apiKey,
            model = preferences.getString("ai_model", null) ?: defaults.model,
            includeRubric = preferences.getBoolean("ai_include_rubric", defaults.includeRubric),
            includeReference = preferences.getBoolean("ai_include_reference", defaults.includeReference),
            includeExplainPassage = preferences.getBoolean("ai_include_explain_passage", defaults.includeExplainPassage),
            includeExplainWrongParagraph = preferences.getBoolean("ai_include_explain_wrong_paragraph", defaults.includeExplainWrongParagraph),
            includeExplainHint = preferences.getBoolean("ai_include_explain_hint", defaults.includeExplainHint),
            includeExplainUserAnswer = preferences.getBoolean("ai_include_explain_user_answer", defaults.includeExplainUserAnswer),
            customGradeInstruction = preferences.getString("ai_custom_grade_instruction", null) ?: defaults.customGradeInstruction,
            coaches = CoachFeature.entries.filter { it.name in preferences.getStringSet("coach_features",null).orEmpty() }.toSet(),
            coachNote = preferences.getString("coach_note",null).orEmpty(),
            customExplainInstruction = preferences.getString("ai_custom_explain_instruction", null) ?: defaults.customExplainInstruction,
            saveProviderKeysLocally = saveLocal,
            savedProviders = savedMap,
            reasoningMode = preferences.getString("ai_reasoning_mode", null)
                ?.let { name -> AiReasoningMode.entries.firstOrNull { it.name == name } }
                ?: defaults.reasoningMode,
            explainMaxTokens = preferences.getInt("ai_explain_max_tokens", defaults.explainMaxTokens).coerceIn(512, 16384),
            gradeMaxTokens = preferences.getInt("ai_grade_max_tokens", defaults.gradeMaxTokens).coerceIn(1024, 32768),
            autoContinueOnTruncate = preferences.getBoolean("ai_auto_continue", defaults.autoContinueOnTruncate),
            defaultTemperature = defaultTemp,
            defaultTopP = defaultTopP,
            modelOverrides = savedModelOverrides,
            openRouterModels = preferences.getString("ai_router_models", null)?.let { raw ->
                runCatching { providerJson.decodeFromString<Map<String, RouterModelInfo>>(raw) }.getOrNull()
            }.orEmpty(),
            customProviders = savedCustomProviders,
            customModels = savedCustomModels,
            hiddenModels = preferences.getStringSet("ai_hidden_models", null).orEmpty().toSet()
        ).withSeparateProPreferences(preferences.getBoolean("ai_separate_pro_ids", false))
    }
    override fun aiConfig(config: AiConfig) {
        val clean = config.sanitized()
        val editor = preferences.edit()
            .putBoolean("ai_enabled", clean.enabled)
            .putBoolean("ai_separate_pro_ids", true)
            .putString("ai_base_url", clean.baseUrl)
            .putString("ai_api_key", clean.apiKey)
            .putString("ai_model", clean.model)
            .putStringSet("ai_hidden_models", clean.hiddenModels)
            .putBoolean("ai_include_rubric", clean.includeRubric)
            .putBoolean("ai_include_reference", clean.includeReference)
            .putBoolean("ai_include_explain_passage", clean.includeExplainPassage)
            .putBoolean("ai_include_explain_wrong_paragraph", clean.includeExplainWrongParagraph)
            .putBoolean("ai_include_explain_hint", clean.includeExplainHint)
            .putBoolean("ai_include_explain_user_answer", clean.includeExplainUserAnswer)
            .putString("ai_custom_grade_instruction", clean.customGradeInstruction)
            .putStringSet("coach_features", clean.coaches.map { it.name }.toSet())
            .putString("coach_note",clean.coachNote)
            .putString("ai_custom_explain_instruction", clean.customExplainInstruction)
            .putBoolean("ai_save_provider_keys", clean.saveProviderKeysLocally)
            .putString("ai_reasoning_mode", clean.reasoningMode.name)
            .putInt("ai_explain_max_tokens", clean.explainMaxTokens)
            .putInt("ai_grade_max_tokens", clean.gradeMaxTokens)
            .putBoolean("ai_auto_continue", clean.autoContinueOnTruncate)
        if (clean.saveProviderKeysLocally && clean.savedProviders.isNotEmpty()) {
            editor.putString("ai_saved_providers_json", providerJson.encodeToString(clean.savedProviders))
        } else {
            editor.remove("ai_saved_providers_json")
        }
        if (clean.customProviders.isNotEmpty()) {
            editor.putString("ai_custom_providers_json", providerJson.encodeToString(clean.customProviders))
        } else {
            editor.remove("ai_custom_providers_json")
        }
        if (clean.defaultTemperature != null) {
            editor.putString("ai_default_temperature", clean.defaultTemperature.toString())
        } else {
            editor.remove("ai_default_temperature")
        }
        if (clean.defaultTopP != null) {
            editor.putString("ai_default_top_p", clean.defaultTopP.toString())
        } else {
            editor.remove("ai_default_top_p")
        }
        val routerModels = clean.routerModelsToSave()
        if (routerModels.isEmpty()) editor.remove("ai_router_models")
        else editor.putString("ai_router_models", providerJson.encodeToString(routerModels))
        if (clean.modelOverrides.isNotEmpty()) {
            editor.putString("ai_model_overrides_json", providerJson.encodeToString(clean.modelOverrides))
        } else {
            editor.remove("ai_model_overrides_json")
        }
        if (clean.customModels.isNotEmpty()) {
            editor.putString("ai_custom_models_json", providerJson.encodeToString(clean.customModels))
        } else {
            editor.remove("ai_custom_models_json")
        }
        editor.apply()
    }
    private fun lockedWordIdsFor(level: Level, day: Long): List<Long> {
        if (!randomStore.isEnabled()) return emptyList()
        return randomStore.peekLockedIds(RandomPoolKind.wordsFor(level), day).mapNotNull { it.toLongOrNull() }
    }

    override suspend fun answer(turn: Turn, rating: Rating) {
        dao.answer(turn, rating, dailyGoal(), lockedWordIdsFor(turn.level, turn.day))
        if (rating != Rating.UNKNOWN) {
            randomStore.markCompleted(RandomPoolKind.wordsFor(turn.level), listOf(turn.wordId.toString()))
        }
    }
    override suspend fun advance(turn: Turn) =
        dao.advance(turn, dailyGoal(), lockedWordIdsFor(turn.level, turn.day))
    override suspend fun dismissSummary(day: Long, level: Level) = dao.dismissSummary(day, level)
    override suspend fun bookmark(level: Level, word: String, sentence: LessonLine) {
        val meaning = glossary[word.lowercase()] ?: "生词本收藏词"
        dao.bookmark(level, word, meaning, sentence)
    }
    override suspend fun bookmarkWord(wordId: Long) = dao.bookmarkExisting(wordId)
    override suspend fun importNotebookWords(level: Level, entries: List<Pair<String, String>>, source: String): List<Long> =
        entries.mapNotNull { (en, meaning) ->
            val clean = en.trim()
            if (clean.isEmpty()) null else dao.importNotebookWord(level, clean, meaning, source)
        }
    override suspend fun savePhrase(level: Level, phrase: Phrase) =
        dao.bookmark(level, phrase.english, phrase.meaning, LessonLine("", ""), "写作练手")
    override suspend fun recordDrillMiss(id: Long) = dao.recordDrillMiss(id)
    override suspend fun removeMistake(id: Long) = dao.removeMistake(id)
    override suspend fun skipWord(wordId: Long, level: Level, day: Long?) =
        dao.skipWord(wordId, level, day, dailyGoal(), day?.let { lockedWordIdsFor(level, it) }.orEmpty())
    override suspend fun skipWords(level: Level, wordIds: List<Long>, day: Long?) =
        dao.skipWords(level, wordIds, day, dailyGoal(), day?.let { lockedWordIdsFor(level, it) }.orEmpty())
    override suspend fun unskipWord(wordId: Long) = dao.unskipWord(wordId)
    override suspend fun unskipWords(wordIds: List<Long>) = dao.unskipWords(wordIds)
    override fun examPapers(level: Level): List<ExamPaper> = exams.papers(level)
    override fun examPaper(id: String): ExamPaper? = exams.paper(id)
    override fun examAttempts(level: Level): Flow<List<ExamAttemptEntity>> = dao.observeAttempts(level)
    override suspend fun saveExamAttempt(attempt: ExamAttemptEntity): Long {
        val snapshot = attempt.snapshotOrNull() ?: return -1L
        if (snapshot.objective.values.none { it.isNotBlank() } &&
            snapshot.writingDraft.isBlank() && snapshot.translationDraft.isBlank()) return -1L
        val parts = exams.paper(attempt.paperId)?.completedSections(attempt, snapshot, exams.papers(attempt.level))
        val rowId = dao.saveAttempt(attempt)
        if (parts != null && parts.passages.isNotEmpty()) {
            randomStore.markCompleted(RandomPoolKind.readingFor(attempt.level), parts.passages)
        }
        parts?.listening?.let { randomStore.markCompleted(RandomPoolKind.listeningFor(attempt.level), listOf(it)) }
        return rowId
    }
    override suspend fun deleteExamAttempt(id: Long) {
        dao.deleteAttempt(id)
        rebuildPracticeProgress()
    }

    override fun randomOrderEnabled(): Boolean = randomStore.isEnabled()

    override fun setRandomOrderEnabled(enabled: Boolean) {
        randomStore.setEnabled(enabled)
    }

    override fun dailyPinnedWordIds(
        level: Level,
        today: LocalDate,
        words: List<WordStatus>,
        goal: Int
    ): Pair<List<Long>, DailyRandomSummary> {
        val day = today.toEpochDay()
        val kind = RandomPoolKind.wordsFor(level)
        val actuallyLearnedIds = words.filter {
            it.word.active && !it.skipped && it.last != null && it.last.rating != Rating.UNKNOWN
        }.map { it.word.id.toString() }.toSet()
        // Never treat unstudied words as completed in the random pool.
        randomStore.pruneUncompleted(kind, actuallyLearnedIds)
        val poolIds = words.filter {
            it.word.active && !it.skipped && (it.last == null || it.last.day == day)
        }.map { it.word.id.toString() }
        if (!randomStore.isEnabled()) {
            return emptyList<Long>() to randomStore.summary(kind, poolIds.size)
        }
        val (st, summary) = randomStore.drawForDay(kind, poolIds, goal.coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL), day)
        val totalActive = words.count { it.word.active && !it.skipped }.coerceAtLeast(poolIds.size)
        return st.lockedIds.mapNotNull { it.toLongOrNull() } to summary.copy(totalCount = totalActive)
    }

    override fun dailySentence(today: LocalDate): Pair<Sentence, DailyRandomSummary> {
        val day = today.toEpochDay()
        val ids = dailySentences.map { it.first }
        if (!randomStore.isEnabled()) {
            return sentenceOfDay(today) to randomStore.summary(RandomPoolKind.SENTENCES, ids.size)
        }
        val (st, summary) = randomStore.drawForDay(RandomPoolKind.SENTENCES, ids, 1, day)
        val pickedId = st.lockedIds.firstOrNull()
        val sentence = dailySentences.firstOrNull { it.first == pickedId }?.second ?: sentenceOfDay(today)
        return sentence to summary
    }

    override fun dailyLessonIndex(today: LocalDate): Pair<Int, DailyRandomSummary> {
        val day = today.toEpochDay()
        val ids = lessons.indices.map { "lesson_$it" }
        if (!randomStore.isEnabled() || ids.isEmpty()) {
            return 0 to randomStore.summary(RandomPoolKind.LESSONS, ids.size)
        }
        val (st, summary) = randomStore.drawForDay(RandomPoolKind.LESSONS, ids, 1, day)
        val pickedIdx = st.lockedIds.firstOrNull()?.removePrefix("lesson_")?.toIntOrNull()
            ?.coerceIn(0, (lessons.size - 1).coerceAtLeast(0)) ?: 0
        return pickedIdx to summary
    }

    override fun dailyReadingPaper(level: Level, today: LocalDate): Pair<ExamPaper?, DailyRandomSummary> {
        val day = today.toEpochDay()
        val kind = RandomPoolKind.readingFor(level)
        val papers = exams.papers(level)
        val ids = papers.flatMap { p -> p.careful.indices.map(p::readingKey) }
        if (papers.isEmpty()) {
            return null to DailyRandomSummary(kind, 0, 0, 1, 0)
        }
        if (!randomStore.isEnabled()) {
            return papers.first() to randomStore.summary(kind, ids.size)
        }
        val (st, summary) = randomStore.drawForDay(kind, ids, 1, day)
        val pickedId = st.lockedIds.firstOrNull()
        val paper = papers.firstOrNull { it.id == pickedId?.substringBefore('#') } ?: papers.first()
        return paper to summary.copy(lockedId = pickedId)
    }

    override fun dailyListeningPaper(level: Level, today: LocalDate): Pair<ExamPaper?, DailyRandomSummary> {
        val day = today.toEpochDay()
        val kind = RandomPoolKind.listeningFor(level)
        val papers = exams.papers(level).distinctBy { it.listening.audioUrl.ifBlank { it.id } }
        val ids = papers.map { it.id }
        if (papers.isEmpty()) {
            return null to DailyRandomSummary(kind, 0, 0, 1, 0)
        }
        if (!randomStore.isEnabled()) {
            return papers.first() to randomStore.summary(kind, ids.size)
        }
        val (st, summary) = randomStore.drawForDay(kind, ids, 1, day)
        val pickedId = st.lockedIds.firstOrNull()
        val paper = papers.firstOrNull { it.id == pickedId } ?: papers.first()
        return paper to summary
    }

    override fun completedPoolIds(kind: RandomPoolKind): Set<String> =
        randomStore.readState(kind).drawnIds.toSet()

    override fun markRandomCompleted(kind: RandomPoolKind, id: String) {
        if (id.isNotBlank()) randomStore.markCompleted(kind, listOf(id))
    }

    override fun resetRandomPool(kind: RandomPoolKind) {
        randomStore.reset(kind)
    }

    override fun resetAllRandomPools(level: Level) {
        randomStore.resetAll(
            listOf(
                RandomPoolKind.wordsFor(level),
                RandomPoolKind.SENTENCES,
                RandomPoolKind.LESSONS,
                RandomPoolKind.readingFor(level),
                RandomPoolKind.listeningFor(level),
                RandomPoolKind.SHADOWING
            )
        )
    }
}
