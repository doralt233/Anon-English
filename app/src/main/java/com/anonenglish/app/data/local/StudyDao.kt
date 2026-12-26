package com.anonenglish.app.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.anonenglish.app.model.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

private const val STATUS = """
    SELECT w.*, m.times AS missed, sk.skippedAt AS skippedAt,
      p.day AS last_day, p.wordId AS last_wordId, p.remembered AS last_remembered,
      p.answeredAt AS last_answeredAt, p.rating AS last_rating, p.proficiency AS last_proficiency,
      p.nextReviewTime AS last_nextReviewTime, p.turn AS last_turn, p.phase AS last_phase
    FROM words AS w
    LEFT JOIN mistakes AS m ON m.wordId=w.id
    LEFT JOIN skipped_words AS sk ON sk.wordId=w.id
    LEFT JOIN study_progress AS p ON p.wordId=w.id AND p.day=(
      SELECT MAX(day) FROM study_progress WHERE wordId=w.id AND day<=:day
    )
    WHERE w.level=:level
"""

@Dao
abstract class StudyDao {
    @Upsert
    abstract suspend fun seed(words: List<WordEntity>)

    @Update
    protected abstract suspend fun updateWords(words: List<WordEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertWordsIgnore(words: List<WordEntity>)

    @Query("SELECT COUNT(*) FROM words WHERE id >= 10000")
    abstract suspend fun catalogCount(): Int

    @Query("SELECT id, level, english FROM words")
    protected abstract suspend fun existingWordKeys(): List<ExistingWordKey>

    @Query("UPDATE words SET english = :tempEnglish WHERE id = :id")
    protected abstract suspend fun renameWordTemp(id: Long, tempEnglish: String)

    @Query("UPDATE OR IGNORE study_progress SET wordId = :newId WHERE wordId = :oldId")
    protected abstract suspend fun migrateProgressWordId(oldId: Long, newId: Long)

    @Query("UPDATE OR IGNORE skipped_words SET wordId = :newId WHERE wordId = :oldId")
    protected abstract suspend fun migrateSkippedWordId(oldId: Long, newId: Long)

    @Query("UPDATE mistake_reasons SET wordId = :newId WHERE wordId = :oldId")
    protected abstract suspend fun migrateReasonWordId(oldId: Long, newId: Long)

    @Query("UPDATE OR IGNORE word_group_tags SET wordId = :newId WHERE wordId = :oldId")
    protected abstract suspend fun migrateGroupTagWordId(oldId: Long, newId: Long)

    @Query("DELETE FROM words WHERE id = :id")
    protected abstract suspend fun deleteWordById(id: Long)

    /**
     * Imports full CET-4 / CET-6 vocabulary safely while preserving all historical IDs,
     * progress records, and bookmarks from earlier versions (including negative-ID bookmarks).
     */
    @Transaction
    open suspend fun seedCatalog(words: List<WordEntity>) {
        val existing = existingWordKeys().associateBy { it.level to it.english.lowercase() }
        val toInsert = ArrayList<WordEntity>(words.size)
        val toUpdateExistingPositive = mutableListOf<WordEntity>()
        val toMigrateNegative = mutableListOf<Pair<Long, WordEntity>>()

        for (word in words) {
            val found = existing[word.level to word.english.lowercase()]
            when {
                found == null -> toInsert += word
                found.id == word.id -> toUpdateExistingPositive += word // refresh revised content in place
                found.id > 0L -> {
                    // Retain legacy positive ID (e.g., 0.1.0 word 402 "habit") so foreign keys stay intact.
                    if (found.id !in 401L..443L && found.id !in 601L..620L) {
                        toUpdateExistingPositive += word.copy(id = found.id, active = true)
                    } else if (found.id in 401L..420L && word.level == Level.CET4) {
                        // Legacy 0.1.0 retired CET-4 IDs (like 402): enrich & reactivate under original ID.
                        toUpdateExistingPositive += word.copy(id = found.id, active = true)
                    }
                }
                else -> toMigrateNegative += found.id to word
            }
        }

        if (toInsert.isNotEmpty()) {
            insertWordsIgnore(toInsert)
        }
        if (toUpdateExistingPositive.isNotEmpty()) {
            updateWords(toUpdateExistingPositive)
        }
        for ((oldId, newWord) in toMigrateNegative) {
            renameWordTemp(oldId, "__migrating_${oldId}")
            insertWordsIgnore(listOf(newWord))
            val oldMistake = mistake(oldId)
            if (oldMistake != null) {
                val existingNew = mistake(newWord.id)
                val mergedTimes = (existingNew?.times ?: 0) + oldMistake.times
                val mergedAt = maxOf(existingNew?.lastMissedAt ?: 0L, oldMistake.lastMissedAt)
                saveMistake(MistakeEntity(newWord.id, mergedTimes, mergedAt))
            }
            migrateProgressWordId(oldId, newWord.id)
            migrateSkippedWordId(oldId, newWord.id)
            migrateReasonWordId(oldId, newWord.id)
            migrateGroupTagWordId(oldId, newWord.id)
            deleteWordById(oldId)
        }
    }

    @Transaction
    open suspend fun bookmarkExisting(wordId: Long) {
        if (mistake(wordId) == null) saveMistake(MistakeEntity(wordId, 0, System.currentTimeMillis()))
    }

    @Transaction
    open suspend fun importNotebookWord(
        level: Level,
        english: String,
        meaning: String,
        source: String = "批量导入"
    ): Long {
        val clean = english.trim().lowercase()
        require(clean.isNotEmpty())
        val existingId = wordId(level, clean)
        val id = existingId ?: nextReadingId().also { newId ->
            seed(
                listOf(
                    WordEntity(
                        id = newId,
                        level = level,
                        english = clean,
                        phonetic = "",
                        meaning = meaning.trim().ifBlank { "自定义导入词条" },
                        example = "",
                        translation = "",
                        partOfSpeech = "",
                        source = source,
                        active = false
                    )
                )
            )
        }
        if (mistake(id) == null) saveMistake(MistakeEntity(id, 0, System.currentTimeMillis()))
        return id
    }

    @Insert
    protected abstract suspend fun insertAttempt(attempt: ExamAttemptEntity): Long

    @Query("DELETE FROM exam_drafts WHERE paperId=:id AND mode=:mode")
    protected abstract suspend fun dropDraft(id: String, mode: String)

    @Transaction
    open suspend fun saveAttempt(attempt: ExamAttemptEntity): Long {
        val row = insertAttempt(attempt)
        if (attempt.snapshotOrNull()?.skillPractice != true) dropDraft(attempt.paperId, attempt.mode)
        return row
    }

    @Query("SELECT * FROM exam_attempts WHERE level = :level ORDER BY completedAt DESC")
    abstract fun observeAttempts(level: Level): Flow<List<ExamAttemptEntity>>

    @Query("SELECT * FROM exam_attempts WHERE level = :level ORDER BY completedAt DESC")
    abstract suspend fun snapshotAttempts(level: Level): List<ExamAttemptEntity>

    @androidx.room.Update
    abstract suspend fun refreshResults(rows: List<ExamAttemptEntity>)

    @Query("DELETE FROM exam_attempts WHERE id = :id")
    abstract suspend fun deleteAttempt(id: Long)

    // Keep the full deck for browsing, but avoid hydrating thousands of unused cards
    // twice per grade. Round orders today's rows and due reviews before unseen IDs.
    @Query(STATUS + """
        AND (p.day=:day OR (w.active=1 AND sk.wordId IS NULL AND p.nextReviewTime < :tomorrow) OR
          (w.active=1 AND sk.wordId IS NULL AND p.day IS NULL AND w.id IN (
            SELECT n.id FROM words n WHERE n.level=:level AND n.active=1
            AND NOT EXISTS (SELECT 1 FROM skipped_words sk2 WHERE sk2.wordId=n.id)
            AND NOT EXISTS (SELECT 1 FROM study_progress s WHERE s.wordId=n.id AND s.day<=:day)
            ORDER BY n.id LIMIT :goal
          )))
    """)
    protected abstract suspend fun queueRows(level: Level, day: Long, tomorrow: Long, goal: Int): List<WordStatus>

    @Query(STATUS + " AND w.id IN (:ids)")
    protected abstract suspend fun queueRowsByIds(level: Level, day: Long, ids: List<Long>): List<WordStatus>

    @Query("""INSERT OR IGNORE INTO check_ins(day,firstLevel)
        SELECT :day, :level FROM study_progress p
        JOIN words w ON w.id=p.wordId
        LEFT JOIN skipped_words sk ON sk.wordId=p.wordId
        WHERE p.day=:day AND w.level=:level
        GROUP BY p.day
        HAVING SUM(CASE WHEN p.rating!='UNKNOWN' THEN 1 ELSE 0 END) >= :goal
           AND SUM(CASE WHEN p.rating='UNKNOWN' AND sk.wordId IS NULL THEN 1 ELSE 0 END) = 0""")
    abstract suspend fun checkGoal(level: Level, day: Long, goal: Int)

    // The catalog changes only on import or when an external term is saved.
    @Query("SELECT * FROM words WHERE level=:level ORDER BY id")
    abstract fun observeCatalog(level: Level): Flow<List<WordEntity>>

    // No example, definition or phonetic strings on the hot path of a rating.
    @Query("""
        SELECT w.id AS changedId, m.times AS missed, sk.skippedAt AS skippedAt,
          p.day AS last_day, p.wordId AS last_wordId, p.remembered AS last_remembered,
          p.answeredAt AS last_answeredAt, p.rating AS last_rating, p.proficiency AS last_proficiency,
          p.nextReviewTime AS last_nextReviewTime, p.turn AS last_turn, p.phase AS last_phase
        FROM (SELECT wordId, MAX(day) AS latest FROM study_progress WHERE day<=:day GROUP BY wordId
              UNION ALL SELECT wordId, NULL AS latest FROM mistakes m WHERE NOT EXISTS
                (SELECT 1 FROM study_progress s WHERE s.wordId=m.wordId AND s.day<=:day)
              UNION ALL SELECT wordId, NULL AS latest FROM skipped_words sk0 WHERE NOT EXISTS
                (SELECT 1 FROM study_progress s WHERE s.wordId=sk0.wordId AND s.day<=:day)
                AND NOT EXISTS (SELECT 1 FROM mistakes m2 WHERE m2.wordId=sk0.wordId)) d
        JOIN words w ON w.id=d.wordId
        LEFT JOIN study_progress p ON p.wordId=d.wordId AND p.day=d.latest
        LEFT JOIN mistakes m ON m.wordId=d.wordId
        LEFT JOIN skipped_words sk ON sk.wordId=d.wordId
        WHERE w.level=:level
    """)
    abstract fun observeChanges(level: Level, day: Long): Flow<List<WordChange>>

    @Query(STATUS + " ORDER BY w.id")
    abstract suspend fun snapshot(level: Level, day: Long): List<WordStatus>

    @Query("SELECT day FROM check_ins ORDER BY day DESC")
    abstract fun observeCheckIns(): Flow<List<Long>>

    @Query("SELECT * FROM mistakes WHERE wordId=:wordId")
    abstract suspend fun mistake(wordId: Long): MistakeEntity?

    @Query("DELETE FROM mistakes WHERE wordId=:wordId")
    abstract suspend fun removeMistake(wordId: Long)

    @Query("SELECT id FROM words WHERE level=:level AND english=:english COLLATE NOCASE")
    protected abstract suspend fun wordId(level: Level, english: String): Long?

    @Query("SELECT COALESCE(MIN(id), 0) - 1 FROM words WHERE id < 0")
    protected abstract suspend fun nextReadingId(): Long

    // Negative IDs are reserved for locally collected words. A bookmark is not a failed attempt.
    @Transaction
    open suspend fun bookmark(level: Level, english: String, meaning: String, sentence: LessonLine,
                              origin: String = "阅读精读") {
        val key = english.lowercase()
        val id = wordId(level, key) ?: nextReadingId().also {
            seed(listOf(WordEntity(it, level, key, "", meaning, sentence.en, sentence.zh,
                partOfSpeech = "", source = origin, active = false)))
        }
        if (mistake(id) == null) saveMistake(MistakeEntity(id, 0, System.currentTimeMillis()))
    }

    @Upsert
    protected abstract suspend fun writeProgress(entry: StudyProgressEntity)

    @Upsert
    protected abstract suspend fun saveMistake(entry: MistakeEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun checkIn(entry: CheckInEntity)

    suspend fun round(
        level: Level,
        day: Long,
        dailyGoal: Int = DAILY_GOAL,
        pinnedNewWordIds: List<Long> = emptyList()
    ) = Round(level, LocalDate.ofEpochDay(day), snapshot(level, day), dailyGoal, pinnedNewWordIds)

    private suspend fun gradingRound(
        turn: Turn,
        goal: Int,
        pinnedNewWordIds: List<Long> = emptyList()
    ): Round {
        val today = LocalDate.ofEpochDay(turn.day)
        val limit = goal.coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
        val base = queueRows(turn.level, turn.day, today.plusDays(1).startMillis(), limit)
        val merged = if (pinnedNewWordIds.isEmpty()) {
            base
        } else {
            val present = base.mapTo(HashSet(base.size)) { it.word.id }
            val missing = pinnedNewWordIds.filter { it !in present }
            if (missing.isEmpty()) base
            else base + missing.chunked(200).flatMap { chunk -> queueRowsByIds(turn.level, turn.day, chunk) }
        }
        return Round(turn.level, today, merged, limit, pinnedNewWordIds)
    }

    @Transaction
    open suspend fun recordDrillMiss(id: Long) {
        saveMistake(MistakeEntity(id, (mistake(id)?.times ?: 0) + 1, System.currentTimeMillis()))
    }

    @Transaction
    open suspend fun answer(
        turn: Turn,
        rating: Rating,
        dailyGoal: Int = DAILY_GOAL,
        pinnedNewWordIds: List<Long> = emptyList()
    ) {
        val round = gradingRound(turn, dailyGoal, pinnedNewWordIds)
        if (turn != round.token || round.phase != Phase.CLOSED) return
        val card = round.current ?: return
        val due = schedule(card.last?.proficiency ?: 0, rating)
        val now = System.currentTimeMillis()
        writeProgress(StudyProgressEntity(
            turn.day, turn.wordId, rating == Rating.KNOWN, now, rating, due.proficiency,
            round.today.plusDays(due.days.toLong()).startMillis(), turn.number + 1, Phase.EXPLANATION
        ))
        if (rating == Rating.UNKNOWN) {
            saveMistake(MistakeEntity(turn.wordId, (card.missed ?: 0) + 1, now))
        }
        if (rating != Rating.UNKNOWN && round.count + 1 >= round.target) {
            checkIn(CheckInEntity(turn.day, turn.level))
        }
    }

    @Transaction
    open suspend fun advance(
        turn: Turn,
        dailyGoal: Int = DAILY_GOAL,
        pinnedNewWordIds: List<Long> = emptyList()
    ) {
        val round = gradingRound(turn, dailyGoal, pinnedNewWordIds)
        if (round.token != turn || !round.explanation) return
        val next = if (round.completed) Phase.SUMMARY else Phase.CLOSED
        writeProgress(round.current!!.last!!.copy(phase = next))
    }

    @Upsert
    protected abstract suspend fun insertSkipped(entry: SkippedWordEntity)

    @Upsert
    protected abstract suspend fun insertSkippedAll(entries: List<SkippedWordEntity>)

    @Query("DELETE FROM skipped_words WHERE wordId=:wordId")
    abstract suspend fun unskipWord(wordId: Long)

    @Query("DELETE FROM skipped_words WHERE wordId IN (:wordIds)")
    abstract suspend fun unskipWords(wordIds: List<Long>)

    @Query("SELECT * FROM study_progress WHERE day=:day AND wordId=:wordId")
    protected abstract suspend fun progressOnDay(day: Long, wordId: Long): StudyProgressEntity?

    /**
     * Pauses future reviews for a familiar word without deleting its history or bookmarks.
     * Skipping never counts as a correct answer or triggers an extra check-in.
     */
    @Transaction
    open suspend fun skipWord(
        wordId: Long,
        level: Level,
        day: Long? = null,
        dailyGoal: Int = DAILY_GOAL,
        pinnedNewWordIds: List<Long> = emptyList()
    ) {
        insertSkipped(SkippedWordEntity(wordId, level, System.currentTimeMillis()))
        if (day != null) {
            val todayRow = progressOnDay(day, wordId)
            if (todayRow != null && todayRow.phase == Phase.EXPLANATION) {
                val roundAfter = gradingRound(Turn(level, day, todayRow.turn, wordId), dailyGoal, pinnedNewWordIds)
                val nextPhase = if (todayRow.rating != Rating.UNKNOWN && roundAfter.completed) Phase.SUMMARY else Phase.CLOSED
                writeProgress(todayRow.copy(phase = nextPhase))
            }
        }
    }

    @Transaction
    open suspend fun skipWords(
        level: Level,
        wordIds: List<Long>,
        day: Long? = null,
        dailyGoal: Int = DAILY_GOAL,
        pinnedNewWordIds: List<Long> = emptyList()
    ) {
        if (wordIds.isEmpty()) return
        val now = System.currentTimeMillis()
        insertSkippedAll(wordIds.distinct().map { SkippedWordEntity(it, level, now) })
        if (day != null) {
            for (id in wordIds.distinct()) {
                val todayRow = progressOnDay(day, id)
                if (todayRow != null && todayRow.phase == Phase.EXPLANATION) {
                    val roundAfter = gradingRound(Turn(level, day, todayRow.turn, id), dailyGoal, pinnedNewWordIds)
                    val nextPhase = if (todayRow.rating != Rating.UNKNOWN && roundAfter.completed) Phase.SUMMARY else Phase.CLOSED
                    writeProgress(todayRow.copy(phase = nextPhase))
                }
            }
        }
    }

    @Query("""UPDATE study_progress SET phase='CLOSED' WHERE day=:day AND phase='SUMMARY'
              AND wordId IN (SELECT id FROM words WHERE level=:level)""")
    abstract suspend fun dismissSummary(day: Long, level: Level)
}

@Database(
    entities = [
        WordEntity::class, StudyProgressEntity::class, MistakeEntity::class,
        CheckInEntity::class, ExamAttemptEntity::class, ExamDraft::class, ReviewMark::class,
        SkippedWordEntity::class, MistakeReasonEntity::class, WordGroupTagEntity::class
    ],
    version = 6, exportSchema = true
)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun studyDao(): StudyDao

    abstract fun library(): LibraryDao

    companion object {
        val FROM_5 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `word_group_tags` (
                        `wordId` INTEGER NOT NULL,
                        `level` TEXT NOT NULL,
                        `groupName` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`wordId`, `groupName`),
                        FOREIGN KEY(`wordId`) REFERENCES `words`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_word_group_tags_level_groupName` ON `word_group_tags` (`level`, `groupName`)")
            }
        }

        val FROM_4 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `skipped_words` (
                        `wordId` INTEGER NOT NULL,
                        `level` TEXT NOT NULL,
                        `skippedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`wordId`),
                        FOREIGN KEY(`wordId`) REFERENCES `words`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_skipped_words_level_skippedAt` ON `skipped_words` (`level`, `skippedAt`)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `mistake_reasons` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `recordKey` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `level` TEXT NOT NULL,
                        `wordId` INTEGER,
                        `paperId` TEXT NOT NULL,
                        `questionNo` INTEGER NOT NULL,
                        `attemptId` INTEGER NOT NULL,
                        `mode` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `resolvedAt` INTEGER
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_mistake_reasons_recordKey` ON `mistake_reasons` (`recordKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mistake_reasons_level_createdAt` ON `mistake_reasons` (`level`, `createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mistake_reasons_reason_resolvedAt` ON `mistake_reasons` (`reason`, `resolvedAt`)")
            }
        }

        val FROM_3 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS exam_drafts (
                    paperId TEXT NOT NULL, mode TEXT NOT NULL, tab TEXT NOT NULL,
                    content TEXT NOT NULL, elapsed INTEGER NOT NULL, updated INTEGER NOT NULL,
                    PRIMARY KEY(paperId,mode))""")
                db.execSQL("""CREATE TABLE IF NOT EXISTS review_marks (
                    item TEXT NOT NULL PRIMARY KEY, day INTEGER NOT NULL, solved INTEGER NOT NULL, at INTEGER NOT NULL)""")
            }
        }

        val FROM_1 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (column in listOf("partOfSpeech", "ukPhonetic", "tip", "source")) {
                    db.execSQL("ALTER TABLE words ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
                }
                db.execSQL("ALTER TABLE words ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
                // The seed upsert reactivates retained IDs. Never delete old words referenced by history.
                db.execSQL("UPDATE words SET active=0, ukPhonetic=phonetic WHERE level='CET4' AND id BETWEEN 401 AND 420")
                db.execSQL("ALTER TABLE study_progress ADD COLUMN rating TEXT NOT NULL DEFAULT 'FUZZY'")
                db.execSQL("ALTER TABLE study_progress ADD COLUMN phase TEXT NOT NULL DEFAULT 'CLOSED'")
                for (column in listOf("proficiency", "nextReviewTime", "turn")) {
                    db.execSQL("ALTER TABLE study_progress ADD COLUMN $column INTEGER NOT NULL DEFAULT 0")
                }
                db.execSQL("""UPDATE study_progress SET
                    rating=CASE WHEN remembered=1 THEN 'KNOWN' ELSE 'FUZZY' END,
                    proficiency=remembered, turn=wordId""")
                db.query("SELECT DISTINCT day FROM study_progress").use { cursor ->
                    val days = mutableListOf<Long>()
                    while (cursor.moveToNext()) days.add(cursor.getLong(0))
                    days
                }.forEach { day ->
                    db.execSQL("UPDATE study_progress SET nextReviewTime=? WHERE day=?",
                        arrayOf(LocalDate.ofEpochDay(day + 1).startMillis(), day))
                }
            }
        }

        val FROM_2 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exam_attempts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `paperId` TEXT NOT NULL,
                        `paperTitle` TEXT NOT NULL,
                        `level` TEXT NOT NULL,
                        `mode` TEXT NOT NULL,
                        `correctCount` INTEGER NOT NULL,
                        `totalCount` INTEGER NOT NULL,
                        `estimatedScore` INTEGER NOT NULL,
                        `maxScore` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `answersJson` TEXT NOT NULL,
                        `completedAt` INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_attempts_level_completedAt` ON `exam_attempts` (`level`, `completedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_attempts_paperId` ON `exam_attempts` (`paperId`)")
            }
        }
    }
}
