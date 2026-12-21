package com.gxbriel.soundo.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gxbriel.soundo.library.TrackUiModel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryTrackProjectionTest {
    @Test
    fun queueMatchesVisibleOrderAfterReordering() {
        fun track(id: String) = TrackUiModel(
            id = id, title = id, artist = "", artworkSource = null,
            durationText = "", durationMs = 1000, fileUri = "content://media/$id",
            createdAt = 0,
        )
        val visible = listOf(track("c"), track("a"), track("b"))
        val projection = projectLibraryTracks(visible)
        assertEquals(visible.map { it.id }, projection.playable.map { it.id })
        assertEquals(visible.map { it.fileUri }, projection.playable.map { it.uri.toString() })
    }
}
