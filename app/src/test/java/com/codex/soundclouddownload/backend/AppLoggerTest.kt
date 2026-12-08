package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AppLoggerTest {

    @Test
    fun concurrentLoggingIsThreadSafeAndBoundedByRingBuffer() {
        AppLogger.clear()
        val pool = Executors.newFixedThreadPool(8)
        for (t in 0 until 8) {
            pool.submit {
                for (i in 0 until 150) {
                    AppLogger.i("TestThread$t", "message $i")
                }
            }
        }
        pool.shutdown()
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))

        val logs = AppLogger.getLogs()
        assertEquals(500, logs.size)
        assertTrue(logs.all { it.contains("[INFO/TestThread") })
    }
}
