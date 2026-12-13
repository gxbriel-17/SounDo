package com.codex.soundclouddownload.backend

import com.gxbriel.soundo.backend.PlaylistQueueStateUpdates
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.TrackQueueItem
import com.gxbriel.soundo.backend.TrackQueueState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class PlaylistQueueStateUpdatesTest {
    @Test
    fun `prefetch result merges into latest state and preserves duplicate occurrences`() {
        val metadata = metadata("fresh")
        val current = listOf(
            item(position = 1, state = TrackQueueState.DOWNLOADING),
            item(position = 2, state = TrackQueueState.COMPLETED),
            item(position = 3, url = "other", state = TrackQueueState.FAILED, error = "keep error"),
        )

        val updated = PlaylistQueueStateUpdates.withPrefetchedMetadata(current, "track", metadata)

        assertNotSame(current, updated)
        assertEquals(TrackQueueState.DOWNLOADING, updated[0].downloadState)
        assertEquals(TrackQueueState.COMPLETED, updated[1].downloadState)
        assertEquals(TrackQueueState.READY_METADATA, updated[0].metadataState)
        assertEquals(metadata, updated[0].metadata)
        assertEquals(metadata, updated[1].metadata)
        assertEquals(TrackQueueState.FAILED, updated[2].downloadState)
        assertEquals("keep error", updated[2].error)
        assertEquals(null, updated[2].metadata)
    }

    @Test
    fun `prefetch result does not replace metadata already resolved by active download`() {
        val resolved = metadata("resolved")
        val stalePrefetch = metadata("stale")
        val current = listOf(item(state = TrackQueueState.DOWNLOADING).copy(
            metadataState = TrackQueueState.READY_METADATA,
            metadata = resolved,
        ))

        val updated = PlaylistQueueStateUpdates.withPrefetchedMetadata(current, "track", stalePrefetch)

        assertSame(current, updated)
        assertEquals(resolved, updated.single().metadata)
        assertEquals(TrackQueueState.DOWNLOADING, updated.single().downloadState)
    }

    @Test
    fun `unrelated prefetch does not allocate or change queue`() {
        val current = listOf(item())

        val updated = PlaylistQueueStateUpdates.withPrefetchedMetadata(current, "other", metadata("fresh"))

        assertSame(current, updated)
    }

    private fun item(
        position: Int = 1,
        url: String = "track",
        state: TrackQueueState = TrackQueueState.WAITING,
        error: String? = null,
    ) = TrackQueueItem(
        position = position,
        url = url,
        title = "title",
        artist = "artist",
        thumbnailUrl = null,
        durationSeconds = 180,
        downloadState = state,
        error = error,
    )

    private fun metadata(id: String) = SoundCloudMetadata(
        originalUrl = "https://example.test/$id",
        normalizedUrl = "https://example.test/$id",
        id = id,
        title = id,
        artist = "artist",
        uploaderId = null,
        description = null,
        durationSeconds = 180,
        thumbnailUrl = null,
        timestamp = null,
        releaseDate = null,
        genre = null,
        album = null,
        trackNumber = null,
        formats = emptyList(),
        webpageUrl = null,
    )
}
