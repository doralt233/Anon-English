package com.anonenglish.app.model

data class Lesson(val name: String, val title: String, val translatedTitle: String, val sentences: List<LessonLine>)
data class Analysis(val subject: String, val verb: String, val objects: String, val detail: String)
data class LessonLine(
    val en: String, val zh: String, val analysis: Analysis? = null,
    val audio: AudioClip? = null
)

// A future Media3 implementation can clip a shared MP3 at these offsets.
data class AudioClip(val uri: String, val startMs: Long, val endMs: Long)

interface SentencePlayer {
    /** On the main thread. Return true only after natural completion. Cancellation stops playback. */
    suspend fun play(sentence: LessonLine, rate: Float): Boolean
    fun stop()
}

val englishWord = Regex("[A-Za-z]+(?:['-][A-Za-z]+)*")
val signals = setOf("but", "however", "actually", "although", "instead", "while", "if", "before", "when", "whenever")
