package com.gxbriel.soundo.ui

import com.gxbriel.soundo.ui.components.PlayerSettleGeneration
import com.gxbriel.soundo.ui.components.PlayerMorphOffset
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.assertEquals

class PlayerMorphOffsetTest {
    @Test fun dragOffsetChangesImmediatelyAndKeepsReversal() {
        val offset = PlayerMorphOffset(500f)
        offset.drag(-8f, 0f, 500f)
        assertEquals(492f, offset.value, 0f)
        offset.drag(-12f, 0f, 500f)
        offset.drag(5f, 0f, 500f)
        assertEquals(485f, offset.value, 0f)
    }

    @Test fun dragOffsetPreservesOverdragResistanceAndAnchors() {
        val offset = PlayerMorphOffset(10f)
        offset.drag(-50f, 0f, 500f)
        assertEquals(-10f, offset.value, 0f)
        offset.drag(1000f, 0f, 500f)
        assertEquals(500f, offset.value, 0f)
    }

    @Test fun interruptedSettleCannotClearNewDrag() = runBlocking {
        val generations = PlayerSettleGeneration()
        val old = generations.next()
        var dragging = true
        val settle = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally {
                if (generations.isCurrent(old)) dragging = false
            }
        }
        generations.next()
        settle.cancel()
        settle.join()
        assertTrue(dragging)
        assertFalse(generations.isCurrent(old))
    }

}
