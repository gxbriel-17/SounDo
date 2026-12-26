package com.gxbriel.soundo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewPromptPolicyTest {
    private val dayMs = 24L * 60L * 60L * 1_000L
    private val nowMs = 10_000L * dayMs

    @Test
    fun `requires three successful downloads and a full day between attempts`() {
        assertFalse(eligible(downloads = 2))
        assertTrue(eligible(downloads = 3))
        assertFalse(eligible(attempts = listOf(nowMs - dayMs + 1L)))
        assertTrue(eligible(attempts = listOf(nowMs - dayMs)))
    }

    @Test
    fun `caps automatic attempts at two in a rolling week`() {
        assertFalse(eligible(attempts = listOf(nowMs - 3L * dayMs, nowMs - dayMs)))
        assertTrue(eligible(attempts = listOf(nowMs - 8L * dayMs, nowMs - 7L * dayMs)))

        assertEquals(
            listOf(nowMs - dayMs, nowMs),
            ReviewPromptPolicy.recordAttempt(nowMs, listOf(nowMs - 8L * dayMs, nowMs - dayMs)),
        )
        assertEquals(
            2,
            ReviewPromptPolicy.recordAttempt(
                nowMs,
                listOf(nowMs - 6L * dayMs, nowMs - 5L * dayMs, nowMs - 4L * dayMs, nowMs - 3L * dayMs),
            ).size,
        )
    }

    @Test
    fun `one attempt persists into one slot and allows another after a day`() {
        val attempt = ReviewPromptPolicy.recordAttempt(nowMs, emptyList())
        val (previousAttempt, lastAttempt) = ReviewPromptPolicy.toStoredAttemptPair(attempt)

        assertEquals(0L, previousAttempt)
        assertEquals(nowMs, lastAttempt)
        assertTrue(
            ReviewPromptPolicy.isEligible(
                nowMs + dayMs,
                successfulDownloads = 4,
                attemptTimestampsMs = listOf(previousAttempt, lastAttempt),
                lastCompletedFlowMs = 0L,
            ),
        )
    }

    @Test
    fun `completed flow has unknown outcome and applies fourteen day cooldown`() {
        assertFalse(eligible(flowCompletedAt = nowMs - 14L * dayMs + 1L))
        assertTrue(eligible(flowCompletedAt = nowMs - 14L * dayMs))
    }

    @Test
    fun `clock rollback fails closed while stored attempt is in the future`() {
        assertFalse(eligible(attempts = listOf(nowMs + 1L)))
        assertFalse(eligible(flowCompletedAt = nowMs + 1L))
    }

    private fun eligible(
        downloads: Int = 3,
        attempts: List<Long> = emptyList(),
        flowCompletedAt: Long = 0L,
    ): Boolean = ReviewPromptPolicy.isEligible(nowMs, downloads, attempts, flowCompletedAt)
}
