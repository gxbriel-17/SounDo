package com.gxbriel.soundo.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class LibraryUiProjectionCacheTest {
    private data class Row(val id: String, val title: String)

    @Test fun unchangedRowsAreReusedAcrossReorderingAndEdits() {
        var builds = 0
        val cache = LibraryUiProjectionCache<Row, Any>(keyOf = { it.id }, project = { builds++; Any() })
        val a = Row("a", "first")
        val b = Row("b", "second")
        val first = cache.projectAll(listOf(a, b))
        val second = cache.projectAll(listOf(b.copy(), a.copy(title = "edited")))
        assertSame(first[1], second[0])
        assertNotSame(first[0], second[1])
        assertEquals(3, builds)
        cache.projectAll(listOf(a))
        cache.projectAll(listOf(b))
        assertEquals(5, builds)
        cache.clear()
        cache.projectAll(listOf(b))
        assertEquals(6, builds)
    }

    @Test fun externallyUpdatedRowsCanOptOut() {
        var builds = 0
        val cache = LibraryUiProjectionCache<Row, Int>(
            keyOf = { it.id }, canReuse = { false }, project = { ++builds },
        )
        assertEquals(listOf(1), cache.projectAll(listOf(Row("a", "title"))))
        assertEquals(listOf(2), cache.projectAll(listOf(Row("a", "title"))))
    }

    @Test fun deviceIdsKeepTheLegacySha256Prefix() {
        assertEquals("c8e336d5b9f6bcc83c2d3ba0a58cd865", deviceAudioStableId("content://media/external/audio/media/123"))
        assertEquals("9839a8dead6b82337ea0f8410d4a75a4", deviceAudioStableId("content://media/external/audio/media/Пример"))
    }
}
