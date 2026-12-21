package com.gxbriel.soundo

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.SavedPlaylist
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.library.PlaylistDownloadSessionEntity
import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity
import com.gxbriel.soundo.library.SoundoDatabase
import com.gxbriel.soundo.library.TrackEntity
import com.gxbriel.soundo.playback.PlayerRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class PlaylistResumePlaybackUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun resumedImportKeepsOrderAndPlaysTheSelectedRepeatedOccurrence() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val id = "qa-resume-${UUID.randomUUID()}"
        val audioA = File(context.cacheDir, "$id-a.wav")
        val audioB = File(context.cacheDir, "$id-b.wav")
        writeSilentWav(audioA)
        writeSilentWav(audioB)
        val a = Uri.fromFile(audioA).toString()
        val b = Uri.fromFile(audioB).toString()
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        try {
            val (playlist, tracks) = runBlocking {
                fun track(uri: String, title: String) = TrackEntity(
                    id = uri, soundcloudId = null, title = title, artist = "QA", artworkUrl = null,
                    localArtworkUri = null, fileUri = uri, displayName = title, relativePath = null,
                    bytes = 480_044, durationMs = 30_000, sourceUrl = null, downloadState = "DOWNLOADED",
                    createdAt = 1, updatedAt = 1,
                )
                dao.upsertTracks(listOf(track(a, "A"), track(b, "B")))
                val now = System.currentTimeMillis()
                val session = PlaylistDownloadSessionEntity(id, id, "Resume fixture", null, null, 4, 1, 2, 1, "PAUSED", now, now)
                val first = PlaylistDownloadTaskEntity(id, 1, "a", null, "A", "QA", null, 30, "COMPLETED", null, a, 480_044, now)
                dao.replacePlaylistSession(session, listOf(
                    first,
                    first.copy(position = 2, trackUrl = "b", title = "B", status = "FAILED", fileUri = null),
                    first.copy(position = 3, status = "SKIPPED_EXISTS"),
                    first.copy(position = 4, trackUrl = "pending", status = "FAILED", fileUri = null),
                ))
                val saved = SavedPlaylist(id, "Resume fixture", trackCount = 4, succeeded = 1, failed = 2, updatedAtMs = now)
                LibraryRepository.finishPlaylistDownload(context, saved, "PAUSED", 1)
                assertEquals(listOf(a, a), dao.playlistTrackIds(id))
                dao.updatePlaylistTaskState(id, 2, "COMPLETED", null, b, 480_044, now + 1)
                LibraryRepository.finishPlaylistDownload(context, saved.copy(succeeded = 2, failed = 1), "PAUSED", 1)
                assertEquals(listOf(a, b, a), dao.playlistTrackIds(id))
                val playlist = dao.playlistById(id)
                assertNotNull(playlist)
                checkNotNull(playlist) to dao.getTracksForPlaylist(id)
            }
            assertEquals(listOf(a, b, a), tracks.map { it.fileUri })
            compose.setContent {
                MaterialTheme {
                    PlaylistDetailScreen(playlist, tracks, onBack = {}, onPlayAll = {}, onPlayTrack = { index ->
                        PlayerRepository.playQueueItemAt(context, tracks.map { it.toPlayableTrack() }, index)
                    })
                }
            }
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(4)
            compose.onNodeWithTag("playlist_track_2").performClick()
            compose.waitUntil(timeoutMillis = 15_000) {
                val progress = PlayerRepository.playerProgressState.value
                progress.isSeekable && progress.mediaItemIndex == 2 && progress.mediaUri == a
            }
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
            runBlocking {
                dao.clearPlaylistTracks(id)
                dao.deletePlaylist(id)
                dao.deletePlaylistTasksForSession(id)
                db.openHelper.writableDatabase.execSQL("DELETE FROM playlist_download_sessions WHERE id = ?", arrayOf(id))
                dao.deleteTrack(a)
                dao.deleteTrack(b)
            }
            audioA.delete()
            audioB.delete()
        }
    }

    private fun writeSilentWav(file: File) {
        val sampleRate = 8_000
        val dataSize = sampleRate * 30 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(sampleRate)
            .putInt(sampleRate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(dataSize).array()
        file.outputStream().use { it.write(header); it.write(ByteArray(dataSize)) }
    }
}
