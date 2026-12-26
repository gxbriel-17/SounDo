package com.gxbriel.soundo.ui

import com.gxbriel.soundo.ui.components.PlayerMorphMotion
import com.gxbriel.soundo.ui.components.playerDragExpands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerDragEventsTest {
    @Test fun dragUpdatesImmediatelyAndPreservesReversal() {
        val motion = PlayerMorphMotion(500f)
        motion.drag(-20f, 0f, 500f)
        assertEquals(480f, motion.value, 0f)
        motion.drag(-40f, 0f, 500f)
        motion.drag(15f, 0f, 500f)
        assertEquals(455f, motion.value, 0f)
        motion.drag(Float.NaN, 0f, 500f)
        assertEquals(455f, motion.value, 0f)
    }

    @Test fun releaseUsesExistingVelocityAndPositionAnchors() {
        assertTrue(playerDragExpands(490f, -501f, 0f, 500f))
        assertFalse(playerDragExpands(10f, 501f, 0f, 500f))
        assertTrue(playerDragExpands(300f, 0f, 0f, 500f))
        assertFalse(playerDragExpands(330f, 0f, 0f, 500f))
    }

    @Test fun boundsPreserveExpandedResistanceAndCollapsedLimit() {
        val motion = PlayerMorphMotion(10f)
        motion.drag(-50f, 0f, 500f)
        assertEquals(-10f, motion.value, 0f)
        motion.drag(1000f, 0f, 500f)
        assertEquals(500f, motion.value, 0f)
    }
}
