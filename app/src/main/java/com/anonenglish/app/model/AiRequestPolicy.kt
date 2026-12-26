package com.anonenglish.app.model

import java.math.RoundingMode

/** The same policy drives the settings preview and every outbound request, including retries. */
internal sealed interface ThinkingControl {
    data object Default : ThinkingControl
    data object AlwaysOn : ThinkingControl
    data class Toggle(val enabled: Boolean, val format: Format = Format.TYPE) : ThinkingControl {
        enum class Format { TYPE, FLAG, ROUTER }
    }
    data class Effort(val level: String, val format: Format = Format.CHAT) : ThinkingControl {
        enum class Format { CHAT, CLAUDE, ROUTER }
    }
}

internal data class AiRequestPolicy(
    val temperature: Double?,
    val topP: Double?,
    val thinking: ThinkingControl = ThinkingControl.Default,
    val tokenField: String = "max_tokens",
    val maxOutputTokens: Int? = null,
    val temperatureLocked: Boolean = false,
    val topPLocked: Boolean = false,
    val samplingNote: String = "",
    val fixedTemperature: Double? = null,
    val fixedTopP: Double? = null,
    val jsonObject: Boolean = true,
    val textOnly: Boolean = false
) {
    fun limitTokens(requested: Int): Int = maxOutputTokens?.let { minOf(requested, it) } ?: requested

    fun summary(mode: AiReasoningMode): String {
        val reasoning = when (thinking) {
            ThinkingControl.Default -> "思考由服务商决定"
            ThinkingControl.AlwaysOn -> "始终开启思考"
            is ThinkingControl.Toggle -> if (thinking.enabled) "已开启思考" else "已关闭思考"
            is ThinkingControl.Effort -> when (thinking.level) {
                "none" -> "已关闭思考"
                "minimal" -> "最低思考强度"
                "high" -> "深度思考"
                else -> if (mode == AiReasoningMode.OFF) "无法完全关闭，使用轻量思考" else "轻量思考"
            }
        }
        return buildList {
            add(reasoning)
            if (!temperatureLocked) add("温度 ${temperature ?: "默认"}")
            if (!topPLocked) add("Top P ${topP ?: "默认"}")
            if (samplingNote.isNotEmpty()) add(samplingNote)
        }.joinToString(" · ")
    }
}

/**
 * Resolve the actual endpoint first. A model with a familiar name on a proxy does
 * not imply that the proxy implements the original provider's protocol.
 * Never rewrite a saved preference while switching between models.
 */
internal fun aiRequestPolicy(
    baseUrl: String,
    modelId: String,
    mode: AiReasoningMode,
    temperature: Double?,
    topP: Double?,
    routerInfo: RouterModelInfo? = null
): AiRequestPolicy {
    val provider = providerIdForEndpoint(baseUrl)
    val id = modelId.trim().lowercase()
    val policy = baseRequestPolicy(provider, id, mode, temperature, topP)
    return if (provider == "openrouter") policy.withRouterInfo(routerInfo, mode, id) else policy
}

