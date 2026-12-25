package com.anonenglish.app.data

import android.content.res.AssetManager
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.model.Level
import java.io.InputStream

/**
 * Loads the full CET-4 (4,517 added + 30 starter = 4,547) and CET-6 (3,972 added + 20 starter = 3,992)
 * syllabus vocabularies from compact TSV assets.
 *
 * Each line has 10 tab-separated columns:
 * id, english, partOfSpeech, phonetic, ukPhonetic, meaning, example, translation, tip, source
 */
object VocabCatalog {
    const val CATALOG_VERSION = 2
    @Volatile private var cachedAll: List<WordEntity>? = null

    private fun assetName(level: Level) = when (level) {
        Level.CET4 -> "vocab_cet4.tsv"
        Level.CET6 -> "vocab_cet6.tsv"
    }

    internal fun parseLine(level: Level, line: String): WordEntity? {
        if (line.isBlank()) return null
        val cols = line.split('\t')
        if (cols.size < 10) return null
        val id = cols[0].toLongOrNull() ?: return null
        return WordEntity(
            id = id,
            level = level,
            english = cols[1],
            phonetic = cols[3],
            meaning = cols[5],
            example = cols[6],
            translation = cols[7],
            partOfSpeech = cols[2],
            ukPhonetic = cols[4],
            tip = cols[8],
            source = cols[9],
            active = true
        )
    }

    fun parseStream(level: Level, stream: InputStream): List<WordEntity> =
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.mapNotNull { parseLine(level, it) }.toList()
        }

    fun loadAll(assets: AssetManager): List<WordEntity> {
        cachedAll?.let { return it }
        return synchronized(this) {
            cachedAll ?: Level.entries.flatMap { level ->
                assets.open(assetName(level)).use { parseStream(level, it) }
            }.also { cachedAll = it }
        }
    }
}
