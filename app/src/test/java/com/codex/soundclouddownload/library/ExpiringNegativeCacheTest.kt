package com.gxbriel.soundo.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpiringNegativeCacheTest {
    @Test fun expiresEvictsAndClears() {
        var now = 0L
        val cache = ExpiringNegativeCache(capacity = 2, ttlMs = 10) { now }
        cache.put("a")
        cache.put("b")
        assertTrue(cache.contains("a"))
        cache.put("c")
        assertFalse(cache.contains("b"))
        now = 10
        assertFalse(cache.contains("a"))
        cache.put("d")
        cache.clear()
        assertFalse(cache.contains("d"))
    }
}
