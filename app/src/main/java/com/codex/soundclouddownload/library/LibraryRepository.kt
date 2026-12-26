package com.gxbriel.soundo.library

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.room.withTransaction
import androidx.tracing.trace
import com.gxbriel.soundo.StartupTrace
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.AudioCodecInspector
import com.gxbriel.soundo.backend.DownloadIntegrity
import com.gxbriel.soundo.backend.ByeDpiEngine
import com.gxbriel.soundo.backend.DownloadResult
import com.gxbriel.soundo.backend.PlaylistSessionRecovery
import com.gxbriel.soundo.backend.SavedAudioFile
import com.gxbriel.soundo.backend.SavedPlaylist
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.SoundCloudProvider
import com.gxbriel.soundo.backend.SoundCloudTrackRegistry
import com.gxbriel.soundo.backend.StorageManager
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.SoundoNetworkDispatcher
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.net.Proxy
import java.security.MessageDigest
import java.util.LinkedHashMap

enum class LibrarySyncState {
    NOT_STARTED,
    SYNCING,
    READY
}

object LibraryRepository {
    private val playlistManifestMutex = kotlinx.coroutines.sync.Mutex()
    private const val TAG = "LibraryRepository"
    private const val SYNC_COOLDOWN_MS = 60_000L
    private const val SYNC_PREFS = "library_media_sync"
    private const val KEY_MEDIASTORE_VERSION = "media_store_version"
    private const val KEY_MEDIASTORE_GENERATION = "media_store_generation"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncRequests = StorageSyncRequestGate()
    private val filesWithoutEmbeddedArtwork = ExpiringNegativeCache()
    private val failedArtworkRequests = ExpiringNegativeCache(capacity = 256, ttlMs = 30_000)
    private val artworkLocks = Array(32) { kotlinx.coroutines.sync.Mutex() }
    private val artworkRequests = Semaphore(3)
    private val artworkRouteLock = kotlinx.coroutines.sync.Mutex()
    private val artworkResolutionCache = object : LinkedHashMap<String, Int>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean = size > 256
    }
    private val validatedArtwork = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 256
    }
    private val _syncState = MutableStateFlow(LibrarySyncState.NOT_STARTED)
    val syncState: StateFlow<LibrarySyncState> = _syncState.asStateFlow()
    @Volatile private var lastSyncAtMs: Long = 0L

    private enum class StorageSyncPassResult { COMPLETE, SKIPPED, UNSTABLE }

    data class DeleteAllAudioResult(
        val foundFiles: Int,
        val deletedFiles: Int,
    )

    private var cachedTrackUiModelsState: StateFlow<List<TrackUiModel>>? = null
    private val tracksLock = Any()

    fun observeTrackUiModels(context: Context): StateFlow<List<TrackUiModel>> {
        val appContext = context.applicationContext
        synchronized(tracksLock) {
            val existing = cachedTrackUiModelsState
            if (existing != null) return existing
            val state = kotlinx.coroutines.flow.flow {
                // SoundCloud waveform metadata can change outside the Room row.
                val projection = LibraryUiProjectionCache<TrackEntity, TrackUiModel>(
                    keyOf = { it.id },
                    canReuse = { it.soundcloudId == null },
                    project = { it.toTrackUiModel() },
                )
                dao(appContext).observeTracks().collect { list ->
                    emit(projection.projectAll(list))
                }
            }.stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
                initialValue = emptyList(),
            )
            cachedTrackUiModelsState = state
            return state
        }
    }

    fun observePlaylists(context: Context): Flow<List<PlaylistEntity>> =
        dao(context).observePlaylists()

    private var cachedFavoritesState: StateFlow<Set<String>>? = null
    private val favoritesLock = Any()

    fun observeFavoriteTrackIds(context: Context): StateFlow<Set<String>> {
        val appContext = context.applicationContext
        synchronized(favoritesLock) {
            val existing = cachedFavoritesState
            if (existing != null) return existing
            val state = kotlinx.coroutines.flow.flow {
                dao(appContext).observePlaylistTrackIds(FAVORITES_PLAYLIST_ID).collect { list ->
                    emit(list.toSet())
                }
            }.stateIn(
                scope = scope,
                // Favorites are observed only by UI consumers. Release the Room
                // observer and its set once the last consumer has gone away.
                started = SharingStarted.WhileSubscribed(
                    stopTimeoutMillis = 5_000,
                    replayExpirationMillis = 0,
                ),
                initialValue = emptySet(),
            )
            cachedFavoritesState = state
            return state
        }
    }

    suspend fun isFavorite(context: Context, trackId: String): Boolean = withContext(Dispatchers.IO) {
        val dao = dao(context)
        dao.hasPlaylistTrack(FAVORITES_PLAYLIST_ID, trackId)
    }

    suspend fun toggleFavorite(context: Context, trackId: String): Boolean = withContext(Dispatchers.IO) {
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        db.withTransaction {
            val isFav = dao.hasPlaylistTrack(FAVORITES_PLAYLIST_ID, trackId)
            if (isFav) {
                dao.removeTrackFromPlaylist(FAVORITES_PLAYLIST_ID, trackId)
                false
            } else {
                ensureFavoritesPlaylist(context)
                dao.insertPlaylistTrack(PlaylistTrackEntity(FAVORITES_PLAYLIST_ID, trackId, dao.nextPlaylistPosition(FAVORITES_PLAYLIST_ID)))
                true
            }
        }
    }

    private suspend fun ensureFavoritesPlaylist(context: Context) {
        val dao = dao(context)
        val existing = dao.playlistById(FAVORITES_PLAYLIST_ID)
        if (existing == null) {
            dao.upsertPlaylist(
                PlaylistEntity(
                    id = FAVORITES_PLAYLIST_ID,
                    title = "РР·Р±СЂР°РЅРЅРѕРµ",
                    coverUrl = null,
                    localCoverUri = null,
                    trackCount = 0,
                    succeeded = 0,
                    failed = 0,
                    previewTracksJson = "[]",
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    suspend fun updateTrackMetadata(context: Context, trackId: String, title: String, artist: String) = withContext(Dispatchers.IO) {
        val dao = dao(context)
        val now = System.currentTimeMillis()
        dao.updateTrackMetadata(trackId, title.trim(), artist.trim(), now)
        AppLogger.i(TAG, "TRACK_METADATA_UPDATED trackId=$trackId title=\"$title\" artist=\"$artist\"")
    }

    suspend fun createPlaylist(context: Context, title: String, coverUri: Uri? = null): PlaylistEntity = withContext(Dispatchers.IO) {
        val dao = dao(context)
        val id = "custom_pl_${System.currentTimeMillis()}"
        val playlist = PlaylistEntity(
            id = id,
            title = title.trim(),
            coverUrl = null,
            localCoverUri = coverUri?.toString(),
            trackCount = 0,
            succeeded = 0,
            failed = 0,
            previewTracksJson = "[]",
            updatedAtMs = System.currentTimeMillis(),
        )
        dao.upsertPlaylist(playlist)
        AppLogger.i(TAG, "PLAYLIST_CREATED id=$id title=\"$title\"")
        playlist
    }

    suspend fun deletePlaylist(context: Context, playlistId: String) = withContext(Dispatchers.IO) {
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        playlistManifestMutex.withLock {
            // Remove the durable import source before deleting Room rows.
            StorageManager.removePlaylistManifestEntry(context, playlistId)
            db.withTransaction {
                dao.clearPlaylistTracks(playlistId)
                dao.deletePlaylist(playlistId)
            }
        }
        AppLogger.i(TAG, "PLAYLIST_DELETED id=$playlistId")
    }

    suspend fun addTrackToPlaylist(context: Context, playlistId: String, trackId: String) = withContext(Dispatchers.IO) {
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        db.withTransaction {
            if (!dao.hasPlaylistTrack(playlistId, trackId)) {
                dao.insertPlaylistTrack(PlaylistTrackEntity(playlistId, trackId, dao.nextPlaylistPosition(playlistId)))
                val pl = dao.playlistById(playlistId)
                if (pl != null) {
                    dao.upsertPlaylist(pl.copy(trackCount = dao.playlistTrackCount(playlistId), updatedAtMs = System.currentTimeMillis()))
                }
            }
        }
    }

    /** Adds a device audio row to the shared Room playlist model without taking file ownership. */
    suspend fun ensureDeviceTrackInLibrary(context: Context, track: TrackUiModel): String = withContext(Dispatchers.IO) {
        require(track.origin == TrackOrigin.DEVICE_AUDIO)
        val libraryDao = dao(context)
        libraryDao.getTrackByFileUri(track.fileUri)?.let { return@withContext it.id }
        val now = System.currentTimeMillis()
        libraryDao.insertTrackIfMissing(
            TrackEntity(
                id = track.id,
                soundcloudId = null,
                title = track.title,
                artist = track.artist,
                artworkUrl = track.artworkUrl,
                localArtworkUri = track.artworkSource,
                fileUri = track.fileUri,
                displayName = track.title,
                relativePath = null,
                bytes = track.bytes,
                durationMs = track.durationMs,
                sourceUrl = null,
                downloadState = "DEVICE_AUDIO",
                origin = TrackOrigin.DEVICE_AUDIO,
                createdAt = track.createdAt,
                updatedAt = now,
            ),
        )
        libraryDao.getTrackByFileUri(track.fileUri)?.id
            ?: error("device_audio_track_insert_failed")
    }

    suspend fun addDeviceTrackToPlaylist(context: Context, playlistId: String, track: TrackUiModel) {
        val libraryId = ensureDeviceTrackInLibrary(context, track)
        addTrackToPlaylist(context, playlistId, libraryId)
    }

    suspend fun removePlaylistOccurrence(context: Context, playlistId: String, trackId: String, index: Int) = withContext(Dispatchers.IO) {
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        db.withTransaction {
            dao.removePlaylistOccurrence(playlistId, trackId, index)
            val playlist = dao.playlistById(playlistId)
            if (playlist != null) {
                dao.upsertPlaylist(playlist.copy(trackCount = dao.playlistTrackCount(playlistId), updatedAtMs = System.currentTimeMillis()))
            }
        }
    }
    suspend fun removeTrackFromPlaylist(context: Context, playlistId: String, trackId: String) = withContext(Dispatchers.IO) {
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        db.withTransaction {
        dao.removeTrackFromPlaylist(playlistId, trackId)
        val remaining = dao.playlistTrackCount(playlistId)
        val pl = dao.playlistById(playlistId)
        if (pl != null) {
            dao.upsertPlaylist(pl.copy(trackCount = remaining, updatedAtMs = System.currentTimeMillis()))
        }
        AppLogger.i(TAG, "PLAYLIST_TRACK_REMOVED playlistId=$playlistId trackId=$trackId")
        }
    }

    suspend fun getTracksForPlaylist(context: Context, playlistId: String): List<TrackEntity> = withContext(Dispatchers.IO) {
        val dao = dao(context)
        dao.getTracksForPlaylist(playlistId)
    }

    fun observeTracksForPlaylist(context: Context, playlistId: String): Flow<List<TrackEntity>> =
        dao(context).observeTracksForPlaylist(playlistId)

    fun observeDownloads(context: Context): Flow<List<DownloadHistoryEntity>> =
        dao(context).observeDownloads()

    suspend fun deleteDownloadedTrack(context: Context, trackId: String): Uri? = withContext(Dispatchers.IO) {
        val libraryDao = dao(context)
        val track = libraryDao.getTrackById(trackId) ?: return@withContext null
        if (!TrackOrigin.canDeleteFile(track.origin)) return@withContext null
        val uri = Uri.parse(track.fileUri)
        if (!StorageManager.deleteSavedAudio(context, uri)) {
            AppLogger.w(TAG, "LIBRARY_TRACK_DELETE_FAILED trackId=$trackId")
            return@withContext null
        }
        libraryDao.deleteTrack(trackId)
        deleteCachedArtworkIfUnreferenced(context, track.localArtworkUri, track.fileUri)
        AppLogger.i(TAG, "LIBRARY_TRACK_DELETE trackId=$trackId")
        uri
    }

    private suspend fun deleteCachedArtworkIfUnreferenced(
        context: Context,
        localArtworkUri: String?,
        fileUri: String,
    ) {
        val uri = localArtworkUri?.takeIf { it.startsWith("file://") } ?: return
        val stillUsed = dao(context).isArtworkReferenced(uri, fileUri)
        if (stillUsed) return

        runCatching {
            val artworkDirectory = File(context.filesDir, "artwork").canonicalFile
            val artwork = File(Uri.parse(uri).path.orEmpty()).canonicalFile
            if (artwork.parentFile == artworkDirectory && artwork.isFile) {
                artwork.delete()
            }
        }.onFailure { error ->
            AppLogger.w(TAG, "LIBRARY_ARTWORK_DELETE_FAILED uri=$uri error=${error.message}")
        }
    }

    suspend fun deleteAllDownloadedAudio(context: Context): DeleteAllAudioResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val libraryDao = dao(appContext)
        val allTracks = libraryDao.tracksByOrigin(TrackOrigin.SOUNDO_DOWNLOAD)

        // Delete once, then remove the matching index row only after file deletion succeeds.
        // Device/SAF and legacy rows are preserved by the managed-origin policy.
        val deletedCount = deleteManagedAudioTracks(
            tracks = allTracks,
            deleteAudio = { track ->
                StorageManager.deleteSavedAudio(appContext, Uri.parse(track.fileUri))
            },
            deleteTrack = { track -> libraryDao.deleteTrack(track.id) },
            onDeleted = { track ->
                deleteCachedArtworkIfUnreferenced(appContext, track.localArtworkUri, track.fileUri)
            },
        )

        AppLogger.i(TAG, "LIBRARY_DELETE_ALL_AUDIO managedTracks=${allTracks.size} deleted=$deletedCount")
        DeleteAllAudioResult(allTracks.size, deletedCount)
    }

    suspend fun markDownloadedTrackMissingByUri(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        dao(context).updateTrackDownloadStateByUri(uri.toString(), "NOT_DOWNLOADED", System.currentTimeMillis())
        AppLogger.i(TAG, "LIBRARY_TRACK_MARK_MISSING uri=$uri downloadState=NOT_DOWNLOADED")
    }

    suspend fun snapshotCounts(context: Context): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val libraryDao = dao(context)
        libraryDao.trackCount() to libraryDao.playlistCount()
    }

    suspend fun findDownloadedResult(context: Context, metadata: SoundCloudMetadata): DownloadResult? = withContext(Dispatchers.IO) {
        val sourceCandidates = listOfNotNull(metadata.webpageUrl, metadata.normalizedUrl, metadata.originalUrl)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()
        AppLogger.i(
            TAG,
            "SC_DUPLICATE_CHECK_START sourceCandidates=${sourceCandidates.size}",
        )
        findDownloadedResultInternal(
            context = context,
            title = metadata.title,
            artist = metadata.artist.orEmpty(),
            sourceCandidates = sourceCandidates,
            soundcloudId = metadata.id,
            durationMs = metadata.durationSeconds.toLong() * 1000L,
            desiredFileName = "${metadata.artist.orEmpty()} - ${metadata.title}",
            thumbnailUrl = metadata.thumbnailUrl,
        )
    }

    suspend fun findDownloadedResult(
        context: Context,
        title: String,
        artist: String?,
        sourceUrl: String?,
    ): DownloadResult? = withContext(Dispatchers.IO) {
        val sourceCandidates = listOfNotNull(sourceUrl?.trim()).filter { it.isNotBlank() }.toSet()
        AppLogger.i(
            TAG,
            "SC_DUPLICATE_CHECK_START sourceCandidates=${sourceCandidates.size}",
        )
        findDownloadedResultInternal(
            context = context,
            title = title,
            artist = artist.orEmpty(),
            sourceCandidates = sourceCandidates,
            soundcloudId = null,
            durationMs = 0L,
            desiredFileName = "${artist.orEmpty()} - $title",
            thumbnailUrl = null,
        )
    }

    suspend fun findDownloadedResultBySource(
        context: Context,
        sourceUrl: String,
        includeMediaStoreFallback: Boolean = true,
        expectedDurationMs: Long = 0L,
    ): DownloadResult? = withContext(Dispatchers.IO) {
        val source = sourceUrl.trim()
        if (source.isBlank()) return@withContext null
        AppLogger.i(TAG, "SC_DUPLICATE_CHECK_START source=provided")
        // NOTE: trackFileExists removed intentionally вЂ” it was scanning all 1000+ tracks via
        // ContentResolver.openAssetFileDescriptor causing ~14s delay per track in playlist downloads.
        // Room's downloadState == "DOWNLOADED" is the source of truth for dedup.
        for (match in dao(context).downloadedBySource(source)) {
            verifiedDuplicate(context, match, expectedDurationMs)?.let { verified ->
                return@withContext verified
            }
        }

        if (!includeMediaStoreFallback) {
            AppLogger.i(TAG, "SC_DUPLICATE_MISS roomOnly=true")
            return@withContext null
        }

        // Fallback to MediaStore search if Room has no record for this sourceUrl
        val mediaStoreMatch = StorageManager.findExistingAudioInMediaStore(
            context = context,
            desiredFileName = source.substringAfterLast('/'),
            durationMs = expectedDurationMs.takeIf { it > 0L },
        )
        if (mediaStoreMatch != null) {
            AppLogger.i(TAG, "SC_MEDIASTORE_DUPLICATE_FOUND")
            val restoredTrack = mediaStoreMatch.toTrackEntity(localArtworkUri = null).copy(sourceUrl = source)
            dao(context).insertTrackIfMissing(restoredTrack)
            return@withContext DownloadResult(
                uri = mediaStoreMatch.uri,
                displayName = mediaStoreMatch.displayName,
                bytes = mediaStoreMatch.bytes,
                trackId = null,
                relativePath = mediaStoreMatch.relativePath,
            )
        }

        AppLogger.i(TAG, "SC_DUPLICATE_MISS")
        null
    }

    private suspend fun findDownloadedResultInternal(
        context: Context,
        title: String,
        artist: String,
        sourceCandidates: Set<String>,
        soundcloudId: String?,
        durationMs: Long = 0L,
        desiredFileName: String? = null,
        thumbnailUrl: String? = null,
    ): DownloadResult? {
        val metadataIdentity = trackIdentityKey(title, artist)
        // NOTE: trackFileExists removed intentionally вЂ” it was scanning all 1000+ tracks via
        // ContentResolver.openAssetFileDescriptor causing ~14s delay per track in playlist downloads.
        // Room's downloadState == "DOWNLOADED" is the source of truth for dedup.
        val libraryDao = dao(context)
        val exact = libraryDao.downloadedByIdentity(sourceCandidates.toList(), soundcloudId)
        val tracks = exact
        // Inspect only identity candidates, never every URI in the library.
        // A Room DOWNLOADED flag alone cannot distinguish a cached preview from a full track.
        val candidates = (
            tracks.filter { !it.sourceUrl.isNullOrBlank() && it.sourceUrl in sourceCandidates } +
                tracks.filter { !it.soundcloudId.isNullOrBlank() && it.soundcloudId == soundcloudId } +
                tracks.filter { trackIdentityKey(it.title, it.artist) == metadataIdentity }
            ).distinctBy { it.fileUri }
        if (durationMs > 0L) {
            for (candidate in candidates) {
                val verified = verifiedDuplicate(context, candidate, durationMs) ?: continue
                return verified
            }
        }

        if (durationMs > 0L) {
            val exactIds = exact.mapTo(HashSet()) { it.id }
            val fallback = libraryDao.downloadedByMetadataIdentity(title, artist).asSequence()
                .filterNot { candidate -> candidate.id in exactIds }
            for (candidate in fallback) {
                verifiedDuplicate(context, candidate, durationMs)?.let { return it }
            }
        }
        // 2. Room Miss: Direct MediaStore Inspection fallback (for clean reinstall / Room cleared)
        val mediaStoreCandidateName = desiredFileName ?: if (artist.isNotBlank()) "$artist - $title" else title
        val mediaStoreMatch = StorageManager.findExistingAudioInMediaStore(
            context = context,
            desiredFileName = mediaStoreCandidateName,
            artist = artist,
            title = title,
            durationMs = durationMs.takeIf { it > 0L },
        )

        if (mediaStoreMatch != null) {
            AppLogger.i(TAG, "SC_DUPLICATE_FOUND_MEDIASTORE")
            val restoredTrack = mediaStoreMatch.toTrackEntity(localArtworkUri = null).copy(
                soundcloudId = soundcloudId,
                artworkUrl = thumbnailUrl,
                sourceUrl = sourceCandidates.firstOrNull(),
                durationMs = if (durationMs > 0L) durationMs else mediaStoreMatch.durationMs,
            )
            dao(context).insertTrackIfMissing(restoredTrack)
            return DownloadResult(
                uri = mediaStoreMatch.uri,
                displayName = mediaStoreMatch.displayName,
                bytes = mediaStoreMatch.bytes,
                trackId = soundcloudId,
                relativePath = mediaStoreMatch.relativePath,
            )
        }

        AppLogger.i(TAG, "SC_DUPLICATE_MISS")
        return null
    }

    private fun verifiedDuplicate(context: Context, track: TrackEntity, expectedDurationMs: Long): DownloadResult? {
        if (expectedDurationMs <= 0L || track.bytes <= 0L) return null
        val uri = Uri.parse(track.fileUri)
        val inspection = AudioCodecInspector.inspectAudioUri(context, uri)
        if (!DownloadIntegrity.canReuse(inspection.actualMimeType, inspection.durationMs, expectedDurationMs, track.bytes)) {
            AppLogger.w(TAG, "DOWNLOAD_DUPLICATE_REJECTED reason=unverified_or_duration_mismatch")
            return null
        }
        return DownloadResult(
            uri = uri,
            displayName = track.displayName,
            bytes = track.bytes,
            trackId = track.soundcloudId,
            relativePath = track.relativePath,
            durationMs = inspection.durationMs,
        )
    }

    suspend fun playlistTracks(context: Context, playlistId: String): List<TrackEntity> = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        AppLogger.i(TAG, "PLAYLIST_OPEN_START playlistId=$playlistId")
        val tracks = dao(context).getTracksForPlaylist(playlistId)
        AppLogger.i(TAG, "PLAYLIST_QUERY_RESULT playlistId=$playlistId playlistTracks=${tracks.size}")
        AppLogger.i(TAG, "PLAYLIST_QUERY_TIME playlistId=$playlistId queryMs=${SystemClock.elapsedRealtime() - startMs}")
        tracks
    }

    fun syncFromStorageAsync(context: Context, force: Boolean = false) {
        val appContext = context.applicationContext
        if (force) {
            filesWithoutEmbeddedArtwork.clear()
            failedArtworkRequests.clear()
        }
        val workerToken = syncRequests.request(force) ?: run {
            AppLogger.i(TAG, "MEDIASTORE_SYNC_COALESCED force=$force")
            return
        }
        launchSyncWorker(appContext, workerToken)
    }

    private fun launchSyncWorker(context: Context, workerToken: StorageSyncRequestGate.WorkerToken) {
        scope.launch(Dispatchers.IO) {
            var retryDelayMs = 250L
            var unstableRetryCount = 0
            try {
                var pass = syncRequests.nextPass(workerToken) ?: return@launch
                while (true) {
                    var retryUnstableScan = false
                    try {
                        val now = SystemClock.elapsedRealtime()
                        if (!pass.force && !pass.bypassCooldown && now - lastSyncAtMs < SYNC_COOLDOWN_MS) {
                            AppLogger.i(TAG, "MEDIASTORE_SYNC_SKIPPED running=false ageMs=${now - lastSyncAtMs}")
                        } else if (!pass.force && !isMediaStoreChanged(context)) {
                            AppLogger.i(TAG, "MEDIASTORE_SYNC_SKIPPED running=false reason=unchanged")
                        } else {
                            retryUnstableScan = performStorageSync(context) == StorageSyncPassResult.UNSTABLE
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        AppLogger.e(TAG, "MEDIASTORE_SYNC_FAILED: ${error.message}", error)
                        retryUnstableScan = true
                    }

                    if (retryUnstableScan) {
                        unstableRetryCount++
                        if (unstableRetryCount <= 3) {
                            delay(retryDelayMs)
                            retryDelayMs = (retryDelayMs * 2).coerceAtMost(4_000L)
                        } else {
                            // Keep the old checkpoint so the next lifecycle/request detects it,
                            // but stop a tight retry loop during continuous external mutations.
                            lastSyncAtMs = SystemClock.elapsedRealtime() - SYNC_COOLDOWN_MS
                            AppLogger.w(TAG, "MEDIASTORE_SYNC_RETRY_DEFERRED attempts=$unstableRetryCount")
                        }
                    } else {
                        retryDelayMs = 250L
                        unstableRetryCount = 0
                    }
                    pass = syncRequests.nextPass(
                        workerToken,
                        retryUnstableScan = retryUnstableScan && unstableRetryCount <= 3,
                    ) ?: return@launch
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                syncRequests.recoverCancelledWorker(workerToken)?.let { replacement ->
                    launchSyncWorker(context, replacement)
                }
                throw cancelled
            }
        }
    }

    fun rememberSavedAudioAsync(
        context: Context,
        result: DownloadResult,
        thumbnailUrl: String?,
        sourceUrl: String?,
    ) {
        val appContext = context.applicationContext
        scope.launch {
            AppLogger.i(TAG, "ROOM_INSERT_START source=download displayName=\"${result.displayName}\" uri=${result.uri}")
            val artworkStartedAt = System.currentTimeMillis()
            AppLogger.i(TAG, "ARTWORK_START source=download displayName=\"${result.displayName}\" url=\"${thumbnailUrl.orEmpty()}\"")
            val localArtworkUri = bestLocalArtwork(
                appContext,
                cacheArtwork(appContext, thumbnailUrl),
                extractEmbeddedArtwork(appContext, result.uri.toString()),
            )
            AppLogger.i(TAG, "ARTWORK_SUCCESS source=download displayName=\"${result.displayName}\" ARTWORK_TIME_MS=${System.currentTimeMillis() - artworkStartedAt} artworkLocal=${!localArtworkUri.isNullOrBlank()}")
            val extractedDuration = extractDurationMs(appContext, result.uri)
            val effectiveDuration = result.durationMs.takeIf { it > 0L }
                ?: extractedDuration.takeIf { it > 0L }
                ?: 0L
            val existingTrack = dao(appContext).getTrackByFileUri(result.uri.toString())
            val track = result.toTrackEntity(
                thumbnailUrl = thumbnailUrl,
                sourceUrl = sourceUrl,
                localArtworkUri = localArtworkUri,
            ).copy(
                durationMs = effectiveDuration,
                // An existing MediaStore entry must never acquire deletion rights by filename match.
                // Preserve ownership only when it was previously recorded as managed.
                origin = if (result.createdByThisSave) TrackOrigin.SOUNDO_DOWNLOAD
                    else existingTrack?.origin ?: TrackOrigin.UNKNOWN,
                createdAt = existingTrack?.createdAt ?: System.currentTimeMillis(),
            )
            val savedTrack = dao(appContext).rememberDownloadedTrack(track, result.createdByThisSave)
            publishArtwork(appContext, listOf(savedTrack))
            AppLogger.i(TAG, "ROOM_INSERT_COMPLETE source=download trackId=${track.id} title=\"${track.title}\" durationMs=${track.durationMs}")
            AppLogger.i(TAG, "ROOM_INSERT_SUCCESS source=download trackId=${track.id} title=\"${track.title}\"")
            AppLogger.i(TAG, "LIBRARY_TRACK_UPSERT source=download title=\"${track.title}\" artworkLocal=${!track.localArtworkUri.isNullOrBlank()}")
            // The Room upsert above already adds this file; a full MediaStore scan per download is redundant.
        }
    }

    internal suspend fun finishPlaylistDownload(
        context: Context,
        playlist: SavedPlaylist,
        finalStatus: String,
        skippedCount: Int,
    ) {
        val appContext = context.applicationContext
        val db = SoundoDatabase.get(appContext)
        val libraryDao = db.libraryDao()
        val id = playlist.id
        db.withTransaction {
            libraryDao.updatePlaylistSessionProgress(
                id, playlist.succeeded, playlist.failed, skippedCount, finalStatus, playlist.updatedAtMs,
            )
            val existing = libraryDao.playlistTrackIds(id)
            val links = PlaylistSessionRecovery.libraryTrackUris(
                libraryDao.getTasksForSession(id), existing, sessionCompleted = finalStatus == "COMPLETED",
            )
            val count = if (links.isEmpty()) existing.size else links.size
            val cover = libraryDao.matchingPlaylistCover(id, playlist.coverUrl)
            libraryDao.upsertPlaylist(playlist.copy(succeeded = maxOf(playlist.succeeded, count)).toEntity(cover))
            if (links.isNotEmpty() && links != existing) {
                libraryDao.clearPlaylistTracks(id)
                libraryDao.upsertPlaylistTracks(links.mapIndexed { index, uri ->
                    PlaylistTrackEntity(playlistId = id, trackId = uri, position = index)
                })
            }
        }
        // Never wait for network artwork before committing the playable tracks.
        val url = playlist.coverUrl ?: return
        scope.launch {
            val uri = cacheArtwork(appContext, url) ?: return@launch
            libraryDao.updateDownloadedPlaylistCover(id, url, playlist.updatedAtMs, uri)
        }
    }

    private suspend fun performStorageSync(context: Context): StorageSyncPassResult = withContext(Dispatchers.IO) {
        // A changed MediaStore generation can contain a replaced file at the same URI.
        filesWithoutEmbeddedArtwork.clear()
        removeStaleArtworkTemps(context)
        _syncState.value = LibrarySyncState.SYNCING
        val startMs = SystemClock.elapsedRealtime()
        val scanStartedAtMs = System.currentTimeMillis()
        var syncCompleted = false
        var result = StorageSyncPassResult.SKIPPED
        try {
            val libraryDao = dao(context)
            val existingTracks = StartupTrace.traceSuspend("SounDo:Library.RoomFirstQuery") {
                libraryDao.getStorageTrackSnapshots()
            }
            LibraryResourceAudit.stamps(existingTracks.size)
            val existingById = existingTracks.associateBy { it.id }
            val playlistsAtScanStart = libraryDao.getPlaylists().associateBy { it.id }
            val scanSnapshot = captureMediaStoreSnapshot(context)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && scanSnapshot == null) {
                AppLogger.w(TAG, "MEDIASTORE_SYNC_RETRY reason=snapshot_unavailable_before_scan")
                result = StorageSyncPassResult.UNSTABLE
                return@withContext result
            }
            val scan = trace("SounDo:Library.MediaStoreScan") {
                StorageManager.scanSavedAudioFilesForLibrary(context)
            }
            if (!scan.isComplete) {
                AppLogger.w(TAG, "MEDIASTORE_SYNC_SKIPPED reason=${scan.failureReason ?: "incomplete_scan"}; library left unchanged")
                result = StorageSyncPassResult.UNSTABLE
                return@withContext result
            }
            if (!isScanSnapshotCurrent(context, scanSnapshot)) {
                AppLogger.w(TAG, "MEDIASTORE_SYNC_RETRY reason=mediasource_changed_during_query")
                result = StorageSyncPassResult.UNSTABLE
                return@withContext result
            }
            val files = scan.files
            val tracksToUpsert = mutableListOf<TrackEntity>()
            val artworkTracks = mutableListOf<StorageTrackSnapshot>()
            val currentIds = HashSet<String>(files.size)
            var durationCount = 0
            var artworkCount = 0
            for (saved in files) {
                val id = saved.uri.toString()
                currentIds.add(id)
                val existing = existingById[id]
                val (artist, title) = splitDisplayName(saved.displayName)
                val effectiveDuration = saved.durationMs.takeIf { it > 0L }
                    ?: existing?.durationMs?.takeIf { it > 0L } ?: extractDurationMs(context, saved.uri)
                val effectiveTitle = existing?.takeIf { it.metadataOverridden }?.title ?: title
                val effectiveArtist = existing?.takeIf { it.metadataOverridden }?.artist ?: artist
                val artworkUrl = saved.thumbnailUrl ?: existing?.artworkUrl
                val changed = existing == null || existing.title != effectiveTitle ||
                    existing.artist != effectiveArtist || existing.displayName != saved.displayName ||
                    existing.relativePath != saved.relativePath || existing.bytes != saved.bytes ||
                    existing.durationMs != effectiveDuration || existing.artworkUrl != artworkUrl ||
                    existing.downloadState != "DOWNLOADED"
                val snapshot = if (changed) {
                    val track = saved.toTrackEntity(localArtworkUri = existing?.localArtworkUri).copy(
                        title = effectiveTitle, artist = effectiveArtist,
                        metadataOverridden = existing?.metadataOverridden ?: false,
                        durationMs = effectiveDuration, artworkUrl = artworkUrl,
                        sourceUrl = existing?.sourceUrl, soundcloudId = existing?.soundcloudId,
                        origin = existing?.origin ?: TrackOrigin.UNKNOWN,
                    )
                    tracksToUpsert.add(track)
                    track.toStorageSnapshot()
                } else checkNotNull(existing)
                artworkTracks.add(snapshot)
                if (effectiveDuration > 0) durationCount++
                if (!artworkUrl.isNullOrBlank()) artworkCount++
            }
            val idsToDelete = tracksMissingFromStorageScan(
                existingTrackUpdatedAt = existingTracks
                    .filter { TrackOrigin.canDeleteFile(it.origin) }
                    .associate { it.id to it.updatedAt },
                scannedTrackIds = currentIds,
                scanComplete = scan.isComplete,
                scanStartedAtMs = scanStartedAtMs,
            )
            if (!isScanSnapshotCurrent(context, scanSnapshot)) {
                AppLogger.w(TAG, "MEDIASTORE_SYNC_RETRY reason=mediasource_changed_before_reconcile")
                result = StorageSyncPassResult.UNSTABLE
                return@withContext result
            }
            // Room serializes this transaction with download upserts. Rows written after the
            // scan began are protected by updatedAt even if they were absent from the query.
            val deletedTrackCount = libraryDao.reconcileStorageScan(
                tracksToUpsert,
                currentIds.toList(),
                scanStartedAtMs,
                scan.isComplete,
                existingTrackIdsAtScanStart = existingById.keys,
                knownStaleIds = idsToDelete,
            )

            val playlists = playlistManifestMutex.withLock {
                val playlists = StorageManager.listSavedPlaylists(context)
                val relationCounts = if (playlists.isEmpty()) emptyMap() else {
                    libraryDao.playlistRelationCounts().associate { it.playlistId to it.trackCount }
                }
                for (playlist in playlists) {
                    val relationCount = relationCounts[playlist.id] ?: 0
                    val existing = playlistsAtScanStart[playlist.id]
                    val entity = playlist.copy(succeeded = maxOf(playlist.succeeded, relationCount)).toEntity(localCoverUri = existing?.localCoverUri)
                    if (existing == null) {
                        libraryDao.insertPlaylistIfMissing(entity)
                    } else if (existing.title != entity.title || existing.trackCount != entity.trackCount ||
                        existing.succeeded != entity.succeeded || existing.failed != entity.failed ||
                        existing.coverUrl != entity.coverUrl || existing.previewTracksJson != entity.previewTracksJson
                    ) {
                        // A scan must never recreate a deleted playlist or overwrite a newer edit.
                        libraryDao.updateScannedPlaylist(
                            entity.id, entity.title, entity.coverUrl, entity.trackCount, entity.succeeded,
                            entity.failed, entity.previewTracksJson, entity.updatedAtMs, existing.updatedAtMs,
                        )
                    }
                }
                playlists
            }
            AppLogger.i(
                TAG,
                "MEDIASTORE_SYNC_END totalMs=${SystemClock.elapsedRealtime() - startMs} files=${files.size} tracks=${artworkTracks.size} upserted=${tracksToUpsert.size} deleted=$deletedTrackCount candidates=${idsToDelete.size} durations=$durationCount artworkUrls=$artworkCount",
            )
            cacheArtworkForSyncedItems(
                context, artworkTracks,
                playlists.map { it.toEntity(playlistsAtScanStart[it.id]?.localCoverUri) },
            )
            if (!isScanSnapshotCurrent(context, scanSnapshot)) {
                AppLogger.w(TAG, "MEDIASTORE_SYNC_RETRY reason=mediasource_changed_during_reconcile")
                result = StorageSyncPassResult.UNSTABLE
                return@withContext result
            }
            if (scanSnapshot != null) updateMediaStoreSnapshot(context, scanSnapshot)
            syncCompleted = true
            result = StorageSyncPassResult.COMPLETE
        } finally {
            if (syncCompleted) lastSyncAtMs = SystemClock.elapsedRealtime()
            _syncState.value = LibrarySyncState.READY
            LibraryResourceAudit.syncFinished(syncCompleted)
        }
        result
    }

    fun extractDurationMs(context: Context, uri: Uri): Long {
        return runCatching {
            LibraryResourceAudit.retriever()
            val retriever = android.media.MediaMetadataRetriever()
            try {
                if (uri.toString().startsWith("content://")) {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        retriever.setDataSource(pfd.fileDescriptor)
                    }
                } else {
                    retriever.setDataSource(uri.toString().removePrefix("file://"))
                }
                val durationStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                durationStr?.toLongOrNull() ?: 0L
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrDefault(0L)
    }

    private fun dao(context: Context): LibraryDao =
        SoundoDatabase.get(context).libraryDao()

    private fun SavedAudioFile.toTrackEntity(localArtworkUri: String?): TrackEntity {
        val (artist, title) = splitDisplayName(displayName)
        val now = System.currentTimeMillis()
        return TrackEntity(
            id = uri.toString(),
            soundcloudId = null,
            title = title,
            artist = artist,
            artworkUrl = thumbnailUrl,
            localArtworkUri = localArtworkUri,
            fileUri = uri.toString(),
            displayName = displayName,
            relativePath = relativePath,
            bytes = bytes,
            durationMs = durationMs,
            sourceUrl = null,
            downloadState = "DOWNLOADED",
            origin = TrackOrigin.UNKNOWN,
            createdAt = dateAddedSeconds.takeIf { it > 0L }?.let { it * 1000L } ?: now,
            updatedAt = now,
        )
    }

    private fun DownloadResult.toTrackEntity(
        thumbnailUrl: String?,
        sourceUrl: String?,
        localArtworkUri: String?,
    ): TrackEntity {
        val (artist, title) = splitDisplayName(displayName)
        val now = System.currentTimeMillis()
        return TrackEntity(
            id = uri.toString(),
            soundcloudId = trackId,
            title = title,
            artist = artist,
            artworkUrl = thumbnailUrl,
            localArtworkUri = localArtworkUri,
            fileUri = uri.toString(),
            displayName = displayName,
            relativePath = relativePath,
            bytes = bytes,
            durationMs = durationMs,
            sourceUrl = sourceUrl,
            downloadState = "DOWNLOADED",
            origin = if (createdByThisSave) TrackOrigin.SOUNDO_DOWNLOAD else TrackOrigin.UNKNOWN,
            createdAt = now,
            updatedAt = now,
        )
    }

    private fun SavedPlaylist.toEntity(localCoverUri: String?): PlaylistEntity =
        PlaylistEntity(
            id = id,
            title = title,
            coverUrl = coverUrl,
            localCoverUri = localCoverUri,
            trackCount = trackCount,
            succeeded = succeeded,
            failed = failed,
            previewTracksJson = JSONArray().apply {
                previewTracks.forEach { put(it) }
            }.toString(),
            updatedAtMs = updatedAtMs,
        )

    private fun splitDisplayName(displayName: String): Pair<String, String> {
        val clean = displayName
            .removeSuffix(".m4a")
            .removeSuffix(".mp3")
            .removeSuffix(".opus")
        val parts = clean.split(" - ", limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else "" to clean
    }

    private fun trackFileExists(context: Context, fileUri: String): Boolean =
        runCatching {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(fileUri), "r")?.use {
                it.length != 0L
            } == true
        }.getOrDefault(false)

    private suspend fun cacheArtwork(context: Context, url: String?): String? {
        if (url.isNullOrBlank() || !url.startsWith("http")) return url
        val source = url.trim()
        val lock = artworkLocks[(source.hashCode() and Int.MAX_VALUE) % artworkLocks.size]
        return lock.withLock {
            artworkRequests.withPermit {
                // Route activation changes shared network state for SoundCloud.
                withTimeoutOrNull(60_000L) {
                    if (SoundoNetworkDispatcher.isSoundCloudUrl(source)) {
                        artworkRouteLock.withLock { cacheArtworkLocked(context, source) }
                    } else {
                        cacheArtworkLocked(context, source)
                    }
                }
            }
        }
    }

    private suspend fun cacheArtworkLocked(context: Context, url: String): String? {
        if (url.isNullOrBlank() || !url.startsWith("http")) return url
        val candidateUrls = artworkCandidates(url)
        val dir = File(context.filesDir, "artwork").apply { mkdirs() }
        candidateUrls.forEach { candidate ->
            val cached = File(dir, "${sha256(candidate)}.jpg")
            if (isValidArtworkFile(cached)) return Uri.fromFile(cached).toString()
        }
        if (failedArtworkRequests.contains(url)) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                var lastError: Throwable? = null

            for (candidate in candidateUrls) {
                currentCoroutineContext().ensureActive()
                val routeAttempts = activeArtworkRoutes(context, candidate)
                val attempts = (routeAttempts + ("DIRECT" to null))
                    .filter { it.second != null || it.first == "DIRECT" }
                    .distinctBy { it.first }
                val file = File(dir, "${sha256(candidate)}.jpg")
                for ((routeName, attemptProxy) in attempts) {
                    AppLogger.i(TAG, "ARTWORK_DOWNLOAD_START url=\"$candidate\" route=$routeName")
                    runCatching {
                        downloadArtwork(candidate, file, attemptProxy)
                        AppLogger.i(TAG, "ARTWORK_DOWNLOAD_SUCCESS path=\"${file.absolutePath}\" size=${file.length()} route=$routeName")
                        AppLogger.i(TAG, "ARTWORK_CACHE_SUCCESS path=\"${file.absolutePath}\"")
                        return@runCatching Uri.fromFile(file).toString()
                    }.onFailure {
                        if (it is CancellationException) throw it
                        lastError = it
                        AppLogger.w(TAG, "ARTWORK_DOWNLOAD_FAILED url=\"$candidate\" route=$routeName reason=\"${it.message}\"")
                    }.getOrNull()?.let { return@runCatching it }
                }

            }
            throw lastError ?: IllegalStateException("artwork cache failed")
            }.onFailure {
                if (it is CancellationException) throw it
                failedArtworkRequests.put(url)
                AppLogger.w(TAG, "LIBRARY_ARTWORK_CACHE_FAILED url=\"$url\" error=\"${it.message}\"")
            }.getOrNull()
        }
    }

    private fun artworkCandidates(url: String): List<String> {
        val pattern = Regex("-(original|t500x500|t300x300|t120x120|large|badge|small|tiny|mini)\\.")
        return listOf("t500x500", "original", "t300x300", "large")
            .map { size -> url.replace(pattern, "-$size.") }
            .distinct()
    }

    private suspend fun activeArtworkRoutes(context: Context, artworkUrl: String): List<Pair<String, Proxy?>> {
        if (!SoundoNetworkDispatcher.isSoundCloudUrl(artworkUrl)) {
            AppLogger.i(TAG, "ARTWORK_ROUTE_DIRECT_ONLY url=\"$artworkUrl\"")
            return emptyList()
        }
        val routes = mutableListOf<Pair<String, Proxy?>>()
        val isEngineRunning = ByeDpiEngine.getInstance().isRunning()
        val sessionProxy = ByeDpiEngine.getInstance()
            .takeIf { isEngineRunning }
            ?.proxyEndpoint()
            ?.toSocks5Url()
            ?.let(::proxyFromSocksUrl)
        if (sessionProxy != null) {
            routes.add("SESSION_PROXY" to sessionProxy)
        }

        if (!isEngineRunning) {
            val activeRoute = withTimeoutOrNull(8_000L) {
                NetworkRouteManager.activateRouteForDownload(context.applicationContext)
            }
            val activeProxy = activeRoute?.proxyUrl?.let(::proxyFromSocksUrl)
            if (activeProxy != null) {
                routes.add("ACTIVE_PROXY:${activeRoute.strategyId}" to activeProxy)
            }

            if (activeRoute != null) {
                val fallbackRoute = withTimeoutOrNull(8_000L) {
                    NetworkRouteManager.activateFallbackRouteForDownload(context.applicationContext, activeRoute.strategyId)
                }
                val fallbackProxy = fallbackRoute?.proxyUrl?.let(::proxyFromSocksUrl)
                if (fallbackProxy != null) {
                    routes.add("BACKUP_PROXY:${fallbackRoute.strategyId}" to fallbackProxy)
                }
            }
        }

        val endpoint = com.gxbriel.soundo.backend.ByeDpiEngine.getInstance()
            .takeIf { it.isRunning() }
            ?.proxyEndpoint()
        if (endpoint != null) {
            routes.add("CURRENT_BYEDPI" to Proxy(Proxy.Type.SOCKS, InetSocketAddress(endpoint.host, endpoint.port)))
        }
        return routes.distinctBy { (_, proxy) -> proxy?.address().toString() }
    }

    private fun proxyFromSocksUrl(proxyUrl: String): Proxy? =
        runCatching {
            val uri = URI(proxyUrl)
            val host = uri.host ?: return@runCatching null
            val port = uri.port.takeIf { it > 0 } ?: return@runCatching null
            Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port))
        }.getOrNull()

    private const val MAX_ARTWORK_BYTES = 16L * 1024 * 1024

    private fun publishArtworkFile(file: File, write: (java.io.OutputStream) -> Unit) {
        val temporary = File.createTempFile("artwork-", ".tmp", file.parentFile)
        try {
            temporary.outputStream().use(write)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temporary.absolutePath, bounds)
            require(bounds.outWidth in 1..16384 && bounds.outHeight in 1..16384 &&
                bounds.outWidth.toLong() * bounds.outHeight <= 64_000_000L) { "invalid artwork dimensions" }
            android.system.Os.rename(temporary.absolutePath, file.absolutePath)
        } finally {
            temporary.delete()
        }
    }

    private suspend fun downloadArtwork(url: String, file: File, proxy: Proxy?) {
        val requestContext = currentCoroutineContext()
        val connection = if (proxy != null) {
            URI(url).toURL().openConnection(proxy)
        } else {
            URI(url).toURL().openConnection()
        } as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 2500
        connection.readTimeout = 3000
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        if (SoundoNetworkDispatcher.isRutubeUrl(url)) {
            connection.setRequestProperty("Referer", "https://rutube.ru/")
        } else if (SoundoNetworkDispatcher.isSoundCloudUrl(url)) {
            connection.setRequestProperty("Referer", "https://soundcloud.com/")
        }
        try {
            require(connection.contentLengthLong <= MAX_ARTWORK_BYTES) { "artwork response too large" }
            connection.inputStream.use { input ->
                publishArtworkFile(file) { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        requestContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_ARTWORK_BYTES) { "artwork response too large" }
                        output.write(buffer, 0, count)
                    }
                    requestContext.ensureActive()
                    check(total > 0L) { "empty artwork response" }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun cacheArtworkForSyncedItems(
        context: Context,
        tracks: List<StorageTrackSnapshot>,
        playlists: List<PlaylistEntity>,
    ) = withContext(Dispatchers.IO) {
        val updatedTracks = mutableListOf<StorageTrackSnapshot>()
        // Limit outstanding work as well as network requests on large libraries.
        tracks.chunked(3).forEach { batch ->
            val updates = coroutineScope { batch.map { track -> async {
            var localUri = track.localArtworkUri?.takeIf { trackLocalArtworkExists(context, it) }
            // A search thumbnail can be much smaller than the cover embedded in the MP3.
            // Check existing downloads too, so upgrading the app repairs their artwork offline.
            val embedded = extractEmbeddedArtwork(context, track.fileUri)
            localUri = bestLocalArtwork(context, localUri, embedded)
            if (localUri.isNullOrBlank()) {
                if (!track.artworkUrl.isNullOrBlank()) {
                    localUri = cacheArtwork(context, track.artworkUrl)
                }
            }
            if (!localUri.isNullOrBlank() && localUri != track.localArtworkUri) {
                val updated = dao(context).updateSyncedTrackArtwork(
                    track.id, track.fileUri, track.artworkUrl, track.localArtworkUri, track.updatedAt, localUri,
                ) == 1
                AppLogger.i(TAG, "LIBRARY_ARTWORK_READY track=\"${track.title}\" path=\"$localUri\"")
                if (updated) return@async track.copy(localArtworkUri = localUri)
            }
            null
            } }.awaitAll() }
            updatedTracks.addAll(updates.filterNotNull())
        }
        if (updatedTracks.isNotEmpty()) {
            publishArtworkUris(context, updatedTracks.associate { it.id to Uri.parse(checkNotNull(it.localArtworkUri)) })
        }

        playlists.forEach { playlist ->
            if (!trackLocalArtworkExists(context, playlist.localCoverUri) && !playlist.coverUrl.isNullOrBlank()) {
                val local = cacheArtwork(context, playlist.coverUrl) ?: return@forEach
                dao(context).updateSyncedPlaylistArtwork(
                    playlist.id, playlist.coverUrl, playlist.localCoverUri, playlist.updatedAtMs, local,
                )
                AppLogger.i(TAG, "LIBRARY_ARTWORK_CACHED type=playlist title=\"${playlist.title}\"")
            }
        }
    }

    private suspend fun publishArtworkUris(context: Context, artworks: Map<String, Uri>) =
        withContext(Dispatchers.Main.immediate) {
            PlayerRepository.updateTrackArtworks(context, artworks)
        }

    private fun TrackEntity.toStorageSnapshot() = StorageTrackSnapshot(
        id, soundcloudId, title, artist, artworkUrl, localArtworkUri, fileUri,
        displayName, relativePath, bytes, durationMs, sourceUrl, downloadState, origin,
        updatedAt, metadataOverridden,
    )

    private suspend fun publishArtwork(context: Context, tracks: List<TrackEntity>) = withContext(Dispatchers.Main.immediate) {
        val artworks = tracks.mapNotNull { track ->
            track.localArtworkUri?.let { track.id to Uri.parse(it) }
        }.toMap()
        PlayerRepository.updateTrackArtworks(context, artworks)
    }

    internal fun bestLocalArtwork(context: Context, current: String?, candidate: String?): String? {
        fun resolution(uri: String?): Int {
            if (uri.isNullOrBlank()) return 0
            val artworkRoot = runCatching { File(context.filesDir, "artwork").canonicalPath + File.separator }
                .getOrNull()
            val cacheKey = runCatching {
                val parsed = Uri.parse(uri)
                if (parsed.scheme != "file" && parsed.scheme != null) return@runCatching null
                val file = File(parsed.path.orEmpty()).canonicalFile
                val root = artworkRoot ?: return@runCatching null
                if (!file.exists() || !file.path.startsWith(root)) return@runCatching null
                "${file.path}:${file.length()}:${file.lastModified()}"
            }.getOrNull()
            if (cacheKey != null) {
                synchronized(artworkResolutionCache) {
                    artworkResolutionCache[cacheKey]?.let { return it }
                }
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching {
                val parsed = Uri.parse(uri)
                if (parsed.scheme == "file" || parsed.scheme == null) {
                    BitmapFactory.decodeFile(parsed.path, options)
                } else {
                    context.contentResolver.openInputStream(parsed)?.use { input ->
                        BitmapFactory.decodeStream(input, null, options)
                    }
                }
            }
            val resolved = minOf(options.outWidth, options.outHeight).coerceAtLeast(0)
            if (resolved > 0 && cacheKey != null) {
                synchronized(artworkResolutionCache) {
                    artworkResolutionCache[cacheKey] = resolved
                }
            }
            return resolved
        }
        val currentRes = resolution(current)
        val candidateRes = resolution(candidate)
        return when {
            // Candidate wins only if meaningfully better (>100px margin) OR current is unusably small
            candidateRes > currentRes + 100 -> candidate
            currentRes >= 400 -> current   // good enough — don't replace with anything lower
            candidateRes > currentRes -> candidate
            currentRes > 0 -> current
            else -> null
        }
    }

    private fun extractEmbeddedArtwork(context: Context, fileUri: String): String? {
        val uri = Uri.parse(fileUri)
        val dir = File(context.filesDir, "artwork").apply { mkdirs() }
        val targetFile = File(dir, "${sha256(fileUri)}.jpg")
        if (isValidArtworkFile(targetFile)) {
            return Uri.fromFile(targetFile).toString()
        }
        if (filesWithoutEmbeddedArtwork.contains(fileUri)) return null

        LibraryResourceAudit.retriever()
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            if (fileUri.startsWith("content://")) {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    retriever.setDataSource(pfd.fileDescriptor)
                } ?: return null
            } else {
                retriever.setDataSource(fileUri.removePrefix("file://"))
            }
            val pictureBytes = retriever.embeddedPicture ?: run {
                filesWithoutEmbeddedArtwork.put(fileUri)
                return null
            }
            if (pictureBytes.isEmpty()) return null

            require(pictureBytes.size <= MAX_ARTWORK_BYTES) { "embedded artwork too large" }
            publishArtworkFile(targetFile) { out -> out.write(pictureBytes) }
            AppLogger.i(TAG, "EMBEDDED_ARTWORK_EXTRACTED uri=$fileUri path=\"${targetFile.absolutePath}\" size=${pictureBytes.size}")
            Uri.fromFile(targetFile).toString()
        } catch (e: Exception) {
            AppLogger.w(TAG, "EMBEDDED_ARTWORK_EXTRACTION_FAILED uri=$fileUri: ${e.message}")
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun isValidArtworkFile(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val revision = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        synchronized(validatedArtwork) { if (validatedArtwork.containsKey(revision)) return true }
        val valid = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth !in 1..16384 || bounds.outHeight !in 1..16384 ||
                bounds.outWidth.toLong() * bounds.outHeight > 64_000_000L
            ) return@runCatching false
            val options = BitmapFactory.Options().apply {
                inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 128)
            }
            BitmapFactory.decodeFile(file.absolutePath, options)?.let { bitmap ->
                bitmap.recycle()
                true
            } ?: false
        }.getOrDefault(false)
        if (valid) synchronized(validatedArtwork) { validatedArtwork[revision] = true }
        return valid
    }

    private fun removeStaleArtworkTemps(context: Context) {
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        File(context.filesDir, "artwork").listFiles { file ->
            file.isFile && file.name.startsWith("artwork-") && file.name.endsWith(".tmp") &&
                file.lastModified() in 1 until cutoff
        }?.forEach { it.delete() }
    }

    private fun trackLocalArtworkExists(context: Context, uriStr: String?): Boolean {
        if (uriStr.isNullOrBlank()) return false
        val uri = Uri.parse(uriStr)
        if (uri.scheme == "file" || uri.scheme == null) {
            return uri.path?.let { isValidArtworkFile(File(it)) } == true
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, options)
                options.outWidth > 0 && options.outHeight > 0
            } == true
        }.getOrDefault(false)
    }

    private fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun isMediaStoreChanged(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return true
        return runCatching {
            val current = captureMediaStoreSnapshot(context) ?: return@runCatching true
            val prefs = context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
            val storedVersion = prefs.getString(KEY_MEDIASTORE_VERSION, null)
            val storedGeneration = prefs.getLong(KEY_MEDIASTORE_GENERATION, -1L)
            storedVersion != current.version || storedGeneration != current.generation
        }.getOrDefault(true)
    }

    private fun captureMediaStoreSnapshot(context: Context): MediaStoreGenerationSnapshot? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return null
        return runCatching {
            MediaStoreGenerationSnapshot(
                version = MediaStore.getVersion(context, MediaStore.VOLUME_EXTERNAL_PRIMARY),
                generation = MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL_PRIMARY),
            )
        }.getOrNull()
    }

    private fun isScanSnapshotCurrent(context: Context, scanSnapshot: MediaStoreGenerationSnapshot?): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return true
        return mediaStoreSnapshotStillMatches(scanSnapshot, captureMediaStoreSnapshot(context))
    }

    private fun updateMediaStoreSnapshot(context: Context, snapshot: MediaStoreGenerationSnapshot) {
        runCatching {
            context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MEDIASTORE_VERSION, snapshot.version)
                .putLong(KEY_MEDIASTORE_GENERATION, snapshot.generation)
                .apply()
        }
    }
}

fun TrackEntity.toPlayableTrack(): PlayableTrack =
    PlayableTrack(
        id = id,
        title = title,
        artist = artist,
        uri = Uri.parse(fileUri),
        artworkUri = (localArtworkUri ?: artworkUrl)?.takeIf { it.isNotBlank() }?.let(Uri::parse),
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        waveformUrl = soundcloudId?.let { SoundCloudTrackRegistry.get(it)?.waveformUrl },
    )

fun PlaylistEntity.previewTracks(): List<String> =
    runCatching {
        val array = JSONArray(previewTracksJson)
        buildList {
            for (i in 0 until array.length()) {
                array.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }.getOrDefault(emptyList())
