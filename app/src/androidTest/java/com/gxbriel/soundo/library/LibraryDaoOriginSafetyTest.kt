package com.gxbriel.soundo.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDaoOriginSafetyTest {
    private lateinit var database: SoundoDatabase
    private lateinit var dao: LibraryDao

    @Before fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, SoundoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.libraryDao()
    }

    @After fun closeDatabase() {
        database.close()
    }

    @Test fun repeatedTracksKeepSeparatePositionsAndRemoveOneOccurrence() = runBlocking {
        dao.upsertPlaylistTracks(listOf(
            PlaylistTrackEntity("repeat", "a", 0),
            PlaylistTrackEntity("repeat", "b", 1),
            PlaylistTrackEntity("repeat", "a", 2),
        ))
        assertEquals(listOf("a", "b", "a"), dao.playlistTrackIds("repeat"))
        dao.removePlaylistOccurrence("repeat", "a", 2)
        assertEquals(listOf("a", "b"), dao.playlistTrackIds("repeat"))
    }
    @Test fun appendPositionAfterMiddleRemovalUsesHighestPosition() = runBlocking {
        dao.insertPlaylistTrack(PlaylistTrackEntity("order", "a", 0))
        dao.insertPlaylistTrack(PlaylistTrackEntity("order", "b", 1))
        dao.insertPlaylistTrack(PlaylistTrackEntity("order", "c", 2))
        dao.removeTrackFromPlaylist("order", "b")
        assertEquals(3, dao.nextPlaylistPosition("order"))
        dao.insertPlaylistTrack(PlaylistTrackEntity("order", "d", dao.nextPlaylistPosition("order")))
        assertEquals(listOf("a", "c", "d"), dao.playlistTrackIds("order"))
    }
    @Test fun metadataEditMarksExplicitOverride() = runBlocking {
        dao.upsertTrack(track("edited", TrackOrigin.UNKNOWN))
        dao.updateTrackMetadata("edited", "My title", "My artist", 200L)
        val stored = dao.getTracks().single()
        assertEquals("My title", stored.title)
        assertEquals("My artist", stored.artist)
        assertTrue(stored.metadataOverridden)
    }
    @Test fun storageSnapshotPreservesReconciliationAndArtworkFields() = runBlocking {
        val original = track("managed", TrackOrigin.SOUNDO_DOWNLOAD).copy(
            sourceUrl = "https://example.org/source", soundcloudId = "sc-id",
            artworkUrl = "https://example.org/cover", localArtworkUri = "file:///cover",
            metadataOverridden = true,
        )
        dao.upsertTrack(original)
        val snapshot = dao.getStorageTrackSnapshots().single()
        assertEquals(original.id, snapshot.id)
        assertEquals(original.fileUri, snapshot.fileUri)
        assertEquals(original.title, snapshot.title)
        assertEquals(original.artist, snapshot.artist)
        assertEquals(original.sourceUrl, snapshot.sourceUrl)
        assertEquals(original.soundcloudId, snapshot.soundcloudId)
        assertEquals(original.artworkUrl, snapshot.artworkUrl)
        assertEquals(original.localArtworkUri, snapshot.localArtworkUri)
        assertEquals(original.updatedAt, snapshot.updatedAt)
        assertEquals(original.origin, snapshot.origin)
        assertTrue(snapshot.metadataOverridden)
    }

    @Test fun incompleteScanDoesNotUpsertPartialRowsOrDeleteExistingRows() = runBlocking {
        dao.upsertTracks(
            listOf(
                track("managed", TrackOrigin.SOUNDO_DOWNLOAD),
                track("legacy-or-device", TrackOrigin.UNKNOWN),
            ),
        )

        val deleted = dao.reconcileStorageScan(
            tracks = listOf(
                track("managed", TrackOrigin.UNKNOWN, title = "stale partial update"),
                track("partial-only", TrackOrigin.UNKNOWN),
            ),
            trackIds = listOf("managed", "partial-only"),
            scanStartedAtMs = 100L,
            scanComplete = false,
        )

        val stored = dao.getTracks().associateBy { it.id }
        assertEquals(0, deleted)
        assertEquals(setOf("managed", "legacy-or-device"), stored.keys)
        assertEquals("Managed managed", stored.getValue("managed").title)
        assertEquals(TrackOrigin.SOUNDO_DOWNLOAD, stored.getValue("managed").origin)
    }
    @Test fun completeEmptyStorageScanRemovesOnlyConfirmedManagedDownloads() = runBlocking {
        dao.upsertTracks(
            listOf(
                track("managed", TrackOrigin.SOUNDO_DOWNLOAD),
                track("legacy-or-device", TrackOrigin.UNKNOWN),
            ),
        )

        val deleted = dao.reconcileStorageScan(
            tracks = emptyList(),
            trackIds = emptyList(),
            scanStartedAtMs = 100L,
            scanComplete = true,
        )

        assertEquals(1, deleted)
        assertEquals(listOf("legacy-or-device"), dao.getTracks().map { it.id })
    }

    @Test fun reconciliationDoesNotReplaceNewerTrackWrittenAfterScanStarted() = runBlocking {
        dao.upsertTrack(track("managed", TrackOrigin.SOUNDO_DOWNLOAD, updatedAt = 200L))

        dao.reconcileStorageScan(
            tracks = listOf(track("managed", TrackOrigin.UNKNOWN, title = "stale scan")),
            trackIds = listOf("managed"),
            scanStartedAtMs = 100L,
            scanComplete = true,
        )

        val stored = dao.getTracks().single()
        assertEquals("Managed managed", stored.title)
        assertEquals(TrackOrigin.SOUNDO_DOWNLOAD, stored.origin)
    }

    @Test fun scanDoesNotRecreateTrackDeletedAfterSnapshot() = runBlocking {
        val original = track("managed", TrackOrigin.SOUNDO_DOWNLOAD)
        dao.upsertTrack(original)
        val snapshotIds = setOf(original.id)
        dao.deleteTrack(original.id)
        dao.reconcileStorageScan(
            tracks = listOf(original),
            trackIds = listOf(original.id),
            scanStartedAtMs = 100L,
            scanComplete = true,
            existingTrackIdsAtScanStart = snapshotIds,
        )
        assertTrue(dao.getTracks().isEmpty())
    }

    @Test fun targetedReconciliationProtectsConcurrentChangesAndOtherOrigins() = runBlocking {
        val changed = track("changed", TrackOrigin.SOUNDO_DOWNLOAD, updatedAt = 200L)
        val removed = track("removed", TrackOrigin.SOUNDO_DOWNLOAD)
        val device = track("device", TrackOrigin.DEVICE_AUDIO)
        dao.upsertTracks(listOf(changed, removed, device))
        val deleted = dao.reconcileStorageScan(
            tracks = listOf(changed.copy(title = "Stale"), track("new", TrackOrigin.SOUNDO_DOWNLOAD)),
            trackIds = listOf("changed", "new"),
            scanStartedAtMs = 100L,
            scanComplete = true,
            existingTrackIdsAtScanStart = setOf("changed", "removed", "device"),
            knownStaleIds = setOf("removed", "device"),
        )
        val rows = dao.getTracks().associateBy { it.id }
        assertEquals(1, deleted)
        assertEquals(setOf("changed", "device", "new"), rows.keys)
        assertEquals(changed.title, rows.getValue("changed").title)
    }

    @Test fun staleArtworkCannotOverwriteOrRecreateTrack() = runBlocking {
        val original = track("managed", TrackOrigin.SOUNDO_DOWNLOAD)
        dao.upsertTrack(original)
        dao.upsertTrack(original.copy(title = "Edited", updatedAt = 20L))
        assertEquals(0, dao.updateSyncedTrackArtwork(original.id, original.fileUri, original.artworkUrl, null, original.updatedAt, "file:///cover"))
        assertEquals("Edited", dao.getTracks().single().title)
        dao.deleteTracksByIdsBeforeScan(listOf(original.id), 100L)
        assertEquals(0, dao.updateSyncedTrackArtwork(original.id, original.fileUri, original.artworkUrl, null, 20L, "file:///cover"))
        assertTrue(dao.getTracks().isEmpty())
    }

    @Test fun rememberingExistingDownloadPreservesUserMetadata() = runBlocking {
        val original = track("managed", TrackOrigin.SOUNDO_DOWNLOAD)
        dao.upsertTrack(original)
        dao.updateTrackMetadata(original.id, "User title", "User artist", 20L)
        val saved = dao.rememberDownloadedTrack(original.copy(title = "Old title", updatedAt = 30L), createdByThisSave = false)
        assertEquals("User title", saved.title)
        assertEquals("User artist", saved.artist)
        assertTrue(dao.getTracks().single().metadataOverridden)
    }
    @Test fun staleDownloadCannotRestoreManagedOwnership() = runBlocking {
        val stale = track("ownership", TrackOrigin.SOUNDO_DOWNLOAD)
        dao.upsertTrack(stale.copy(origin = TrackOrigin.UNKNOWN))
        val saved = dao.rememberDownloadedTrack(stale, createdByThisSave = false)
        assertEquals(TrackOrigin.UNKNOWN, saved.origin)
        assertEquals(TrackOrigin.UNKNOWN, dao.getTracks().single().origin)
    }

    @Test fun originLookupIncludesOnlyManagedTracksRegardlessOfDownloadState() = runBlocking {
        dao.upsertTracks(listOf(
            track("managed-old", TrackOrigin.SOUNDO_DOWNLOAD).copy(createdAt = 1L),
            track("managed-new", TrackOrigin.SOUNDO_DOWNLOAD).copy(createdAt = 2L, downloadState = "NOT_DOWNLOADED"),
            track("device", TrackOrigin.DEVICE_AUDIO),
            track("unknown", TrackOrigin.UNKNOWN),
            track("saf", TrackOrigin.SAF_REFERENCE),
        ))
        assertEquals(listOf("managed-new", "managed-old"), dao.tracksByOrigin(TrackOrigin.SOUNDO_DOWNLOAD).map { it.id })
    }
    private fun track(
        id: String,
        origin: String,
        title: String = "Managed $id",
        updatedAt: Long = 10L,
    ) = TrackEntity(
        id = id,
        soundcloudId = null,
        title = title,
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
        updatedAt = updatedAt,
    )
}
