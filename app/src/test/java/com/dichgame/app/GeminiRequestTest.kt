package com.dichgame.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiRequestTest {
    @Test fun generateContentBodyHasRequiredTextAndBoundedOutput() {
        val body = Ai.geminiBody("Translate: hello", withSafety = false)
        val contents = body.getJSONArray("contents")
        val parts = contents.getJSONObject(0).getJSONArray("parts")
        assertEquals("Translate: hello", parts.getJSONObject(0).getString("text"))
        assertEquals(Ai.OUTPUT_TOKENS, body.getJSONObject("generationConfig").getInt("maxOutputTokens"))
        assertTrue(!body.has("safetySettings"))
    }

    @Test fun outputLimitCanBeRaisedForTruncatedAnswers() {
        val body = Ai.geminiBody("hello", withSafety = false, maxTokens = Ai.OUTPUT_TOKENS_RETRY)
        assertEquals(Ai.OUTPUT_TOKENS_RETRY, body.getJSONObject("generationConfig").getInt("maxOutputTokens"))
        assertTrue(Ai.OUTPUT_TOKENS_RETRY > Ai.OUTPUT_TOKENS)
    }

    @Test fun safetySettingsAreOnlyIncludedWhenRequested() {
        val body = Ai.geminiBody("hello", withSafety = true)
        assertEquals(4, body.getJSONArray("safetySettings").length())
    }
}
