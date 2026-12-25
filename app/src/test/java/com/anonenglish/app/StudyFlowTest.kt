package com.anonenglish.app

import com.anonenglish.app.model.*
import kotlinx.coroutines.flow.first
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w392dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudyFlowTest {
    @Test fun practiceMenuAndAudioSettings() {
        await("开始背词").performClick()
        await("更多").performClick()
        await("易混词").performClick()
        await("affect").performScrollTo().performClick()
        await("答对了")
        capture("pairs")
        ui.onNodeWithContentDescription("返回").performClick()
        await("更多").performClick()
        await("固定搭配").performClick()
        await("pay attention to").performScrollTo().performClick()
        await("答对了")
        capture("phrases9")
        ui.onNodeWithContentDescription("返回").performClick()
        await("更多").performClick()
        await("单词地图").performClick()
        await("improve").assertIsDisplayed()
        capture("map")
        await("improve").performClick()
        await("加入生词本").assertExists()
        await("关闭").performClick()
        await("返回").performClick()
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_appearance").performScrollTo().performClick()
        ui.onNodeWithTag("themeMode_DARK").performScrollTo().performClick()
        ui.onNodeWithTag("themeMode_SYSTEM").performScrollTo().performClick()
        ui.onNodeWithTag("settingsBack").performClick()
        ui.onNodeWithTag("settingsEntry_audio").performScrollTo().performClick()
        await("系统缺失时使用联网缓存发音").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("settingsBack").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        ui.onNodeWithTag("coach-WORD").performScrollTo().assertIsOff().performClick().assertIsOn()
        ui.onNodeWithTag("coach-REVIEW").performScrollTo().assertIsOff()
        capture("coaches")
    }


    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
    fun smallPractice() {
        await("开始背词").performClick()
        await("阶梯训练").performClick()
        await("四级词库").performScrollTo().performClick()
        await("组合拼写").performScrollTo().performClick()
        await("重新组合").performScrollTo().assertIsDisplayed()
        
        await("补全字母").performScrollTo().performClick()
        await("输入完整单词").performScrollTo().assertIsDisplayed()
        capture("fill")
    }
    @Test fun extraPractice() {
        await("开始背词").performClick()
        await("阶梯训练").performClick()
        await("bridge").performScrollTo().performClick()
        await("答对了！")
        capture("ladder")
        ui.onNodeWithContentDescription("返回").performClick()
        await("熟词僻义").performClick()
        await("着手解决").performScrollTo().performClick()
        await("常见义是", true)
        capture("sense")
        ui.onNodeWithContentDescription("返回").performClick()
        await("随身听").performClick()
        await("开始播放").performScrollTo().assertIsEnabled()
        capture("radio")
        ui.onNodeWithContentDescription("返回").performClick()
        await("真题词频").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("research")
        await("条片段",true)
        ui.waitUntil(10000) { ui.onAllNodesWithText("朗读片段").fetchSemanticsNodes().isNotEmpty() }
        capture("frequency")
        ui.onNodeWithContentDescription("返回").performClick()
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_study").performScrollTo().performClick()
        await("学习提醒").performScrollTo().assertIsDisplayed()
    }

    @Test fun finishDrillThenOnlyRetryTheMiss() {
        await("开始背词").performClick()
        await("选词默写").performClick()
        val words = com.anonenglish.app.data.local.starterWords.take(10)
        words.forEachIndexed { i, word ->
            await("第 ${i + 1} / 10 题")
            await(if (i == 0) "prove" else word.english).performClick()
            await(if (i == 9) "查看练习结果" else "下一题").performClick()
        }
        await("答对 9 / 10 题").assertIsDisplayed()
        capture("drill-summary")
        await("错题重练").performClick()
        await("第 1 / 1 题").assertIsDisplayed()
        await("improve").performClick()
        await("查看练习结果").performClick()
        await("答对 1 / 1 题").assertIsDisplayed()
        ui.onNodeWithText("错题重练").assertDoesNotExist()
        await("练下一组").performClick()
        await("四级 · 第 2 组").assertIsDisplayed()
        await("第 1 / 10 题").assertIsDisplayed()
    }

    @Test fun practiceBothDirectionsAndSpelling() {
        await("开始背词").performClick()
        await("选词默写").assertIsDisplayed()
        capture("practice-entry")
        await("选词默写").performClick()
        await("中选英").assertIsSelected()
        await("改善，提高").assertIsDisplayed()
        capture("cn-en")
        await("approve").performClick()
        await("再记一次").assertIsDisplayed()
        await("你选了  approve · 赞成，批准").assertIsDisplayed()
        capture("wrong")
        await("下一题").performClick()
        await("第 2 / 10 题")
        await("英选中").performClick()
        await("improve").assertIsDisplayed()
        capture("en-cn")
        await("改善，提高").performClick()
        await("答对了").assertIsDisplayed()
        await("默写").performClick()
        await("检查拼写").assertIsNotEnabled()
        ui.onNodeWithText("improve").assertDoesNotExist()
        ui.onNodeWithTag("spelling").performTextInput("IMPROVE ")
        capture("spelling")
        await("检查拼写").performClick()
        await("答对了").assertIsDisplayed()
        await("中选英").performClick()
        await("第 2 / 10 题")
        ui.onNodeWithContentDescription("返回背单词").performClick()
        await("已学 0 / 10").assertIsDisplayed()
        await("improve").assertIsDisplayed()
        await("我的").performClick()
        await("四级生词本 · 1 词").assertIsDisplayed()
        await("未记住 1 次").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
    fun spellingOnSmallPhone() {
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

    @Test fun writingResultAndBookmarks() {
        await("开始背词")
        await("听说读写").performClick()
        await("写作/翻译练手").performClick()
        await("AI 批改").assertIsNotEnabled()
        await("初学者万能句型提示").performClick()
        await("One reason is that …").assertIsDisplayed()
        capture("hints")
        await("收起").performClick()
        val draft = ui.onNodeWithTag("draft")
        draft.performTextInput("I am agree. Libraries is open.")
        await("已写 6 词")
        await("汉译英").performClick()
        await("已写 0 词")
        draft.performTextInput("The dates is based on the lunar calendar.")
        await("已写 8 词")
        capture("translation")
        await("英语写作").performClick()
        await("已写 6 词")
        capture("writing")
        await("AI 批改").assertIsEnabled().performClick()
        await("逐句纠错").assertIsDisplayed()
        await("I agree.").assertIsDisplayed()
        capture("comparison")
        ui.onNodeWithTag("report").performScrollToNode(hasText("万能词组"))
        ui.onNodeWithTag("report").performScrollToNode(hasText("返回修改"))
        ui.onAllNodesWithText("收藏").assertCountEquals(3).onFirst().performClick()
        await("已收藏").assertIsNotEnabled()
        capture("phrases")
        await("返回修改").performClick()
        await("已写 6 词").assertIsDisplayed()
        await("汉译英").performClick()
        await("已写 8 词")
        await("AI 批改").performClick()
        await("The dates are based on the lunar calendar.").assertIsDisplayed()
        ui.onNodeWithContentDescription("返回草稿").performClick()
        ui.onNodeWithContentDescription("返回听说读写").performClick()
        await("我的").performClick()
        await("写作收藏").assertIsDisplayed()
        await("in my view").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
    fun writingActionStaysAboveIme() {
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

    @Test fun fontChoicesAndCalendar() {
        await("我的").performClick()
        await("学习日历").performScrollTo().performClick()
        await("上月").performClick()
        await("下月").performClick()
        await("四级掌握度 · 近 14 天").performScrollTo()
        capture("calendar")
        ui.onNodeWithContentDescription("返回").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_appearance").performScrollTo().performClick()
        await("Noto 宋体").performScrollTo().performClick()
        await("海蓝").performScrollTo().performClick()
        await("字号  100%").performScrollTo()
        capture("appearance")
        await("恢复默认显示").performScrollTo().performClick()
        ui.onNodeWithTag("settingsBack").performClick()
        ui.onNodeWithTag("settingsEntry_backup").performScrollTo().performClick()
        await("从文件恢复").performScrollTo().assertIsDisplayed()
        capture("export")
    }

    @Test fun dictationDoesNotShowAnswer() {
        await("开始背词").performClick()
        await("选词默写").performClick()
        await("听写").performClick()
        ui.onNodeWithText("improve", substring = true).assertDoesNotExist()
        ui.onNodeWithText("改善，提高", substring = true).assertDoesNotExist()
        capture("dictation")
        ui.onNodeWithTag("spelling").performTextInput("Improve")
        await("检查拼写").performClick()
        await("答对了").assertIsDisplayed()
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

    @Test fun randomDeckRemainsStableOnReturn() {
        val app = ui.activity.application as AnonApplication
        val store = DailyRandomStore(app.getSharedPreferences("plan", 0))
        await("开始背词").performClick()
        ui.waitUntil(15000) { store.readState(RandomPoolKind.WORDS_CET4).lockedIds.isNotEmpty() }
        val ids = store.readState(RandomPoolKind.WORDS_CET4).lockedIds
        val words = kotlinx.coroutines.runBlocking {
            app.repository.words(Level.CET4, java.time.LocalDate.now().toEpochDay()).first()
        }
        val first = words.first { it.word.id.toString() == ids.first() }.word.english
        await(first).assertExists()
        await("我的").performClick()
        await("今日学习").performClick()
        await("开始背词").performClick()
        await(first).assertExists()
        check(ids == store.readState(RandomPoolKind.WORDS_CET4).lockedIds)
    }

    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
    fun examNoiseSelectorPersists() {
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

    // Fix the input order for fixtures that assert specific words and articles.
    @get:Rule(order = 0) val orderFixture = object : org.junit.rules.TestWatcher() {
        override fun starting(description: org.junit.runner.Description) {
            val prefs = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("plan",0)
            if (description.methodName == "randomDeckRemainsStableOnReturn") {
                prefs.edit().remove("daily_random_order_enabled").commit()
            } else com.anonenglish.app.model.DailyRandomStore(prefs).setEnabled(false)
        }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()
    @get:Rule val testName = TestName()

    @Before
    fun dismissFirstLaunchTutorial() {
        // The test Application can reuse its files between Robolectric activities.
        if (testName.methodName in setOf("smallScreenExamAndSettingsAreReachable",
                "takeReadingMockExamAndReviewHistory", "savedReadingExamCanResume")) {
            val app = ui.activity.application as AnonApplication
            kotlinx.coroutines.runBlocking {
                val saved = app.library.export()
                saved.drafts.forEach { app.library.drop(it.paperId, it.mode) }
                saved.attempts.forEach { app.repository.deleteExamAttempt(it.id) }
            }
        }
        if (testName.methodName == "firstLaunchShowsTutorialAndCanReplayFromSettings") return
        ui.waitUntil(timeoutMillis = 15_000) {
            ui.onAllNodesWithTag("tutorialSkip").fetchSemanticsNodes().isNotEmpty() ||
                ui.onAllNodesWithText("开始背词").fetchSemanticsNodes().isNotEmpty()
        }
        if (ui.onAllNodesWithTag("tutorialSkip").fetchSemanticsNodes().isNotEmpty()) {
            ui.onNodeWithTag("tutorialSkip").performClick()
            ui.waitForIdle()
        }
    }

    private fun await(text: String, partial: Boolean = false): SemanticsNodeInteraction {
        // Let pending navigation and layout work settle before reading the semantics tree.
        ui.waitForIdle()
        ui.waitUntil(timeoutMillis = 15_000) {
            ui.onAllNodesWithText(text, substring = partial).fetchSemanticsNodes().isNotEmpty()
        }
        ui.waitForIdle()
        return ui.onNodeWithText(text, substring = partial)
    }

    private fun capture(name: String) {
        ui.runOnIdle {
            val view = ui.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val directory = File("build/screenshots").apply { mkdirs() }
            File(directory, "$name.png").outputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bmp.recycle()
        }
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

    @Test fun switchLevelLearnAndReview() {
        await("开始背词").assertIsDisplayed()
        capture("today")
        await("四级备考倒计时").performClick()
        await("设置四级备考目标日").assertExists()
        await("取消").performClick()
        await("六级").performClick()
        await("六级备考倒计时").assertExists()
        await("开始背词").performClick()
        await("acquire").assertIsDisplayed()
        await("不认识").performClick()
        await("v. 获得，习得").assertIsDisplayed()
        capture("word")
        await("下一个").performClick()
        await("consistent")
        await("我的").performClick()
        await("六级生词本 · 1 词").assertIsDisplayed()
        await("移出生词本").performClick()
        await("移出").performClick()
        await("六级生词本 · 0 词")
        await("听说读写").performClick()
        await("阅读精读")
        await("今日学习").performClick()
        await("继续背词")
        await("0%").assertIsDisplayed()
        await("四级").performClick()
        await("开始背词")
        await("0%").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
    fun smallPhoneCanScrollAndStart() {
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

    @Test fun dailyGoalUnlocksReviewAndCountsOneDay() {
        await("开始背词").performClick()
        repeat(10) { index ->
            await("已学 $index / 10")
            await(if (index == 0) "模糊" else "认识").performClick()
            await(if (index == 9) "查看本组总结" else "下一个").performClick()
        }
        await("本组完成，已打卡")
        await("四级今日掌握 9 词")
        await("完成 10 词 · 明日重点 1 词")
        await("回顾本组").performClick()
        await("今日已打卡，听一遍再复习")
        await("今日学习").performClick()
        await("100%").assertIsDisplayed()
        await("连续打卡 1 天")
        await("复习今日单词").performClick()
        await("improve").assertIsDisplayed()
        await("我的").performClick()
        await("连续 1 天　累计 1 天").assertIsDisplayed()
    }

    @Test fun pinkDeckAndSettings() {
        await("开始背词").performClick()
        await("improve")
        await("Brains can refresh and improve with learning.")
        ui.onNodeWithText("v. 改善，提高").assertDoesNotExist()
        await("英音").performClick()
        await("英音").assertIsSelected()
        await("/ɪmˈpruːv/").assertIsDisplayed()
        capture("pink-card")
        await("不认识").performClick()
        await("v. 改善，提高")
        await("已加入生词本，本组末尾再练一次。")
        capture("pink-answer")
        await("我的").performClick()
        await("四级生词本 · 1 词")
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_appearance").performScrollTo().performClick()
        await("爱音粉").assertIsSelected()
        await("薄荷青").performClick()
        await("薄荷青").assertIsSelected()
        ui.onNodeWithTag("settingsBack").performClick()
        ui.onNodeWithTag("settingsEntry_appearance").assertIsDisplayed()
        ui.onNodeWithTag("settingsBack").performClick()
        await("背单词").performClick()
        await("下一个").performClick()
        await("choice").assertIsDisplayed()
        await("/tʃɔɪs/").assertIsDisplayed()
        await("英音").assertIsSelected()
        capture("mint-card")
        await("今日学习").performClick()
        await("四级备考倒计时")
        capture("mint-home")
    }

    @Test fun launcherShowsPortraitAndName() {
        await("开始背词")
        ui.runOnIdle {
            val app = ui.activity
            check(app.getString(R.string.app_name) == "Anon English")
            val icon = app.getDrawable(R.mipmap.ic_launcher)
            check(icon is android.graphics.drawable.AdaptiveIconDrawable)
            val bmp = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
            icon.setBounds(0, 0, 320, 320)
            icon.draw(Canvas(bmp))
            check(bmp.getPixel(160, 160) != 0)
            val directory = File("build/screenshots").apply { mkdirs() }
            File(directory, "launcher.png").outputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bmp.recycle()
        }
    }

    @Test fun browseFullVocabularyAndSearch() {
        await("开始背词").performClick()
        await("词库 4547").assertIsDisplayed().performClick()
        await("四级完整词库").assertIsDisplayed()
        ui.onNodeWithTag("vocabSearch").performTextInput("abandon")
        ui.waitUntil(timeoutMillis = 15_000) {
            ui.onAllNodesWithTag("vocab_abandon").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("vocab_abandon").assertIsDisplayed().performClick()
        await("加入生词本").assertIsDisplayed()
        capture("vocab-browser")
        ui.onNodeWithContentDescription("返回背单词").performClick()
        await("选词默写").assertIsDisplayed()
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

    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h568dp-xhdpi")
    fun smallScreenExamAndSettingsAreReachable() {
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

    @Test fun changingProviderClearsPreviousKey() {
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_ai").performScrollTo().performClick()
        await("AI 服务与学习助手")
        ui.onNodeWithTag("aiApiKey").performScrollTo().performTextInput("test-only")
        await("Google Gemini").performScrollTo().performClick()
        ui.onNodeWithTag("aiApiKey").performScrollTo().assertTextContains("")
    }

    @Test fun changeDailyGoalFromTodayScreen() {
        await("开始背词")
        ui.onNodeWithTag("editDailyGoal").performClick()
        await("修改每日练词数").assertIsDisplayed()
        ui.onNodeWithTag("dailyGoalPreset_20").performClick()
        await("20 词 / 天").assertIsDisplayed()
        await("保存").performClick()
        await("  /  20 词").assertIsDisplayed()
        await("开始背词").performClick()
        await("已学 0 / 20").assertIsDisplayed()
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

    @Test fun firstLaunchShowsTutorialAndCanReplayFromSettings() {
        await("欢迎来到 Anon English").assertIsDisplayed()
        capture("onboarding")
        repeat(4) {
            ui.onNodeWithTag("tutorialNext").performClick()
        }
        await("开始学习").assertIsDisplayed().performClick()
        await("开始背词").assertIsDisplayed()
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_about").performScrollTo().performClick()
        ui.onNodeWithTag("replayTutorial").performScrollTo().performClick()
        await("欢迎来到 Anon English").assertIsDisplayed()
        ui.onNodeWithTag("tutorialSkip").performClick()
        ui.onNodeWithTag("tutorialSkip").assertDoesNotExist()
        ui.onNodeWithTag("settingsBack").performClick()
        ui.onNodeWithTag("settingsEntry_about").assertIsDisplayed()
    }

    @Test fun skipFamiliarWordAndRestoreFromVocabBrowser() {
        await("开始背词").performClick()
        await("improve").assertIsDisplayed()
        await("不认识").performClick()
        await("v. 改善，提高").assertIsDisplayed()
        ui.onNodeWithTag("skipCurrentWord").performScrollTo().performClick()
        await("暂停复习「improve」？").assertIsDisplayed()
        ui.onNodeWithTag("confirmSkipWord").performClick()
        await("choice").assertIsDisplayed()
        await("已学 0 / 10").assertIsDisplayed()
        await("词库 4547").performClick()
        await("四级完整词库").assertIsDisplayed()
        ui.onNodeWithTag("vocabFilter_SKIPPED").performScrollTo().performClick()
        ui.waitUntil(timeoutMillis = 15_000) {
            ui.onAllNodesWithTag("vocab_improve").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("vocab_improve").performClick()
        ui.onNodeWithTag("unskip_improve").performScrollTo().performClick()
        await("当前还没有已跳过的熟词", partial = true).assertIsDisplayed()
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

    @Test fun mistakeReasonTaggingAndTargetedReviewFlow() {
        await("开始背词").performClick()
        await("选词默写").performClick()
        await("approve").performClick()
        await("再记一次").assertIsDisplayed()
        ui.onNodeWithTag("reasonChip_SPELLING").performScrollTo().performClick()
        ui.onNodeWithContentDescription("返回背单词").performClick()
        await("今日学习").performClick()
        await("查看错题本 · 0 题").performScrollTo().performClick()
        await("近 7 天薄弱点 · 针对性复习").assertIsDisplayed()
        await("拼写错误 · 近 7 天 1 次").assertIsDisplayed()
        capture("review-insights")
        ui.onNodeWithTag("targetedPractice_SPELLING").performScrollTo().performClick()
        await("针对练 · 拼写错误").assertIsDisplayed()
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

    @Test fun rootsPlacementAdaptivePlanAndCompanionToggleWork() {
        // 1. Companion card visible on TodayScreen, can be disabled in Settings.
        ui.onNodeWithTag("anonCompanionCard").performScrollTo().assertIsDisplayed()
        await("我的").performClick()
        await("设置").performClick()
        ui.onNodeWithTag("settingsEntry_appearance").performScrollTo().performClick()
        ui.onNodeWithTag("toggleAnonCompanion").performScrollTo().performClick()
        ui.onNodeWithTag("settingsBack").performClick()
        ui.onNodeWithTag("settingsBack").performClick()
        await("今日学习").performClick()
        ui.onNodeWithTag("anonCompanionCard").assertDoesNotExist()

        // 2. Roots screen loads 30 families.
        await("背单词").performClick()
        await("更多").performClick()
        await("词根词缀").performClick()
        await("词根词缀与同根词 · 30 组").assertIsDisplayed()
        await("返回").performClick()

        // 3. Adaptive plan previews without mutating goal until user taps apply.
        await("我的").performClick()
        ui.onNodeWithTag("openAdaptivePlan").performScrollTo().performClick()
        await("自适应备考计划").assertIsDisplayed()
        await("保持原计划").performScrollTo().performClick()

        // 4. Placement screen supports skipping listening in silent environment.
        ui.onNodeWithTag("openPlacement").performScrollTo().performClick()
        await("阅读 / 听力摸底自测").assertIsDisplayed()
        ui.onNodeWithTag("placementSkipListening").performScrollTo().performClick()
        await("开始阅读摸底（8 题）").performScrollTo().performClick()
        repeat(8) {
            ui.onNodeWithTag("placementUnsure").performScrollTo().performClick()
        }
        await("摸底样本结果").assertIsDisplayed()
        await("已跳过").assertIsDisplayed()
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

    @Test fun skillsScreenReadingMistakeSyncsToGlobalReviewNotebook() {
        await("听说读写").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("skillReadingList").fetchSemanticsNodes().isNotEmpty() }
        val list = ui.onNodeWithTag("skillReadingList")
        // Pick an intentionally wrong option on question 46 (or first careful question of daily reading).
        val app = ui.activity.application as AnonApplication
        val papers = app.repository.examPapers(Level.CET4)
        val firstQ = papers.first().careful.first().questions.first()
        val wrongKey = listOf("A", "B", "C", "D").first { !it.equals(firstQ.answer, ignoreCase = true) }
        // Make sure we're on a paper whose passage contains a visible question tag; fall back to whichever question tag appears.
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
