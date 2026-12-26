package com.anonenglish.app

import com.anonenglish.app.data.remote.parseRemoteModelsResponse
import org.junit.Assert.*
import org.junit.Test

class ModelCatalogueTest {
    @Test fun skipMalformedRowsAndPreserveValidModels() {
        val list = parseRemoteModelsResponse("""{"data":[{"id":{}},{"id":false},{"id":"a","display_name":[],"context_length":{}},{"id":"A"},{"id":"b:free"}]}""")
        assertEquals(listOf("b:free", "a"), list.map { it.id })
        assertTrue(list.first().isFree)
        assertFalse(list.last().isFree)
        assertNull(list.last().contextLength)
    }

    @Test fun malformedOrEmptyMetadataCannotLockSettingsAndAProxyCannotImpersonateTheRouter() {
        val directory = """{"data":[
            {"id":"missing","architecture":{"input_modalities":[]},"supported_parameters":[]},
            {"id":"partial","top_provider":{"max_completion_tokens":-10},"supported_parameters":["bad",{}]},
            {"id":"valid","top_provider":{"max_completion_tokens":4096},"supported_parameters":["max_completion_tokens","reasoning"]}]}"""
        assertTrue(parseRemoteModelsResponse(directory).all { it.routerInfo == null })
        val models = parseRemoteModelsResponse(directory, true).associateBy { it.id }
        assertNull(models.getValue("missing").routerInfo)
        assertNull(models.getValue("partial").routerInfo)
        val info = models.getValue("valid").routerInfo!!
        assertEquals(4096, info.maxOutputTokens)
        assertFalse(info.temperature)
        assertFalse(info.topP)
        assertTrue(info.imageInput)
        assertEquals(true, info.reasoning)
        assertTrue(info.useCompletionTokens)
    }

    @Test fun modelNamesAndPricing() {
        val list = parseRemoteModelsResponse("""{"models":[{"name":"models/test","inputTokenLimit":4096,"pricing":{"prompt":"0","completion":0}}]}""")
        val model = list.single()
        assertEquals("test", model.id)
        assertEquals(4096, model.contextLength)
        assertTrue(model.isFree)
        assertTrue(parseRemoteModelsResponse("unavailable").isEmpty())
    }
}
