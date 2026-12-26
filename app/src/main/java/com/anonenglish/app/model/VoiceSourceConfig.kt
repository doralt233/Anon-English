package com.anonenglish.app.model

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder
import java.util.Locale

@Serializable
data class CustomVoiceSource(
    val id: String,
    val name: String,
    val usUrlTemplate: String,
    val ukUrlTemplate: String = "",
    val note: String = ""
)

data class VoiceSourceOption(
    val id: String,
    val name: String,
    val note: String,
    val usUrlTemplate: String,
    val ukUrlTemplate: String,
    val builtIn: Boolean = true,
    val maxSegmentChars: Int = 140
) {
    fun templateFor(accent: Accent): String =
        if (accent == Accent.UK) ukUrlTemplate.ifBlank { usUrlTemplate } else usUrlTemplate
}

val builtInVoiceSources: List<VoiceSourceOption> = listOf(
    VoiceSourceOption(
        id = "youdao",
        name = "有道词典语音",
        note = "国内直连稳定，英美音清晰（默认）",
        usUrlTemplate = "https://dict.youdao.com/dictvoice?audio={text}&type=2",
        ukUrlTemplate = "https://dict.youdao.com/dictvoice?audio={text}&type=1",
        builtIn = true,
        maxSegmentChars = 150
    ),
    VoiceSourceOption(
        id = "baidu",
        name = "百度翻译语音",
        note = "国内直连备选，支持单词与短句",
        usUrlTemplate = "https://fanyi.baidu.com/gettts?lan=en&text={text}&spd=3&source=web",
        ukUrlTemplate = "https://fanyi.baidu.com/gettts?lan=uk&text={text}&spd=3&source=web",
        builtIn = true,
        maxSegmentChars = 150
    ),
    VoiceSourceOption(
        id = "google",
        name = "Google 语音合成",
        note = "句末语调自然，适合连读与长例句",
        usUrlTemplate = "https://translate.googleapis.com/translate_tts?ie=UTF-8&client=tw-ob&tl=en-US&q={text}",
        ukUrlTemplate = "https://translate.googleapis.com/translate_tts?ie=UTF-8&client=tw-ob&tl=en-GB&q={text}",
        builtIn = true,
        maxSegmentChars = 160
    )
)

data class VoiceSourceConfig(
    val selectedSourceId: String = "youdao",
    val autoFallback: Boolean = true,
    val customSources: List<CustomVoiceSource> = emptyList()
) {
    fun allSources(): List<VoiceSourceOption> {
        val builtInIds = builtInVoiceSources.map { it.id }.toSet()
        val customs = customSources
            .filter { it.id.isNotBlank() && it.id !in builtInIds && validateVoiceUrlTemplate(it.usUrlTemplate) }
            .distinctBy { it.id }
            .map {
                VoiceSourceOption(
                    id = it.id,
                    name = it.name.ifBlank { "自定义发音源" },
                    note = it.note.ifBlank { "自定义 URL 模板" },
                    usUrlTemplate = it.usUrlTemplate.trim(),
                    ukUrlTemplate = it.ukUrlTemplate.trim().ifBlank { it.usUrlTemplate.trim() },
                    builtIn = false,
                    maxSegmentChars = 150
                )
            }
        return builtInVoiceSources + customs
    }

    fun selectedSource(): VoiceSourceOption {
        val all = allSources()
        return all.firstOrNull { it.id == selectedSourceId } ?: all.first()
    }

    fun orderedCandidates(): List<VoiceSourceOption> {
        val all = allSources()
        val primary = selectedSource()
        return if (autoFallback) listOf(primary) + all.filter { it.id != primary.id } else listOf(primary)
    }
}

const val MAX_CUSTOM_VOICE_SOURCES = 12
private val spokenTextTokens = listOf("{text}", "{word}", "{raw_text}", "{raw_word}")

fun validateVoiceUrlTemplate(template: String): Boolean {
    val trimmed = template.trim()
    if (trimmed.length !in 1..500 || trimmed.any { it.isISOControl() }) return false
    if (!trimmed.startsWith("https://", ignoreCase = true)) return false
    val authority = trimmed.substringAfter("://").substringBefore('/').substringBefore('?')
    if ('{' in authority || '@' in authority || '#' in trimmed) return false
    if (spokenTextTokens.none { it in trimmed }) return false
    return renderVoiceUrl(trimmed, "improve", Accent.US) != null
}

internal fun CustomVoiceSource.valid(): Boolean =
    id.matches(Regex("[A-Za-z0-9_-]{1,64}")) && builtInVoiceSources.none { it.id == id } &&
        validateVoiceUrlTemplate(usUrlTemplate) && (ukUrlTemplate.isBlank() || validateVoiceUrlTemplate(ukUrlTemplate))

