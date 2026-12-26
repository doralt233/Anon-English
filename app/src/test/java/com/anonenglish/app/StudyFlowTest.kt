package com.anonenglish.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import com.anonenglish.app.model.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w392dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudyFlowTest : StudyFlowTestBase() {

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
            if (captureScreenshots) {
                val directory = File("build/screenshots").apply { mkdirs() }
                File(directory, "launcher.png").outputStream().use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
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

    @Test fun changeDailyGoalFromTodayScreen() {
        await("开始背词")
        ui.onNodeWithTag("editDailyGoal").performClick()
        await("修改每日练词数").assertIsDisplayed()
        ui.onNodeWithTag("dailyGoalPreset_20").performClick()
        await("20 词 / 天").assertIsDisplayed()
        await("保存").performClick()
        ui.waitUntil(5_000) { ui.onAllNodes(hasTestTag("dailyGoalValue") and hasText("20 词", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dailyGoalValue").assertTextContains("20 词", substring = true).assertIsDisplayed()
        await("开始背词").performClick()
        await("已学 0 / 20").assertIsDisplayed()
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
}
