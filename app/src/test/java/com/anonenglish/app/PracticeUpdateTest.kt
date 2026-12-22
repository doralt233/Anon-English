package com.anonenglish.app

import com.anonenglish.app.data.SkillDrafts
import com.anonenglish.app.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PracticeUpdateTest {
    @Test fun draftsSurviveReopeningAndStaySeparate() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("draftTest", 0)
        val q = listOf(ChoiceQuestion(46, options = listOf(OptionItem("A", "one")), answer = "A"))
        fun store() = SkillDrafts(prefs, "CET4", "reading")
        store().save("p#1", mapOf(46 to "A", 47 to "B"))
        assertEquals(mapOf(46 to "A"), store().read("p#1", q))
        assertEquals(1, store().resumeIndex(listOf("p#0", "p#1"), 0))
        assertFalse(SkillDrafts(prefs, "CET6", "reading").hasDraft("p#1"))
        assertFalse(SkillDrafts(prefs, "CET4", "listening").hasDraft("p#1"))
        store().save("p#0", mapOf(46 to "A"))
        store().save("p#1", emptyMap())
        assertFalse(store().hasDraft("p#1"))
        assertTrue(store().hasDraft("p#0"))
    }

    @Test fun presetEditsRemovalAndRestoreAreScoped() {
        val first = aiProviderPresets.first()
        val id = first.models.first().id
        val original = AiConfig(true, first.defaultBaseUrl, "test", id)
            .addCustomModel("qwen", "other", selectAfterAdd = false)
        val marked = original.updateCustomModel(first.id, id, id, "My model", "", "免费")
        assertEquals("免费", marked.matchedProviderPreset().models.single { it.id == id }.badge)
        val removed = marked.removeCustomModel(first.id, id).sanitized()
        assertFalse(removed.isOnlineReady)
        assertFalse(removed.matchedProviderPreset().models.any { it.id == id })
        assertTrue(removed.addCustomModel(first.id, id).matchedProviderPreset().models.any { it.id == id })
        val reset = removed.addCustomModel(first.id, "user-model").resetModelList(first.id)
        assertEquals(first.models, reset.matchedProviderPreset().models)
        assertTrue(reset.isCustomModel("qwen", "other"))
        assertEquals("test", reset.apiKey)
    }
}
