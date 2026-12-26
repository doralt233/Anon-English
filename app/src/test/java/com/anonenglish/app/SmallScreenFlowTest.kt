package com.anonenglish.app

import androidx.compose.ui.test.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SmallScreenFlowTest : StudyFlowTestBase() {

    @Test fun largeTextListeningKeepsQuestionsReachable() = checkListeningViewport(130, "small-listening")

    @Test
    @Config(qualifiers = "zh-rCN-w800dp-h360dp-land-night-xhdpi")
    fun landscapeListeningKeepsQuestionsReachable() = checkListeningViewport(100, "wide-listening")

    private fun checkListeningViewport(size: Int, picture: String) {
        ui.runOnIdle {
            androidx.lifecycle.ViewModelProvider(ui.activity)[com.anonenglish.app.viewmodel.LibraryViewModel::class.java]
                .appearance(com.anonenglish.app.ui.theme.ReadingStyle(size = size))
        }
        await("听说读写").performClick()
        await("听力精听").performClick()
        await("原声")
        val list = ui.onNodeWithTag("skillListeningList")
        val height = list.fetchSemanticsNode().boundsInWindow.height / ui.activity.resources.displayMetrics.density
        check(height >= 110) { "Listening viewport too small at $height dp" }
        for (no in listOf(1, 25)) {
            val tag = "skill_l_${no}_B"
            list.performScrollToNode(hasTestTag(tag))
            ui.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
            ui.onNodeWithTag(tag).assertIsSelected()
            if (no == 1) capture(picture)
        }
        list.performScrollToNode(hasTestTag("skillListeningSubmit"))
        ui.onNodeWithTag("skillListeningSubmit").performScrollTo().assertIsDisplayed().performClick()
        await("本套听力核对完成", true).assertExists()
    }

    @Test fun smallPractice() {
        await("开始背词").performClick()
        await("阶梯训练").performClick()
        await("四级词库").performScrollTo().performClick()
        await("组合拼写").performScrollTo().performClick()
        await("重新组合").performScrollTo().assertIsDisplayed()

        await("补全字母").performScrollTo().performClick()
        await("输入完整单词").performScrollTo().assertIsDisplayed()
        capture("fill")
    }

    @Test fun spellingOnSmallPhone() {
        await("六级").performClick()
        await("开始背词").performScrollTo().performClick()
        await("选词默写").assertIsDisplayed().performClick()
        await("获得，习得").assertIsDisplayed()
        await("默写").performClick()
        val field = ui.onNodeWithTag("spelling")
        field.performScrollTo().performClick()
        val bottom = ui.runOnIdle {
            val view = ui.activity.window.decorView
            view.dispatchApplyWindowInsets(android.view.WindowInsets.Builder()
                .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, 500))
                .setVisible(android.view.WindowInsets.Type.ime(), true).build())
            view.height - 500
        }
        field.performTextInput("aquire")
        val action = await("检查拼写").assertIsDisplayed()
        capture("small-drill")
        check(action.fetchSemanticsNode().boundsInWindow.bottom <= bottom + 1)
        field.assertIsDisplayed().performImeAction()
        await("再记一次").assertExists()
        await("你的拼写  aquire").assertExists()
        await("acquire  ·  获得，习得").assertExists()
    }

    @Test fun writingActionStaysAboveIme() {
        await("开始背词")
        await("听说读写").performClick()
        await("写作/翻译练手").performClick()
        val field = ui.onNodeWithTag("draft")
        field.performScrollTo().performClick()
        val keyboard = 500
        val bottom = ui.runOnIdle {
            val view = ui.activity.window.decorView
            val insets = android.view.WindowInsets.Builder().setInsets(android.view.WindowInsets.Type.ime(),
                android.graphics.Insets.of(0, 0, 0, keyboard)).setVisible(android.view.WindowInsets.Type.ime(), true).build()
            view.dispatchApplyWindowInsets(insets)
            view.height - keyboard
        }
        field.performTextInput("I can read here.\nWe should opens the library.")
        await("已写 9 词")
        val action = await("AI 批改").assertIsEnabled().assertIsDisplayed()
        capture("ime")
        check(action.fetchSemanticsNode().boundsInWindow.bottom <= bottom + 1)
        field.assertIsDisplayed()
    }

    @Test fun examNoiseSelectorPersists() {
        await("去刷真题").performScrollTo().performClick()
        await("专项练习").performClick()
        ui.onNodeWithTag("examHubList").performScrollToNode(hasText("听力真题"))
        await("听力真题").performClick()
        val preview = "25 题真题原声 · 分组精听作答"
        ui.waitUntil(10000) { ui.onAllNodesWithText(preview).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText(preview).onFirst().performScrollTo().performClick()
        await("轻降噪").assertIsDisplayed()
        await("原声").performClick()
        await("强降噪").assertIsDisplayed().performClick()
        ui.waitForIdle()
        val player = com.anonenglish.app.ui.ExamAudioPlayer(ui.activity)
        check(player.state.value.noise == com.anonenglish.app.ui.NoiseMode.STRONG)
        player.release()
        capture("noise")
    }

    @Test fun smallPhoneCanScrollAndStart() {
        await("开始背词")
        capture("small")
        await("听说读写").performClick()
        await("入门示例").performClick()
        await("离线逐句精听").performClick()
        await("中英对照").performScrollTo().performClick()
        await("中英对照").performScrollTo()
        capture("small-audio")
        await("0.75×").performScrollTo().performClick().assertIsSelected()
        await("今日学习").performClick()
        await("开始背词").performScrollTo().assertIsDisplayed().performClick()
        await("improve")
        await("模糊").assertIsDisplayed().performClick()
        await("记忆提示", true).performScrollTo().assertIsDisplayed()
        await("下一个").assertIsDisplayed().performClick()
        await("choice")
        await("今日学习").performClick()
        await("继续背词").performScrollTo().assertIsDisplayed()
    }

    @Test fun smallScreenExamAndSettingsAreReachable() {
        await("去刷真题").performScrollTo().performClick()
        await("真题模考与专项")
        ui.onNodeWithTag("examHubList").performScrollToNode(hasText("阅读笔试"))
        ui.onAllNodesWithText("阅读笔试").onFirst().performClick()
        await("交卷阅卷").assertIsDisplayed()
        ui.onNodeWithTag("submitExam").assertIsDisplayed()
        capture("narrow-exam")
        ui.onNodeWithContentDescription("返回真题中心").performClick()
        await("真题模考与专项")
        ui.onNodeWithContentDescription("返回").performClick()
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("AI 服务与学习助手")
        ui.onNodeWithTag("aiApiKey").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("saveAiConfig").assertIsDisplayed()
        capture("narrow-ai")
    }
}
