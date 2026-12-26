package com.anonenglish.app.data.local

import androidx.room.*
import com.anonenglish.app.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
@Entity(tableName = "exam_drafts", primaryKeys = ["paperId", "mode"])
data class ExamDraft(val paperId: String, val mode: String, val tab: String, val content: String,
                     val elapsed: Int, val updated: Long)

@Serializable
@Entity(tableName = "review_marks")
data class ReviewMark(@PrimaryKey val item: String, val day: Long, val solved: Boolean, val at: Long)

data class DayStats(val day: Long, val total: Int, val known: Int)

data class BackupOptions(
    val includeSkillDrafts: Boolean = true,
    val includePreferences: Boolean = true,
    val includeAiNonSecret: Boolean = true,
    val includeServiceAddresses: Boolean = false
)

@Serializable
data class PreferencesBackup(
    val style: String? = null,
    val themeMode: String? = null,
    val accent: String? = null,
    val dailyGoal: Int? = null,
    val readingFace: Int? = null,
    val readingInk: Int? = null,
    val readingSize: Int? = null,
    val customCountdownFace: Boolean? = null,
    val anonCompanionEnabled: Boolean? = null,
    val randomOrderEnabled: Boolean? = null,
    val onlinePronunciation: Boolean? = null,
    val voiceSourceId: String? = null,
    val voiceAutoFallback: Boolean? = null,
    val customVoiceSources: List<CustomVoiceSource> = emptyList()
)

@Serializable
data class AiNonSecretBackup(
    val customProviders: List<CustomAiProvider> = emptyList(),
    val customModels: Map<String, List<CustomAiModel>> = emptyMap(),
    val hiddenModels: Set<String> = emptySet(),
    val modelOverrides: Map<String, ModelParamOverride> = emptyMap(),
    val reasoningMode: AiReasoningMode? = null,
    val explainMaxTokens: Int? = null,
    val gradeMaxTokens: Int? = null,
    val autoContinueOnTruncate: Boolean? = null,
    val defaultTemperature: Double? = null,
    val defaultTopP: Double? = null,
    val includeRubric: Boolean? = null,
    val includeReference: Boolean? = null,
    val includeExplainPassage: Boolean? = null,
    val includeExplainWrongParagraph: Boolean? = null,
    val includeExplainHint: Boolean? = null,
    val includeExplainUserAnswer: Boolean? = null,
    val customGradeInstruction: String? = null,
    val customExplainInstruction: String? = null,
    val coaches: Set<String> = emptySet(),
    val coachNote: String? = null,
    val separateProIds: Boolean = false
)

