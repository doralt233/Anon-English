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

    @Test fun modelNamesAndPricing() {
        val list = parseRemoteModelsResponse("""{"models":[{"name":"models/test","inputTokenLimit":4096,"pricing":{"prompt":"0","completion":0}}]}""")
        val model = list.single()
        assertEquals("test", model.id)
        assertEquals(4096, model.contextLength)
        assertTrue(model.isFree)
        assertTrue(parseRemoteModelsResponse("unavailable").isEmpty())
    }
}
