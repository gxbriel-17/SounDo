package com.gxbriel.soundo.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerProgressProjectionTest {
    private val firstItem = PlayerItemIdentity(0, "first", "file:///first.wav")
    private val secondItem = PlayerItemIdentity(1, "second", "file:///second.wav")

    @Test
    fun `pending seek target is shown until player position catches up`() {
        val pendingSeek = PendingPlayerSeek(firstItem, 10_000L, 2_000L)
        assertEquals(
            PlayerPositionProjection(positionMs = 10_000L, pendingSeek = pendingSeek),
            projectPlayerPosition(1_500L, firstItem, pendingSeek, 1_000L),
        )
        assertEquals(
            PlayerPositionProjection(positionMs = 9_500L, pendingSeek = null),
            projectPlayerPosition(9_500L, firstItem, pendingSeek, 1_000L),
        )
    }

    @Test
    fun `expired seek target is discarded and raw position is clamped`() {
        assertEquals(
            PlayerPositionProjection(positionMs = 0L, pendingSeek = null),
            projectPlayerPosition(
                rawPositionMs = -10L,
                itemIdentity = firstItem,
                pendingSeek = PendingPlayerSeek(firstItem, 10_000L, 2_000L),
                nowMs = 2_000L,
            ),
        )
        assertEquals(
            PlayerPositionProjection(positionMs = 5_000L, pendingSeek = null),
            projectPlayerPosition(5_000L, firstItem, null, 1_000L),
        )
    }

    @Test
    fun `pending target from a different queue item is discarded`() {
        val pendingSeek = PendingPlayerSeek(firstItem, 40_000L, 2_000L)

        assertEquals(
            PlayerPositionProjection(positionMs = 750L, pendingSeek = null),
            projectPlayerPosition(750L, secondItem, pendingSeek, 1_000L),
        )
    }

    @Test
    fun `seek request is rejected when item changed after pointer down`() {
        assertEquals(
            null,
            resolvePlayerSeekTarget(
                requestedPositionMs = 10_000L,
                expectedItemIdentity = firstItem,
                currentItemIdentity = secondItem,
                isSeekable = true,
                durationMs = 180_000L,
            ),
        )
    }

    @Test
    fun `seek request is unavailable without an authoritative seekable duration`() {
        assertEquals(
            null,
            resolvePlayerSeekTarget(10_000L, firstItem, firstItem, isSeekable = false, durationMs = 180_000L),
        )
        assertEquals(
            null,
            resolvePlayerSeekTarget(10_000L, firstItem, firstItem, isSeekable = true, durationMs = 0L),
        )
    }

    @Test
    fun `seek target is clamped to current item duration`() {
        assertEquals(
            180_000L,
            resolvePlayerSeekTarget(500_000L, firstItem, firstItem, isSeekable = true, durationMs = 180_000L),
        )
    }
}
