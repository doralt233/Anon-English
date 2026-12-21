package com.anonenglish.app.data

import com.anonenglish.app.BuildConfig
import com.anonenglish.app.data.remote.*
import com.anonenglish.app.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import kotlin.math.roundToInt

class WritingRepository(
    val mock: Boolean = BuildConfig.MOCK_WRITING,
    private val api: Lazy<WritingApi> = lazy { ChatWritingApi() }
) {
    constructor(config: AiConfig, override: GradePayloadOverride? = null) : this(
        mock = !config.isOnlineReady,
        api = lazy {
            ChatWritingApi(
                baseUrl = config.baseUrl,
                apiKey = config.apiKey,
                model = config.model,
                includeRubric = override?.includeRubric ?: config.includeRubric,
                includeReference = override?.includeReference ?: config.includeReference,
                customGradeInstruction = override?.extraInstruction ?: config.customGradeInstruction,
                customRubricOverride = override?.rubricText,
                customReferenceOverride = override?.referenceText,
                reasoningMode = config.reasoningMode,
                explainMaxTokens = config.explainMaxTokens,
                gradeMaxTokens = config.gradeMaxTokens,
                autoContinueOnTruncate = config.autoContinueOnTruncate
            )
        }
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun grade(prompt: Prompt, draft: String): ReviewReport = withContext(Dispatchers.Default) {
        require(wordCount(draft) > 0 && draft.length <= MAX_DRAFT)
        val rawBody = if (mock) mockWritingJson(prompt, draft) else api.value.review(prompt, draft)
        parseAndValidateReport(rawBody, draft, prompt.sample)
    }

    internal fun parseAndValidateReport(rawBody: String, draft: String, fallbackSample: String = ""): ReviewReport {
        val body = extractJsonObject(rawBody)
        val root = runCatching { json.parseToJsonElement(body).jsonObject }
            .getOrElse { throw WritingFailure("模型未返回合法 JSON 批改结果，请重试或切换模型。") }

        val scoreRaw = root["score"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.toDoubleOrNull()?.roundToInt()
            ?: throw WritingFailure("批改结果缺少有效分数，请重试。")
        require(scoreRaw in 0..15) { "分数超出 0–15 范围" }

        val encouragement = (root["encouragement"] ?: root["comment"] ?: root["feedback"])
            ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val modelAnswer = (
            root["modelAnswer"] ?: root["model_answer"] ?: root["sample"]
                ?: root["revised"] ?: root["revisedAnswer"] ?: root["referenceAnswer"]
            )?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { fallbackSample.trim() }
        require(encouragement.isNotBlank() && modelAnswer.isNotBlank())

        val rawCorrections = (root["corrections"] as? JsonArray).orEmpty()
        val normalizedCorrections = mutableListOf<Correction>()
        for (el in rawCorrections) {
            val obj = el as? JsonObject ?: continue
            val origRaw = obj["original"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val corr = obj["corrected"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val reason = obj["reason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            require(origRaw.isNotBlank() && corr.isNotBlank() && reason.isNotBlank())
            val matchedOriginal = alignSubstringToDraft(draft, origRaw)
            require(matchedOriginal != null) { "原句不在草稿中" }
            // Skip no-op praise items where model repeats an error-free sentence unchanged.
            if (matchedOriginal == corr) continue
            normalizedCorrections += Correction(matchedOriginal, corr, reason)
        }

        val rawPhrases = (root["phrases"] as? JsonArray).orEmpty()
        val cleanedPhrases = rawPhrases.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val en = obj["english"]?.jsonPrimitive?.contentOrNull
                ?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
            val zh = obj["meaning"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (en.isBlank() || zh.isBlank()) null else Phrase(en, zh)
        }
        val distinctValidPhrases = cleanedPhrases
            .filter { wordCount(it.english) >= 2 && it.english.length <= 100 }
            .distinctBy { it.english.lowercase() }
        // Accept >=3 distinct multi-word phrases (some models return 4-5) and take top 3; reject fewer than 3.
        require(distinctValidPhrases.size >= 3) { "推荐词组数量不足 3 条" }
        val finalPhrases = distinctValidPhrases.take(3)

        return ReviewReport(
            score = scoreRaw,
            encouragement = encouragement,
            corrections = normalizedCorrections,
            modelAnswer = modelAnswer,
            phrases = finalPhrases
        )
    }
}

/**
 * Matches a model-quoted sentence back to an exact substring of [draft],
 * tolerating smart/straight apostrophes, quotes, dashes, and collapsed whitespace
 * while still strictly rejecting fabricated text.
 */
internal fun alignSubstringToDraft(draft: String, candidate: String): String? {
    if (candidate.isEmpty()) return null
    if (candidate in draft) return candidate
    fun normChar(ch: Char): Char = when (ch) {
        '\u2019', '\u2018', '`' -> '\''
        '\u201C', '\u201D' -> '"'
        '\u2013', '\u2014' -> '-'
        else -> ch
    }
    val normDraft = StringBuilder(draft.length)
    val origIndex = IntArray(draft.length)
    var prevSpace = false
    for (i in draft.indices) {
        val c = normChar(draft[i])
        if (c.isWhitespace()) {
            if (!prevSpace && normDraft.isNotEmpty()) {
                origIndex[normDraft.length] = i
                normDraft.append(' ')
                prevSpace = true
            }
        } else {
            origIndex[normDraft.length] = i
            normDraft.append(c)
            prevSpace = false
        }
    }
    val normCand = buildString(candidate.length) {
        var sp = false
        for (ch in candidate.trim()) {
            val c = normChar(ch)
            if (c.isWhitespace()) {
                if (!sp) {
                    append(' ')
                    sp = true
                }
            } else {
                append(c)
                sp = false
            }
        }
    }
    if (normCand.isEmpty()) return null
    val pos = normDraft.indexOf(normCand)
    if (pos < 0) return null
    val endPos = pos + normCand.length - 1
    if (endPos >= normDraft.length) return null
    val startIdx = origIndex[pos]
    val endIdx = origIndex[endPos] + 1
    return draft.substring(startIdx, endIdx)
}
