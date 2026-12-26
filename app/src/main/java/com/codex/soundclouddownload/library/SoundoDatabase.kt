package com.gxbriel.soundo.library

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gxbriel.soundo.BuildConfig
import java.util.concurrent.Executor

@Database(
    entities = [
        TrackEntity::class,
        DeviceAudioEntity::class,
        DeviceAudioScanStageEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        DownloadHistoryEntity::class,
        PlaylistDownloadSessionEntity::class,
        PlaylistDownloadTaskEntity::class,
    ],
    version = 16,
    exportSchema = true,
)
abstract class SoundoDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile
        private var instance: SoundoDatabase? = null

        fun get(context: Context): SoundoDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SoundoDatabase::class.java,
                    "soundo_library.db",
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .apply {
                        if (BuildConfig.BUILD_TYPE == "benchmark") {
                            setQueryCallback({ _, _ -> LibraryResourceAudit.query() }, Executor { it.run() })
                        }
                    }
                    .build()
                    .also { instance = it }
            }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN downloadState TEXT NOT NULL DEFAULT 'DOWNLOADED'")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN waveformUrl TEXT")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_download_sessions (
                        id TEXT NOT NULL PRIMARY KEY,
                        playlistUrl TEXT NOT NULL,
                        title TEXT NOT NULL,
                        author TEXT,
                        coverUrl TEXT,
                        totalTracks INTEGER NOT NULL,
                        completedTracks INTEGER NOT NULL,
                        failedTracks INTEGER NOT NULL,
                        skippedTracks INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_download_tasks (
                        sessionId TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        trackUrl TEXT NOT NULL,
                        trackId TEXT,
                        title TEXT NOT NULL,
                        artist TEXT,
                        artworkUrl TEXT,
                        durationSeconds INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        error TEXT,
                        fileUri TEXT,
                        bytes INTEGER,
                        updatedAtMs INTEGER NOT NULL,
                        PRIMARY KEY(sessionId, position)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TEMP TABLE migration_track_id_map (
                        duplicateId TEXT NOT NULL PRIMARY KEY,
                        keeperId TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO migration_track_id_map (duplicateId, keeperId)
                    SELECT duplicate.id, keeper.id
                    FROM tracks AS duplicate
                    JOIN tracks AS keeper ON keeper.fileUri = duplicate.fileUri
                    WHERE keeper.rowid = (
                        SELECT MIN(candidate.rowid)
                        FROM tracks AS candidate
                        WHERE candidate.fileUri = duplicate.fileUri
                    ) AND duplicate.rowid != keeper.rowid
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    UPDATE playlist_tracks
                    SET position = MIN(
                        position,
                        COALESCE(
                            (
                                SELECT MIN(duplicate_link.position)
                                FROM playlist_tracks AS duplicate_link
                                JOIN migration_track_id_map AS id_map
                                    ON id_map.duplicateId = duplicate_link.trackId
                                WHERE duplicate_link.playlistId = playlist_tracks.playlistId
                                    AND id_map.keeperId = playlist_tracks.trackId
                            ),
                            position
                        )
                    )
                    WHERE trackId IN (SELECT keeperId FROM migration_track_id_map)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO playlist_tracks (playlistId, trackId, position)
                    SELECT duplicate_link.playlistId, id_map.keeperId, MIN(duplicate_link.position)
                    FROM playlist_tracks AS duplicate_link
                    JOIN migration_track_id_map AS id_map
                        ON id_map.duplicateId = duplicate_link.trackId
                    GROUP BY duplicate_link.playlistId, id_map.keeperId
                    ORDER BY MIN(duplicate_link.position)
                    """.trimIndent(),
                )
                db.execSQL(
                    "DELETE FROM playlist_tracks WHERE trackId IN (SELECT duplicateId FROM migration_track_id_map)",
                )
                db.execSQL(
                    "DELETE FROM tracks WHERE id IN (SELECT duplicateId FROM migration_track_id_map)",
                )
                db.execSQL("DROP TABLE migration_track_id_map")
                db.execSQL(
                    """
                    CREATE TABLE tracks_new (
                        id TEXT NOT NULL PRIMARY KEY,
                        soundcloudId TEXT,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        artworkUrl TEXT,
                        localArtworkUri TEXT,
                        fileUri TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        relativePath TEXT,
                        bytes INTEGER NOT NULL,
                        durationMs INTEGER NOT NULL,
                        sourceUrl TEXT,
                        downloadState TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO tracks_new (
                        id, soundcloudId, title, artist, artworkUrl, localArtworkUri,
                        fileUri, displayName, relativePath, bytes, durationMs, sourceUrl,
                        downloadState, createdAt, updatedAt
                    )
                    SELECT
                        id, soundcloudId, title, artist, artworkUrl, localArtworkUri,
                        fileUri, displayName, relativePath, bytes, durationMs, sourceUrl,
                        downloadState, createdAt, updatedAt
                    FROM tracks
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE tracks")
                db.execSQL("ALTER TABLE tracks_new RENAME TO tracks")
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX index_tracks_fileUri ON tracks(fileUri)
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tracks_new (
                        id TEXT NOT NULL PRIMARY KEY,
                        soundcloudId TEXT,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        artworkUrl TEXT,
                        localArtworkUri TEXT,
                        fileUri TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        relativePath TEXT,
                        bytes INTEGER NOT NULL,
                        durationMs INTEGER NOT NULL,
                        sourceUrl TEXT,
                        downloadState TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO tracks_new (
                        id, soundcloudId, title, artist, artworkUrl, localArtworkUri,
                        fileUri, displayName, relativePath, bytes, durationMs, sourceUrl, downloadState, createdAt, updatedAt
                    )
                    SELECT id, soundcloudId, title, artist, artworkUrl, localArtworkUri,
                        fileUri, displayName, relativePath, bytes, durationMs, sourceUrl, downloadState, createdAt, updatedAt
                    FROM tracks
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE tracks")
                db.execSQL("ALTER TABLE tracks_new RENAME TO tracks")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_tracks_fileUri ON tracks(fileUri)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Existing rows have ambiguous ownership. Never infer file ownership from
                // a folder, filename, or URI; destructive actions stay disabled for them.
                db.execSQL("ALTER TABLE tracks ADD COLUMN origin TEXT NOT NULL DEFAULT 'UNKNOWN'")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS device_audio_index (contentUri TEXT NOT NULL PRIMARY KEY, volumeName TEXT, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, durationMs INTEGER NOT NULL, sizeBytes INTEGER NOT NULL, mimeType TEXT, dateModifiedSeconds INTEGER NOT NULL, generationModified INTEGER, indexedAtMs INTEGER NOT NULL)""",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_device_audio_index_title_contentUri ON device_audio_index(title, contentUri)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS device_audio_scan_staging (scanId TEXT NOT NULL, contentUri TEXT NOT NULL, volumeName TEXT, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, durationMs INTEGER NOT NULL, sizeBytes INTEGER NOT NULL, mimeType TEXT, dateModifiedSeconds INTEGER NOT NULL, generationModified INTEGER, indexedAtMs INTEGER NOT NULL, PRIMARY KEY(scanId, contentUri))""")
            }
        }
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE device_audio_index ADD COLUMN artworkUri TEXT")
                db.execSQL("ALTER TABLE device_audio_scan_staging ADD COLUMN artworkUri TEXT")
            }
        }
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE device_audio_index ADD COLUMN displayName TEXT")
                db.execSQL("ALTER TABLE device_audio_index ADD COLUMN relativePath TEXT")
                db.execSQL("ALTER TABLE device_audio_scan_staging ADD COLUMN displayName TEXT")
                db.execSQL("ALTER TABLE device_audio_scan_staging ADD COLUMN relativePath TEXT")
            }
        }
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN metadataOverridden INTEGER NOT NULL DEFAULT 0")
            }
        }
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE playlist_tracks_new (playlistId TEXT NOT NULL, trackId TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(playlistId, position))")
                db.execSQL("""INSERT INTO playlist_tracks_new (playlistId, trackId, position)
                    SELECT p.playlistId, p.trackId, (SELECT COUNT(*) FROM playlist_tracks q
                    WHERE q.playlistId = p.playlistId AND (q.position < p.position OR (q.position = p.position AND q.trackId < p.trackId)))
                    FROM playlist_tracks p""")
                db.execSQL("DROP TABLE playlist_tracks")
                db.execSQL("ALTER TABLE playlist_tracks_new RENAME TO playlist_tracks")
            }
        }
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_sourceUrl ON tracks(sourceUrl)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_soundcloudId ON tracks(soundcloudId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_tracks_playlistId_trackId ON playlist_tracks(playlistId, trackId)")
            }
        }
        // Version 13 was shipped with different identity hashes on different builds.
        // Normalize its indexes without changing any user rows.
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_tracks_downloadState_sourceUrl")
                db.execSQL("DROP INDEX IF EXISTS index_tracks_downloadState_soundcloudId")
                db.execSQL("DROP INDEX IF EXISTS index_tracks_localArtworkUri")
                db.execSQL("DROP INDEX IF EXISTS index_tracks_createdAt")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_sourceUrl ON tracks(sourceUrl)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_soundcloudId ON tracks(soundcloudId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_tracks_playlistId_trackId ON playlist_tracks(playlistId, trackId)")
            }
        }
        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_localArtworkUri ON tracks(localArtworkUri)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlists_localCoverUri ON playlists(localCoverUri)")
            }
        }
        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlist_download_sessions ADD COLUMN dismissedAt INTEGER DEFAULT NULL")
            }
        }
        val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
        )
    }
}

