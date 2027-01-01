package com.example

import com.example.brain.OpenRouterClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NullSafetyTest {
    @Test
    fun `sanitizeModelText rejects JSON null literals`() {
        val client = OpenRouterClient()
        assertNull(client.sanitizeModelText(null))
        assertNull(client.sanitizeModelText(""))
        assertNull(client.sanitizeModelText("null"))
        assertNull(client.sanitizeModelText(" NULL "))
        assertNull(client.sanitizeModelText("\"null\""))
        assertNull(client.sanitizeModelText("JSONObject.NULL"))
        assertEquals("Listo, capitán.", client.sanitizeModelText("  Listo, capitán.  "))
    }
}
