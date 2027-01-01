package com.example.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelProviderTest {

    @Test
    fun everyProviderUsesHttpsAndHasDefaultModel() {
        ModelProvider.entries.forEach { provider ->
            assertTrue(provider.baseUrl.startsWith("https://"))
            assertTrue(provider.defaultModel.isNotBlank())
            assertTrue(provider.chatUrl.endsWith("/chat/completions"))
            assertTrue(provider.modelsUrl.endsWith("/models"))
        }
    }

    @Test
    fun onlyOpenRouterIsAggregator() {
        assertTrue(ModelProvider.OPENROUTER.isOpenRouter)
        assertFalse(ModelProvider.XAI.isOpenRouter)
        assertFalse(ModelProvider.NVIDIA.isOpenRouter)
        assertFalse(ModelProvider.MISTRAL.isOpenRouter)
    }

    @Test
    fun endpointsMatchProviderDocs() {
        assertEquals("https://api.x.ai/v1/chat/completions", ModelProvider.XAI.chatUrl)
        assertEquals("https://integrate.api.nvidia.com/v1/chat/completions", ModelProvider.NVIDIA.chatUrl)
        assertEquals("https://api.mistral.ai/v1/chat/completions", ModelProvider.MISTRAL.chatUrl)
        assertEquals("https://openrouter.ai/api/v1/chat/completions", ModelProvider.OPENROUTER.chatUrl)
    }

    @Test
    fun unknownOrMissingIdFallsBackToOpenRouter() {
        assertEquals(ModelProvider.OPENROUTER, ModelProvider.fromId(null))
        assertEquals(ModelProvider.OPENROUTER, ModelProvider.fromId("desconocido"))
        assertEquals(ModelProvider.XAI, ModelProvider.fromId("XAI"))
    }
}
