package com.anonenglish.app

import com.anonenglish.app.data.WritingRepository
import com.anonenglish.app.data.mockWritingJson
import com.anonenglish.app.data.writingPrompts
import com.anonenglish.app.data.remote.ChatWritingApi
import com.anonenglish.app.data.remote.WritingFailure
import com.anonenglish.app.model.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

/** Capture serialized HTTP bodies before DNS. No API key, device, or real inference is needed. */
class AiRequestTest {
    private val messages = mutableListOf<JsonObject>()
    private var reply: (Int) -> Pair<Int, String> = { 200 to ok("OK") }
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val buffer = Buffer()
        request.body!!.writeTo(buffer)
        messages += Json.parseToJsonElement(buffer.readUtf8()).jsonObject
        val (code, body) = reply(messages.size)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(code).message("local").body(body.toResponseBody()).build()
    }.build()

    private fun ok(text: String, finish: String = "stop"): String =
        """{"choices":[{"message":{"content":${JsonPrimitive(text)}},"finish_reason":"$finish"}]}"""

    private fun config(provider: String, id: String? = null): AiConfig {
        val preset = aiProviderPresets.single { it.id == provider }
        return AiConfig(enabled = true, baseUrl = preset.defaultBaseUrl, model = id ?: preset.models.first().id,
            apiKey = "local-only", defaultTemperature = 0.7, defaultTopP = 0.8)
    }

    private fun api(config: AiConfig) = ChatWritingApi.from(config, client = client)
    private fun JsonObject.string(key: String) = get(key)?.jsonPrimitive?.content
    private fun JsonObject.effort() = string("reasoning_effort")
    private fun JsonObject.thinking() = get("thinking")?.jsonObject?.string("type")
    private fun JsonObject.noSampling() {
        assertFalse("temperature" in this)
        assertFalse("top_p" in this)
    }

    private fun assertKimiRoute(provider: String, id: String, mode: AiReasoningMode, body: JsonObject) {
        val tag = "$provider $id $mode"
        val off = mode == AiReasoningMode.OFF
        val level = if (mode == AiReasoningMode.HIGH) "high" else "low"
        val k3 = "kimi-k3" in id.lowercase()
        val hybrid = "k2.6" in id.lowercase()
        val partner = id.startsWith("kimi/")
        val enabled = !off && !(provider == "qwen" && !partner && hybrid && mode == AiReasoningMode.AUTO)
        if (provider == "openrouter" || provider == "siliconflow") {
            assertEquals(tag, if (hybrid && off) "0.6" else "1.0", body.string("temperature"))
            assertEquals(tag, "0.95", body.string("top_p"))
        } else body.noSampling()
        when (provider) {
            "kimi" -> {
                assertEquals(tag, if (k3) level else null, body.effort())
                assertEquals(tag, if (!hybrid) null else if (off) "disabled" else "enabled", body.thinking())
                assertNull(tag, body["enable_thinking"])
            }
            "qwen" -> {
                assertNull(tag, body["thinking"])
                assertNull(tag, body["reasoning"])
                assertEquals(tag, if (k3 && !partner && !off) level else null, body.effort())
                val toggle = if (hybrid || (k3 && !partner && off)) enabled.toString() else null
                assertEquals(tag, toggle, body.string("enable_thinking"))
            }
            "openrouter" -> {
                assertNull(tag, body.effort())
                assertNull(tag, body["enable_thinking"])
                assertNull(tag, body["thinking"])
                val reasoning = body["reasoning"]?.jsonObject
                assertEquals(tag, if (k3) level else null, reasoning?.string("effort"))
                assertEquals(tag, if (hybrid) enabled.toString() else null, reasoning?.string("enabled"))
            }
            "siliconflow" -> {
                assertNull(tag, body.effort())
                assertEquals(tag, if (hybrid) enabled.toString() else null, body.string("enable_thinking"))
            }
            else -> fail("Unexpected route $tag")
        }
    }

    @Test fun everyPresetAndModeSendsAnAppropriateBody() = runBlocking {
        aiProviderPresets.forEach { provider ->
            provider.models.forEach { model ->
                AiReasoningMode.entries.forEach { mode ->
                    val config = config(provider.id, model.id).copy(reasoningMode = mode)
                    val tag = "${provider.id}/${model.id} $mode"
                    reply = { 200 to if (provider.id == "claude") """{"content":[{"type":"text","text":"OK"}]}""" else ok("OK") }
                    assertEquals(tag, "OK", api(config).explainQuestion("test"))
                    val body = messages.last()
                    assertEquals(tag, model.id, body.string("model"))
                    val completion = provider.id == "openai" || (provider.id == "qwen" && !model.id.startsWith("kimi/"))
                    assertEquals(tag, completion, "max_completion_tokens" in body)
                    assertEquals(tag, !completion, "max_tokens" in body)
                    assertEquals(tag, "4096", body.string(if (completion) "max_completion_tokens" else "max_tokens"))
                    val fast = mode == AiReasoningMode.AUTO || mode == AiReasoningMode.OFF
                    val level = if (mode == AiReasoningMode.HIGH) "high" else "low"
                    if ("kimi" in model.id.lowercase()) {
                        assertKimiRoute(provider.id, model.id, mode, body)
                    } else when (provider.id) {
                        "openai" -> {
                            body.noSampling()
                            val none = mode == AiReasoningMode.OFF && model.id in setOf("gpt-6.1-terra", "gpt-6-luna")
                            assertEquals(tag, if (none) "none" else level, body.effort())
                        }
                        "claude" -> {
                            body.noSampling()
                            assertNull(tag, body.effort())
                            assertEquals(tag, level, body.getValue("output_config").jsonObject.string("effort"))
                        }
                        "zhipu" -> {
                            val canTurnOff = model.id in setOf("glm-4.7-flash", "glm-5", "glm-5-turbo")
                            assertEquals(tag, if (canTurnOff && fast) "disabled" else null, body.thinking())
                            val mandatory = model.id in setOf("glm-5.4", "glm-5.3-flash")
                            assertEquals(tag, if (mandatory) level else null, body.effort())
                            assertEquals(tag, "0.7", body.string("temperature"))
                            assertEquals(tag, "0.8", body.string("top_p"))
                        }
                        "gemini" -> {
                            body.noSampling()
                            val minimal = mode == AiReasoningMode.OFF && model.id in setOf("gemini-helium", "gemini-3.5-flash-lite")
                            assertEquals(tag, if (minimal) "minimal" else level, body.effort())
                        }
                        "qwen" -> {
                            if (fast) assertEquals(tag, "false", body.string("enable_thinking"))
                            else assertEquals(tag, level, body.effort())
                        }
                        "deepseek" -> {
                            if (fast) {
                                assertEquals(tag, "disabled", body.thinking())
                                assertEquals(tag, "0.7", body.string("temperature"))
                                assertEquals(tag, if (model.id == "deepseek-flash") null else "0.8", body.string("top_p"))
                            }
                            else {
                                assertNull(tag, body["temperature"])
                                assertEquals(tag, level, body.effort())
                                if (model.id == "deepseek-flash") assertEquals("0.95", body.string("top_p"))
                            }
                        }
                        "openrouter" -> {
                            assertNull(tag, body.effort())
                            if (model.id.startsWith("openrouter/")) {
                                body.noSampling()
                                assertNull(tag, body["reasoning"])
                            } else if (model.id.startsWith("google/") || model.id.startsWith("anthropic/")) {
                                body.noSampling()
                                val expected = if (mode == AiReasoningMode.OFF && model.id.startsWith("google/")) "minimal" else level
                                assertEquals(tag, expected, body.getValue("reasoning").jsonObject.string("effort"))
                            }
                        }
                        "siliconflow" -> {
                            assertNull(tag, body.effort())
                            if (model.id == "Qwen/Qwen3-8B") assertEquals((!fast).toString(), body.string("enable_thinking"))
                            if (model.id.startsWith("zai-org/")) assertNull(body["enable_thinking"])
                        }
                        else -> fail("No protocol assertions for $tag")
                    }
                }
            }
        }
        assertEquals(allLatestAiModels.size * AiReasoningMode.entries.size, messages.size)
    }

    @Test fun gradingWithUntouchedDefaultsUsesTheCorrectBudgetAndFormatOnEveryPreset() = runBlocking {
        val prompt = writingPrompts.first()
        val draft = "I am agree."
        val response = mockWritingJson(prompt, draft)
        for (preset in aiProviderPresets) for (model in preset.models) {
            val config = AiConfig(enabled = true, baseUrl = preset.defaultBaseUrl, apiKey = "local-only", model = model.id)
            val name = "${preset.id}/${model.id}"
            val claude = preset.id == "claude"
            reply = {
                200 to if (claude) """{"content":[{"type":"text","text":${JsonPrimitive(response)}}]}""" else ok(response)
            }
            assertEquals(name, Json.parseToJsonElement(response), Json.parseToJsonElement(api(config).review(prompt, draft)))
            val body = messages.last()
            val usesCompletionTokens = preset.id == "openai" || (preset.id == "qwen" && '/' !in model.id)
            val budget = if (usesCompletionTokens) "max_completion_tokens" else "max_tokens"
            assertEquals(name, "8192", body.string(budget))
            val supportsFormat = !claude && !(preset.id == "qwen" && model.id in setOf("kimi-k2.6", "kimi-k2.7-code"))
            assertEquals(name, supportsFormat, body["response_format"]?.jsonObject?.string("type") == "json_object")
            if (!model.id.lowercase().contains("/kimi-") || preset.id == "qwen") body.noSampling()
            if (claude) assertNotNull(name, body["system"])
        }
        assertEquals(allLatestAiModels.size, messages.size)
    }

    @Test fun gpt4oMiniLimitsEachRequestEvenOnRetryButPreservesTheRequestedBudget() = runBlocking {
        val prompt = writingPrompts.first()
        val response = mockWritingJson(prompt, "I am agree.")
        reply = { i -> if (i == 1) 400 to """{"error":{"message":"response_format is unsupported"}}""" else 200 to ok(response) }
        val config = config("openrouter", "openai/gpt-4o-mini:free").copy(gradeMaxTokens = 32768)
        val plan = config.requestPlan()
        assertTrue(plan.notice!!.contains("16384"))
        assertEquals(32768, plan.preferred.gradeMaxTokens)
        api(config).review(prompt, "I am agree.")
        assertEquals(2, messages.size)
        messages.forEach {
            assertEquals("16384", it.string("max_tokens"))
            assertEquals("0.7", it.string("temperature"))
        }
        assertNotNull(messages.first()["response_format"])
        assertNull(messages.last()["response_format"])
        api(config.copy(model = "anthropic/claude-sonnet-5.5")).review(prompt, "I am agree.")
        assertEquals("32768", messages.last().string("max_tokens"))
        api(config("openai", "gpt-4o-mini").copy(gradeMaxTokens = 32768)).review(prompt, "I am agree.")
        assertEquals("16384", messages.last().string("max_completion_tokens"))
        assertEquals(32768, config.gradeMaxTokens)
    }

    @Test fun providerBoundsAndPrecisionApplyToRequestsOnly() = runBlocking {
        val glm = config("zhipu", "glm-5.4").copy(defaultTemperature = 0.675, defaultTopP = 0.955)
        api(glm).testConnection()
        assertEquals("0.68", messages.last().string("temperature"))
        assertEquals("0.96", messages.last().string("top_p"))
        assertEquals(0.675, glm.defaultTemperature!!, 0.0)
        assertEquals(0.955, glm.defaultTopP!!, 0.0)
        api(glm.copy(defaultTemperature = 2.0)).testConnection()
        assertEquals("1.0", messages.last().string("temperature"))
        val qwen = config("qwen", "qwen3.8-flash").copy(reasoningMode = AiReasoningMode.LOW, defaultTemperature = 0.1)
        api(qwen).testConnection()
        assertEquals("0.6", messages.last().string("temperature"))
        api(qwen.copy(reasoningMode = AiReasoningMode.OFF)).testConnection()
        assertEquals("0.1", messages.last().string("temperature"))
        api(qwen.copy(defaultTemperature = 2.0)).testConnection()
        assertEquals("1.99", messages.last().string("temperature"))
        api(qwen.copy(model = "MiniMax/MiniMax-M4")).testConnection()
        messages.last().noSampling()
        assertEquals("low", messages.last().effort())
        api(glm.copy(defaultTemperature = Double.NaN, defaultTopP = Double.POSITIVE_INFINITY)).testConnection()
        messages.last().noSampling()
    }

    @Test fun fetchedRouterLimitsApplyOnlyToTheMatchingRouteAndEvenOnRetries() = runBlocking {
        val cfg = config("openrouter", "vendor/demo:free")
        val directory = """{"data":[{"id":"vendor/demo:free","architecture":{"input_modalities":["text"]},
            "top_provider":{"max_completion_tokens":2048},"supported_parameters":["max_tokens","temperature"]}]}"""
        val directoryClient = OkHttpClient.Builder().addInterceptor { chain ->
            assertEquals("https://openrouter.ai/api/v1/models", chain.request().url.toString())
            assertNull(chain.request().header("Authorization"))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("ok").body(directory.toResponseBody()).build()
        }.build()
        val fetched = ChatWritingApi.from(cfg.copy(apiKey = ""), client = directoryClient).fetchAvailableModels().single()
        val model = cfg.copy(openRouterModels = mapOf(fetched.id to fetched.routerInfo!!))
        val plan = model.requestPlan()
        assertTrue(plan.policy.textOnly)
        assertEquals(2048, plan.policy.limitTokens(8192))
        assertTrue(plan.notice!!.contains("2048"))
        val prompt = writingPrompts.first()
        val draft = "I am agree."
        reply = { 200 to ok(mockWritingJson(prompt, draft)) }
        api(model).review(prompt, draft)
        val sent = messages.single()
        assertEquals("0.7", sent.string("temperature"))
        assertNull(sent["top_p"])
        assertNull(sent["response_format"])
        assertEquals("2048", sent.string("max_tokens"))
        assertTrue(runCatching { api(model).extractWordsFromImage("secret") }.exceptionOrNull() is WritingFailure)
        assertEquals(1, messages.size)
        reply = { 200 to ok("", "length") }
        assertTrue(runCatching { api(model).explainQuestion("test") }.exceptionOrNull() is WritingFailure)
        assertEquals(2, messages.size) // No identical retry at the hard limit.
        val relay = model.copy(baseUrl = "https://compatible.invalid/v1/").requestPlan()
        assertNull(relay.policy.maxOutputTokens)
        assertEquals(0.8, relay.policy.topP!!, 0.0)
        assertNull(model.copy(model = "vendor/demo").requestPlan().policy.maxOutputTokens)
    }

    @Test fun directoryRefreshDoesNotForceReasoningOnAutoRoutes() = runBlocking {
        for (id in listOf("openrouter/free", "openrouter/auto")) {
            val model = config("openrouter", id).copy(reasoningMode = AiReasoningMode.HIGH,
                openRouterModels = mapOf(id to RouterModelInfo(reasoning = true)))
            api(model).testConnection()
            assertNull(messages.last()["reasoning"])
            messages.last().noSampling()
        }
    }

    @Test fun compatibleRelaysCanRejectOneFieldWithoutLosingTheOtherControls() = runBlocking {
        val prompt = writingPrompts.first()
        val configuration = config("qwen", "qwen4-max")
        reply = { i -> when (i) {
            1 -> 400 to """{"error":{"message":"unsupported parameter: max_completion_tokens"}}"""
            3 -> 400 to """{"error":{"message":"temperature is not supported"}}"""
            5 -> 400 to """{"error":{"message":"context length exceeded"}}"""
            else -> 200 to ok(mockWritingJson(prompt, "I agree."))
        } }
        api(configuration).review(prompt, "I agree.")
        assertEquals("8192", messages.first().string("max_completion_tokens"))
        assertEquals("8192", messages.last().string("max_tokens"))
        assertEquals("false", messages.last().string("enable_thinking"))
        assertEquals("0.7", messages.last().string("temperature"))
        assertNotNull(messages.last()["response_format"])
        api(configuration).review(prompt, "I agree.")
        messages.last().noSampling()
        assertEquals("8192", messages.last().string("max_completion_tokens"))
        assertEquals("false", messages.last().string("enable_thinking"))
        assertNotNull(messages.last()["response_format"])
        assertTrue(runCatching { api(configuration).explainQuestion("test") }.exceptionOrNull() is WritingFailure)
        assertEquals(5, messages.size)
    }

    @Test fun globalPreferenceIsKeptWhenKimiUsesItsRequiredTemperatureAndTopP() = runBlocking {
        val kimi = config("kimi")
        val plan = kimi.requestPlan()
        assertEquals(1.0, plan.policy.fixedTemperature!!, 0.0)
        assertEquals(0.95, plan.policy.fixedTopP!!, 0.0)
        assertTrue(plan.notice!!.contains("全局温度 0.7，Kimi 要求 1.0，本次使用 1.0"))
        assertTrue(plan.notice.contains("Top P 0.8，Kimi 要求 0.95"))
        val notice = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(3000) { ChatWritingApi.adjustmentNotices.first() } }
        api(kimi).testConnection()
        assertEquals(plan.notice, notice.await())
        messages.single().noSampling()
        // A matching preference must not trigger a conflict warning, but must still be omitted.
        val matching = kimi.copy(defaultTemperature = 1.0, defaultTopP = 0.95)
        assertNull(matching.requestPlan().notice)
        api(matching).testConnection()
        messages.last().noSampling()

        val other = kimi.sanitized().switchToProvider(aiProviderPresets.single { it.id == "qwen" })
            .copy(apiKey = "local-only")
        assertEquals("qwen4-max", other.model)
        api(other).testConnection()
        assertEquals("0.7", messages.last().string("temperature"))
        assertEquals("0.8", messages.last().string("top_p"))
        assertEquals(0.7, kimi.defaultTemperature!!, 0.0)
        assertTrue(kimi.modelOverrides.isEmpty())
    }

    @Test fun kimiOlderModelsHaveDifferentFixedValuesAndNoUnsupportedEffort() = runBlocking {
        listOf("kimi-k2.6", "kimi-k2.7-code", "kimi-k2.7-code-highspeed", "kimi-k3.2-flash").forEach { id ->
            for (mode in AiReasoningMode.entries) {
                val settings = config("kimi", id).copy(baseUrl = "https://api.moonshot.ai/v1/", reasoningMode = mode)
                val off = mode == AiReasoningMode.OFF
                val temp = if (id == "kimi-k2.6" && off) 0.6 else 1.0
                assertEquals(temp, settings.requestPlan().policy.fixedTemperature!!, 0.0)
                api(settings).testConnection()
                val body = messages.last()
                body.noSampling()
                if (!id.startsWith("kimi-k3")) assertNull(body.effort())
                if (id == "kimi-k2.6") assertEquals(if (off) "disabled" else "enabled", body.thinking())
                else assertNull(body.thinking())
            }
        }
    }

    @Test fun perModelSettingsApplyToGradingIncludingOneOffRubricAndReferences() = runBlocking {
        val config = config("kimi").let {
            it.withModelOverride("kimi", it.model, ModelParamOverride(
                temperature = 0.2, reasoningMode = AiReasoningMode.HIGH, gradeMaxTokens = 12000
            ))
        }
        val prompt = writingPrompts.first()
        val draft = "I am agree. Libraries is open."
        reply = { 200 to ok(mockWritingJson(prompt, draft)) }
        val override = GradePayloadOverride(true, true, "custom test rubric", "custom test sample", "附加要求")
        val service = ChatWritingApi.from(config, override, client)
        assertEquals(2, WritingRepository(false, lazy { service }).grade(prompt, draft).corrections.size)
        val body = messages.single()
        body.noSampling()
        assertEquals("high", body.effort())
        assertEquals("12000", body.string("max_tokens"))
        assertTrue(config.requestPlan().notice!!.contains("单模型温度 0.2"))
        assertEquals(0.2, config.effectiveParamsFor().temperature!!, 0.0)
        val parts = body.getValue("messages").jsonArray
        assertTrue(parts[0].jsonObject.string("content")!!.contains("附加要求"))
        val user = Json.parseToJsonElement(parts[1].jsonObject.string("content")!!).jsonObject
        assertEquals("custom test rubric", user.string("rubric"))
        assertEquals("custom test sample", user.string("referenceAnswer"))
    }

    @Test fun imageAndContinuationUseSameModelPolicyAndNeverSendAnImageToATextModel() = runBlocking {
        val service = api(config("kimi"))
        reply = { i -> when (i) {
            1 -> 200 to ok("image result")
            2 -> 200 to ok("first", "length")
            else -> 200 to ok("part")
        } }
        assertEquals("image result", service.extractWordsFromImage("TEST"))
        assertEquals("first part", service.explainQuestion("test"))
        assertEquals(3, messages.size)
        messages.forEach { it.noSampling(); assertEquals("low", it.effort()) }
        val failure = runCatching { api(config("deepseek", "deepseek-v4-pro")).extractWordsFromImage("TEST") }.exceptionOrNull()
        assertTrue(failure is WritingFailure)
        assertEquals(3, messages.size)
    }

    @Test fun retryRemovesUnsupportedOptionsAndDoesNotReintroduceThemOnContinuation() = runBlocking {
        reply = { i -> when (i) {
            1 -> 400 to """{"error":{"message":"thinking unsupported"}}"""
            2 -> 200 to ok("initial", "length")
            else -> 200 to ok("part")
        } }
        assertEquals("initial part", api(config("zhipu", "glm-4.7-flash")).explainQuestion("test"))
        assertEquals("disabled", messages.first().thinking())
        messages.drop(1).forEach {
            it.noSampling()
            assertNull(it["thinking"])
            assertEquals("4096", it.string("max_tokens"))
        }
        assertEquals(3, messages.size)
    }

    @Test fun anUnknownRelayDoesNotGetProviderSpecificFlagsOrLoseItsUserSettings() = runBlocking {
        val relay = config("kimi", "my-kimi-inspired").copy(baseUrl = "https://my-relay.invalid/v1/", reasoningMode = AiReasoningMode.LOW)
        api(relay).testConnection()
        val body = messages.single()
        assertNull(body.effort())
        assertNull(body["thinking"])
        assertEquals("0.7", body.string("temperature"))
        assertEquals("0.8", body.string("top_p"))
        assertEquals("1024", body.string("max_tokens"))
    }
    @Test fun discoveredModelIdsAndAliasesUseTheSelectedServiceProtocol() = runBlocking {
        val router = config("openrouter", "MoonshotAI/Kimi-K3.1-Pro:free")
        api(router).testConnection()
        assertEquals(router.model, messages.last().string("model"))
        assertEquals("1.0", messages.last().string("temperature"))
        assertEquals("low", messages.last()["reasoning"]!!.jsonObject.string("effort"))
        api(router.copy(model = "moonshotai/kimi-k3.1-pro:tee")).testConnection()
        messages.last().noSampling()
        api(router.copy(model = "~moonshotai/kimi-pro-latest")).testConnection()
        messages.last().noSampling()

        val ali = config("qwen", "kimi-k3.1-pro").copy(reasoningMode = AiReasoningMode.OFF)
        for (host in listOf("dashscope-intl.aliyuncs.com", "dashscope-us.aliyuncs.com", "workspace.cn-beijing.maas.aliyuncs.com")) {
            val target = ali.copy(baseUrl = "https://$host/compatible-mode/v1/")
            assertEquals("qwen", providerIdForEndpoint(target.baseUrl, target.model))
            assertEquals("", ali.withEndpoint(target.baseUrl).apiKey)
            api(target).testConnection()
            messages.last().noSampling()
            assertEquals("false", messages.last().string("enable_thinking"))
        }
        val thirdParty = ali.copy(baseUrl = "https://dashscope.aliyuncs.com.example.invalid/v1/")
        assertEquals("custom", providerIdForEndpoint(thirdParty.baseUrl, thirdParty.model))
        api(thirdParty).testConnection()
        messages.last().noSampling()
        assertNull(messages.last()["enable_thinking"])
        assertNull(messages.last()["reasoning_effort"])
    }

    @Test fun hostedFamiliesUseOpenRouterControlsInsteadOfNativeProviderFields() = runBlocking {
        val ids = listOf("openai/gpt-6.3-astra", "anthropic/claude-fable-5.2", "google/gemini-4-carbon",
            "z-ai/glm-5.4", "deepseek/deepseek-v4.1-flash", "qwen/qwen4-max")
        for (id in ids) {
            val routed = config("openrouter", id).copy(reasoningMode = AiReasoningMode.HIGH)
            api(routed).testConnection()
            val body = messages.last()
            assertEquals(id, "high", body["reasoning"]!!.jsonObject.string("effort"))
            assertNull(body.effort())
            assertNull(body["thinking"])
            assertNull(body["enable_thinking"])
            assertNull(body["output_config"])
            if (!id.startsWith("qwen/") && !id.startsWith("z-ai/")) body.noSampling()
            assertEquals("1024", body.string("max_tokens"))
        }
    }

    @Test fun sameModelOnDifferentEndpointsKeepsParametersAndKeysSeparate() = runBlocking {
        val model = "kimi-k3.1-pro"
        val ali = config("qwen", model).copy(apiKey = "bailian-only")
            .withModelOverride("qwen", model, ModelParamOverride(temperature = 0.4, reasoningMode = AiReasoningMode.OFF))
            .withModelOverride("kimi", model, ModelParamOverride(temperature = 0.5, reasoningMode = AiReasoningMode.HIGH))
        val native = ali.switchToProvider(aiProviderPresets.single { it.id == "kimi" })
        assertEquals("", native.apiKey)
        val restored = native.copy(apiKey = "native-only").switchToProvider(aiProviderPresets.single { it.id == "qwen" })
        assertEquals("bailian-only", restored.apiKey)
        assertEquals(model, restored.model)
        assertEquals(0.4, restored.requestPlan().preferred.temperature!!, 0.0)
        assertEquals(0.5, native.requestPlan().preferred.temperature!!, 0.0)
        assertEquals(0.7, restored.defaultTemperature!!, 0.0)
        api(restored).testConnection()
        assertEquals("false", messages.last().string("enable_thinking"))
        api(native.copy(apiKey = "native-only")).testConnection()
        assertEquals("high", messages.last().effort())
        messages.forEach { it.noSampling() }
    }

    @Test fun bailianPartnerAndHostedKimiKeepTheirRealJsonAndThinkingCapabilities() = runBlocking {
        val prompt = writingPrompts.first()
        val draft = "I am agree. Libraries is open."
        reply = { 200 to ok(mockWritingJson(prompt, draft)) }
        val host = config("qwen", "kimi-k3.1-pro").copy(reasoningMode = AiReasoningMode.OFF)
        api(host).review(prompt, draft)
        assertEquals("false", messages.last().string("enable_thinking"))
        assertNotNull(messages.last()["response_format"])
        api(host.copy(model = "kimi/kimi-k3.1-pro-highspeed")).review(prompt, draft)
        assertNull(messages.last()["enable_thinking"])
        assertNull(messages.last().effort())
        api(host.copy(model = "kimi-k2.6")).review(prompt, draft)
        assertNull(messages.last()["response_format"])
        assertEquals("false", messages.last().string("enable_thinking"))
        assertEquals(0.6, host.copy(model = "kimi-k2.6").requestPlan().policy.fixedTemperature!!, 0.0)
    }

    @Test fun regionalOfficialOriginRestoresKeyAndCustomOpenRouterPreservesRouterMetadata() = runBlocking {
        val kimiPreset = aiProviderPresets.single { it.id == "kimi" }
        val openAiPreset = aiProviderPresets.single { it.id == "openai" }
        val intlKimi = AiConfig(
            enabled = true,
            baseUrl = "https://api.moonshot.ai/v1/",
            apiKey = "sk-intl-kimi",
            model = "kimi-k3.1-pro",
            saveProviderKeysLocally = true
        ).withCurrentProviderSaved()
        assertTrue(intlKimi.hasValidSavedProfileFor(kimiPreset))
        val backToKimi = intlKimi.switchToProvider(openAiPreset).switchToProvider(kimiPreset)
        assertEquals("https://api.moonshot.ai/v1/", backToKimi.baseUrl)
        assertEquals("sk-intl-kimi", backToKimi.apiKey)

        val customRouter = AiConfig(enabled = true)
            .addCustomProvider("Team OR", "https://openrouter.ai/api/v1/", "openai/gpt-4o-mini")
            .let { cfg ->
                val pid = cfg.customProviders.single().id
                cfg.withModelOverride(pid, "anthropic/claude-sonnet-5.5", ModelParamOverride(gradeMaxTokens = 12000))
                    .copy(
                        openRouterModels = mapOf(
                            "anthropic/claude-sonnet-5.5" to RouterModelInfo(maxOutputTokens = 16384),
                            "unrelated/unused-model" to RouterModelInfo(maxOutputTokens = 2048)
                        )
                    )
            }
        val persisted = customRouter.routerModelsToSave()
        assertTrue("anthropic/claude-sonnet-5.5" in persisted)
        assertFalse("unrelated/unused-model" in persisted)

        // Route policy edge cases: kimi-latest, deepseek-v4.1-flash, OpenRouter GPT-6 snapshot, ~prefix.
        assertEquals(
            ThinkingControl.Default,
            aiRequestPolicy("https://api.moonshot.cn/v1/", "moonshotai/kimi-latest", AiReasoningMode.AUTO, null, null).thinking
        )
        assertEquals(
            ThinkingControl.Effort("high"),
            aiRequestPolicy("https://api.deepseek.com/v1/", "deepseek-v4.1-flash", AiReasoningMode.HIGH, null, null).thinking
        )
        assertEquals(
            ThinkingControl.Effort("none", ThinkingControl.Effort.Format.ROUTER),
            aiRequestPolicy("https://openrouter.ai/api/v1/", "openai/gpt-6.1-terra-2026-08", AiReasoningMode.OFF, null, null).thinking
        )
        assertEquals(
            ThinkingControl.Default,
            aiRequestPolicy(
                "https://openrouter.ai/api/v1/",
                "~openrouter/auto",
                AiReasoningMode.HIGH,
                null,
                null,
                routerInfo = RouterModelInfo(reasoning = true)
            ).thinking
        )

        // Transient 502 retries once and succeeds; non-retryable max_tokens limit does not retry.
        var calls = 0
        reply = {
            calls++
            if (calls == 1) 502 to "<html>502 Bad Gateway</html>" else 200 to ok("OK")
        }
        api(config("kimi", "kimi-k3.1-pro")).testConnection()
        assertEquals(2, calls)

        calls = 0
        val longError = """{"error":{"message":"Request id 1234567890-abcdefg-very-long-prefix-exceeding-eighty-characters-easily: max_tokens must be <= 4096"}}"""
        reply = {
            calls++
            400 to longError
        }
        assertTrue(runCatching { api(config("openai", "gpt-4o-mini")).testConnection() }.isFailure)
        assertEquals(1, calls)
    }
}
