package com.gxbriel.soundo.library

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SoundoDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SoundoDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migratesVersionOneLibraryToLatestWithoutLosingRowsOrPlaylistOrder() {
        val dbName = "migration_v1_to_v8_${System.nanoTime()}"
        helper.createDatabase(dbName, 1).apply {
            execSQL(trackInsert("legacy_track", "content://media/legacy", "Legacy"))
            execSQL(playlistInsert("legacy_playlist"))
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('legacy_playlist', 'legacy_track', 7)")
            close()
        }

        helper.runMigrationsAndValidate(dbName, 8, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.query("SELECT title, downloadState, origin FROM tracks WHERE id = 'legacy_track'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Legacy", cursor.getString(0))
                assertEquals("DOWNLOADED", cursor.getString(1))
                assertEquals(TrackOrigin.UNKNOWN, cursor.getString(2))
            }
            db.query("SELECT COUNT(*) FROM device_audio_index").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            db.query("SELECT trackId, position FROM playlist_tracks WHERE playlistId = 'legacy_playlist'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("legacy_track", cursor.getString(0))
                assertEquals(7, cursor.getInt(1))
            }
        }
    }

    @Test
    fun deduplicatesTracksAndMergesPlaylistLinksDuringVersionFourMigration() {
        val dbName = "migration_v4_to_v5_${System.nanoTime()}"
        helper.createDatabase(dbName, 4).apply {
            execSQL(trackInsert("keeper", "content://media/shared", "First", includeDownloadState = true))
            execSQL(trackInsert("duplicate", "content://media/shared", "Duplicate", includeDownloadState = true))
            execSQL(trackInsert("other", "content://media/other", "Other", includeDownloadState = true))
            execSQL(playlistInsert("playlist"))
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('playlist', 'keeper', 6)")
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('playlist', 'duplicate', 3)")
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('playlist', 'other', 9)")
            close()
        }

        helper.runMigrationsAndValidate(dbName, 5, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.query("SELECT id FROM tracks WHERE fileUri = 'content://media/shared'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("keeper", cursor.getString(0))
                assertEquals(false, cursor.moveToNext())
            }
            db.query("SELECT trackId, position FROM playlist_tracks WHERE playlistId = 'playlist' ORDER BY position").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("keeper", cursor.getString(0))
                assertEquals(3, cursor.getInt(1))
                assertTrue(cursor.moveToNext())
                assertEquals("other", cursor.getString(0))
                assertEquals(9, cursor.getInt(1))
                assertEquals(false, cursor.moveToNext())
            }
        }
    }

    private fun trackInsert(id: String, uri: String, title: String, includeDownloadState: Boolean = false): String {
        val downloadStateColumn = if (includeDownloadState) ", downloadState" else ""
        val downloadStateValue = if (includeDownloadState) ", 'DOWNLOADED'" else ""
        return """INSERT INTO tracks (id, soundcloudId, title, artist, artworkUrl, localArtworkUri, fileUri, displayName, relativePath, bytes, durationMs, sourceUrl$downloadStateColumn, createdAt, updatedAt) VALUES ('$id', NULL, '$title', 'Artist', NULL, NULL, '$uri', '$title.mp3', NULL, 123, 456, NULL$downloadStateValue, 1, 2)"""
    }

    private fun playlistInsert(id: String): String =
        """INSERT INTO playlists (id, title, coverUrl, localCoverUri, trackCount, succeeded, failed, previewTracksJson, updatedAtMs) VALUES ('$id', 'Playlist', NULL, NULL, 1, 1, 0, '[]', 1)"""
}
