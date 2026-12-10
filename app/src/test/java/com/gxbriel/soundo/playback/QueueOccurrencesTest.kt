package com.gxbriel.soundo.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueOccurrencesTest {
    private data class Entry(val trackId: String, val occurrence: String)

    @Test
    fun removingOneRepeatedTrackKeepsTheOtherOccurrence() {
        val first = Entry(trackId = "same-track", occurrence = "first")
        val middle = Entry(trackId = "middle-track", occurrence = "middle")
        val second = Entry(trackId = "same-track", occurrence = "second")

        assertEquals(
            listOf(first, middle),
            removeQueueOccurrenceAt(listOf(first, middle, second), index = 2),
        )
    }

    @Test
    fun movingOneRepeatedTrackPreservesTheSelectedOccurrenceAndOrder() {
        val first = Entry(trackId = "same-track", occurrence = "first")
        val middle = Entry(trackId = "middle-track", occurrence = "middle")
        val second = Entry(trackId = "same-track", occurrence = "second")

        assertEquals(
            listOf(second, first, middle),
            moveQueueOccurrence(listOf(first, middle, second), fromIndex = 2, toIndex = 0),
        )
    }

    @Test
    fun invalidOccurrenceIndexesDoNotMutateTheQueue() {
        val entries = mutableListOf(Entry("one", "one"), Entry("two", "two"))

        assertNull(removeQueueOccurrenceAt(entries, index = 2))
        assertNull(moveQueueOccurrence(entries, fromIndex = 0, toIndex = 2))
        assertEquals(listOf(Entry("one", "one"), Entry("two", "two")), entries)
    }

    @Test
    fun persistedCursorKeepsTheSelectedDuplicateOccurrenceIndex() {
        val active = listOf(Entry("same-track", "first"), Entry("middle", "middle"), Entry("same-track", "second"))
        val saved = active.toList()

        assertEquals(2, alignedQueueOccurrenceIndex(active, saved, index = 2) { it.trackId })
    }

    @Test
    fun persistedCursorRejectsAnUnalignedOccurrenceInsteadOfSearchingById() {
        val active = listOf(Entry("same-track", "first"), Entry("same-track", "second"))
        val saved = listOf(Entry("same-track", "first"), Entry("other-track", "other"))

        assertNull(alignedQueueOccurrenceIndex(active, saved, index = 1) { it.trackId })
    }
}
