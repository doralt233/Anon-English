package com.anonenglish.app.data.remote

import com.anonenglish.app.model.Level

/** Remote contract only. A future implementation maps server data to stable local IDs. */
interface WordApi {
    suspend fun fetchWords(level: Level): List<RemoteWord>
}

data class RemoteWord(
    val id: Long,
    val english: String,
    val phonetic: String,
    val meaning: String,
    val example: String,
    val translation: String
)
