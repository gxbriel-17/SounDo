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

    @Test fun migration15PreservesPlaylistSessionsAndAddsDismissal() {
        val name = "playlist_dismissal_" + System.nanoTime()
        helper.createDatabase(name, 15).apply {
            execSQL("""INSERT INTO playlist_download_sessions
                (id, playlistUrl, title, totalTracks, completedTracks, failedTracks, skippedTracks, status, createdAtMs, updatedAtMs)
                VALUES ('p', 'p', 'Playlist', 3, 1, 0, 0, 'DOWNLOADING', 1, 2)""")
            close()
        }
        helper.runMigrationsAndValidate(name, 16, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.query("SELECT status, completedTracks, dismissedAt FROM playlist_download_sessions WHERE id = 'p'").use {
                assertTrue(it.moveToFirst())
                assertEquals("DOWNLOADING", it.getString(0))
                assertEquals(1, it.getInt(1))
                assertTrue(it.isNull(2))
            }
        }
    }

    @Test fun allMigrationsReachCurrentSchema() {
        val name = "migration_all_" + System.nanoTime()
        helper.createDatabase(name, 1).apply {
            execSQL(trackInsert("legacy", "content://media/legacy", "Legacy"))
            execSQL(playlistInsert("playlist"))
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('playlist', 'legacy', 0)")
            close()
        }
        helper.runMigrationsAndValidate(name, 15, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.query("SELECT title FROM tracks WHERE id = 'legacy'").use {
                assertTrue(it.moveToFirst())
                assertEquals("Legacy", it.getString(0))
            }
            db.query("SELECT trackId FROM playlist_tracks WHERE playlistId = 'playlist'").use {
                assertTrue(it.moveToFirst())
                assertEquals("legacy", it.getString(0))
            }
        }
    }

    @Test fun migration14AddsArtworkLookupIndexes() {
        val name = "artwork_indexes_" + System.nanoTime()
        helper.createDatabase(name, 14).apply {
            execSQL("""INSERT INTO tracks (id, title, artist, fileUri, displayName, bytes, durationMs,
                downloadState, origin, createdAt, updatedAt, metadataOverridden)
                VALUES ('art', 'Artwork', 'Artist', 'content://media/art', 'art', 1, 1000,
                'DOWNLOADED', 'UNKNOWN', 1, 1, 0)""")
            close()
        }
        helper.runMigrationsAndValidate(name, 15, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            for (index in listOf("index_tracks_localArtworkUri", "index_playlists_localCoverUri")) {
                db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = '$index'").use {
                    assertTrue("Missing $index", it.moveToFirst())
                }
            }
            db.query("SELECT title FROM tracks WHERE id = 'art'").use {
                assertTrue(it.moveToFirst())
                assertEquals("Artwork", it.getString(0))
            }
        }
    }

    @Test fun migration13NormalizesIndexesFromPreviouslyInstalledBuilds() {
        val name = "migration_legacy_13_" + System.nanoTime()
        helper.createDatabase(name, 13).apply {
            execSQL("DROP INDEX IF EXISTS index_tracks_sourceUrl")
            execSQL("DROP INDEX IF EXISTS index_tracks_soundcloudId")
            execSQL("DROP INDEX IF EXISTS index_playlist_tracks_playlistId_trackId")
            execSQL("CREATE INDEX index_tracks_downloadState_sourceUrl ON tracks(downloadState, sourceUrl)")
            execSQL("CREATE INDEX index_tracks_downloadState_soundcloudId ON tracks(downloadState, soundcloudId)")
            execSQL("CREATE INDEX index_tracks_localArtworkUri ON tracks(localArtworkUri)")
            execSQL("CREATE INDEX index_tracks_createdAt ON tracks(createdAt)")
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('p', 'a', 0)")
            close()
        }
        helper.runMigrationsAndValidate(name, 14, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.query("SELECT trackId FROM playlist_tracks WHERE playlistId = 'p'").use {
                assertTrue(it.moveToFirst())
                assertEquals("a", it.getString(0))
            }
        }
    }
    @Test fun migration12To13AddsLookupIndexesWithoutChangingRows() {
        val name = "lookup_indexes_" + System.nanoTime()
        helper.createDatabase(name, 12).apply {
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('p', 'a', 0)")
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('p', 'a', 1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 13, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.query("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = 'p' AND trackId = 'a'").use {
                assertTrue(it.moveToFirst())
                assertEquals(2, it.getInt(0))
            }
            for (index in listOf("index_tracks_sourceUrl", "index_tracks_soundcloudId", "index_playlist_tracks_playlistId_trackId")) {
                db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = '$index'").use {
                    assertTrue("Missing $index", it.moveToFirst())
                }
            }
        }
    }
    @Test fun migration11To12PreservesLinksAndAllowsRepeatedTracks() {
        val name = "migration_occurrences_${System.nanoTime()}"
        helper.createDatabase(name, 11).apply {
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('p', 'a', 4)")
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('p', 'b', 9)")
            close()
        }
        helper.runMigrationsAndValidate(name, 12, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('p', 'a', 2)")
            db.query("SELECT trackId FROM playlist_tracks WHERE playlistId = 'p' ORDER BY position").use { cursor ->
                val links = mutableListOf<String>()
                while (cursor.moveToNext()) links.add(cursor.getString(0))
                assertEquals(listOf("a", "b", "a"), links)
            }
        }
    }
    @Test
    fun migratesVersionOneLibraryToLatestWithoutLosingRowsOrPlaylistOrder() {
        val dbName = "migration_v1_to_v10_${System.nanoTime()}"
        helper.createDatabase(dbName, 1).apply {
            execSQL(trackInsert("legacy_track", "content://media/legacy", "Legacy"))
            execSQL(playlistInsert("legacy_playlist"))
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('legacy_playlist', 'legacy_track', 7)")
            close()
        }

        helper.runMigrationsAndValidate(dbName, 10, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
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
    fun migratesReleaseVersionFiveToLatestPreservingDownloadedRowsAndPlaylistOrder() {
        val dbName = "migration_release_v5_to_v10_${System.nanoTime()}"
        helper.createDatabase(dbName, 5).apply {
            execSQL(trackInsert("release_track_a", "content://media/release-a", "Release A", includeDownloadState = true))
            execSQL(trackInsert("release_track_b", "content://media/release-b", "Release B", includeDownloadState = true))
            execSQL(playlistInsert("release_playlist"))
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('release_playlist', 'release_track_b', 4)")
            execSQL("INSERT INTO playlist_tracks (playlistId, trackId, position) VALUES ('release_playlist', 'release_track_a', 9)")
            close()
        }

        helper.runMigrationsAndValidate(dbName, 10, true, *SoundoDatabase.ALL_MIGRATIONS).use { db ->
            db.query("SELECT id, fileUri, displayName, bytes, durationMs, downloadState, origin FROM tracks ORDER BY id").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("release_track_a", cursor.getString(0))
                assertEquals("content://media/release-a", cursor.getString(1))
                assertEquals("Release A.mp3", cursor.getString(2))
                assertEquals(123L, cursor.getLong(3))
                assertEquals(456L, cursor.getLong(4))
                assertEquals("DOWNLOADED", cursor.getString(5))
                assertEquals(TrackOrigin.UNKNOWN, cursor.getString(6))
                assertTrue(cursor.moveToNext())
                assertEquals("release_track_b", cursor.getString(0))
                assertEquals("content://media/release-b", cursor.getString(1))
                assertEquals(false, cursor.moveToNext())
            }
            db.query("SELECT trackId, position FROM playlist_tracks WHERE playlistId = 'release_playlist' ORDER BY position").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("release_track_b", cursor.getString(0))
                assertEquals(4, cursor.getInt(1))
                assertTrue(cursor.moveToNext())
                assertEquals("release_track_a", cursor.getString(0))
                assertEquals(9, cursor.getInt(1))
                assertEquals(false, cursor.moveToNext())
            }
            db.query("SELECT COUNT(*) FROM device_audio_index").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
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
