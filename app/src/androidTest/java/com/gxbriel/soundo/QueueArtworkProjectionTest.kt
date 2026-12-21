package com.gxbriel.soundo

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.projectQueueArtwork
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QueueArtworkProjectionTest {
    @Test fun patchesAllOccurrencesWithoutChangingOrder() {
        fun track(id: String) = PlayableTrack(id, id, "", Uri.parse("file:///$id"))
        val queue = listOf(track("a"), track("b"), track("a"))
        val cover = Uri.parse("file:///cover")
        val (updated, changed) = projectQueueArtwork(queue, mapOf("a" to cover, "missing" to cover))
        assertEquals(listOf("a", "b", "a"), updated.map { it.id })
        assertEquals(listOf(0, 2), changed)
        assertEquals(emptyList<Int>(), projectQueueArtwork(updated, mapOf("a" to cover)).second)
        assertEquals(null, updated[1].artworkUri)
    }
}
