package com.gxbriel.soundo.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceAudioIndexSafetyTest {
    private lateinit var database: SoundoDatabase
    private lateinit var dao: LibraryDao

    @Before fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, SoundoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.libraryDao()
    }

    @After fun closeDatabase() = database.close()

    @Test fun incompleteScanPreservesPreviouslyIndexedDeviceAudio() = runBlocking {
        dao.upsertDeviceAudio(listOf(audio("content://media/old", "Old")))
        dao.insertDeviceAudioStaging(listOf(stage("scan-incomplete", "content://media/partial", "Partial")))

        val published = dao.commitDeviceAudioScan("scan-incomplete", scanComplete = false)

        assertEquals(0, published)
        assertEquals(listOf("content://media/old"), dao.getDeviceAudioPage(100, 0).map { it.contentUri })
    }

    @Test fun completeScanReplacesOnlyTheSeparateDeviceIndex() = runBlocking {
        dao.upsertTrack(download())
        dao.upsertDeviceAudio(listOf(audio("content://media/old", "Old")))
        dao.insertDeviceAudioStaging(listOf(stage("scan-complete", "content://media/new", "New")))

        val published = dao.commitDeviceAudioScan("scan-complete", scanComplete = true)

        assertEquals(1, published)
        assertEquals(listOf("New"), dao.getDeviceAudioPage(100, 0).map { it.title })
        assertEquals(listOf("download"), dao.getTracks().map { it.id })
    }

    @Test fun searchFindsMatchesBeyondTheFirstPage() = runBlocking {
        dao.upsertDeviceAudio(listOf(
            audio("content://media/a", "Alpha"),
            audio("content://media/b", "Beta"),
            audio("content://media/c", "Gamma").copy(artist = "Музыкант"),
        ))
        assertEquals(listOf("Gamma"), matchingDeviceAudio(dao, "музык", 2).map { it.title })
        assertEquals(3, matchingDeviceAudio(dao, "", 2).size)
    }

    @Test fun sortedPagesCoverTheWholePublishedIndex() = runBlocking {
        dao.upsertDeviceAudio(listOf(
            audio("content://media/a", "Alpha").copy(artist = "Z", durationMs = 20, dateModifiedSeconds = 3),
            audio("content://media/b", "Beta").copy(artist = "A", durationMs = 30, dateModifiedSeconds = 1),
            audio("content://media/c", "Gamma").copy(artist = "M", durationMs = 10, dateModifiedSeconds = 2),
        ))
        for ((sort, expected) in mapOf(
            "DATE_DESC" to listOf("Alpha", "Gamma", "Beta"),
            "DATE_ASC" to listOf("Beta", "Gamma", "Alpha"),
            "TITLE_ASC" to listOf("Alpha", "Beta", "Gamma"),
            "ARTIST_ASC" to listOf("Beta", "Gamma", "Alpha"),
            "DURATION_DESC" to listOf("Beta", "Alpha", "Gamma"),
        )) {
            val pages = (0..2).flatMap { dao.getSortedDeviceAudioPage(sort, 1, it) }
            assertEquals(expected, pages.map { it.title })
        }
    }

    @Test fun deviceAudioUiModelKeepsStableIdentityAndUsableMetadata() {
        val deviceTrack = audio("content://media/external_primary/audio/media/42", "Fixture")
            .copy(artist = "<unknown>", artworkUri = "content://media/external/audio/albumart/7")
        val first = deviceTrack.toTrackUiModel()
        val second = deviceTrack.toTrackUiModel()

        assertEquals(first.id, second.id)
        assertEquals(TrackOrigin.DEVICE_AUDIO, first.origin)
        assertEquals("", first.artist)
        assertEquals(deviceTrack.artworkUri, first.artworkSource)
        assertEquals("external_primary/Music/SaunDo/${deviceTrack.displayName}", first.storageKey)
        assertEquals("content://media/external/audio/media/42", first.mediaStoreAliasUri)
        assertNotEquals(first.storageKey, deviceTrack.copy(volumeName = "1234-ABCD").toTrackUiModel().storageKey)
        assertEquals(
            first.storageKey,
            deviceTrack.copy(volumeName = null, relativePath = "/storage/emulated/0/Music/SaunDo/")
                .toTrackUiModel().storageKey,
        )
    }

    private fun audio(uri: String, title: String) = DeviceAudioEntity(
        contentUri = uri,
        volumeName = "external_primary",
        title = title,
        artist = "QA",
        album = "Fixture",
        artworkUri = null,
        displayName = "$title.mp3",
        relativePath = "Music/SaunDo/",
        durationMs = 1_000L,
        sizeBytes = 100L,
        mimeType = "audio/mpeg",
        dateModifiedSeconds = 1L,
        generationModified = null,
        indexedAtMs = 1L,
    )

    private fun stage(scanId: String, uri: String, title: String) = DeviceAudioScanStageEntity(
        scanId = scanId,
        contentUri = uri,
        volumeName = "external_primary",
        title = title,
        artist = "QA",
        album = "Fixture",
        artworkUri = null,
        displayName = "$title.mp3",
        relativePath = "Music/SaunDo/",
        durationMs = 1_000L,
        sizeBytes = 100L,
        mimeType = "audio/mpeg",
        dateModifiedSeconds = 1L,
        generationModified = null,
        indexedAtMs = 1L,
    )

    private fun download() = TrackEntity(
        id = "download",
        soundcloudId = null,
        title = "Download",
        artist = "QA",
        artworkUrl = null,
        localArtworkUri = null,
        fileUri = "content://soundo/download",
        displayName = "download.mp3",
        relativePath = null,
        bytes = 100L,
        durationMs = 1_000L,
        sourceUrl = null,
        downloadState = "DOWNLOADED",
        origin = TrackOrigin.SOUNDO_DOWNLOAD,
        createdAt = 1L,
        updatedAt = 1L,
    )
}
