package com.anonenglish.app

import com.anonenglish.app.data.*
import com.anonenglish.app.data.remote.*
import com.anonenglish.app.model.*
import com.anonenglish.app.viewmodel.buildObjectiveExplainContext
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class WritingTest {
    private val essay = writingPrompts.first()
    private val draft = "I am agree. Libraries is open."

    @Test fun wordsAndPrompts() {
        assertEquals(5, wordCount("I can't study mid-term\npeople’s. 中文 123"))
        assertEquals(0, wordCount("？ 2 ！"))
        assertTrue(wordCount(essay.sample) in 120..180)
        assertEquals(2, writingPrompts.size)
    }

    @Test fun offlineFeedbackUsesCorrectLevelAndTask() = runBlocking {
        val repo = WritingRepository(true)
        val cet6 = essay.copy(level = Level.CET6)
        val answer = "Word ".repeat(130).trim() + "."
        assertTrue(repo.grade(cet6, answer).encouragement.contains("150"))
        assertTrue(repo.grade(essay, answer).encouragement.contains("达标"))
        val task = writingPrompts.last().copy(task = "城市的变化", title = "城市")
        assertFalse(repo.grade(task, "Cities change.").encouragement.contains("农历"))
    }

    @Test fun offlineAnswerMatchesActualDraft() = runBlocking {
        val repo = WritingRepository(true, lazy { error("unexpected online request") })
        val result = repo.grade(essay, draft)
        assertEquals(listOf("I agree.", "Libraries are open."), result.corrections.map { it.corrected })
        val translation = repo.grade(writingPrompts.last(), "The dates is base on the lunar calendar.")
        assertEquals("The dates are based on the lunar calendar.", translation.corrections.single().corrected)
        assertEquals(3, translation.phrases.size)
        assertTrue(repo.grade(essay, "I agree.").corrections.isEmpty())
    }

    @Test fun malformedOrFabricatedFeedbackIsRejected() = runBlocking {
        val correct = mockWritingJson(essay, draft)
        for (bad in listOf("broken", correct.replace("I am agree.", "Made up."),
            correct.replace("benefit from", "in my view"))) {
            val repo = WritingRepository(false, lazy { WritingApi { _, _ -> bad } })
            assertTrue(runCatching { repo.grade(essay, draft) }.isFailure)
        }
    }

    @Test fun noKeyOrInsecureTransportIsRejectedBeforeSending() = runBlocking {
        for ((url, key) in listOf("https://example.invalid/v1" to "", "http://example.invalid/" to "test")) {
            val failure = runCatching { ChatWritingApi(url, key, "demo").review(essay, draft) }.exceptionOrNull()
            assertTrue(failure is WritingFailure)
        }
    }

    @Test fun chatCompletionsContractWithoutNetwork() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/v1/chat/completions", request.url.encodedPath)
            assertEquals("Bearer test", request.header("Authorization"))
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val payload = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            val message = payload.getValue("messages").jsonArray.last().jsonObject.getValue("content").jsonPrimitive.content
            assertEquals(draft, Json.parseToJsonElement(message).jsonObject.getValue("draft").jsonPrimitive.content)
            val content = JsonPrimitive(mockWritingJson(essay, draft))
            val envelope = """{"choices":[{"message":{"content":$content}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()
        val repo = WritingRepository(false, lazy { ChatWritingApi("https://example.invalid/v1/", "test", "demo", client) })
        assertEquals(2, repo.grade(essay, draft).corrections.size)
    }

    @Test fun credentialsAreBoundToHttpsOrigin() {
        val c = AiConfig(true, "https://example.invalid/v1/", "test", "model")
        assertEquals("test", c.withEndpoint("https://example.invalid:443/v2/").apiKey)
        for (url in listOf("http://example.invalid", "https://example.invalid:444",
            "https://other.invalid", "https://example.invalid@other.invalid", "")) {
            assertFalse(c.withEndpoint(url).isOnlineReady)
        }
    }

    @Test fun latestAiPresetsAndConfigSanitization() {
        val providers = aiProviderPresets.map { it.id }
        assertEquals(providers.size, providers.distinct().size)
        assertEquals(
            setOf("openai", "gemini", "claude", "deepseek", "qwen", "zhipu", "kimi", "siliconflow", "openrouter"),
            providers.toSet()
        )
        val router = aiProviderPresets.single { it.id == "openrouter" }
        assertEquals("https://openrouter.ai/api/v1/", router.defaultBaseUrl)
        assertEquals("免费", router.models.single { it.id == "openrouter/free" }.badge)
        val ids = allLatestAiModels.map { it.id }
        // A native endpoint and a hosting platform can legitimately share the very same model ID.
        aiProviderPresets.forEach { provider ->
            assertEquals(provider.id, provider.models.size, provider.models.map { it.id.lowercase() }.distinct().size)
        }
        assertTrue(aiProviderPresets.all { it.defaultBaseUrl.startsWith("https://") && it.models.isNotEmpty() })
        assertTrue("gpt-6.3-astra" in ids)
        assertTrue("gemini-helium" in ids)
        assertTrue("gemini-3.5-flash-lite" in ids)
        assertTrue("gemini-4-carbon" in ids)
        assertTrue("claude-opus-5-5" in ids)
        assertTrue("deepseek-v4-pro" in ids)
        assertTrue("qwen4-max" in ids)
        assertTrue("glm-4.7-flash" in ids)
        assertTrue("glm-4-flash-250414" in ids)
        assertTrue("glm-5.4" in ids)
        assertTrue("kimi-k3.1-pro" in ids)
        assertTrue("kimi-k3.1-pro-highspeed" in ids)
        assertTrue("kimi-k3" in ids)
        assertTrue("Qwen/Qwen3-8B" in ids)
        assertTrue("deepseek-ai/DeepSeek-V4-Pro" in ids)
        val kimiPreset = aiProviderPresets.first { it.id == "kimi" }
        assertEquals("月之暗面 Kimi", kimiPreset.name)
        assertEquals("https://api.moonshot.cn/v1/", kimiPreset.defaultBaseUrl)
        assertEquals("kimi", providerIdForEndpoint("https://api.moonshot.cn/v1/", "kimi-k3.1-pro"))
        assertEquals("kimi", providerIdForEndpoint("https://api.moonshot.ai/v1/", "kimi-k3.1-pro"))
        assertTrue(allLatestAiModels.count { it.badge.isNotBlank() } >= 6)
        aiProviderPresets.forEach { preset ->
            val firstPaid = preset.models.indexOfFirst { it.badge.isBlank() }
            val lastFree = preset.models.indexOfLast { it.badge.isNotBlank() }
            if (firstPaid >= 0 && lastFree >= 0) {
                assertTrue("${preset.id} free models must come first", lastFree < firstPaid)
            }
        }

        val raw = AiConfig(enabled = true, baseUrl = "  https://api.openai.com/v1/ ", apiKey = " sk-test ", model = " gpt-6.3-astra ")
        val clean = raw.sanitized()
        assertTrue(clean.isOnlineReady)
        assertEquals("https://api.openai.com/v1/", clean.baseUrl)
        assertEquals("sk-test", clean.apiKey)
        assertEquals("gpt-6.3-astra", clean.model)
        assertFalse(clean.copy(enabled = false).isOnlineReady)
        assertFalse(clean.copy(apiKey = "   ").isOnlineReady)
    }

    @Test fun anthropicProtocolFenceStrippingAndConnectionTest() = runBlocking {
        assertEquals("""{"ok":true}""", stripMarkdownFence("```json\n{\"ok\":true}\n```"))
        assertEquals("""{"ok":true}""", stripMarkdownFence("{\"ok\":true}"))

        val anthropicClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/v1/messages", request.url.encodedPath)
            assertEquals("sk-ant-test", request.header("x-api-key"))
            assertEquals("2023-06-01", request.header("anthropic-version"))
            assertNull(request.header("Authorization"))
            val fenced = JsonPrimitive("```json\n${mockWritingJson(essay, draft)}\n```")
            val envelope = """{"content":[{"type":"text","text":$fenced}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()
        val anthropicApi = ChatWritingApi("https://api.anthropic.com/v1/", "sk-ant-test", "claude-opus-5-5", anthropicClient)
        val anthropicRepo = WritingRepository(false, lazy { anthropicApi })
        assertEquals(2, anthropicRepo.grade(essay, draft).corrections.size)

        val duplicatePathClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/v1/chat/completions", request.url.encodedPath)
            val envelope = """{"choices":[{"message":{"content":"OK"}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()
        val pingApi = ChatWritingApi("https://example.invalid/v1/chat/completions", "sk-demo", "gpt-6.3-astra", duplicatePathClient)
        assertTrue(pingApi.testConnection().contains("连接成功"))
    }

    @Test fun rubricAndReferenceUploadFlagsControlPayload() = runBlocking {
        val cet6Essay = essay.copy(level = Level.CET6, guide = "先总述观点，再分两点论证并收尾。")
        assertTrue(cetRubricFor(cet6Essay).contains("150–200 词"))
        assertTrue(cetRubricFor(cet6Essay).contains("先总述观点"))
        assertTrue(cetRubricFor(writingPrompts.last()).contains("段落汉译英官方五档"))

        suspend fun captureInputPayload(includeRubric: Boolean, includeReference: Boolean): JsonObject {
            lateinit var captured: JsonObject
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val buffer = Buffer()
                request.body!!.writeTo(buffer)
                val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                val userMsg = body.getValue("messages").jsonArray.last().jsonObject.getValue("content").jsonPrimitive.content
                captured = Json.parseToJsonElement(userMsg).jsonObject
                val content = JsonPrimitive(mockWritingJson(cet6Essay, draft))
                val envelope = """{"choices":[{"message":{"content":$content}}]}"""
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(envelope.toResponseBody()).build()
            }.build()
            val api = ChatWritingApi(
                baseUrl = "https://example.invalid/v1/",
                apiKey = "sk-test",
                model = "gpt-6.3-astra",
                client = client,
                includeRubric = includeRubric,
                includeReference = includeReference
            )
            api.review(cet6Essay, draft)
            return captured
        }

        val bothOn = captureInputPayload(includeRubric = true, includeReference = true)
        assertTrue(bothOn["rubric"]?.jsonPrimitive?.content.orEmpty().contains("第五档"))
        assertEquals(cet6Essay.sample, bothOn["referenceAnswer"]?.jsonPrimitive?.content)
        assertEquals(wordCount(draft), bothOn["wordCount"]?.jsonPrimitive?.int)

        val onlyRef = captureInputPayload(includeRubric = false, includeReference = true)
        assertFalse("rubric" in onlyRef)
        assertEquals(cet6Essay.sample, onlyRef["referenceAnswer"]?.jsonPrimitive?.content)

        val onlyRubric = captureInputPayload(includeRubric = true, includeReference = false)
        assertTrue("rubric" in onlyRubric)
        assertFalse("referenceAnswer" in onlyRubric)

        val bothOff = captureInputPayload(includeRubric = false, includeReference = false)
        assertFalse("rubric" in bothOff)
        assertFalse("referenceAnswer" in bothOff)

        val explainClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val envelope = """{"choices":[{"message":{"content":"1. 原文首段明确提到核心观点，故选 A。"}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()
        val explainReply = ChatWritingApi("https://example.invalid/v1/", "sk-test", "gpt-6.3-astra", explainClient)
            .explainQuestion("第46题：测试题干")
        assertTrue(explainReply.contains("选 A"))
    }

    @Test fun explainContextControlsMatchingWrongParagraphAndSwitches() = runBlocking {
        val samplePaper = ExamPaper(
            id = "test-matching",
            level = "CET4",
            year = 2025,
            month = 6,
            setNo = 1,
            title = "2025年6月四级真题（第1套）",
            sourceUrl = "",
            writing = ExamWriting("Write an essay.", "", "Sample essay."),
            listening = ExamListening("", emptyList()),
            banked = ExamBanked("Passage [26] text.", listOf(OptionItem("A", "word")), listOf(BlankItem(26, "A", "词性匹配"))),
            matching = ExamMatching(
                paragraphs = listOf(
                    OptionItem("A", "Paragraph A talks about solar farms."),
                    OptionItem("B", "Paragraph B explains urban rail expansion.")
                ),
                statements = listOf(
                    MatchingStatement(36, "Cities are investing heavily in rail transit.", "B", "B段首句对应城市轨交投资。")
                )
            ),
            careful = emptyList(),
            translation = ExamTranslation("中文原文", "English reference.")
        )

        val allOnWrong = buildObjectiveExplainContext(samplePaper, 36, "A", AiConfig())!!
        assertTrue(allOnWrong.contains("正确对应段落 Paragraph B"))
        assertTrue(allOnWrong.contains("Paragraph B explains urban rail expansion."))
        assertTrue(allOnWrong.contains("学生作答：A"))
        assertTrue(allOnWrong.contains("学生误选段落 Paragraph A"))
        assertTrue(allOnWrong.contains("Paragraph A talks about solar farms."))
        assertTrue(allOnWrong.contains("参考要点：B段首句对应城市轨交投资。"))

        val allOnCorrect = buildObjectiveExplainContext(samplePaper, 36, "B", AiConfig())!!
        assertFalse(allOnCorrect.contains("学生误选段落"))

        val noWrongPara = buildObjectiveExplainContext(
            samplePaper, 36, "A", AiConfig(includeExplainWrongParagraph = false)
        )!!
        assertTrue(noWrongPara.contains("学生作答：A"))
        assertFalse(noWrongPara.contains("学生误选段落"))

        val noUserAns = buildObjectiveExplainContext(
            samplePaper, 36, "A", AiConfig(includeExplainUserAnswer = false, includeExplainWrongParagraph = true)
        )!!
        assertFalse(noUserAns.contains("学生作答"))
        assertFalse(noUserAns.contains("学生误选段落"))

        val noHintNoPassage = buildObjectiveExplainContext(
            samplePaper, 36, "A", AiConfig(includeExplainPassage = false, includeExplainHint = false)
        )!!
        assertFalse(noHintNoPassage.contains("正确对应段落"))
        assertFalse(noHintNoPassage.contains("参考要点"))

        var capturedSystem = ""
        var capturedUser = ""
        val customClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            val msgs = body.getValue("messages").jsonArray
            capturedSystem = msgs[0].jsonObject.getValue("content").jsonPrimitive.content
            capturedUser = msgs[1].jsonObject.getValue("content").jsonPrimitive.content
            val envelope = """{"choices":[{"message":{"content":"手动修改精讲回复"}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()
        val customReply = ChatWritingApi("https://example.invalid/v1/", "sk-test", "gpt-6.3-astra", customClient)
            .explainQuestion("用户手动修改的正文内容", "用户手动修改的系统指令")
        assertEquals("手动修改精讲回复", customReply)
        assertEquals("用户手动修改的系统指令", capturedSystem)
        assertEquals("用户手动修改的正文内容", capturedUser)
    }

    @Test fun zhipuGlmSmartQuotesDecimalScoreExtraPhrasesAndThinkingStrip() = runBlocking {
        val smartDraft = "In today’s campus, students’ opinions are vary widely. Libraries is open for everyone."
        var callCount = 0
        var sawThinkingDisabled = false
        var sawMaxTokens = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            callCount++
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val payload = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            sawMaxTokens = payload["max_tokens"]?.jsonPrimitive?.int == 8192
            sawThinkingDisabled = payload["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content == "disabled"
            // First attempt simulates provider returning HTTP 400 when response_format is set; retry without it must succeed.
            if (callCount == 1 && "response_format" in payload) {
                return@addInterceptor Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(400)
                    .message("Bad Request")
                    .body("""{"error":{"message":"response_format not supported"}}""".toResponseBody())
                    .build()
            }
            assertFalse("response_format" in payload)
            val zhipuRaw = """
                <think>先通读学生作文，检查主谓一致与搭配问题。</think>
                以下是批改结果：
                ```json
                {
                  "score": 13.5,
                  "level": "四级",
                  "encouragement": "观点清晰，注意动词和系动词不要叠用。",
                  "corrections": [
                    {
                      "original": "students' opinions are vary",
                      "corrected": "students' opinions vary",
                      "reason": "are 与实义动词原形 vary 不能连用。"
                    },
                    {
                      "original": "Libraries is open",
                      "corrected": "Libraries are open",
                      "reason": "复数主语应使用 are。"
                    },
                    {
                      "original": "for everyone.",
                      "corrected": "for everyone.",
                      "reason": "无改动示例，应自动忽略。"
                    }
                  ],
                  "phrases": [
                    {"english": "vary widely", "meaning": "差异很大"},
                    {"english": "in today's campus", "meaning": "在当今校园里"},
                    {"english": "open to everyone", "meaning": "向所有人开放"},
                    {"english": "exchange ideas", "meaning": "交流想法"}
                  ]
                }
                ```
            """.trimIndent()
            val envelope = """{"choices":[{"message":{"content":${JsonPrimitive(zhipuRaw)}}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()

        val api = ChatWritingApi(
            baseUrl = "https://open.bigmodel.cn/api/paas/v4/",
            apiKey = "zhipu-key",
            model = "glm-4.7-flash",
            client = client
        )
        val report = WritingRepository(false, lazy { api }).grade(essay, smartDraft)
        assertEquals(2, callCount)
        assertTrue(sawMaxTokens)
        assertTrue(sawThinkingDisabled)
        assertEquals(14, report.score)
        assertEquals(2, report.corrections.size)
        // Original quote aligned back to exact smart apostrophe in student's draft.
        assertEquals("students’ opinions are vary", report.corrections[0].original)
        assertTrue(report.corrections[0].original in smartDraft)
        assertEquals(essay.sample, report.modelAnswer)
        assertEquals(3, report.phrases.size)
    }

    @Test fun perProviderLocalKeyStorageAndDisableWipesKeys() {
        val openai = aiProviderPresets.first { it.id == "openai" }
        val gemini = aiProviderPresets.first { it.id == "gemini" }
        val zhipu = aiProviderPresets.first { it.id == "zhipu" }

        val start = AiConfig(
            enabled = true,
            baseUrl = openai.defaultBaseUrl,
            apiKey = "sk-openai-1",
            model = openai.models.first().id,
            saveProviderKeysLocally = true
        )
        val onGemini = start.switchToProvider(gemini)
        assertEquals("", onGemini.apiKey)
        assertEquals("sk-openai-1", onGemini.savedProviders["openai"]?.apiKey)

        val geminiWithKey = onGemini.copy(apiKey = "AIza-gem-2", model = "gemini-4-carbon")
        val onZhipu = geminiWithKey.switchToProvider(zhipu)
        assertEquals("", onZhipu.apiKey)
        val zhipuWithKey = onZhipu.copy(apiKey = "zhipu-secret-3", model = "glm-4-flash-250414")

        val backOpenAi = zhipuWithKey.switchToProvider(openai)
        assertEquals("sk-openai-1", backOpenAi.apiKey)
        assertEquals(openai.defaultBaseUrl, backOpenAi.baseUrl)

        val backGemini = backOpenAi.switchToProvider(gemini)
        assertEquals("AIza-gem-2", backGemini.apiKey)
        assertEquals("gemini-4-carbon", backGemini.model)

        val backZhipu = backGemini.switchToProvider(zhipu)
        assertEquals("zhipu-secret-3", backZhipu.apiKey)
        assertEquals("glm-4-flash-250414", backZhipu.model)

        // Foreign host entry in savedProviders must never be reused for a preset.
        val tampered = backZhipu.copy(
            savedProviders = mapOf("openai" to SavedProviderProfile("https://evil.invalid/v1/", "leaked", "gpt-6.3-astra"))
        )
        assertEquals("", tampered.switchToProvider(openai).apiKey)

        // Turning off local save wipes all stored provider credentials.
        val disabled = backZhipu.withLocalSaveEnabled(false)
        assertFalse(disabled.saveProviderKeysLocally)
        assertTrue(disabled.savedProviders.isEmpty())
        assertEquals("", disabled.switchToProvider(gemini).apiKey)
    }

    @Test fun explainQuestionUses2400TokensDisablesZhipuThinkingAndAutoContinuesWhenTruncated() = runBlocking {
        var calls = 0
        var firstMaxTokens = 0
        var firstThinkingDisabled = false
        var sawAssistantPartial = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            if (calls == 1) {
                firstMaxTokens = body["max_tokens"]?.jsonPrimitive?.int ?: 0
                firstThinkingDisabled = body["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content == "disabled"
                val envelope = """{"choices":[{"finish_reason":"length","message":{"content":"【意群切分】\nAlthough the rain fell heavily / we kept"}}]}"""
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(envelope.toResponseBody()).build()
            } else {
                val msgs = body.getValue("messages").jsonArray
                sawAssistantPartial = msgs.any {
                    it.jsonObject["role"]?.jsonPrimitive?.content == "assistant" &&
                        it.jsonObject["content"]?.jsonPrimitive?.content.orEmpty().contains("we kept")
                }
                val envelope = """{"choices":[{"finish_reason":"stop","message":{"content":" walking.\n【自然译文】\n尽管大雨倾盆，我们仍然继续前行。"}}]}"""
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(envelope.toResponseBody()).build()
            }
        }.build()

        val api = ChatWritingApi(
            baseUrl = "https://open.bigmodel.cn/api/paas/v4/",
            apiKey = "zhipu-key",
            model = "glm-4.7-flash",
            client = client
        )
        val merged = api.explainQuestion(
            "Although the rain fell heavily, we kept walking.",
            CoachFeature.READING.prompt("重点讲从句")
        )
        assertEquals(2, calls)
        assertEquals(4096, firstMaxTokens)
        assertTrue(firstThinkingDisabled)
        assertTrue(sawAssistantPartial)
        assertTrue(merged.contains("we kept walking."))
        assertTrue(merged.contains("【自然译文】"))
    }

    @Test fun geminiThinkingModelSetsLowReasoningEffortAndRetriesEmptyLengthTruncation() = runBlocking {
        var calls = 0
        val seenEfforts = mutableListOf<String?>()
        val seenMaxTokens = mutableListOf<Int>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            seenEfforts += body["reasoning_effort"]?.jsonPrimitive?.contentOrNull
            seenMaxTokens += body["max_tokens"]?.jsonPrimitive?.int ?: 0
            // Simulate hidden thinking burning all 4096 tokens on call 1; call 2 retries with 8192 and succeeds.
            if (calls == 1) {
                val emptyTruncated = """{"choices":[{"finish_reason":"length","message":{"content":""}}]}"""
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(emptyTruncated.toResponseBody()).build()
            } else {
                val ok = """{"choices":[{"finish_reason":"stop","message":{"content":"【意群切分】\nOn Saturday morning, / I took a broken lamp."}}]}"""
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(ok.toResponseBody()).build()
            }
        }.build()

        val api = ChatWritingApi(
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "AIza-test",
            model = "gemini-helium",
            client = client
        )
        val result = api.explainQuestion(
            "morning · On Saturday morning, I took a broken lamp.",
            CoachFeature.READING.prompt("")
        )
        assertEquals(2, calls)
        assertEquals(listOf("low", "low"), seenEfforts)
        assertEquals(listOf(4096, 8192), seenMaxTokens)
        assertTrue(result.contains("【意群切分】"))
    }

    @Test fun customReasoningModeAndTokenLimitsAreAppliedToRequests() = runBlocking {
        // 1. OFF mode sends minimal on Gemini, respects custom explainMaxTokens, and skips continuation when disabled.
        var calls = 0
        var capturedEffort: String? = null
        var capturedMaxTokens = 0
        val geminiClient = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            capturedEffort = body["reasoning_effort"]?.jsonPrimitive?.contentOrNull
            capturedMaxTokens = body["max_tokens"]?.jsonPrimitive?.int ?: 0
            val partial = """{"choices":[{"finish_reason":"length","message":{"content":"半句输出"}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(partial.toResponseBody()).build()
        }.build()

        val offApi = ChatWritingApi(
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "AIza-test",
            model = "gemini-helium",
            client = geminiClient,
            reasoningMode = AiReasoningMode.OFF,
            explainMaxTokens = 2048,
            autoContinueOnTruncate = false
        )
        val partialReply = offApi.explainQuestion("test", "sys")
        assertEquals(1, calls)
        assertEquals("minimal", capturedEffort)
        assertEquals(2048, capturedMaxTokens)
        assertEquals("半句输出", partialReply)

        // 2. HIGH mode on Zhipu does not inject thinking=disabled and uses custom gradeMaxTokens.
        var zhipuSawThinkingField = false
        var zhipuMaxTokens = 0
        val zhipuClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            zhipuSawThinkingField = "thinking" in body
            zhipuMaxTokens = body["max_tokens"]?.jsonPrimitive?.int ?: 0
            val envelope = """{"choices":[{"message":{"content":${JsonPrimitive(mockWritingJson(essay, draft))}}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()
        val highZhipuApi = ChatWritingApi(
            baseUrl = "https://open.bigmodel.cn/api/paas/v4/",
            apiKey = "zhipu-key",
            model = "glm-4.7-flash",
            client = zhipuClient,
            reasoningMode = AiReasoningMode.HIGH,
            gradeMaxTokens = 16384
        )
        assertEquals(2, WritingRepository(false, lazy { highZhipuApi }).grade(essay, draft).corrections.size)
        assertFalse(zhipuSawThinkingField)
        assertEquals(16384, zhipuMaxTokens)

        // 3. AUTO mode on Kimi (Moonshot) sets reasoning_effort=low and omits temperature.
        var kimiEffort: String? = null
        var kimiHasTemperature = false
        val kimiClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            kimiEffort = body["reasoning_effort"]?.jsonPrimitive?.contentOrNull
            kimiHasTemperature = "temperature" in body
            val envelope = """{"choices":[{"finish_reason":"stop","message":{"content":"OK"}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(envelope.toResponseBody()).build()
        }.build()
        val kimiApi = ChatWritingApi(
            baseUrl = "https://api.moonshot.cn/v1/",
            apiKey = "kimi-key",
            model = "kimi-k3.1-pro",
            client = kimiClient,
            reasoningMode = AiReasoningMode.AUTO
        )
        val kimiReply = kimiApi.testConnection()
        assertTrue(kimiReply.contains("连接成功") && kimiReply.contains("kimi-k3.1-pro"))
        assertEquals("low", kimiEffort)
        assertFalse(kimiHasTemperature)
    }

    @Test fun qwenUrlWithGlmModelNeverJumpsToZhipuAndCustomProvidersModelsWork() {
        val qwenWithGlm = AiConfig(
            enabled = true,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/",
            apiKey = "sk-qwen-key",
            model = "glm-5.4"
        )
        assertEquals("qwen", providerIdForEndpoint(qwenWithGlm.baseUrl, qwenWithGlm.model))
        assertEquals("qwen", qwenWithGlm.matchedProviderPreset().id)

        // Add glm-5.4 as a saved custom model under Qwen, then add a custom relay provider.
        val withCustomModel = qwenWithGlm.addCustomModel("qwen", "glm-5.4", "百炼 GLM-5.4", "阿里云百炼托管")
        assertTrue(withCustomModel.isCustomModel("qwen", "glm-5.4"))
        assertTrue(withCustomModel.allProviderPresets().first { it.id == "qwen" }.models.any { it.id == "glm-5.4" })

        val withRelay = withCustomModel.addCustomProvider("我的中转站", "https://relay.example.invalid/v1/", "deepseek-r1")
        val relayPreset = withRelay.matchedProviderPreset()
        assertEquals("我的中转站", relayPreset.name)
        assertEquals("", withRelay.apiKey) // Switching to new origin never carries Qwen's key.

        val relaySaved = withRelay.copy(apiKey = "sk-relay-123")
        val backToQwen = relaySaved.switchToProvider(relaySaved.allProviderPresets().first { it.id == "qwen" })
        assertEquals("sk-qwen-key", backToQwen.apiKey)
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1/", backToQwen.baseUrl)

        val backToRelay = backToQwen.switchToProvider(backToQwen.allProviderPresets().first { it.id == relayPreset.id })
        assertEquals("sk-relay-123", backToRelay.apiKey)

        val removedModel = backToRelay.removeCustomModel("qwen", "glm-5.4")
        assertFalse(removedModel.isCustomModel("qwen", "glm-5.4"))
        val removedProvider = removedModel.removeCustomProvider(relayPreset.id)
        assertTrue(removedProvider.customProviders.none { it.id == relayPreset.id })
        assertTrue(removedProvider.savedProviders.values.none { it.apiKey == "sk-relay-123" })
        assertEquals("", relaySaved.addCustomProvider("同站点不同接口", "https://relay.example.invalid/v2/", "test").apiKey)
    }

    @Test fun perModelPresetParameterOverridesApplyIndependentlyAndReset() = runBlocking {
        val base = AiConfig(
            enabled = true,
            baseUrl = "https://api.openai.com/v1/",
            apiKey = "sk-test",
            model = "gpt-6.3-astra",
            reasoningMode = AiReasoningMode.AUTO,
            explainMaxTokens = 4096,
            gradeMaxTokens = 8192
        )
        val customized = base.withModelOverride(
            "openai",
            "gpt-6.3-astra",
            ModelParamOverride(
                reasoningMode = AiReasoningMode.HIGH,
                explainMaxTokens = 6000,
                gradeMaxTokens = 12000,
                temperature = 0.35,
                topP = 0.85,
                autoContinueOnTruncate = false
            )
        )
        assertTrue(customized.hasModelOverride("openai", "gpt-6.3-astra"))
        assertFalse(customized.hasModelOverride("openai", "gpt-6.2-sol"))

        val astraParams = customized.effectiveParamsFor()
        assertEquals(AiReasoningMode.HIGH, astraParams.reasoningMode)
        assertEquals(6000, astraParams.explainMaxTokens)
        assertEquals(12000, astraParams.gradeMaxTokens)
        assertEquals(0.35, astraParams.temperature!!, 1e-6)
        assertEquals(0.85, astraParams.topP!!, 1e-6)
        assertFalse(astraParams.autoContinueOnTruncate)

        // Switching to another model falls back to global defaults.
        val solParams = customized.copy(model = "gpt-6.2-sol").effectiveParamsFor()
        assertEquals(AiReasoningMode.AUTO, solParams.reasoningMode)
        assertEquals(4096, solParams.explainMaxTokens)
        assertNull(solParams.temperature)
        assertNull(solParams.topP)
        assertTrue(solParams.autoContinueOnTruncate)

        // The saved values survive switching, but Astra rejects sampling overrides.
        var sentTemp: Double? = null
        var sentTopP: Double? = null
        var sentMaxTokens = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body!!.writeTo(buf)
            val body = Json.parseToJsonElement(buf.readUtf8()).jsonObject
            sentTemp = body["temperature"]?.jsonPrimitive?.doubleOrNull
            sentTopP = body["top_p"]?.jsonPrimitive?.doubleOrNull
            sentMaxTokens = body["max_completion_tokens"]?.jsonPrimitive?.int ?: 0
            val env = """{"choices":[{"finish_reason":"stop","message":{"content":"解析完成"}}]}"""
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(env.toResponseBody()).build()
        }.build()
        val api = ChatWritingApi(
            baseUrl = customized.baseUrl,
            apiKey = customized.apiKey,
            model = customized.model,
            client = client,
            reasoningMode = astraParams.reasoningMode,
            explainMaxTokens = astraParams.explainMaxTokens,
            gradeMaxTokens = astraParams.gradeMaxTokens,
            autoContinueOnTruncate = astraParams.autoContinueOnTruncate,
            temperature = astraParams.temperature,
            topP = astraParams.topP
        )
        assertEquals("解析完成", api.explainQuestion("q", "sys"))
        assertNull(sentTemp)
        assertNull(sentTopP)
        assertEquals(6000, sentMaxTokens)

        val reset = customized.resetModelOverride("openai", "gpt-6.3-astra")
        assertFalse(reset.hasModelOverride("openai", "gpt-6.3-astra"))
        assertNull(reset.effectiveParamsFor().temperature)
    }
}
