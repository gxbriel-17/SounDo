package com.gxbriel.soundo.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationArtworkSizingTest {
    @Test
    fun keepsSmallArtworkAtFullDecodeSize() {
        assertEquals(1, notificationArtworkSampleSize(width = 480, height = 480))
    }

    @Test
    fun downsamplesLargeArtworkToNotificationBounds() {
        assertEquals(8, notificationArtworkSampleSize(width = 4000, height = 3000))
        assertEquals(4, notificationArtworkSampleSize(width = 1800, height = 1200))
        assertEquals(16, notificationArtworkSampleSize(width = 8000, height = 5000))
    }

    @Test
    fun invalidDimensionsUseSafeDefaultSample() {
        assertEquals(1, notificationArtworkSampleSize(width = 0, height = 1200))
        assertEquals(1, notificationArtworkSampleSize(width = 1200, height = 0))
        assertEquals(1, notificationArtworkSampleSize(width = 1200, height = 1200, maxDimension = 0))
    }
}
