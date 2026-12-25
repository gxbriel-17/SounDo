package com.gxbriel.soundo.library

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.PlaylistDownloadOrchestrator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistSessionVisibilityTest {
    @Test fun recoversInterruptedSessionsWithoutOpeningOrUndismissingThem() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("runSessionRecovery") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        val prefix = "qa-recovery-${System.nanoTime()}"
        val statuses = listOf("QUEUED", "DOWNLOADING", "PAUSED", "FAILED", "PREPARED", "CANCELLED")
        try {
            statuses.forEach { status ->
                val id = "$prefix-$status"
                dao.replacePlaylistSession(
                    PlaylistDownloadSessionEntity(id, id, status, null, null, 2, 0, 0, 0, status, 1, 2, dismissedAt = 3),
                    listOf(PlaylistDownloadTaskEntity(id, 1, "track", null, "Track", null, null, 10, "DOWNLOADING", null, null, null, 2)),
                )
            }
            PlaylistDownloadOrchestrator.recoverInterruptedSessions(context)
            for (status in statuses) {
                val id = "$prefix-$status"
                val session = dao.getPlaylistSession(id)!!
                val interrupted = status == "QUEUED" || status == "DOWNLOADING"
                assertEquals(if (interrupted) "PAUSED" else status, session.status)
                assertEquals(3L, session.dismissedAt)
                assertEquals(if (interrupted) "QUEUED" else "DOWNLOADING", dao.getTasksForSession(id).single().status)
            }
        } finally {
            statuses.forEach { status ->
                val id = "$prefix-$status"
                db.openHelper.writableDatabase.execSQL("DELETE FROM playlist_download_tasks WHERE sessionId = ?", arrayOf(id))
                db.openHelper.writableDatabase.execSQL("DELETE FROM playlist_download_sessions WHERE id = ?", arrayOf(id))
            }
        }
    }

    @Test fun dismissalResumeAndCancellationAreIndependent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SoundoDatabase::class.java).build()
        try {
            val dao = db.libraryDao()
            val session = PlaylistDownloadSessionEntity("p", "p", "Playlist", null, null, 3, 1, 0, 0, "PAUSED", 1, 2)
            val task = PlaylistDownloadTaskEntity("p", 1, "track", null, "Track", null, null, 10, "COMPLETED", null, "content://fixture/1", 10, 2)
            dao.replacePlaylistSession(session, listOf(task))
            dao.updatePlaylistSessionDismissedAt("p", 3, 3)
            assertEquals("PAUSED", dao.getPlaylistSession("p")?.status)
            assertEquals(listOf(task), dao.getTasksForSession("p"))
            assertEquals(3L, dao.getPlaylistSession("p")?.dismissedAt)
            assertEquals(1, dao.observeUnfinishedPlaylistSessions().first().size)
            assertEquals(0, dao.getVisibleActivePlaylistSessions().size)
            dao.resumePlaylistSession("p", "DOWNLOADING", 4)
            assertNull(dao.getPlaylistSession("p")?.dismissedAt)
            dao.updatePlaylistSessionStatus("p", "CANCELLED", 5)
            assertEquals(0, dao.observeUnfinishedPlaylistSessions().first().size)
            assertEquals(listOf(task), dao.getTasksForSession("p"))
        } finally { db.close() }
    }
}
