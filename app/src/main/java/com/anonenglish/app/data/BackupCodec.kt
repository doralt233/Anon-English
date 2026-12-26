package com.anonenglish.app.data

import com.anonenglish.app.data.local.*
import com.anonenglish.app.model.*
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// Addresses are opt-in. Even opted-in exports only allow conventional public paths,
// never arbitrary API tokens in the query, URL credentials, fragments or private paths.
private val publicSegments = setOf("", "api", "openai", "chat", "completions", "v1", "v2", "v3", "v4",
    "tts", "speak", "audio", "voice", "dictvoice", "speech", "{word}", "{text}", "{raw_word}", "{raw_text}")
private val voiceParameters = setOf("text", "word", "q", "audio", "s", "type", "lang", "accent", "locale")
private val publicValues = setOf("{text}", "{word}", "{raw_text}", "{raw_word}", "{accent}", "{youdao_type}",
    "{locale}", "en", "en-US", "en-GB", "1", "2", "us", "uk")

internal fun portableAddress(value: String, voice: Boolean = false): Boolean {
    val url = value.toHttpUrlOrNull() ?: return false
    if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null) return false
    if (url.pathSegments.any { it !in publicSegments }) return false
    if (!voice) return url.querySize == 0
    return validateVoiceUrlTemplate(value) && (0 until url.querySize).all {
        url.queryParameterName(it) in voiceParameters && url.queryParameterValue(it) in publicValues
    }
}

internal fun CustomVoiceSource.portable() = valid() && portableAddress(usUrlTemplate, true) &&
    (ukUrlTemplate.isBlank() || portableAddress(ukUrlTemplate, true))

internal data class DecodedBackup(val archive: Archive, val skipped: List<String>)

/** A damaged optional section must not make intact study records inaccessible. */
internal fun decodeBackup(payload: String): DecodedBackup {
    val json = Json { ignoreUnknownKeys = true }
    val raw = json.parseToJsonElement(payload).jsonObject
    val optional = setOf("skillDrafts", "skillDraftsIncluded", "preferencesBackup", "aiNonSecretBackup")
    val core = JsonObject(raw.filterKeys { it !in optional })
    var archive = json.decodeFromJsonElement<Archive>(core).also { it.validate() }
    val skipped = mutableListOf<String>()
    fun optionalSection(name: String, block: () -> Archive) {
        try {
            archive = block().also { it.validate() }
        } catch (_: IllegalArgumentException) {
            skipped += name
        } catch (_: IllegalStateException) {
            skipped += name
        }
    }
    optionalSection("听说读写草稿") {
        archive.copy(
            skillDrafts = raw["skillDrafts"]?.takeUnless { it is JsonNull }
                ?.let { json.decodeFromJsonElement<Map<String, String>>(it) }.orEmpty(),
            skillDraftsIncluded = raw["skillDraftsIncluded"]?.takeUnless { it is JsonNull }
                ?.let { json.decodeFromJsonElement<Boolean>(it) } ?: false
        )
    }
    raw["preferencesBackup"]?.takeUnless { it is JsonNull }?.let { section ->
        var filteredVoice = false
        optionalSection("界面与语音偏好") {
            val prefs = json.decodeFromJsonElement<PreferencesBackup>(section)
            val sources = prefs.customVoiceSources.filter { it.portable() }
            filteredVoice = sources.size != prefs.customVoiceSources.size
            archive.copy(preferencesBackup = prefs.copy(customVoiceSources = sources))
        }
        if (filteredVoice && "界面与语音偏好" !in skipped) skipped += "非常规发音地址"
    }
    raw["aiNonSecretBackup"]?.takeUnless { it is JsonNull }?.let { section ->
        var filteredAi = false
        optionalSection("AI 设置") {
            val ai = json.decodeFromJsonElement<AiNonSecretBackup>(section)
            val providers = ai.customProviders.filter { portableAddress(it.baseUrl) }
            filteredAi = providers.size != ai.customProviders.size
            archive.copy(aiNonSecretBackup = ai.copy(customProviders = providers))
        }
        if (filteredAi && "AI 设置" !in skipped) skipped += "非常规 AI 地址"
    }
    return DecodedBackup(archive, skipped)
}
