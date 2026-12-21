package com.anonenglish.app.data

import android.content.res.AssetManager
import com.anonenglish.app.model.ExamPaper
import com.anonenglish.app.model.Level
import kotlinx.serialization.json.Json
import java.io.InputStream

class ExamCatalog(private val assets: AssetManager?) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = mutableMapOf<Level, List<ExamPaper>>()

    private fun assetName(level: Level) = when (level) {
        Level.CET4 -> "exams_cet4.json"
        Level.CET6 -> "exams_cet6.json"
    }

    fun parseStream(stream: InputStream): List<ExamPaper> {
        val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return json.decodeFromString(raw)
    }

    @Synchronized
    fun papers(level: Level): List<ExamPaper> {
        cache[level]?.let { return it }
        val mgr = assets ?: return emptyList()
        val loaded = mgr.open(assetName(level)).use { parseStream(it) }
        cache[level] = loaded
        return loaded
    }

    fun paper(id: String): ExamPaper? {
        val preferred = if (id.startsWith("cet6", ignoreCase = true)) Level.CET6 else Level.CET4
        return papers(preferred).firstOrNull { it.id == id }
            ?: papers(if (preferred == Level.CET4) Level.CET6 else Level.CET4).firstOrNull { it.id == id }
    }
}