@Serializable
data class Archive(
    val format: String, val extraWords: List<WordEntity>, val progress: List<StudyProgressEntity>,
    val mistakes: List<MistakeEntity>, val checkIns: List<CheckInEntity>,
    val attempts: List<ExamAttemptEntity>, val drafts: List<ExamDraft>, val marks: List<ReviewMark>,
    val referenced: List<ExistingWordKey> = emptyList(),
    val skippedWords: List<SkippedWordEntity> = emptyList(),
    val mistakeReasons: List<MistakeReasonEntity> = emptyList(),
    val wordGroupTags: List<WordGroupTagEntity> = emptyList(),
    val skillDrafts: Map<String, String> = emptyMap(),
    val preferencesBackup: PreferencesBackup? = null,
    val aiNonSecretBackup: AiNonSecretBackup? = null,
    // Older archives do not distinguish an omitted section from an explicitly empty one.
    val skillDraftsIncluded: Boolean = false
) {
    val hasSkillDrafts get() = skillDraftsIncluded || skillDrafts.isNotEmpty()
    val hasServiceAddresses get() = preferencesBackup?.customVoiceSources?.isNotEmpty() == true ||
        aiNonSecretBackup?.customProviders?.isNotEmpty() == true

    fun validate() {
        require(format == FORMAT)
        require(extraWords.all { (it.id < 0 || it.id in 401..420) && it.english.isNotBlank() })
        require(progress.all { it.day in 0..365000L && it.turn >= 0 && it.proficiency in 0..4 })
        require(checkIns.all { it.day in 0..365000L })
        require(skippedWords.all { it.skippedAt >= 0L })
        require(mistakeReasons.all { it.recordKey.isNotBlank() && it.createdAt >= 0L })
        require(wordGroupTags.all { it.groupName.isNotBlank() && it.updatedAt >= 0L })
        require(skillDrafts.size <= 500 && skillDrafts.all { (k, v) ->
            com.anonenglish.app.data.SkillDrafts.isValidEntry(k, v)
        })
        preferencesBackup?.let { pref ->
            pref.style?.let { Style.valueOf(it) }
            pref.themeMode?.let { ThemeMode.valueOf(it) }
            pref.accent?.let { Accent.valueOf(it) }
            pref.dailyGoal?.let { require(it in MIN_DAILY_GOAL..MAX_DAILY_GOAL) }
            pref.readingSize?.let { require(it in 85..130) }
            require(pref.customVoiceSources.size <= MAX_CUSTOM_VOICE_SOURCES && pref.customVoiceSources.all { it.valid() })
            require(pref.customVoiceSources.distinctBy { it.id }.size == pref.customVoiceSources.size)
        }
        aiNonSecretBackup?.let { ai ->
            require(ai.customProviders.size <= CUSTOM_PROVIDER_LIMIT)
            require(ai.customProviders.distinctBy { it.id }.size == ai.customProviders.size)
            require(ai.customProviders.all {
                it.id.isNotBlank() && it.id.length <= 64 &&
                    it.name.isNotBlank() && it.name.length <= 64 &&
                    it.baseUrl.length <= 512
            })
            require(ai.customModels.size <= MODEL_GROUP_LIMIT)
            require(ai.customModels.values.all { it.size <= 100 })
            require(ai.modelOverrides.size <= 500)
            require(ai.hiddenModels.size <= 500)
            require((ai.customGradeInstruction?.length ?: 0) <= AI_PROMPT_LIMIT)
            require((ai.customExplainInstruction?.length ?: 0) <= AI_PROMPT_LIMIT)
            require((ai.coachNote?.length ?: 0) <= COACH_NOTE_LIMIT)
        }
        val lenientJson = Json { ignoreUnknownKeys = true }
        fun checkPaper(id: String, mode: String, payload: String) {
            require(id.matches(Regex("cet[46]-[0-9]{6}-[123]")))
            ExamMode.valueOf(mode)
            val data = lenientJson.decodeFromString<ExamAnswersSnapshot>(payload)
            require(data.objective.all { it.key in 1..55 && it.value.length == 1 && it.value[0] in when (it.key) {
                in 26..35 -> 'A'..'O'
                in 36..45 -> 'A'..'Z'
                else -> 'A'..'D'
            } })
            require(data.writingDraft.length <= MAX_DRAFT && data.translationDraft.length <= MAX_DRAFT)
        }
        attempts.forEach { checkPaper(it.paperId, it.mode, it.answersJson) }
        drafts.forEach {
            checkPaper(it.paperId, it.mode, it.content)
            require(it.elapsed in 0..ExamMode.valueOf(it.mode).durationSec)
        }
    }
    companion object { const val FORMAT = "AnonEnglish.study.1" }
}

@Dao
abstract class LibraryDao {
    @Query("SELECT * FROM exam_drafts ORDER BY updated DESC")
    abstract fun drafts(): Flow<List<ExamDraft>>
    @Query("SELECT * FROM review_marks")
    abstract fun marks(): Flow<List<ReviewMark>>
    @Query("SELECT * FROM mistake_reasons WHERE level = :level ORDER BY createdAt DESC")
    abstract fun observeMistakeReasons(level: Level): Flow<List<MistakeReasonEntity>>

    @Query("SELECT * FROM word_group_tags WHERE level = :level ORDER BY groupName, updatedAt DESC")
    abstract fun observeWordGroupTags(level: Level): Flow<List<WordGroupTagEntity>>

    @Upsert abstract suspend fun upsertWordGroupTag(tag: WordGroupTagEntity)

    @Query("DELETE FROM word_group_tags WHERE wordId = :wordId AND groupName = :groupName")
    abstract suspend fun removeWordGroupTag(wordId: Long, groupName: String)

