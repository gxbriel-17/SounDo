package com.gxbriel.soundo.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScannedPlaylistSafetyTest {
    @Test fun staleScanCannotOverwriteOrRecreatePlaylist() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), SoundoDatabase::class.java,
        ).build()
        try {
            val dao = db.libraryDao()
            val playlist = PlaylistEntity("p", "Original", "old", "file:///cover", 2, 2, 0, "[]", 10L)
            dao.upsertPlaylist(playlist.copy(title = "User edit", updatedAtMs = 20L))
            assertEquals(0, dao.updateScannedPlaylist("p", "Stale", "new", 1, 1, 0, "[]", 10L, 10L))
            assertEquals("User edit", dao.playlistById("p")?.title)
            dao.deletePlaylist("p")
            assertEquals(0, dao.updateScannedPlaylist("p", "Stale", "new", 1, 1, 0, "[]", 10L, 10L))
            assertNull(dao.playlistById("p"))
            dao.upsertPlaylist(playlist)
            assertEquals(1, dao.updateScannedPlaylist("p", "Updated", "new", 2, 2, 0, "[]", 30L, 10L))
            assertNull(dao.playlistById("p")?.localCoverUri)
        } finally {
            db.close()
        }
    }
}