fun renderVoiceUrl(template: String, text: String, accent: Accent): String? {
    val cleanTemplate = template.trim()
    if (cleanTemplate.isEmpty()) return null
    val cleaned = text.trim()
        .replace('\u2019', '\'')
        .replace('\u2018', '\'')
        .replace('\u201C', '"')
        .replace('\u201D', '"')
        .replace(Regex("\\s+"), " ")
        .trimEnd(',', ';', ':')
        .trim()
    if (cleaned.isEmpty()) return null
    val encoded = URLEncoder.encode(cleaned, Charsets.UTF_8.name())
    val accentCode = if (accent == Accent.UK) "uk" else "us"
    val localeCode = if (accent == Accent.UK) "en-GB" else "en-US"
    val youdaoType = if (accent == Accent.UK) "1" else "2"
    val result = cleanTemplate
        .replace("{text}", encoded)
        .replace("{word}", encoded)
        .replace("{raw_text}", cleaned)
        .replace("{raw_word}", cleaned)
        .replace("{accent}", accentCode)
        .replace("{locale}", localeCode)
        .replace("{youdao_type}", youdaoType)
    val parsed = result.toHttpUrlOrNull() ?: return null
    return if (parsed.isHttps && parsed.username.isEmpty() && parsed.password.isEmpty()) {
        parsed.toString()
    } else null
}

/**
 * Splits long English sentences into natural spoken clauses bounded by [maxChars]
 * so online TTS endpoints never fail or truncate long example sentences.
 */
fun splitLongSpeechSegments(text: String, maxChars: Int = 140): List<String> {
    val normalized = text.trim().replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) return emptyList()
    val limit = maxChars.coerceAtLeast(32)
    if (normalized.length <= limit) return listOf(normalized)

    val rawSentences = normalized.split(Regex("(?<=[.!?;])\\s+"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val pieces = mutableListOf<String>()
    fun splitByWords(chunk: String) {
        val words = chunk.split(' ').filter { it.isNotEmpty() }
        var cur = StringBuilder()
        for (w in words) {
            if (cur.isEmpty()) {
                if (w.length <= limit) cur.append(w)
                else {
                    w.chunked(limit).forEach { pieces += it }
                }
            } else if (cur.length + 1 + w.length <= limit) {
                cur.append(' ').append(w)
            } else {
                pieces += cur.toString()
                cur = StringBuilder()
                if (w.length <= limit) cur.append(w)
                else w.chunked(limit).forEach { pieces += it }
            }
        }
        if (cur.isNotEmpty()) pieces += cur.toString()
    }

    for (sent in rawSentences) {
        if (sent.length <= limit) {
            pieces += sent
        } else {
            val clauses = sent.split(Regex("(?<=[,:])\\s+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (clause in clauses) {
                if (clause.length <= limit) pieces += clause else splitByWords(clause)
            }
        }
    }

    // Merge consecutive tiny fragments when they still fit comfortably inside [limit].
    val merged = mutableListOf<String>()
    for (p in pieces) {
        val last = merged.lastOrNull()
        if (last != null && last.length + 1 + p.length <= limit) {
            merged[merged.lastIndex] = "$last $p"
        } else {
            merged += p
        }
    }
    return merged
}

internal class VoiceSourceStore(private val prefs: SharedPreferences) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): VoiceSourceConfig {
        val selected = prefs.getString(KEY_SOURCE_ID, "youdao").orEmpty().ifBlank { "youdao" }
        val fallback = prefs.getBoolean(KEY_AUTO_FALLBACK, true)
        val rawCustom = prefs.getString(KEY_CUSTOM_SOURCES, null)
        val custom = rawCustom?.let {
            runCatching { json.decodeFromString<List<CustomVoiceSource>>(it) }.getOrNull()
        }.orEmpty().filter { it.valid() }.distinctBy { it.id }.take(MAX_CUSTOM_VOICE_SOURCES)
        val config = VoiceSourceConfig(
            selectedSourceId = selected,
            autoFallback = fallback,
            customSources = custom
        )
        val validIds = config.allSources().map { it.id }.toSet()
        return if (config.selectedSourceId in validIds) config else config.copy(selectedSourceId = "youdao")
    }

    fun save(config: VoiceSourceConfig): Boolean {
        val validCustoms = config.customSources
        if (validCustoms.size > MAX_CUSTOM_VOICE_SOURCES || !validCustoms.all { it.valid() } ||
            validCustoms.distinctBy { it.id }.size != validCustoms.size) return false
        val normalized = config.copy(customSources = validCustoms)
        val validIds = normalized.allSources().map { it.id }.toSet()
        val safeSelected = if (normalized.selectedSourceId in validIds) normalized.selectedSourceId else "youdao"
        val edit = prefs.edit()
            .putString(KEY_SOURCE_ID, safeSelected)
            .putBoolean(KEY_AUTO_FALLBACK, normalized.autoFallback)
        if (validCustoms.isNotEmpty()) {
            edit.putString(KEY_CUSTOM_SOURCES, json.encodeToString(validCustoms))
        } else {
            edit.remove(KEY_CUSTOM_SOURCES)
        }
        edit.apply()
        return true
    }

    companion object {
        const val KEY_SOURCE_ID = "voice_source_id"
        const val KEY_AUTO_FALLBACK = "voice_auto_fallback"
        const val KEY_CUSTOM_SOURCES = "voice_custom_sources_json"

        fun newCustomId(existing: List<CustomVoiceSource>): String {
            var n = 1
            val taken = existing.map { it.id }.toSet()
            while ("custom_voice_$n" in taken) n++
            return "custom_voice_$n"
        }
    }
}
