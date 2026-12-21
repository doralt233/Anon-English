package com.anonenglish.app.model

import com.anonenglish.app.data.local.WordStatus

enum class ImportMatchStatus {
    IN_CATALOG,
    ALREADY_IN_NOTEBOOK,
    UNLISTED
}

data class VocabImportCandidate(
    val normalizedEnglish: String,
    val displayEnglish: String,
    val meaning: String,
    val phonetic: String,
    val matchedWordId: Long?,
    val status: ImportMatchStatus
)

data class VocabImportPreview(
    val candidates: List<VocabImportCandidate>,
    val duplicateCount: Int,
    val ignoredTokens: Int
)

private val englishTokenRegex = Regex("[A-Za-z][A-Za-z'\\-]{1,39}")
private val lineWithMeaningRegex = Regex("^([A-Za-z][A-Za-z'\\-\\s]{0,38}?)(?:\\s*[-—–:\\t：]\\s*|\\s{2,})(.+)$")

/**
 * Parses arbitrary user-pasted word lists or English text into deduplicated, case-normalized
 * import candidates classified against the active CET-4/6 catalog and existing notebook.
 */
fun parseVocabImport(
    rawText: String,
    catalog: List<WordStatus>
): VocabImportPreview {
    if (rawText.isBlank()) return VocabImportPreview(emptyList(), 0, 0)
    val byEnglish = catalog.associateBy { it.word.english.lowercase() }
    val seen = linkedMapOf<String, Pair<String, String>>() // lower -> (display, customMeaning)
    var duplicates = 0
    var ignored = 0

    for (rawLine in rawText.replace("\r\n", "\n").lines()) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        val structured = lineWithMeaningRegex.matchEntire(line)
        if (structured != null) {
            val en = structured.groupValues[1].trim().replace(Regex("\\s+"), " ")
            val zh = structured.groupValues[2].trim().take(80)
            val key = en.lowercase()
            if (key.length < 2) {
                ignored++
                continue
            }
            if (key in seen) {
                duplicates++
            } else {
                seen[key] = en to zh
            }
            continue
        }
        // Fallback: split line by commas/semicolons/spaces and extract valid English words.
        val tokens = englishTokenRegex.findAll(line).map { it.value.trim('\'', '-') }.filter { it.length >= 2 }.toList()
        if (tokens.isEmpty()) {
            ignored++
            continue
        }
        for (token in tokens) {
            val key = token.lowercase()
            if (key in seen) {
                duplicates++
            } else {
                seen[key] = token to ""
            }
        }
    }

    val candidates = seen.entries.map { (key, pair) ->
        val (display, customMeaning) = pair
        val match = byEnglish[key]
        val defText = match?.word?.let { w ->
            if (w.partOfSpeech.isNotBlank() && !w.meaning.startsWith(w.partOfSpeech)) "${w.partOfSpeech} ${w.meaning}"
            else w.meaning
        }.orEmpty()
        when {
            match != null && match.inNotebook -> VocabImportCandidate(
                normalizedEnglish = key,
                displayEnglish = match.word.english,
                meaning = defText,
                phonetic = match.word.phonetic,
                matchedWordId = match.word.id,
                status = ImportMatchStatus.ALREADY_IN_NOTEBOOK
            )
            match != null -> VocabImportCandidate(
                normalizedEnglish = key,
                displayEnglish = match.word.english,
                meaning = defText,
                phonetic = match.word.phonetic,
                matchedWordId = match.word.id,
                status = ImportMatchStatus.IN_CATALOG
            )
            else -> VocabImportCandidate(
                normalizedEnglish = key,
                displayEnglish = display,
                meaning = customMeaning.ifBlank { "未收录词（自定义词条）" },
                phonetic = "",
                matchedWordId = null,
                status = ImportMatchStatus.UNLISTED
            )
        }
    }
    return VocabImportPreview(candidates, duplicates, ignored)
}
