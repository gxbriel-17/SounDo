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
    fun `review error and ad events omit free-form reason fields`() {
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()
        AnalyticsManager.setSinkForTesting({ name, attrs -> captured += name to attrs }, active = true)

        AnalyticsManager.review("flow_failed")
        AnalyticsManager.error("download_failed", mapOf("provider" to "hitmo"))
        AnalyticsManager.ad("ad_failed", placement = "player")

        assertEquals(3, captured.size)
        assertEquals("rustore_review", captured[0].first)
        assertEquals("flow_failed", captured[0].second["stage"])

        assertEquals("download_failed", captured[1].first)
        assertEquals("hitmo", captured[1].second["provider"])
        assertEquals("ad_failed", captured[2].first)
        assertEquals("player", captured[2].second["placement"])
        assertTrue(captured.all { (_, attrs) -> "reason" !in attrs })
    }

    @Test
    fun `events are dropped when analytics is inactive`() {
        val captured = mutableListOf<String>()
        AnalyticsManager.setSinkForTesting({ name, _ -> captured += name }, active = false)

        AnalyticsManager.screen("library")
        assertTrue(captured.isEmpty())
    }
}
