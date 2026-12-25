package com.anonenglish.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.anonenglish.app.model.DailyRandomStore
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestName
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.robolectric.RuntimeEnvironment
import java.io.File

abstract class StudyFlowTestBase {
    // Fix the input order for fixtures that assert specific words and articles,
    // and pre-mark the first-launch tutorial as seen for tests that do not test onboarding.
    @get:Rule(order = 0) val orderFixture = object : TestWatcher() {
        override fun starting(description: Description) {
            val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("plan", 0)
            val editor = prefs.edit()
            if (description.methodName == "randomDeckRemainsStableOnReturn") {
                editor.remove("daily_random_order_enabled")
            } else {
                DailyRandomStore(prefs).setEnabled(false)
            }
            if (description.methodName == "firstLaunchShowsTutorialAndCanReplayFromSettings") {
                editor.remove("tutorial_seen")
            } else {
                editor.putBoolean("tutorial_seen", true)
            }
            editor.commit()
        }
    }

    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()
    @get:Rule val testName = TestName()

    protected val captureScreenshots: Boolean
        get() = System.getProperty("anon.screenshots")?.equals("true", ignoreCase = true) == true ||
            System.getenv("ANON_SCREENSHOTS") == "1"

    @Before
    fun prepareTestState() {
        // Guard against any residual exam records in reused test files.
        if (testName.methodName in setOf(
                "smallScreenExamAndSettingsAreReachable",
                "takeReadingMockExamAndReviewHistory",
                "savedReadingExamCanResume"
            )
        ) {
            val app = ui.activity.application as AnonApplication
            kotlinx.coroutines.runBlocking {
                val saved = app.library.export()
                saved.drafts.forEach { app.library.drop(it.paperId, it.mode) }
                saved.attempts.forEach { app.repository.deleteExamAttempt(it.id) }
            }
        }
        // Wait for NavHost graph and initial home content to finish composing before tests tap bottom tabs.
        if (testName.methodName != "firstLaunchShowsTutorialAndCanReplayFromSettings") {
            ui.waitUntil(timeoutMillis = 15_000) {
                ui.onAllNodesWithText("开始背词").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    protected fun await(text: String, partial: Boolean = false): SemanticsNodeInteraction {
        ui.waitUntil(timeoutMillis = 15_000) {
            ui.onAllNodesWithText(text, substring = partial).fetchSemanticsNodes().isNotEmpty()
        }
        return ui.onNodeWithText(text, substring = partial)
    }

    protected fun capture(name: String) {
        if (!captureScreenshots) return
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
}
