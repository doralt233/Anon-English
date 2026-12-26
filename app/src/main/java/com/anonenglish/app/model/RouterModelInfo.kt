package com.anonenglish.app.model

import kotlinx.serialization.Serializable

/** Optional public metadata from OpenRouter /models. Absence means unknown, not unsupported. */
@Serializable
data class RouterModelInfo(
    val maxOutputTokens: Int? = null,
    val temperature: Boolean = true,
    val topP: Boolean = true,
    val reasoning: Boolean? = null,
    val jsonObject: Boolean = true,
    val imageInput: Boolean = true,
    val useCompletionTokens: Boolean = false
)

internal fun AiConfig.currentRouterInfo(): RouterModelInfo? =
    if (providerIdForEndpoint(baseUrl) == "openrouter") openRouterModels[model.trim().lowercase()] else null

/** Keep the full directory only in the picker. Persist the models the user can return to. */
internal fun AiConfig.routerModelsToSave(): Map<String, RouterModelInfo> {
    if (openRouterModels.isEmpty()) return emptyMap()
    val routerProviderIds = buildSet {
        add("openrouter")
        customProviders.forEach { cp ->
            if (providerIdForEndpoint(cp.baseUrl) == "openrouter") add(cp.id)
        }
    }
    val ids = buildSet {
        if (providerIdForEndpoint(baseUrl) == "openrouter") add(model.trim().lowercase())
        aiProviderPresets.first { it.id == "openrouter" }.models.forEach { add(it.id.lowercase()) }
        for (pid in routerProviderIds) {
            savedProviders[pid]?.let { add(it.model.trim().lowercase()) }
            customModels[pid].orEmpty().forEach { add(it.id.trim().lowercase()) }
            val prefix = pid.lowercase() + "::"
            modelOverrides.keys.filter { it.startsWith(prefix) }.forEach { add(it.substringAfter("::")) }
        }
    }
    return openRouterModels.filterKeys { it in ids }
}

internal fun AiRequestPolicy.withRouterInfo(
    info: RouterModelInfo?, mode: AiReasoningMode, modelId: String
): AiRequestPolicy {
    if (info == null) return this
    // A router may filter additional fields. It never relaxes known restrictions on a model.
    val directoryLimit = info.maxOutputTokens?.takeIf { it > 0 }
    val limit = if (directoryLimit == null) maxOutputTokens else limitTokens(directoryLimit)
    val routedId = modelId.trim().lowercase().substringBefore(':').removePrefix("~")
    val control = when {
        info.reasoning == false && thinking !is ThinkingControl.AlwaysOn -> ThinkingControl.Default
        info.reasoning != true || thinking != ThinkingControl.Default -> thinking
        // The router decides which model responds. Discovery must not force reasoning onto that route.
        routedId.startsWith("openrouter/") || routedId.startsWith("openai/gpt-") || kimiFamily(modelId) != null -> thinking
        mode == AiReasoningMode.LOW || mode == AiReasoningMode.HIGH ->
            ThinkingControl.Effort(if (mode == AiReasoningMode.HIGH) "high" else "low", ThinkingControl.Effort.Format.ROUTER)
        else -> thinking
    }
    val note = when {
        samplingNote.isNotEmpty() -> samplingNote
        !info.temperature && !info.topP -> "采样使用上游默认值"
        !info.temperature -> "温度由上游决定"
        !info.topP -> "Top P 由上游决定"
        else -> ""
    }
    return copy(
        maxOutputTokens = limit, thinking = control, samplingNote = note,
        tokenField = if (info.useCompletionTokens) "max_completion_tokens" else tokenField,
        temperature = temperature.takeIf { info.temperature }, topP = topP.takeIf { info.topP },
        temperatureLocked = temperatureLocked || !info.temperature, topPLocked = topPLocked || !info.topP,
        jsonObject = jsonObject && info.jsonObject, textOnly = textOnly || !info.imageInput
    )
}