    @Query("DELETE FROM word_group_tags WHERE level = :level AND groupName = :groupName")
    abstract suspend fun deleteGroup(level: Level, groupName: String)
    @Query("""SELECT p.day, COUNT(*) AS total, SUM(p.remembered) AS known
        FROM study_progress p JOIN words w ON p.wordId=w.id WHERE w.level=:level
        GROUP BY p.day ORDER BY p.day""")
    abstract fun days(level: Level): Flow<List<DayStats>>
    @Upsert abstract suspend fun keep(draft: ExamDraft)
    @Upsert abstract suspend fun review(mark: ReviewMark)
    @Query("DELETE FROM exam_drafts WHERE paperId=:id AND mode=:mode")
    abstract suspend fun drop(id: String, mode: String)

    @Query("SELECT * FROM mistake_reasons WHERE recordKey = :recordKey LIMIT 1")
    protected abstract suspend fun findMistakeReason(recordKey: String): MistakeReasonEntity?
    @Insert protected abstract suspend fun insertMistakeReason(entry: MistakeReasonEntity)
    @Update protected abstract suspend fun updateMistakeReason(entry: MistakeReasonEntity)
    @Query("DELETE FROM mistake_reasons WHERE recordKey = :recordKey")
    abstract suspend fun deleteMistakeReason(recordKey: String)

    @Transaction
    open suspend fun upsertMistakeReason(entry: MistakeReasonEntity) {
        val existing = findMistakeReason(entry.recordKey)
        if (existing == null) {
            insertMistakeReason(entry.copy(id = 0))
        } else {
            updateMistakeReason(
                existing.copy(
                    reason = entry.reason,
                    createdAt = entry.createdAt,
                    resolvedAt = null
                )
            )
        }
    }

    @Query("UPDATE mistake_reasons SET resolvedAt = :now WHERE level = :level AND reason = :reason AND wordId IN (:wordIds) AND resolvedAt IS NULL")
    abstract suspend fun resolveWordMistakeReasons(level: Level, reason: MistakeReason, wordIds: List<Long>, now: Long)

    @Query("UPDATE mistake_reasons SET resolvedAt = :now WHERE level = :level AND reason = :reason AND sourceType = 'EXTRA' AND resolvedAt IS NULL")
    abstract suspend fun resolveExtraMistakeReasons(level: Level, reason: MistakeReason, now: Long)

    @Query("UPDATE mistake_reasons SET resolvedAt = :now WHERE paperId = :paperId AND questionNo = :questionNo AND resolvedAt IS NULL")
    abstract suspend fun resolveExamMistakeReasons(paperId: String, questionNo: Int, now: Long)

    @Query("SELECT * FROM words WHERE id<0 OR id BETWEEN 401 AND 420")
    protected abstract suspend fun extras(): List<WordEntity>
    @Query("SELECT * FROM study_progress") protected abstract suspend fun progress(): List<StudyProgressEntity>
    @Query("SELECT * FROM mistakes") protected abstract suspend fun mistakes(): List<MistakeEntity>
    @Query("SELECT * FROM check_ins") protected abstract suspend fun checks(): List<CheckInEntity>
    @Query("SELECT * FROM exam_attempts") protected abstract suspend fun attempts(): List<ExamAttemptEntity>
    @Query("SELECT * FROM exam_drafts") protected abstract suspend fun savedDrafts(): List<ExamDraft>
    @Query("SELECT * FROM review_marks") protected abstract suspend fun savedMarks(): List<ReviewMark>
    @Query("SELECT * FROM skipped_words") protected abstract suspend fun savedSkipped(): List<SkippedWordEntity>
    @Query("SELECT * FROM mistake_reasons") protected abstract suspend fun savedReasons(): List<MistakeReasonEntity>
    @Query("SELECT * FROM word_group_tags") protected abstract suspend fun savedGroupTags(): List<WordGroupTagEntity>

    @Query("""SELECT id,level,english FROM words WHERE id IN
        (SELECT wordId FROM study_progress
         UNION SELECT wordId FROM mistakes
         UNION SELECT wordId FROM skipped_words
         UNION SELECT wordId FROM word_group_tags
         UNION SELECT wordId FROM mistake_reasons WHERE wordId IS NOT NULL) ORDER BY id""")
    protected abstract suspend fun referencedWords(): List<ExistingWordKey>