private fun baseRequestPolicy(
    provider: String, id: String, mode: AiReasoningMode, temperature: Double?, topP: Double?
): AiRequestPolicy {
    val fast = mode == AiReasoningMode.AUTO || mode == AiReasoningMode.OFF
    val off = mode == AiReasoningMode.OFF
    val level = if (mode == AiReasoningMode.HIGH) "high" else "low"
    val temp = temperature?.takeIf(Double::isFinite)?.coerceIn(0.0, 2.0)
    val p = topP?.takeIf(Double::isFinite)?.coerceIn(0.05, 1.0)
    val defaults = AiRequestPolicy(temp, p)
    fun Double.zhipuValue() = coerceAtMost(1.0).toBigDecimal().setScale(2, RoundingMode.HALF_UP).toDouble()
    val gpt4oMini = id.substringBefore(':').removePrefix("~").removePrefix("openai/").let {
        it == "gpt-4o-mini" || it == "gpt-4o-mini-2024-07-18"
    }
    fun locked(reason: String, thinking: ThinkingControl = ThinkingControl.Default) = defaults.copy(
        temperature = null, topP = null, temperatureLocked = true, topPLocked = true,
        samplingNote = reason, thinking = thinking
    )
    val always = ThinkingControl.AlwaysOn
    val effort = ThinkingControl.Effort(level)
    fun toggle(on: Boolean) = ThinkingControl.Toggle(on)
    fun flag(on: Boolean) = ThinkingControl.Toggle(on, ThinkingControl.Toggle.Format.FLAG)
    kimiRequestPolicy(provider, id, mode)?.let { return it }
    return when (provider) {
        "kimi" -> when {
            id.contains("k2-thinking") -> locked("采样使用模型默认值", always)
            else -> defaults.copy(temperature = temp?.coerceAtMost(1.0))
        }
        "openai" -> {
            val chat = defaults.copy(
                tokenField = "max_completion_tokens", maxOutputTokens = if (gpt4oMini) 16_384 else null
            )
            when {
                id.startsWith("gpt-6") || id.startsWith("gpt-5") ||
                    id.startsWith("o1") || id.startsWith("o3") || id.startsWith("o4") -> {
                    val supportsOff = id.startsWith("gpt-6.1-terra") || id.startsWith("gpt-6-luna")
                    val control = when {
                        off && supportsOff -> ThinkingControl.Effort("none")
                        "pro" in id || "chat" in id || id.startsWith("o1-") -> ThinkingControl.Default
                        else -> effort
                    }
                    locked("采样使用模型默认值", control).copy(tokenField = chat.tokenField)
                }
                else -> chat
            }
        }
        "claude" -> {
            val modern = id.startsWith("claude-fable-") || id.startsWith("claude-mythos-") ||
                Regex("""^claude-(opus|sonnet|haiku)-(4-[789]|[5-9])""").containsMatchIn(id)
            if (modern) {
                locked("本模型不接受自定义采样", ThinkingControl.Effort(level, ThinkingControl.Effort.Format.CLAUDE))
                    .copy(jsonObject = false)
            } else {
                defaults.copy(temperature = temp?.coerceAtMost(1.0), topP = if (temp == null) p else null,
                    jsonObject = false, samplingNote = if (temp != null && p != null) "优先使用温度" else "")
            }
        }
        "gemini" -> {
            val control = when {
                id.startsWith("gemini-2.5-") -> if (off && "pro" !in id) ThinkingControl.Effort("none") else effort
                id.startsWith("gemini-helium") || id.startsWith("gemini-3.6-flash") ||
                    id.startsWith("gemini-3.5-flash-lite") ||
                    id.startsWith("gemini-3.1-flash-lite") || id.startsWith("gemini-3-flash") ->
                    if (off) ThinkingControl.Effort("minimal") else effort
                id.startsWith("gemini-4-") || id.startsWith("gemini-3") -> effort
                else -> ThinkingControl.Default
            }
            if (id.startsWith("gemini-helium") || id.startsWith("gemini-4-") ||
                Regex("""^gemini-3\.[5-9]""").containsMatchIn(id)
            ) locked("采样使用 Gemini 默认值", control)
            else defaults.copy(thinking = control)
        }
        "zhipu" -> {
            val control = when {
                id.startsWith("glm-5.4") || id.startsWith("glm-5.3") -> effort
                id.startsWith("glm-5.2") -> ThinkingControl.Effort(if (fast) "none" else "high")
                id.startsWith("glm-4.7") || id == "glm-5" || id.startsWith("glm-5-") ->
                    if (fast) toggle(false) else ThinkingControl.Default
                id.startsWith("glm-4.5") || id.startsWith("glm-4.6") -> toggle(!fast)
                else -> ThinkingControl.Default
            }
            defaults.copy(temperature = temp?.zhipuValue(), topP = p?.zhipuValue(), thinking = control,
                textOnly = id == "glm-4.7-flash" || id.startsWith("glm-4-flash") ||
                    id == "glm-5" || id == "glm-5-turbo" || id == "glm-5.3" || id.startsWith("glm-5.2"))
        }
        "deepseek" -> when {
            id == "deepseek-flash" || id == "deepseek-v4-pro" || id == "deepseek-v4-flash" || id == "deepseek-v4.1-flash" -> {
                val flash = id != "deepseek-v4-pro"
                if (fast) defaults.copy(
                    thinking = toggle(false), textOnly = !flash,
                    topP = if (flash) null else p, topPLocked = flash, fixedTopP = if (flash) 1.0 else null,
                    samplingNote = if (flash) "Top P 固定 1.0" else ""
                ) else if (flash) defaults.copy(
                    thinking = effort, temperature = null, temperatureLocked = true,
                    topP = p?.coerceAtLeast(0.95), samplingNote = "思考时温度由模型决定"
                ) else locked("思考时温度由模型决定，Top P 固定 1.0", effort).copy(textOnly = true, fixedTopP = 1.0)
            }
            id == "deepseek-reasoner" -> locked("思考时使用默认采样", always)
            else -> defaults
        }
        "qwen" -> when {
            id.startsWith("glm-5.4") || id.startsWith("glm-5.3") || id.startsWith("zhipu/glm-5.4") ||
                id.startsWith("zhipu/glm-5.3") -> defaults.copy(temperature = temp?.coerceAtMost(1.0), thinking = effort)
            id.startsWith("deepseek-v4-pro") || id.startsWith("deepseek-v4-flash") || id.startsWith("deepseek-v4.1-flash") -> {
                val sampling = if (fast) defaults.copy(temperature = temp?.coerceAtMost(1.99), thinking = flag(false))
                    else locked("思考时使用默认采样", effort)
                sampling.copy(tokenField = "max_completion_tokens", textOnly = id.startsWith("deepseek-v4-pro"))
            }
            id.startsWith("qwen4-") || id.startsWith("qwen3.8-max") || id.startsWith("qwen3.8-flash") ||
                id == "qwen3.8-27b" -> defaults.copy(
                temperature = temp?.coerceIn(if (!fast && (id.startsWith("qwen3.8-max") ||
                    id.startsWith("qwen3.8-flash"))) 0.6 else 0.0, 1.99),
                tokenField = if (id == "qwen3.8-27b") "max_tokens" else "max_completion_tokens",
                thinking = if (fast) flag(false) else effort
            )
            id.startsWith("minimax/minimax-m4") || id.startsWith("minimax/minimax-m3") ->
                locked("固定温度 1.0、Top P 0.95", if (id.startsWith("minimax/minimax-m3")) always else effort)
                    .copy(fixedTemperature = 1.0, fixedTopP = 0.95, jsonObject = false)
            id.startsWith("qwen3.6-") || id.startsWith("qwen3.5-") -> defaults.copy(
                temperature = temp?.coerceAtMost(1.99), thinking = flag(!fast), jsonObject = fast
            )
            else -> defaults
        }
        "siliconflow" -> {
            val hosted = id.removePrefix("pro/")
            when {
                hosted.startsWith("zai-org/glm-5.3") -> defaults.copy(
                    thinking = always, textOnly = hosted == "zai-org/glm-5.3"
                )
                hosted == "qwen/qwen3-8b" || hosted == "qwen/qwen3.8-27b" ||
                    hosted.startsWith("deepseek-ai/deepseek-v4") -> defaults.copy(
                    thinking = flag(!fast), textOnly = hosted == "qwen/qwen3-8b" || hosted.endsWith("v4-pro")
                )
                else -> defaults.copy(textOnly = hosted.startsWith("thudm/glm-4-9b"))
            }
        }
        "openrouter" -> {
            // Suffixes choose a route. They do not change the ID in the request or its saved preferences.
            val routed = id.substringBefore(':').removePrefix("~")
            fun routedEffort(value: String = level) = ThinkingControl.Effort(value, ThinkingControl.Effort.Format.ROUTER)
            val skipThinking = ThinkingControl.Toggle(false, ThinkingControl.Toggle.Format.ROUTER)
            when {
                gpt4oMini -> defaults.copy(maxOutputTokens = 16_384)
                routed == "openrouter/auto" || routed == "openrouter/free" -> locked("由路由选中的模型决定采样")
                routed.startsWith("anthropic/claude-") &&
                    Regex("""^anthropic/claude-[a-z]+-(4\.[789]|[5-9])""").containsMatchIn(routed) ->
                    locked("采样使用模型默认值", routedEffort())
                routed.startsWith("openai/gpt-6") || routed.startsWith("openai/gpt-5") -> {
                    val control = when {
                        "-pro" in routed || "-chat" in routed -> ThinkingControl.Default
                        off && (routed.startsWith("openai/gpt-6.1-terra") || routed.startsWith("openai/gpt-6-luna")) -> routedEffort("none")
                        else -> routedEffort()
                    }
                    locked("采样使用模型默认值", control)
                }
                routed.startsWith("google/gemini-4-") || routed.startsWith("google/gemini-helium") ||
                    Regex("""^google/gemini-3\.[5-9]""").containsMatchIn(routed) -> {
                    val minimal = "helium" in routed || "3.5-flash" in routed || "3.6-flash" in routed
                    locked("采样使用模型默认值", if (off && minimal) routedEffort("minimal") else routedEffort())
                }
                routed.startsWith("z-ai/glm-5.3") || routed.startsWith("z-ai/glm-5.4") ->
                    defaults.copy(temperature = temp?.coerceAtMost(1.0), thinking = routedEffort())
                routed.startsWith("deepseek/deepseek-v4") ->
                    if (fast) defaults.copy(thinking = skipThinking)
                    else locked("思考时使用默认采样", routedEffort())
                routed.startsWith("qwen/qwen4-") || routed.startsWith("qwen/qwen3.8-") -> defaults.copy(
                    temperature = temp?.coerceIn(if (!fast && "qwen3.8" in routed) 0.6 else 0.0, 1.99),
                    thinking = if (fast) skipThinking else routedEffort()
                )
                routed == "google/gemini-2.5-flash" || routed == "anthropic/claude-sonnet-4" ->
                    defaults.copy(thinking = if (mode == AiReasoningMode.AUTO) ThinkingControl.Default
                        else if (off) skipThinking else routedEffort())
                else -> defaults
            }
        }
        else -> defaults
    }
}

