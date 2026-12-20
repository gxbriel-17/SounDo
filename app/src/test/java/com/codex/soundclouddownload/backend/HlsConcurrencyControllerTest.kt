package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Test

class HlsConcurrencyControllerTest {
    @Test fun increasesOnlyAfterStableTransfersAndBacksOffOnFailure() {
        val controller = HlsConcurrencyController()
        assertEquals(4, controller.current())
        controller.recordTransfer(false)
        assertEquals(4, controller.current())
        controller.recordTransfer(false)
        assertEquals(5, controller.current())
        repeat(8) { controller.recordTransfer(false) }
        assertEquals(6, controller.current())
        repeat(8) { controller.recordTransfer(true) }
        assertEquals(2, controller.current())
        controller.recordTransfer(false)
        controller.recordTransfer(true)
        controller.recordTransfer(false)
        assertEquals(2, controller.current())
    }
}
