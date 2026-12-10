package com.gxbriel.soundo.library

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ManagedAudioDeletionTest {
    @Test
    fun deletesEachManagedFileOnceAndRemovesOnlySuccessfullyDeletedRows() = runBlocking {
        val managed = track("managed", TrackOrigin.SOUNDO_DOWNLOAD)
        val legacy = track("legacy", TrackOrigin.UNKNOWN)
        val denied = track("denied", TrackOrigin.SOUNDO_DOWNLOAD)
        val calls = mutableListOf<String>()
        val removedRows = mutableListOf<String>()

        val deletedCount = deleteManagedAudioTracks(
            tracks = listOf(managed, legacy, denied),
            deleteAudio = { track ->
                calls += track.id
                track.id == "managed"
            },
            deleteTrack = { track -> removedRows += track.id },
        )

        assertEquals(1, deletedCount)
        assertEquals(listOf("managed", "denied"), calls)
        assertEquals(listOf("managed"), removedRows)
    }

    private fun track(id: String, origin: String) = TrackEntity(
        id = id,
        soundcloudId = null,
        title = id,
        artist = "QA",
        artworkUrl = null,
        localArtworkUri = null,
        fileUri = "content://test/$id",
        displayName = "$id.mp3",
        relativePath = null,
        bytes = 100L,
        durationMs = 1_000L,
        sourceUrl = null,
        downloadState = "DOWNLOADED",
        origin = origin,
        createdAt = 1L,
        updatedAt = 1L,
    )
}