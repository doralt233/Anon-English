package com.anonenglish.app

import androidx.compose.ui.test.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w392dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudySettingsFlowTest : StudyFlowTestBase() {

    @Test fun profileAndDownloadConfirmation() {
        await("我的").performClick()
        await("今日还未打卡")
        capture("my-profile")
        await("设置").performClick()
        await("外观与显示")
        capture("settings-hub")
        await("真题听力离线缓存").performScrollTo().performClick()
        await("已缓存 0 / 14", true)
        capture("audio-cache")
        ui.onNodeWithTag("downloadAllListening").performScrollTo().performClick()
        await("仅在 Wi-Fi 下下载").assertIsDisplayed()
        await("预计需要", true).assertIsDisplayed()
        capture("audio-confirm")
        await("取消").performClick()
        await("已缓存 0 / 14", true)
    }

    @Test fun changingProviderClearsPreviousKey() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("AI 服务与学习助手")
        ui.onNodeWithTag("aiApiKey").performScrollTo().performTextInput("test-only")
        await("Google Gemini").performScrollTo().performClick()
        ui.onNodeWithTag("aiApiKey").performScrollTo().assertTextContains("")
    }

    @Test fun configureAiSettingsAndReflectInWriting() {
        await("开始背词")
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("AI 服务与学习助手").assertIsDisplayed()
        ui.onNodeWithTag("aiEnabledSwitch").performScrollTo().performClick()
        await("Google Gemini").performScrollTo().performClick()
        ui.onNodeWithTag("aiModelChip_gemini-4-carbon").performScrollTo().performClick()
        ui.onNodeWithTag("aiApiKey").performScrollTo().performTextInput("sk-test-gemini-4")
        capture("settings-ai")
        ui.onNodeWithTag("saveAiConfig").performClick()
        // Saving returns to Settings hub (parent level), not directly out of Settings.
        ui.onNodeWithTag("settingsEntry_ai").assertIsDisplayed()
        ui.onNodeWithTag("settingsBack").performClick()
        await("听说读写").performClick()
        await("写作/翻译练手").performClick()
        await("AI · gemini-4-carbon").assertIsDisplayed()
        capture("writing-ai-badge")
    }

    @Test fun perProviderLocalApiKeyStorageAndToggleInSettings() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("AI 服务与学习助手").assertIsDisplayed()
        val emptyEditable = SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText,
            androidx.compose.ui.text.AnnotatedString("")
        )
        ui.onNodeWithTag("aiApiKey").performScrollTo()
        ui.onNodeWithTag("aiRevealKey", useUnmergedTree = true).performClick()
        await("隐藏")
        ui.onNodeWithTag("aiApiKey").performScrollTo().performTextInput("sk-openai-local")
        await("Google Gemini").performScrollTo().performClick()
        ui.onNodeWithTag("aiApiKey").performScrollTo().assert(emptyEditable)
        ui.onNodeWithTag("aiApiKey").performTextInput("AIza-gemini-local")
        await("OpenAI").performScrollTo().performClick()
        ui.onNodeWithTag("aiApiKey").performScrollTo()
        ui.onNodeWithTag("aiRevealKey", useUnmergedTree = true).performClick()
        ui.onNodeWithTag("aiApiKey").assertTextContains("sk-openai-local")
        await("Google Gemini").performScrollTo().performClick()
        ui.onNodeWithTag("aiApiKey").performScrollTo()
        ui.onNodeWithTag("aiRevealKey", useUnmergedTree = true).performClick()
        ui.onNodeWithTag("aiApiKey").assertTextContains("AIza-gemini-local")
        ui.onNodeWithTag("aiSaveProviderKeysSwitch").performScrollTo().performClick()
        await("OpenAI").performScrollTo().performClick()
        ui.onNodeWithTag("aiApiKey").performScrollTo().assert(emptyEditable)
    }

    @Test fun chooseHostedKimiWithoutLeavingRouterOrBailian() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("OpenRouter").performScrollTo().performClick()
        ui.onNodeWithTag("filterKimi").performScrollTo().performClick()
        ui.onNodeWithTag("aiModelChip_openai/gpt-4o-mini").assertDoesNotExist()
        ui.onNodeWithTag("aiModelChip_moonshotai/kimi-k3.1-pro").performScrollTo().performClick()
        ui.onNodeWithTag("modelSelectionNotice").performScrollTo().assertTextContains("1.0", substring = true)
        ui.onNodeWithTag("aiBaseUrl").performScrollTo().assertTextContains("openrouter.ai", substring = true)
        ui.onNodeWithTag("aiModel").performScrollTo().assertTextContains("moonshotai/kimi-k3.1-pro")
        await("通义千问 Qwen").performScrollTo().performClick()
        ui.onNodeWithTag("filterKimi").performScrollTo().performClick()
        ui.onNodeWithTag("aiModelChip_kimi/kimi-k3.1-pro").performScrollTo().performClick()
        ui.onNodeWithTag("modelSelectionNotice").performScrollTo().assertTextContains("始终开启思考", substring = true)
        ui.onNodeWithTag("modelListSearch").performScrollTo()
        capture("bailian-kimi")
        ui.onNodeWithTag("aiBaseUrl").performScrollTo().assertTextContains("dashscope.aliyuncs.com", substring = true)
        ui.onNodeWithTag("aiModel").performScrollTo().assertTextContains("kimi/kimi-k3.1-pro")
        ui.onNodeWithTag("saveAiConfig").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        ui.onNodeWithTag("aiModelChip_qwen4-max").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("aiModel").performScrollTo().assertTextContains("kimi/kimi-k3.1-pro")
    }

    @Test fun manualTokenEntryDoesNotJumpAndRouterLimitsDoNotOverwriteGlobalSettings() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("OpenRouter").performScrollTo().performClick()
        ui.onNodeWithTag("aiModelChip_openai/gpt-4o-mini").performScrollTo().performClick()
        ui.onNodeWithTag("modelScope_GLOBAL").performScrollTo().performClick()
        val grade = ui.onNodeWithTag("gradeTokenInput").performScrollTo()
        grade.performTextClearance()
        grade.performTextInput("3")
        grade.assertTextContains("3")
        grade.performTextInput("2768")
        grade.assertTextContains("32768")
        ui.onNodeWithTag("modelEffectiveTokens").performScrollTo().assertTextContains("批改 16384", substring = true)
        ui.onNodeWithTag("modelAdjustmentNotice").performScrollTo().assertTextContains("16384", substring = true)
        ui.onNodeWithTag("modelScope_MODEL").performScrollTo().performClick()
        capture("router-budget")
        ui.onNodeWithTag("saveAiConfig").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        ui.onNodeWithTag("modelEffectiveTokens").performScrollTo().assertTextContains("批改 16384", substring = true)
        await("通义千问 Qwen").performScrollTo().performClick()
        ui.onNodeWithTag("modelEffectiveTokens").performScrollTo().assertTextContains("批改 32768", substring = true)
        ui.onNodeWithTag("modelAdjustmentNotice").assertDoesNotExist()
    }

    @Test fun kimiExplainsFixedTemperatureAndKeepsGlobalValueAcrossSaveAndReopen() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("月之暗面 Kimi").performScrollTo().performClick()
        ui.onNodeWithTag("modelScope_GLOBAL").performScrollTo().performClick()
        ui.onNodeWithTag("modelTempInput").performScrollTo().performTextReplacement("0.7")
        ui.onNodeWithTag("modelAdjustmentNotice").performScrollTo()
            .assertTextContains("全局温度 0.7，Kimi 要求 1.0，本次使用 1.0", substring = true)
        ui.onNodeWithTag("modelScope_MODEL").performScrollTo().performClick()
        ui.onNodeWithTag("modelTempInput").assertDoesNotExist()
        ui.onNodeWithTag("modelTopPInput").assertDoesNotExist()
        ui.onNodeWithTag("modelEffectiveSettings").performScrollTo().assertTextContains("Top P 0.95", substring = true)
        capture("kimi-settings")
        ui.onNodeWithTag("saveAiConfig").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        ui.onNodeWithTag("modelSelectionNotice").performScrollTo().assertTextContains("本次使用 1.0", substring = true)
        await("通义千问 Qwen").performScrollTo().performClick()
        ui.onNodeWithTag("modelEffectiveSettings").performScrollTo().assertTextContains("温度 0.7", substring = true)
        ui.onNodeWithTag("modelAdjustmentNotice").assertDoesNotExist()
        ui.onNodeWithTag("modelScope_GLOBAL").performScrollTo().performClick()
        ui.onNodeWithTag("modelTempInput").performScrollTo().assertTextContains("0.7")
    }

    @Test fun customProviderAndModelInAiSettingsKeepsQwenUrl() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("AI 服务与学习助手").assertIsDisplayed()
        await("通义千问 Qwen").performScrollTo().performClick()
        ui.onNodeWithTag("aiModel").performScrollTo().performTextReplacement("glm-5.4")
        ui.onNodeWithTag("aiQuickSaveModel", useUnmergedTree = true).performClick()
        ui.onNodeWithTag("aiModelChip_glm-5.4").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("aiBaseUrl").performScrollTo().assertTextContains("dashscope.aliyuncs.com", substring = true)
        ui.onNodeWithTag("saveAiConfig").performClick()
        // Re-open AI settings from Settings hub: must remain on 通义千问 Qwen (NOT Zhipu) with glm-5.4 preserved.
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        ui.onNodeWithTag("aiModelChip_glm-5.4").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("aiModelChip_qwen4-max").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("aiBaseUrl").performScrollTo().assertTextContains("dashscope.aliyuncs.com", substring = true)
    }

    @Test fun prepareDailyWordAudioNeedsExplicitConfirmationAndWifi() {
        await("开始背词")
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_audio").performScrollTo().performClick()
        await("已缓存 0 / 10 词").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("audioList_1").performScrollTo().performClick()
        await("生词本还没有可缓存的单词").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("audioList_0").performClick()
        await("已缓存 0 / 10 词").performScrollTo()
        ui.onNodeWithTag("cacheWordAudio").performScrollTo().performClick()
        await("逐个发送 10 个英文词条", true).assertIsDisplayed()
        ui.onNodeWithTag("confirmWordAudio").performClick()
        await("请连接 Wi-Fi 后继续", true).performScrollTo().assertIsDisplayed()
        capture("offline-words")
        ui.onNodeWithTag("toggleOnlinePronunciation").performScrollTo().performClick()
        ui.onNodeWithTag("cacheWordAudio").assertDoesNotExist()
    }

    @Test fun settingsHierarchicalBackCustomVoiceSourceAndListeningCache() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_audio").performScrollTo().performClick()
        await("在线发音源选择与自定义").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("addCustomVoiceSource").performScrollTo().performClick()
        ui.onNodeWithTag("customVoiceName").performScrollTo().performTextInput("自建美英源")
        ui.onNodeWithTag("customVoiceUsUrl").performScrollTo().performTextInput("https://voice.example.com/tts?lang={locale}&q={text}")
        ui.onNodeWithTag("saveCustomVoiceSource").performScrollTo().performClick()
        await("自建美英源").performScrollTo().assertIsDisplayed()

        // Navigate deeper into listening cache from audio settings; back must pop one level at a time.
        await("管理真题听力离线缓存").performScrollTo().performClick()
        await("四级 (7套)").assertIsDisplayed()
        await("六级 (7套)").assertIsDisplayed()
        ui.onNodeWithTag("settingsBack").performClick()
        await("语音与发音源").assertIsDisplayed()
        await("在线发音源选择与自定义").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("settingsBack").performClick()
        ui.onNodeWithTag("settingsEntry_listening_cache").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("settingsBack").performClick()
        await("学习日历").assertIsDisplayed()
    }
}
