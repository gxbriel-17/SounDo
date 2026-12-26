package com.gxbriel.soundo.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class PlaylistRelationCount(val playlistId: String, val trackCount: Int)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM tracks ORDER BY createdAt DESC")
    fun observeTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks ORDER BY createdAt DESC")
    suspend fun getTracks(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE origin = :origin ORDER BY createdAt DESC")
    suspend fun tracksByOrigin(origin: String): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackById(id: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun getTracksByIds(ids: List<String>): List<TrackEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM tracks WHERE id = :id)")
    suspend fun trackExists(id: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM tracks WHERE fileUri = :fileUri)")
    suspend fun trackExistsByFileUri(fileUri: String): Boolean

    @Query("SELECT fileUri FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackFileUriById(id: String): String?

    @Query("SELECT origin FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackOriginById(id: String): String?

    @Query("SELECT * FROM tracks WHERE fileUri = :fileUri LIMIT 1")
    suspend fun getTrackByFileUri(fileUri: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE downloadState = 'DOWNLOADED' AND sourceUrl = :source ORDER BY createdAt DESC")
    suspend fun downloadedBySource(source: String): List<TrackEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM tracks WHERE downloadState = 'DOWNLOADED' AND sourceUrl = :source)")
    suspend fun hasDownloadedBySource(source: String): Boolean

    @Query("""SELECT * FROM tracks WHERE downloadState = 'DOWNLOADED' AND sourceUrl IN (:sources)
        UNION
        SELECT * FROM tracks WHERE downloadState = 'DOWNLOADED' AND soundcloudId = :soundcloudId
        ORDER BY createdAt DESC""")
    suspend fun downloadedByIdentity(sources: List<String>, soundcloudId: String?): List<TrackEntity>

    // SQLite lower/trim only agree with Kotlin for printable ASCII. Keep every
    // other row as a candidate and perform the definitive comparison in Kotlin.
    @Query("""
        SELECT id, title, artist FROM tracks
        WHERE downloadState = 'DOWNLOADED'
          AND id >= COALESCE(:afterId, '') AND (:afterId IS NULL OR id != :afterId)
          AND (:includeAll OR title GLOB '*[^ -~]*' OR artist GLOB '*[^ -~]*'
               OR instr(title, char(0)) > 0 OR instr(artist, char(0)) > 0
               OR instr(title, '|') > 0 OR instr(artist, '|') > 0
               OR (lower(trim(artist)) = :artist AND substr(lower(trim(title)), 1, length(:title)) = :title))
        ORDER BY id ASC LIMIT :limit
    """)
    suspend fun downloadedMetadataCandidatesPage(
        title: String, artist: String, includeAll: Boolean, afterId: String?, limit: Int,
    ): List<TrackIdentityCandidate>

    @Transaction
    suspend fun downloadedByMetadataIdentity(title: String, artist: String): List<TrackEntity> {
        val key = trackIdentityKey(title, artist)
        val normalizedTitle = normalizedTrackIdentityTitle(title)
        val normalizedArtist = normalizedTrackIdentityArtist(artist)
        val includeAll = '|' in normalizedTitle || '|' in normalizedArtist
        val matchingIds = mutableListOf<String>()
        var afterId: String? = null
        while (true) {
            val page = downloadedMetadataCandidatesPage(normalizedTitle, normalizedArtist, includeAll, afterId, 256)
            if (page.isEmpty()) break
            for (candidate in page) {
                if (trackIdentityKey(candidate.title, candidate.artist) == key) {
                    matchingIds.add(candidate.id)
                }
            }
            afterId = page.last().id
        }
        if (matchingIds.isEmpty()) return emptyList()
        val matches = mutableListOf<TrackEntity>()
        for (batch in staleTrackIdBatches(matchingIds)) {
            matches.addAll(getTracksByIds(batch))
        }
        return matches.sortedByDescending { it.createdAt }
    }

    @Query("""SELECT id, soundcloudId, title, artist, artworkUrl, localArtworkUri, fileUri,
        displayName, relativePath, bytes, durationMs, sourceUrl, downloadState, origin,
        updatedAt, metadataOverridden FROM tracks""")
    suspend fun getStorageTrackSnapshots(): List<StorageTrackSnapshot>

    @Query("SELECT id, updatedAt, origin FROM tracks")
    suspend fun getTrackUpdateStamps(): List<TrackUpdateStamp>

    @Query("SELECT id, updatedAt, origin FROM tracks WHERE id IN (:ids)")
    suspend fun getTrackUpdateStampsByIds(ids: List<String>): List<TrackUpdateStamp>

    @Query("SELECT * FROM device_audio_index ORDER BY title ASC, contentUri ASC LIMIT :limit OFFSET :offset")
    suspend fun getDeviceAudioPage(limit: Int, offset: Int): List<DeviceAudioEntity>

    @Query("""
        SELECT * FROM device_audio_index ORDER BY
        CASE WHEN :sort = 'DATE_DESC' THEN CASE WHEN dateModifiedSeconds > 0 THEN dateModifiedSeconds * 1000 ELSE indexedAtMs END END DESC,
        CASE WHEN :sort = 'DATE_ASC' THEN CASE WHEN dateModifiedSeconds > 0 THEN dateModifiedSeconds * 1000 ELSE indexedAtMs END END ASC,
        CASE WHEN :sort = 'TITLE_ASC' THEN title END COLLATE NOCASE ASC,
        CASE WHEN :sort = 'ARTIST_ASC' THEN artist END COLLATE NOCASE ASC,
        CASE WHEN :sort = 'DURATION_DESC' THEN durationMs END DESC,
        contentUri ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getSortedDeviceAudioPage(sort: String, limit: Int, offset: Int): List<DeviceAudioEntity>

    @Query("SELECT COUNT(*) FROM device_audio_index")
    suspend fun getDeviceAudioCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDeviceAudio(tracks: List<DeviceAudioEntity>)

    @Query("SELECT DISTINCT volumeName FROM device_audio_index WHERE volumeName IS NOT NULL")
    suspend fun getIndexedDeviceAudioVolumes(): List<String>

    @Query("DELETE FROM device_audio_scan_staging")
    suspend fun clearDeviceAudioStaging()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeviceAudioStaging(batch: List<DeviceAudioScanStageEntity>)

    @Query("DELETE FROM device_audio_scan_staging WHERE scanId = :scanId")
    suspend fun deleteDeviceAudioStaging(scanId: String)

    @Query("SELECT COUNT(*) FROM device_audio_scan_staging WHERE scanId = :scanId")
    suspend fun deviceAudioStagingCount(scanId: String): Int

    @Query("DELETE FROM device_audio_index")
    suspend fun clearDeviceAudioIndex()

    @Query("""
        INSERT INTO device_audio_index (
            contentUri, volumeName, title, artist, album, artworkUri, durationMs, sizeBytes,
            mimeType, dateModifiedSeconds, generationModified, indexedAtMs, displayName, relativePath
        )
        SELECT contentUri, volumeName, title, artist, album, artworkUri, durationMs, sizeBytes,
            mimeType, dateModifiedSeconds, generationModified, indexedAtMs, displayName, relativePath
        FROM device_audio_scan_staging WHERE scanId = :scanId
    """)
    suspend fun publishDeviceAudioStaging(scanId: String)

    @Transaction
    suspend fun commitDeviceAudioScan(scanId: String, scanComplete: Boolean): Int {
        if (!scanComplete) return 0
        val count = deviceAudioStagingCount(scanId)
        clearDeviceAudioIndex()
        publishDeviceAudioStaging(scanId)
        deleteDeviceAudioStaging(scanId)
        return count
    }
    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun trackCount(): Int

    @Query(
        """
        SELECT tracks.* FROM tracks
        INNER JOIN playlist_tracks ON playlist_tracks.trackId = tracks.id
        WHERE playlist_tracks.playlistId = :playlistId
        ORDER BY playlist_tracks.position ASC
        """,
    )
    suspend fun getTracksForPlaylist(playlistId: String): List<TrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET localArtworkUri = :artwork WHERE id = :id AND fileUri = :fileUri AND artworkUrl IS :source AND localArtworkUri IS :previous AND updatedAt = :stamp")
    suspend fun updateSyncedTrackArtwork(id: String, fileUri: String, source: String?, previous: String?, stamp: Long, artwork: String): Int

    @Query("UPDATE playlists SET localCoverUri = :artwork WHERE id = :id AND coverUrl IS :source AND localCoverUri IS :previous AND updatedAtMs = :stamp")
    suspend fun updateSyncedPlaylistArtwork(id: String, source: String?, previous: String?, stamp: Long, artwork: String): Int

    @Query("DELETE FROM tracks WHERE id IN (:ids) AND origin = 'SOUNDO_DOWNLOAD' AND updatedAt < :scanStartedAtMs")
    suspend fun deleteTracksByIdsBeforeScan(ids: List<String>, scanStartedAtMs: Long): Int

    @Query("DELETE FROM tracks WHERE origin = 'SOUNDO_DOWNLOAD' AND updatedAt < :scanStartedAtMs")
    suspend fun deleteTracksNotInEmptyScan(scanStartedAtMs: Long): Int

    @Transaction
    suspend fun reconcileStorageScan(
        tracks: List<TrackEntity>,
        trackIds: List<String>,
        scanStartedAtMs: Long,
        scanComplete: Boolean,
        existingTrackIdsAtScanStart: Set<String> = emptySet(),
        knownStaleIds: Set<String>? = null,
    ): Int {
        // A failed/partial query is not authoritative. Never let it upsert partial results
        // or interpret a missing row as removed from storage.
        if (!scanComplete) return 0
        val stamps = if (knownStaleIds == null) {
            getTrackUpdateStamps()
        } else {
            // The scan already materialized the snapshot. Recheck only rows being
            // upserted; deletion is guarded by origin and timestamp in SQL.
            staleTrackIdBatches(tracks.map { it.id }).flatMap { getTrackUpdateStampsByIds(it) }
        }
        LibraryResourceAudit.stamps(stamps.size)
        val latestUpdateById = stamps.associateBy { it.id }
        val safeTracks = tracks.filter { track ->
            val latest = latestUpdateById[track.id]
            if (latest == null) track.id !in existingTrackIdsAtScanStart
            else latest.updatedAt < scanStartedAtMs
        }
        if (safeTracks.isNotEmpty()) upsertTracks(safeTracks)
        if (trackIds.isEmpty()) return deleteTracksNotInEmptyScan(scanStartedAtMs)

        val scannedIdSet = trackIds.toHashSet()
        val staleIds = knownStaleIds?.toList() ?: latestUpdateById.entries
            .asSequence()
            .filter { (id, stamp) ->
                stamp.origin == TrackOrigin.SOUNDO_DOWNLOAD &&
                    stamp.updatedAt < scanStartedAtMs && id !in scannedIdSet
            }
            .map { it.key }
            .toList()
        if (staleIds.isEmpty()) return 0

        var deleted = 0
        for (batch in staleTrackIdBatches(staleIds)) {
            deleted += deleteTracksByIdsBeforeScan(batch, scanStartedAtMs)
        }
        return deleted
    }

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun deleteTrack(trackId: String)

    @Query("DELETE FROM tracks")
    suspend fun deleteAllTracks()

    @Query("DELETE FROM playlist_tracks")
    suspend fun deleteAllPlaylistTracks()

    @Query("DELETE FROM playlists")
    suspend fun deleteAllPlaylists()

    @Query("DELETE FROM download_history")
    suspend fun deleteAllDownloadHistory()

    @Query("DELETE FROM playlist_download_sessions")
    suspend fun deleteAllPlaylistSessions()

    @Query("DELETE FROM playlist_download_tasks")
    suspend fun deleteAllPlaylistTasks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrackIfMissing(track: TrackEntity): Long
    @Transaction
    suspend fun rememberDownloadedTrack(track: TrackEntity, createdByThisSave: Boolean): TrackEntity {
        val existing = getTrackByFileUri(track.fileUri)
        val origin = if (createdByThisSave) TrackOrigin.SOUNDO_DOWNLOAD else existing?.origin ?: TrackOrigin.UNKNOWN
        val merged = if (existing == null) track.copy(origin = origin) else track.copy(
            origin = origin,
            id = existing.id,
            createdAt = existing.createdAt,
            metadataOverridden = existing.metadataOverridden,
            title = if (existing.metadataOverridden) existing.title else track.title,
            artist = if (existing.metadataOverridden) existing.artist else track.artist,
        )
        upsertTrack(merged)
        return merged
    }

    @Query("UPDATE tracks SET downloadState = :downloadState, updatedAt = :updatedAt WHERE id = :trackId")
    suspend fun updateTrackDownloadState(trackId: String, downloadState: String, updatedAt: Long)

    @Query("UPDATE tracks SET downloadState = :downloadState, updatedAt = :updatedAt WHERE fileUri = :fileUri")
    suspend fun updateTrackDownloadStateByUri(fileUri: String, downloadState: String, updatedAt: Long)

    @Query("UPDATE tracks SET title = :title, artist = :artist, metadataOverridden = 1, updatedAt = :updatedAt WHERE id = :trackId")
    suspend fun updateTrackMetadata(trackId: String, title: String, artist: String, updatedAt: Long)

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun playlistById(id: String): PlaylistEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId)")
    suspend fun hasPlaylistTrack(playlistId: String, trackId: String): Boolean
    @Query("SELECT * FROM playlists ORDER BY updatedAtMs DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY updatedAtMs DESC")
    suspend fun getPlaylists(): List<PlaylistEntity>

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun playlistCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(playlists: List<PlaylistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistIfMissing(playlist: PlaylistEntity): Long

    @Query("""
        UPDATE playlists SET title = :title,
        localCoverUri = CASE WHEN coverUrl IS :coverUrl THEN localCoverUri ELSE NULL END,
        coverUrl = :coverUrl, trackCount = :trackCount,
        succeeded = :succeeded, failed = :failed, previewTracksJson = :previewTracksJson,
        updatedAtMs = :updatedAtMs
        WHERE id = :id AND updatedAtMs = :expectedStamp
    """)
    suspend fun updateScannedPlaylist(
        id: String, title: String, coverUrl: String?, trackCount: Int, succeeded: Int,
        failed: Int, previewTracksJson: String, updatedAtMs: Long, expectedStamp: Long,
    ): Int

    @Query("""SELECT EXISTS(SELECT 1 FROM tracks WHERE localArtworkUri = :artwork)
        OR EXISTS(SELECT 1 FROM tracks WHERE fileUri = :fileUri)
        OR EXISTS(SELECT 1 FROM playlists WHERE localCoverUri = :artwork)""")
    suspend fun isArtworkReferenced(artwork: String, fileUri: String): Boolean
    @Query("SELECT localCoverUri FROM playlists WHERE id = :id AND coverUrl IS :url")
    suspend fun matchingPlaylistCover(id: String, url: String?): String?

    @Query("UPDATE playlists SET localCoverUri = :uri WHERE id = :id AND coverUrl = :url AND updatedAtMs = :stamp")
    suspend fun updateDownloadedPlaylistCover(id: String, url: String, stamp: Long, uri: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistTracks(items: List<PlaylistTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTrack(item: PlaylistTrackEntity)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPlaylistPosition(playlistId: String): Int

    @Query("SELECT COUNT(*) FROM playlist_tracks")
    suspend fun playlistTrackCount(): Int

    @Query("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun playlistTrackCount(playlistId: String): Int

    @Query("SELECT playlistId, COUNT(*) AS trackCount FROM playlist_tracks GROUP BY playlistId")
    suspend fun playlistRelationCounts(): List<PlaylistRelationCount>

    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun playlistTrackIds(playlistId: String): List<String>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId")
    fun observePlaylistTracks(playlistId: String): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId")
    fun observePlaylistTrackIds(playlistId: String): Flow<List<String>>

    @Query(
        """
        SELECT tracks.* FROM tracks
        INNER JOIN playlist_tracks ON playlist_tracks.trackId = tracks.id
        WHERE playlist_tracks.playlistId = :playlistId
        ORDER BY playlist_tracks.position ASC
        """,
    )
    fun observeTracksForPlaylist(playlistId: String): Flow<List<TrackEntity>>

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND position = (SELECT position FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position LIMIT 1 OFFSET :index) AND trackId = :trackId")
    suspend fun removePlaylistOccurrence(playlistId: String, trackId: String, index: Int)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: String)

    @Query("SELECT * FROM download_history ORDER BY createdAtMs DESC")
    fun observeDownloads(): Flow<List<DownloadHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadHistory(item: DownloadHistoryEntity)

    // Playlist Download Sessions
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistSession(session: PlaylistDownloadSessionEntity)

    @Query("SELECT * FROM playlist_download_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getPlaylistSession(sessionId: String): PlaylistDownloadSessionEntity?

    @Query("SELECT * FROM playlist_download_sessions WHERE status IN ('QUEUED', 'DOWNLOADING', 'PAUSED', 'FAILED') ORDER BY updatedAtMs DESC")
    suspend fun getActivePlaylistSessions(): List<PlaylistDownloadSessionEntity>

    @Query("SELECT * FROM playlist_download_sessions WHERE status IN ('QUEUED', 'DOWNLOADING', 'PAUSED', 'FAILED') AND dismissedAt IS NULL ORDER BY updatedAtMs DESC")
    suspend fun getVisibleActivePlaylistSessions(): List<PlaylistDownloadSessionEntity>

    @Query("SELECT * FROM playlist_download_sessions WHERE status IN ('QUEUED', 'DOWNLOADING', 'PAUSED', 'FAILED') ORDER BY updatedAtMs DESC")
    fun observeUnfinishedPlaylistSessions(): Flow<List<PlaylistDownloadSessionEntity>>

    @Query("UPDATE playlist_download_sessions SET status = :status, updatedAtMs = :updatedAtMs WHERE id = :sessionId")
    suspend fun updatePlaylistSessionStatus(sessionId: String, status: String, updatedAtMs: Long)

    @Query("UPDATE playlist_download_sessions SET status = :status, dismissedAt = NULL, updatedAtMs = :updatedAtMs WHERE id = :sessionId")
    suspend fun resumePlaylistSession(sessionId: String, status: String, updatedAtMs: Long)

    @Query("UPDATE playlist_download_sessions SET dismissedAt = :dismissedAt, updatedAtMs = :updatedAtMs WHERE id = :sessionId")
    suspend fun updatePlaylistSessionDismissedAt(sessionId: String, dismissedAt: Long?, updatedAtMs: Long)

    @Query("UPDATE playlist_download_sessions SET completedTracks = :completed, failedTracks = :failed, skippedTracks = :skipped, status = :status, updatedAtMs = :updatedAtMs WHERE id = :sessionId")
    suspend fun updatePlaylistSessionProgress(sessionId: String, completed: Int, failed: Int, skipped: Int, status: String, updatedAtMs: Long)

    // Playlist Download Tasks
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistTasks(tasks: List<PlaylistDownloadTaskEntity>)

    @Transaction
    suspend fun replacePlaylistSession(
        session: PlaylistDownloadSessionEntity,
        tasks: List<PlaylistDownloadTaskEntity>,
    ) {
        upsertPlaylistSession(session)
        deletePlaylistTasksForSession(session.id)
        upsertPlaylistTasks(tasks)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistTask(task: PlaylistDownloadTaskEntity)

    @Query("SELECT * FROM playlist_download_tasks WHERE sessionId = :sessionId ORDER BY position ASC")
    suspend fun getTasksForSession(sessionId: String): List<PlaylistDownloadTaskEntity>

    @Query("DELETE FROM playlist_download_tasks WHERE sessionId = :sessionId")
    suspend fun deletePlaylistTasksForSession(sessionId: String)

    @Query("UPDATE playlist_download_tasks SET status = :status, error = :error, fileUri = :fileUri, bytes = :bytes, updatedAtMs = :updatedAtMs WHERE sessionId = :sessionId AND position = :position")
    suspend fun updatePlaylistTaskState(sessionId: String, position: Int, status: String, error: String?, fileUri: String?, bytes: Long?, updatedAtMs: Long)

    @Query("UPDATE playlist_download_tasks SET status = 'QUEUED' WHERE sessionId = :sessionId AND status = 'DOWNLOADING'")
    suspend fun resetInterruptedTasks(sessionId: String)
}

internal fun staleTrackIdBatches(ids: List<String>, batchSize: Int = 500): List<List<String>> {
    require(batchSize > 0)
    return ids.chunked(batchSize)
}


