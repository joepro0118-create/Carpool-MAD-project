package com.um.carpool.feature.ai_sdg

import com.um.carpool.feature.ai_sdg.data.GeminiRideAssistant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiDirectFallbackTest {

    @Test
    fun `parses direct Gemini REST JSON payload into commute fields`() {
        val raw = """
            {
              "candidates": [
                {
                  "finishReason": "STOP",
                  "content": {
                    "parts": [
                      { "text": "{\"origin\":\"FSKTM\",\"destination\":\"Section 17\",\"time\":\"17:00\"}" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = GeminiRideAssistant.parseDirectGeminiResponse(raw)
        assertEquals("FSKTM", result?.get("origin"))
        assertEquals("Section 17", result?.get("destination"))
        assertEquals("17:00", result?.get("time"))
    }

    @Test
    fun `ignores thought parts and preserves null commute fields`() {
        val raw = """
            {
              "candidates": [
                {
                  "finishReason": "STOP",
                  "content": {
                    "parts": [
                      { "thought": true, "text": "thinking..." },
                      { "text": "{\"origin\":\"Engineering\",\"destination\":null,\"time\":\"18:00\"}" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = GeminiRideAssistant.parseDirectGeminiResponse(raw)
        assertEquals("Engineering", result?.get("origin"))
        assertNull(result?.get("destination"))
        assertEquals("18:00", result?.get("time"))
    }

    @Test
    fun `rejects incomplete non-STOP candidate responses`() {
        val raw = """{"candidates":[{"finishReason":"SAFETY","content":{"parts":[{"text":"{}"}]}}]}"""
        assertNull(GeminiRideAssistant.parseDirectGeminiResponse(raw))
    }
}
