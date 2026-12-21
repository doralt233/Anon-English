package com.anonenglish.app.data.local

import kotlinx.serialization.Serializable
import androidx.room.ColumnInfo
import androidx.room.Embedded
import com.anonenglish.app.model.Rating
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.anonenglish.app.model.Level

@Serializable
@Entity(tableName = "words", indices = [Index(value = ["level", "english"], unique = true)])
data class WordEntity(
    @PrimaryKey val id: Long,
    val level: Level,
    val english: String,
    val phonetic: String,
    val meaning: String,
    val example: String,
    val translation: String,
    @ColumnInfo(defaultValue = "''") val partOfSpeech: String = meaning.substringBefore(' '),
    @ColumnInfo(defaultValue = "''") val ukPhonetic: String = phonetic,
    @ColumnInfo(defaultValue = "''") val tip: String = "",
    @ColumnInfo(defaultValue = "''") val source: String = "",
    @ColumnInfo(defaultValue = "1") val active: Boolean = true
)

// Local calendar dates use LocalDate.toEpochDay(), never a UTC timestamp divided by 24h.
@Serializable
@Entity(
    tableName = "study_progress",
    primaryKeys = ["day", "wordId"],
    foreignKeys = [ForeignKey(
        entity = WordEntity::class, parentColumns = ["id"], childColumns = ["wordId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("wordId")]
)
data class StudyProgressEntity(
    val day: Long,
    val wordId: Long,
    val remembered: Boolean,
    val answeredAt: Long,
    @ColumnInfo(defaultValue = "'FUZZY'") val rating: Rating,
    @ColumnInfo(defaultValue = "0") val proficiency: Int,
    @ColumnInfo(defaultValue = "0") val nextReviewTime: Long,
    @ColumnInfo(defaultValue = "0") val turn: Int,
    @ColumnInfo(defaultValue = "'CLOSED'") val phase: Phase
)

enum class Phase { EXPLANATION, SUMMARY, CLOSED }

@Serializable
@Entity(
    tableName = "mistakes",
    foreignKeys = [ForeignKey(
        entity = WordEntity::class, parentColumns = ["id"], childColumns = ["wordId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class MistakeEntity(
    @PrimaryKey val wordId: Long,
    val times: Int,
    val lastMissedAt: Long
)

// Completing either level earns the day's single check-in.
@Serializable
@Entity(tableName = "check_ins")
data class CheckInEntity(@PrimaryKey val day: Long, val firstLevel: Level)

data class WordChange(
    val changedId: Long,
    @Embedded(prefix = "last_") val last: StudyProgressEntity?,
    val missed: Int?,
    val skippedAt: Long? = null
)

data class WordStatus(
    @Embedded val word: WordEntity,
    @Embedded(prefix = "last_") val last: StudyProgressEntity?,
    val missed: Int?,
    val skippedAt: Long? = null
) {
    val skipped: Boolean get() = skippedAt != null
    val inNotebook: Boolean get() = missed != null
}

@Serializable
@Entity(
    tableName = "skipped_words",
    foreignKeys = [ForeignKey(
        entity = WordEntity::class, parentColumns = ["id"], childColumns = ["wordId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["level", "skippedAt"])]
)
data class SkippedWordEntity(
    @PrimaryKey val wordId: Long,
    val level: Level,
    val skippedAt: Long
)

@Serializable
@Entity(
    tableName = "word_group_tags",
    primaryKeys = ["wordId", "groupName"],
    foreignKeys = [ForeignKey(
        entity = WordEntity::class, parentColumns = ["id"], childColumns = ["wordId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["level", "groupName"])]
)
data class WordGroupTagEntity(
    val wordId: Long,
    val level: Level,
    val groupName: String,
    val updatedAt: Long
)

@Serializable
enum class MistakeReason(val label: String, val hint: String) {
    MEANING("词义不熟", "认不出核心词义或记混中文意思"),
    LISTENING("听不出来", "音频连读、弱读或读音没反应过来"),
    SPELLING("拼写错误", "会读或认得，但拼写字母出错"),
    CONFUSABLE("形近混淆", "和拼写或读音相近的词搞混了"),
    RARE_SENSE("熟词僻义", "只记得常见义，没认出考场引申义"),
    COLLOCATION("固定搭配", "介词、短语或固定句式搭配出错"),
    SENTENCE("句子没读懂", "长难句结构或上下文逻辑理解偏差")
}

@Serializable
@Entity(
    tableName = "mistake_reasons",
    indices = [
        Index(value = ["recordKey"], unique = true),
        Index(value = ["level", "createdAt"]),
        Index(value = ["reason", "resolvedAt"])
    ]
)
data class MistakeReasonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordKey: String,
    val sourceType: String,
    val level: Level,
    val wordId: Long? = null,
    val paperId: String = "",
    val questionNo: Int = 0,
    val attemptId: Long = 0L,
    val mode: String = "",
    val reason: MistakeReason,
    val createdAt: Long,
    val resolvedAt: Long? = null
)

@Serializable
data class ExistingWordKey(
    val id: Long,
    val level: Level,
    val english: String
)

@Serializable
@Entity(
    tableName = "exam_attempts",
    indices = [
        Index(value = ["level", "completedAt"]),
        Index(value = ["paperId"])
    ]
)
data class ExamAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val paperId: String,
    val paperTitle: String,
    val level: Level,
    val mode: String,
    val correctCount: Int,
    val totalCount: Int,
    val estimatedScore: Int,
    val maxScore: Int,
    val durationSeconds: Int,
    val answersJson: String,
    val completedAt: Long
)
