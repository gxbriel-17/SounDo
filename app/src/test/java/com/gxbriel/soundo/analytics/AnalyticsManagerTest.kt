package com.gxbriel.soundo.analytics

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsManagerTest {
    @After
    fun tearDown() {
        AnalyticsManager.resetForTesting()
    }

    @Test
    fun `review and error truncate long reason to 80 chars`() {
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()
        AnalyticsManager.setSinkForTesting({ name, attrs -> captured += name to attrs }, active = true)

        val longReason = "x".repeat(120)
        AnalyticsManager.review("flow_failed", longReason)
        AnalyticsManager.error("download_failed", longReason, mapOf("provider" to "hitmo"))

        assertEquals(2, captured.size)
        assertEquals("rustore_review", captured[0].first)
        assertEquals("flow_failed", captured[0].second["stage"])
        assertEquals(80, (captured[0].second["reason"] as String).length)

        assertEquals("download_failed", captured[1].first)
        assertEquals("hitmo", captured[1].second["provider"])
        assertEquals(80, (captured[1].second["reason"] as String).length)
    }

    @Test
    fun `events are dropped when analytics is inactive`() {
        val captured = mutableListOf<String>()
        AnalyticsManager.setSinkForTesting({ name, _ -> captured += name }, active = false)

        AnalyticsManager.screen("library")
        assertTrue(captured.isEmpty())
    }
}
