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
