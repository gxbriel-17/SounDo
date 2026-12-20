package com.gxbriel.soundo.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedAudioMetadataTest {
    @Test fun acceptsOnlyMatchingUnmodifiedFiles() {
        assertTrue(SavedAudioMetadata.matches(100, 10_000, 100, 10))
        assertFalse(SavedAudioMetadata.matches(100, 10_000, 99, 10))
        assertFalse(SavedAudioMetadata.matches(100, 10_000, 100, 13))
        assertFalse(SavedAudioMetadata.matches(100, 10_000, 100, 0))
        assertFalse(SavedAudioMetadata.matches(0, 10_000, 0, 10))
    }
}
