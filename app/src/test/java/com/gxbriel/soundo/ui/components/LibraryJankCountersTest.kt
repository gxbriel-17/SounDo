package com.gxbriel.soundo.ui.components

import org.junit.Test

class LibraryJankCountersTest {

    @Test
    fun `setEnabled false and reset are safe when diagnostics disabled`() {
        LibraryJankCounters.setEnabled(false)
        LibraryJankCounters.onSoundoAppComposed()
        LibraryJankCounters.onLibraryComposed()
        LibraryJankCounters.onTrackRowComposed("track_1")
        LibraryJankCounters.onArtworkRequestCreated("https://example.com/art.jpg")
        LibraryJankCounters.onAsyncImageLoading("https://example.com/art.jpg")
        LibraryJankCounters.onAsyncImageSuccess("https://example.com/art.jpg")
        LibraryJankCounters.onAsyncImageError("https://example.com/art.jpg")
        LibraryJankCounters.snapshot("test")
        LibraryJankCounters.reset("test_cleanup")
    }
}
