package com.gxbriel.soundo.waveform

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformCacheTrimBudgetTest {
    @Test
    fun scansInitiallyAndAfterEnoughWrites() {
        val budget = WaveformCacheTrimBudget(100)
        val directory = File("cache-a")
        assertTrue(budget.shouldScan(directory, 20))
        assertFalse(budget.shouldScan(directory, 40))
        assertFalse(budget.shouldScan(directory, 59))
        assertTrue(budget.shouldScan(directory, 1))
        assertFalse(budget.shouldScan(directory, 1))
        assertTrue(budget.shouldScan(File("cache-b"), 1))
    }
}
