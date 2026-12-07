package com.gxbriel.soundo.library

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        DownloadHistoryEntity::class,
        PlaylistDownloadSessionEntity::class,
        PlaylistDownloadTaskEntity::class,
    ],
    version = 6,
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
                    .addMigrations(MIGRATION_1_2)
                    .addMigrations(MIGRATION_2_3)
                    .addMigrations(MIGRATION_3_4)
                    .addMigrations(MIGRATION_4_5)
                    .addMigrations(MIGRATION_5_6)
                    .fallbackToDestructiveMigration()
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
                    DELETE FROM tracks
                    WHERE rowid NOT IN (
                        SELECT MIN(rowid)
                        FROM tracks
                        GROUP BY fileUri
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_tracks_fileUri ON tracks(fileUri)")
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
                    INSERT OR IGNORE INTO tracks_new (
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
    }
}

