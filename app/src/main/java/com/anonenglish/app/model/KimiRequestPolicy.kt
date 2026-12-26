package com.anonenglish.app.model

private val kimiModel = Regex("""^kimi-(k3(?:\.\d+)?|k2\.[567])(?:-|$)""")

/** Normalize identifiers for matching only. The original case, namespace and routing suffix stay on the wire. */
internal fun kimiFamily(modelId: String): String? {
    val id = modelId.trim().lowercase().substringBefore(':').removePrefix("pro/").removePrefix("~")
    if (id == "moonshotai/kimi-latest" || id == "moonshotai/kimi-pro-latest") return "latest"
    return kimiModel.find(id.substringAfterLast('/'))?.groupValues?.get(1)
}

/**
 * Moonshot, Bailian's two deployments and OpenRouter have different controls even for the same name.
 * See https://platform.kimi.com/docs/api/models-overview and https://help.aliyun.com/zh/model-studio/kimi-api.
 */
internal fun kimiRequestPolicy(provider: String, id: String, mode: AiReasoningMode): AiRequestPolicy? {
    val family = kimiFamily(id) ?: return null
    val off = mode == AiReasoningMode.OFF
    val level = if (mode == AiReasoningMode.HIGH) "high" else "low"
    val k3 = family.startsWith("k3")
    val hybridK2 = family == "k2.6" || family == "k2.5"
    val partner = id.startsWith("kimi/")
    // Bailian-hosted K2.6 defaults to non-thinking. The corresponding kimi/ partner model defaults to thinking.
    val enabled = !off && !(provider == "qwen" && !partner && hybridK2 && mode == AiReasoningMode.AUTO)
    val switch = ThinkingControl.Toggle(enabled, ThinkingControl.Toggle.Format.FLAG)
    val always = ThinkingControl.AlwaysOn
    val thinking = if (family == "latest") {
        ThinkingControl.Default
    } else when (provider) {
        "kimi" -> when {
            k3 -> ThinkingControl.Effort(level)
            hybridK2 -> ThinkingControl.Toggle(enabled)
            else -> always
        }
        "qwen" -> when {
            // Moonshot's direct kimi/kimi-k3* route only accepts the default maximum effort.
            partner && k3 -> always
            k3 && off -> switch
            k3 -> ThinkingControl.Effort(level)
            hybridK2 -> switch
            else -> always
        }
        "openrouter" -> when {
            k3 -> ThinkingControl.Effort(level, ThinkingControl.Effort.Format.ROUTER)
            hybridK2 -> ThinkingControl.Toggle(enabled, ThinkingControl.Toggle.Format.ROUTER)
            else -> always
        }
        "siliconflow" -> if (hybridK2) switch else always
        else -> ThinkingControl.Default
    }
    // Do not guess a gateway's private thinking protocol. Fixed fields are left for the upstream
    // service on direct and compatible endpoints. Router aliases may change the underlying model.
    val unknown = provider !in setOf("kimi", "qwen", "openrouter", "siliconflow")
    val fixed = when {
        family == "latest" || (unknown && hybridK2) -> null
        hybridK2 && !enabled -> 0.6
        else -> 1.0
    }
    val topP = if (fixed == null) null else 0.95
    val routed = provider == "openrouter" || provider == "siliconflow"
    val sendSampling = routed && !id.endsWith(":tee")
    val note = when {
        fixed == null -> "采样使用上游模型默认值"
        unknown -> "按 Kimi 兼容规则省略采样参数"
        routed -> "兼容温度 $fixed、Top P 0.95"
        else -> "固定温度 $fixed、Top P 0.95"
    }
    return AiRequestPolicy(
        temperature = fixed.takeIf { sendSampling }, topP = topP.takeIf { sendSampling },
        temperatureLocked = true, topPLocked = true, fixedTemperature = fixed.takeUnless { unknown },
        fixedTopP = topP.takeUnless { unknown }, samplingNote = note, thinking = thinking,
        // Bailian supports the new shared reasoning + response budget only on its own deployments.
        tokenField = if (provider == "qwen" && !partner) "max_completion_tokens" else "max_tokens",
        jsonObject = provider != "qwen" || k3 || partner || family == "latest"
    )
}
