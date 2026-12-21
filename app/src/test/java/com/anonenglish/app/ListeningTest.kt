package com.anonenglish.app

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.anonenglish.app.data.lessons
import com.anonenglish.app.model.LessonLine
import com.anonenglish.app.model.SentencePlayer
import com.anonenglish.app.ui.Listening
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w392dp-h852dp-xhdpi")
class ListeningTest {
    @get:Rule val ui = createComposeRule()

    @Test fun repeatSeekRateAndStop() {
        val lesson = lessons.first()
        val plays = mutableListOf<Pair<Int, Float>>()
        val player = object : SentencePlayer {
            var completion = CompletableDeferred<Boolean>()
            override suspend fun play(sentence: LessonLine, rate: Float): Boolean {
                plays.add(lesson.sentences.indexOf(sentence) to rate)
                completion = CompletableDeferred()
                return completion.await()
            }
            override fun stop() { completion.complete(false) }
        }
        ui.setContent {
            var index by remember { mutableIntStateOf(0) }
            var speed by remember { mutableIntStateOf(1) }
            var captions by remember { mutableIntStateOf(0) }
            Listening(Modifier, lesson, player, index, { index = it }, speed, { speed = it }, captions, { captions = it })
        }
        fun complete() {
            ui.runOnIdle { player.completion.complete(true) }
            ui.mainClock.advanceTimeBy(700)
            ui.waitForIdle()
        }
        ui.onNodeWithContentDescription("播放").performClick()
        ui.onNodeWithText("单句循环").performClick()
        ui.onNodeWithText("纯英文").performClick()
        complete()
        ui.runOnIdle { check(plays == listOf(0 to 1f, 0 to 1f)) }
        ui.onNodeWithText("0.75×").performClick()
        ui.onNodeWithText("单句循环").performClick()
        complete()
        ui.runOnIdle { check(plays.takeLast(2) == listOf(0 to .75f, 1 to .75f)) }
        ui.onNodeWithText("1.25×").performClick()
        ui.onNodeWithContentDescription("下一句").performClick()
        ui.onNodeWithContentDescription("停止").performClick()
        complete()
        ui.onNodeWithContentDescription("播放").assertExists()
        ui.runOnIdle { check(plays.takeLast(2) == listOf(1 to 1.25f, 2 to 1.25f)) }
    }
}
