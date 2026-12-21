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
    @Test fun removingManifestEntryPreservesOtherPlaylists() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val dir = java.io.File(base.cacheDir, "manifest-test-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(base) {
            override fun getFilesDir(): java.io.File = dir
        }
        try {
            val storage = com.gxbriel.soundo.backend.StorageManager
            storage.savePlaylistManifest(context, com.gxbriel.soundo.backend.SavedPlaylist("first", "First"))
            storage.savePlaylistManifest(context, com.gxbriel.soundo.backend.SavedPlaylist("second", "Second"))
            storage.removePlaylistManifestEntry(context, "first")
            assertEquals(listOf("second"), storage.listSavedPlaylists(context).map { it.id })
            storage.removePlaylistManifestEntry(context, "missing")
            assertEquals(listOf("second"), storage.listSavedPlaylists(context).map { it.id })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun invalidManifestIsPreservedBeforeWriting() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val dir = java.io.File(base.cacheDir, "manifest-test-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(base) {
            override fun getFilesDir(): java.io.File = dir
        }
        try {
            val corrupt = "[invalid"
            java.io.File(dir, "playlists.json").writeText(corrupt)
            val storage = com.gxbriel.soundo.backend.StorageManager
            storage.savePlaylistManifest(context, com.gxbriel.soundo.backend.SavedPlaylist("new", "New"))
            val backup = dir.listFiles()!!.single { it.name.startsWith("playlists.json.corrupt-") }
            assertEquals(corrupt, backup.readText())
            assertEquals(listOf("new"), storage.listSavedPlaylists(context).map { it.id })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun malformedEntriesSurviveSaveAndRemoval() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val dir = java.io.File(base.cacheDir, "manifest-test-" + java.util.UUID.randomUUID()).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(base) {
            override fun getFilesDir(): java.io.File = dir
        }
        try {
            val file = java.io.File(dir, "playlists.json")
            file.writeText("""[17,{"extra":"legacy"},{"id":"keep","title":"Keep"},{"id":"remove"},null]""")
            val storage = com.codex.soundclouddownload.backend.StorageManager
            storage.savePlaylistManifest(context, com.codex.soundclouddownload.backend.SavedPlaylist("new", "New"))
            storage.removePlaylistManifestEntry(context, "remove")
            val entries = org.json.JSONArray(file.readText())
            assertEquals(5, entries.length())
            assertEquals(17, entries.getInt(0))
            assertEquals("legacy", entries.getJSONObject(1).getString("extra"))
            assertEquals("keep", entries.getJSONObject(2).getString("id"))
            assertEquals(true, entries.isNull(3))
            assertEquals("new", entries.getJSONObject(4).getString("id"))
        } finally {
            dir.deleteRecursively()
        }
    }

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