    @Transaction
    open suspend fun export() = Archive(
        Archive.FORMAT, extras(), progress(), mistakes(), checks(),
        attempts(), savedDrafts(), savedMarks(), referencedWords(),
        savedSkipped(), savedReasons(), savedGroupTags()
    )

    @Query("DELETE FROM study_progress") protected abstract suspend fun clearProgress()
    @Query("DELETE FROM mistakes") protected abstract suspend fun clearMistakes()
    @Query("DELETE FROM check_ins") protected abstract suspend fun clearChecks()
    @Query("DELETE FROM exam_attempts") protected abstract suspend fun clearAttempts()
    @Query("DELETE FROM exam_drafts") protected abstract suspend fun clearDrafts()
    @Query("DELETE FROM review_marks") protected abstract suspend fun clearMarks()
    @Query("DELETE FROM skipped_words") protected abstract suspend fun clearSkipped()
    @Query("DELETE FROM mistake_reasons") protected abstract suspend fun clearReasons()
    @Query("DELETE FROM word_group_tags") protected abstract suspend fun clearGroupTags()
    @Query("DELETE FROM words WHERE id<0") protected abstract suspend fun clearExtras()
    @Query("SELECT id,level,english FROM words") protected abstract suspend fun keys(): List<ExistingWordKey>
    @Insert protected abstract suspend fun putExtras(rows: List<WordEntity>)
    @Insert protected abstract suspend fun putProgress(rows: List<StudyProgressEntity>)
    @Insert protected abstract suspend fun putMistakes(rows: List<MistakeEntity>)
    @Insert protected abstract suspend fun putChecks(rows: List<CheckInEntity>)
    @Insert protected abstract suspend fun putAttempts(rows: List<ExamAttemptEntity>)
    @Insert protected abstract suspend fun putDrafts(rows: List<ExamDraft>)
    @Insert protected abstract suspend fun putMarks(rows: List<ReviewMark>)
    @Insert protected abstract suspend fun putSkipped(rows: List<SkippedWordEntity>)
    @Insert protected abstract suspend fun putReasons(rows: List<MistakeReasonEntity>)
    @Insert protected abstract suspend fun putGroupTags(rows: List<WordGroupTagEntity>)

    @Transaction
    open suspend fun restore(a: Archive) {
        a.validate()
        clearProgress()
        clearMistakes()
        clearChecks()
        clearAttempts()
        clearDrafts()
        clearMarks()
        clearSkipped()
        clearReasons()
        clearGroupTags()
        clearExtras()
        val words = keys().associateBy { it.level to it.english.lowercase() }
        val redirects = mutableMapOf<Long, Long>()
        val new = a.extraWords.filter {
            val local = words[it.level to it.english.lowercase()]
            if (local != null) redirects[it.id] = local.id
            local == null
        }
        putExtras(new.map { it.copy(active = false) })
        for (w in a.referenced) {
            val local = words[w.level to w.english.lowercase()]
            if (local != null) redirects[w.id] = local.id
            else require(new.any { it.id == w.id && it.english == w.english && it.level == w.level })
        }
        putProgress(a.progress.map { it.copy(wordId = redirects[it.wordId] ?: it.wordId) })
        putMistakes(a.mistakes.map { it.copy(wordId = redirects[it.wordId] ?: it.wordId) })
        putChecks(a.checkIns)
        putAttempts(a.attempts)
        putDrafts(a.drafts)
        putMarks(a.marks)
        if (a.skippedWords.isNotEmpty()) {
            putSkipped(a.skippedWords.map { it.copy(wordId = redirects[it.wordId] ?: it.wordId) }.distinctBy { it.wordId })
        }
        if (a.mistakeReasons.isNotEmpty()) {
            putReasons(
                a.mistakeReasons.map { r ->
                    r.copy(wordId = r.wordId?.let { redirects[it] ?: it })
                }.distinctBy { it.recordKey }
            )
        }
        if (a.wordGroupTags.isNotEmpty()) {
            putGroupTags(
                a.wordGroupTags.map { t ->
                    t.copy(wordId = redirects[t.wordId] ?: t.wordId)
                }.distinctBy { it.wordId to it.groupName }
            )
        }
    }
}
