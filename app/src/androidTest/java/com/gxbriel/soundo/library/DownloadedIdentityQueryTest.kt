package com.gxbriel.soundo.library

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadedIdentityQueryTest {
    @Test fun matchesEitherIdentityWithoutDuplicatesOrUnfinishedDownloads() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            SoundoDatabase::class.java,
        ).build()
        try {
            val dao = db.libraryDao()
            fun track(id: String, source: String?, cloud: String?, state: String = "DOWNLOADED") =
                TrackEntity(
                    id = id, soundcloudId = cloud, title = id, artist = "artist",
                    artworkUrl = null, localArtworkUri = null, fileUri = "content://test/$id",
                    displayName = id, relativePath = null, bytes = 1, durationMs = 1000,
                    sourceUrl = source, downloadState = state, createdAt = 1, updatedAt = 1,
                )
            listOf(
                track("source", "url", null),
                track("cloud", null, "42"),
                track("both", "url", "42"),
                track("partial", "url", "42", "DOWNLOADING"),
                track("other", "other", "other"),
            ).forEach { dao.insertTrackIfMissing(it) }
            assertEquals(setOf("source", "cloud", "both"), dao.downloadedByIdentity(listOf("url"), "42").map { it.id }.toSet())
            assertEquals(3, dao.downloadedByIdentity(listOf("url"), "42").size)
            assertEquals(setOf("source", "both"), dao.downloadedByIdentity(listOf("url"), null).map { it.id }.toSet())
            assertEquals(setOf("cloud", "both"), dao.downloadedByIdentity(emptyList(), "42").map { it.id }.toSet())
            assertEquals(setOf("source", "both"), dao.downloadedBySource("url").map { it.id }.toSet())
        } finally {
            db.close()
        }
    }
}
