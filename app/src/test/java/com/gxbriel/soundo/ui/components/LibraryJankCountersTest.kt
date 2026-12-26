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

    @Test
    fun `setEnabled true bounds unique row and request tracking`() {
        LibraryJankCounters.reset("bounded_test_start")
        LibraryJankCounters.setEnabled(true)
        repeat(300) { idx ->
            LibraryJankCounters.onTrackRowComposed("track_$idx")
            LibraryJankCounters.onArtworkRequestCreated("https://example.com/art_$idx.jpg")
        }
        LibraryJankCounters.snapshot("bounded_test_end")
        LibraryJankCounters.setEnabled(false)
        LibraryJankCounters.reset("bounded_test_cleanup")
    }
}
