package com.anonenglish.app.model

import kotlinx.serialization.Serializable

enum class Exercise { ESSAY, TRANSLATION }

data class Prompt(
    val type: Exercise, val title: String, val source: String, val task: String,
    val hints: List<Pair<String, String>>, val sample: String, val phrases: List<Phrase>,
    val example: Correction,
    val level: Level = Level.CET4,
    val guide: String = ""
)

@Serializable
data class Phrase(val english: String, val meaning: String)

@Serializable
data class Correction(val original: String, val corrected: String, val reason: String)

@Serializable
data class ReviewReport(
    val score: Int, val encouragement: String, val corrections: List<Correction>,
    val modelAnswer: String, val phrases: List<Phrase>
)

const val MAX_DRAFT = 6000
private val wordPattern = Regex("[A-Za-z]+(?:['’-][A-Za-z]+)*")
fun wordCount(text: String) = wordPattern.findAll(text).count()