/** Preferences are inputs only. Never persist the adapted values or pass credentials to UI notifications. */
internal data class AiRequestPlan(
    val preferred: EffectiveModelParams,
    val policy: AiRequestPolicy,
    val notice: String?
)

internal fun AiConfig.requestPlan(): AiRequestPlan {
    val params = effectiveParamsFor()
    val policy = aiRequestPolicy(baseUrl, model, params.reasoningMode, params.temperature, params.topP, currentRouterInfo())
    val overrides = modelOverrideFor(providerIdForEndpoint(baseUrl, model, customProviders), model)
    val endpoint = providerIdForEndpoint(baseUrl)
    val provider = if (kimiFamily(model) != null) when (endpoint) {
        "qwen" -> "百炼 Kimi"
        "openrouter" -> "OpenRouter Kimi"
        "siliconflow" -> "硅基流动 Kimi"
        else -> "Kimi"
    } else when (endpoint) {
        "kimi" -> "Kimi"
        "openai" -> "OpenAI"
        "claude" -> "Claude"
        "gemini" -> "Gemini"
        "deepseek" -> "DeepSeek"
        "zhipu" -> "智谱"
        "qwen" -> "百炼"
        "openrouter" -> "OpenRouter"
        "siliconflow" -> "硅基流动"
        else -> "此模型"
    }
    fun adjustment(name: String, local: Boolean, saved: Double?, sent: Double?, fixed: Double?): String? {
        if (saved == null || saved == (fixed ?: sent)) return null
        val source = if (local) "单模型" else "全局"
        val preference = "$source$name $saved"
        return when {
            fixed != null && endpoint in setOf("openrouter", "siliconflow") ->
                "$preference，$provider 本次按兼容值使用 $fixed"
            fixed != null -> "$preference，$provider 要求 $fixed，本次使用 $fixed"
            sent != null -> "$preference，按 $provider 支持的范围使用 $sent"
            else -> "$preference，本次使用 $provider 默认值"
        }
    }
    val changes = listOfNotNull(
        adjustment("温度", overrides.temperature != null, params.temperature, policy.temperature, policy.fixedTemperature),
        adjustment(" Top P", overrides.topP != null, params.topP, policy.topP, policy.fixedTopP),
        policy.maxOutputTokens?.takeIf { it < maxOf(params.explainMaxTokens, params.gradeMaxTokens) }?.let {
            "当前模型单次最多输出 $it 个 token，超出部分自动调低"
        }
    )
    val notice = if (changes.isEmpty()) null else changes.joinToString("。", postfix = "。原设置不变。")
    return AiRequestPlan(params, policy, notice)
}
