package com.anonenglish.app

import androidx.compose.ui.test.*
import com.anonenglish.app.model.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w392dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudyExamFlowTest : StudyFlowTestBase() {

    @Test fun resumeFromHomeKeepsPassageAndMovesToFirstUnanswered() {
        await("听说读写").performClick()
        await("点词查义/发音", true)
        ui.onNodeWithTag("skillReadingNext").performClick()
        val list = ui.onNodeWithTag("skillReadingList")
        list.performScrollToNode(hasTestTag("skill_r_51_A"))
        ui.onNodeWithTag("skill_r_51_A").performClick()
        await("已存 1", true)
        await("今日学习").performClick()
        await("继续上次练习 · 精读第 2 篇").performScrollTo()
        capture("home-resume")
        ui.onNodeWithTag("recentPractice").performClick()
        await("2/20", true)
        ui.waitUntil(10000) { ui.onAllNodesWithTag("skill_r_52_A").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("skill_r_52_A").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("skill_r_51_A"))
        ui.onNodeWithTag("skill_r_51_A").assertIsSelected()
        await("听力精听").performClick()
        await("原声")
        val audio = ui.onNodeWithTag("skillListeningList")
        audio.performScrollToNode(hasTestTag("skill_l_1_B"))
        ui.onNodeWithTag("skill_l_1_B").performClick()
        await("已存 1", true)
        await("今日学习").performClick()
        await("继续上次练习 · 真题精听").performScrollTo()
        ui.onNodeWithTag("recentPractice").performClick()
        await("听力精听").assertIsSelected()
        ui.waitUntil(10000) { ui.onAllNodesWithTag("skill_l_2_A").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("skill_l_2_A").assertIsDisplayed()
    }

    @Test fun savedReadingExamCanResume() {
        await("去刷真题").performScrollTo().performClick()
        await("真题模考与专项")
        ui.onAllNodesWithText("阅读笔试").onFirst().performClick()
        await("交卷阅卷")
        ui.onNodeWithTag("bankedList").performScrollToNode(hasTestTag("blank_26"))
        ui.onNodeWithTag("blank_26").performClick()
        ui.onNodeWithTag("wb_A").performClick()
        await("完成").performClick()
        await("长篇匹配 0/10").performClick()
        ui.onNodeWithContentDescription("返回真题中心").performClick()
        await("保存并退出").performClick()
        await("真题模考与专项")
        val app = ui.activity.application as AnonApplication
        val model = ui.runOnIdle {
            androidx.lifecycle.ViewModelProvider(ui.activity)[com.anonenglish.app.viewmodel.LibraryViewModel::class.java]
        }
        org.junit.Assert.assertSame(app, model.getApplication<AnonApplication>())
        val draft = kotlinx.coroutines.runBlocking { app.library.export().drafts.single() }
        org.junit.Assert.assertEquals("MATCHING", draft.tab)
        await("继续作答").assertIsDisplayed()
        capture("resume")
        await("继续作答").performClick()
        await("选词填空 1/10")
        ui.onNodeWithTag("matchingSplitSwitch").assertIsDisplayed()
        ui.onNodeWithTag("submitExam").performClick()
        await("立即交卷").performClick()
        await("本次阅卷成绩")
        await("返回").performClick()
        await("练习记录").performClick()
        await("打开错题本").performClick()
        await("每日重练").assertIsDisplayed()
        await("重做这道题")
        capture("review")
        await("重做这道题").performClick()
        await("核对答案").performScrollTo().assertIsNotEnabled()
    }

    @Test fun lookupBookmarkAndListen() {
        await("开始背词")
        await("听说读写").performClick()
        await("阅读精读").assertIsSelected()
        await("入门示例").performClick()
        val title = await("A Second Life for a Lamp")
        capture("reading")
        title.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .94f, height * .5f)) }
        await("灯，台灯").assertIsDisplayed()
        ui.onNodeWithContentDescription("朗读 Lamp").assertExists()
        await("加入生词本").performClick()
        await("已加入四级生词本").assertIsNotEnabled()
        ui.onNodeWithContentDescription("关闭释义").performClick()
        await("我的").performClick()
        await("手动收藏").assertIsDisplayed()
        await("lamp").assertIsDisplayed()
    }

    @Test fun analyseAndSwitchModes() {
        await("开始背词")
        await("听说读写").performClick()
        await("入门示例").performClick()
        await("拆解").performScrollTo().performClick()
        await("主语").performScrollTo().assertIsDisplayed()
        await("handed / invited").assertExists()
        ui.onNodeWithTag("passage").performScrollToIndex(3)
        capture("analysis")
        ui.onNodeWithTag("passage").performScrollToIndex(11)
        await("Now, whenever", true).assertIsDisplayed()
        await("02   街角的树荫").performClick()
        await("The Longer Way Home").assertIsDisplayed()
        await("离线逐句精听").performClick()
        await("盲听").assertIsSelected()
        ui.onNodeWithText("Why would", substring = true).assertDoesNotExist()
        await("0.75×").performClick().assertIsSelected()
        await("单句循环").performClick()
        await("纯英文").performClick()
        await("Why would", true).assertIsDisplayed()
        ui.onNodeWithText("大热天", substring = true).assertDoesNotExist()
        repeat(2) { ui.onNodeWithContentDescription("下一句").performClick() }
        await("中英对照").performClick()
        await("However,", true).assertIsDisplayed()
        await("然而，一群", true).assertIsDisplayed()
        capture("listening")
    }

    @Test fun skillsScreenRealReadingAndListeningWithCompletionGuard() {
        await("开始背词")
        await("听说读写").performClick()
        await("阅读精读").assertIsSelected()
        await("点词查义/发音", true).assertIsDisplayed()
        ui.onNodeWithTag("skillReadingList").performScrollToNode(hasTestTag("skillReadingSubmit"))
        ui.onNodeWithTag("skillReadingSubmit").performClick()
        await("尚未作答任何题目").assertIsDisplayed()
        await("继续作答").performClick()
        ui.onNodeWithTag("skillReadingList").performScrollToNode(hasTestTag("skill_r_46_A"))
        ui.onNodeWithTag("skill_r_46_A").performClick()
        await("已存 1", true)
        await("听力精听").performClick()
        await("原声")
        await("阅读精读").performClick()
        await("已存 1", true)
        ui.onNodeWithTag("skillReadingList").performScrollToNode(hasTestTag("skillReadingSubmit"))
        ui.onNodeWithTag("skillReadingSubmit").performClick()
        ui.onNodeWithTag("skillReadingList").performScrollToIndex(0)
        await("本篇核对完成 · 已记入已完成").assertIsDisplayed()
        ui.onNodeWithTag("skillReadingList").performScrollToNode(hasTestTag("skillExplain_46"))
        ui.onNodeWithTag("skillExplain_46").assertExists()
        ui.onNodeWithTag("skillReadingNext").performClick()
        await("2/20", true).assertIsDisplayed()
        await("听力精听").performClick()
        await("原声").assertIsDisplayed()
        await("轻降噪").assertIsDisplayed()
        ui.onNodeWithTag("skillListeningNext").performClick()
        await("2/7", true).assertIsDisplayed()
    }

    @Test fun takeReadingMockExamAndReviewHistory() {
        await("去刷真题").performScrollTo().performClick()
        await("真题模考与专项").assertIsDisplayed()
        await("四级近年真题库 · 共 10 套").assertIsDisplayed()
        capture("exam-hub")
        await("专项练习").performClick()
        await("仔细阅读").assertIsDisplayed()
        await("模拟考试").performClick()
        ui.onAllNodesWithText("阅读笔试").onFirst().performClick()
        await("交卷阅卷").assertIsDisplayed()
        ui.onNodeWithTag("bankedList").performScrollToNode(hasTestTag("blank_26"))
        ui.onNodeWithTag("blank_26").performClick()
        ui.onNodeWithTag("wb_A").performClick()
        await("完成").performClick()
        await("长篇匹配 0/10").performClick()
        ui.onNodeWithTag("matchingSplitSwitch").assertIsDisplayed().performClick()
        await("Paragraph A").assertIsDisplayed()
        await("36.", partial = true).assertIsDisplayed()
        capture("exam-matching-split")
        ui.onNodeWithTag("submitExam").performClick()
        await("立即交卷").performClick()
        await("本次阅卷成绩").assertIsDisplayed()
        capture("exam-result")
        val list = ui.onNodeWithTag("matchingReview")
        list.performScrollToNode(hasText("答案解析"))
        await("答案解析")
        list.performScrollToIndex(0)
        ui.onNodeWithText("返回").performClick()
        await("练习记录").performClick()
        await("复盘答案").assertIsDisplayed().performClick()
        await("历史练习复盘").assertIsDisplayed()
        await("再练一遍").performClick()
        // Blank submission previews answers without recording a completed attempt.
        ui.onNodeWithTag("submitExam").performClick()
        await("尚未作答任何题目").assertIsDisplayed()
        await("仅看解析").performClick()
        await("本次未作答题目", true).assertIsDisplayed()
        await("再练一遍").performClick()
        ui.onNodeWithTag("bankedList").performScrollToNode(hasTestTag("blank_26"))
        ui.onNodeWithTag("blank_26").performClick()
        ui.onNodeWithTag("wb_B").performClick()
        await("完成").performClick()
        ui.onNodeWithTag("submitExam").performClick()
        await("立即交卷").performClick()
        await("本次阅卷成绩")
        await("返回").performClick()
        await("练习记录").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("复盘答案").fetchSemanticsNodes().size == 2 }
    }

    @Test fun skillsScreenReadingMistakeSyncsToGlobalReviewNotebook() {
        await("听说读写").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("skillReadingList").fetchSemanticsNodes().isNotEmpty() }
        val list = ui.onNodeWithTag("skillReadingList")
        // Pick an intentionally wrong option on question 46 (or first careful question of daily reading).
        val app = ui.activity.application as AnonApplication
        val papers = app.repository.examPapers(Level.CET4)
        val firstQ = papers.first().careful.first().questions.first()
        val tagPrefix = "skill_r_"
        list.performScrollToNode(hasTestTag("skillReadingSubmit"))
        // Scroll back to find the first question option and select a wrong choice using the actual displayed paper.
        list.performScrollToIndex(1)
        val displayedNo = (46..55).firstOrNull { no ->
            ui.onAllNodesWithTag("${tagPrefix}${no}_A").fetchSemanticsNodes().isNotEmpty()
        }
        val targetNo = displayedNo ?: firstQ.no
        val actualPaper = papers.firstOrNull { p -> p.allCarefulQuestions.any { it.no == targetNo } } ?: papers.first()
        val actualQ = actualPaper.allCarefulQuestions.first { it.no == targetNo }
        val chosenWrong = listOf("A", "B", "C", "D").first { !it.equals(actualQ.answer, ignoreCase = true) }
        list.performScrollToNode(hasTestTag("${tagPrefix}${targetNo}_$chosenWrong"))
        ui.onNodeWithTag("${tagPrefix}${targetNo}_$chosenWrong").performClick()
        list.performScrollToNode(hasTestTag("skillReadingSubmit"))
        ui.onNodeWithTag("skillReadingSubmit").performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodesWithTag("skillReadingOpenReview").fetchSemanticsNodes().isNotEmpty()
        }
        await("自动同步至全局「错题本」", partial = true).assertIsDisplayed()
        ui.onNodeWithTag("skillReadingOpenReview").performClick()
        await("四级错题本 · 1 题").assertIsDisplayed()
        await("重做这道题").assertIsDisplayed()
    }
}
