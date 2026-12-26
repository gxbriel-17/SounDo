package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.library.PlaylistDownloadSessionEntity
import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity
import com.gxbriel.soundo.library.SoundoDatabase
import com.gxbriel.soundo.network.ActiveRoute
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.NetworkRetryPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private data class ResolvedPlaylistEntries(
    val title: String,
    val entries: List<SoundCloudPlaylistEntry>,
    val artworkUrl: String? = null,
    val route: ActiveRoute? = null,
)

internal fun canStartPlaylistPrefetch(
    generation: Long, currentGeneration: Long, paused: Boolean, cancelled: Boolean,
): Boolean = generation == currentGeneration && !paused && !cancelled

object PlaylistDownloadOrchestrator {
    private const val TAG = "SCPlaylistOrchestrator"
    private const val TRACK_DOWNLOAD_CONCURRENCY = 4
    private const val PREFETCH_WINDOW = 6
    private const val INITIAL_PREFETCH_WINDOW = 6
    private const val PREFETCH_TIMEOUT_MS = 30_000L
    private const val CURRENT_PREFETCH_WAIT_MS = 1_000L
    private const val PREFETCH_CANCEL_TIMEOUT_MS = 250L
    private const val METADATA_TIMEOUT_MS = 30_000L
    private const val MIN_FREE_SPACE_BYTES = 50 * 1024 * 1024L // 50 MB

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionExecutionGate = PlaylistSessionExecutionGate()
    private val prefetchSemaphore = Semaphore(6)
    private val metadataPrefetch = PlaylistMetadataPrefetchRegistry<PrefetchKey, PrefetchMetadataRoute>(maxEntries = 256)
    private val prefetchGenerationSequence = AtomicLong()
    private val prefetchGenerationLock = Any()
    private var initialPrefetchJob: Job? = null
    private val skipController = PlaylistSkipController()
    private val sessionFailedRoutes = Collections.synchronizedSet(mutableSetOf<String>())

    private data class PauseCancelState(val paused: Boolean = false, val cancelled: Boolean = false)
    private data class PersistedProgressKey(
        val sessionId: String,
        val completed: Int,
        val failed: Int,
        val skipped: Int,
        val status: String,
    )

    private val controlStateFlow = MutableStateFlow(PauseCancelState())
    @Volatile private var lastPersistedProgress: PersistedProgressKey? = null
    @Volatile private var prefetchSessionRoute: ActiveRoute? = null
    @Volatile private var currentPrefetchGeneration: Long = 0L
    @Volatile private var sessionRoutesExhausted: Boolean = false
    private val isCancelled: Boolean get() = controlStateFlow.value.cancelled
    private val isPaused: Boolean get() = controlStateFlow.value.paused
    @Volatile internal var activeSessionId: String? = null

    private fun activatePrefetchGeneration(requestedGeneration: Long): Long = synchronized(prefetchGenerationLock) {
        if (requestedGeneration > 0L && requestedGeneration < currentPrefetchGeneration) {
            return@synchronized requestedGeneration
        }
        val generation = requestedGeneration.takeIf { it > 0L } ?: prefetchGenerationSequence.incrementAndGet()
        if (generation != currentPrefetchGeneration) {
            currentPrefetchGeneration = generation
            initialPrefetchJob?.cancel()
            initialPrefetchJob = null
            metadataPrefetch.cancelAllAndClear()
            prefetchSessionRoute = null
            sessionRoutesExhausted = false
            sessionFailedRoutes.clear()
        }
        generation
    }

    private fun updatePrefetchSessionRoute(generation: Long, route: ActiveRoute): Boolean =
        synchronized(prefetchGenerationLock) {
            if (generation != currentPrefetchGeneration) return@synchronized false
            prefetchSessionRoute = route
            true
        }

    @Synchronized
    fun pauseDownload() {
        if (isCancelled || isPaused) return
        controlStateFlow.value = PauseCancelState(paused = true)
        synchronized(prefetchGenerationLock) {
            initialPrefetchJob?.cancel()
            initialPrefetchJob = null
            metadataPrefetch.cancelAllAndClear()
        }
        SoundCloudDownloadEngine.pauseDownload()
        AppLogger.i(TAG, "SC_PLAYLIST_DOWNLOAD_PAUSED")
    }

    @Synchronized
    fun resumeDownload() {
        if (isCancelled || !isPaused) return
        controlStateFlow.value = PauseCancelState()
        SoundCloudDownloadEngine.resumeDownload()
        AppLogger.i(TAG, "SC_PLAYLIST_DOWNLOAD_RESUMED")
    }

    suspend fun persistPauseState(context: Context, sessionId: String, paused: Boolean) {
        withContext(Dispatchers.IO) {
            persistPauseState(SoundoDatabase.get(context).libraryDao(), sessionId, paused)
        }
    }

    internal suspend fun persistPauseState(
        dao: com.gxbriel.soundo.library.LibraryDao,
        sessionId: String,
        paused: Boolean,
    ) {
        if (activeSessionId == sessionId && isPaused == paused && !isCancelled) {
            lastPersistedProgress = null
            dao.updatePlaylistSessionStatus(
                sessionId, if (paused) "PAUSED" else "DOWNLOADING", System.currentTimeMillis(),
            )
        }
    }

    fun skipCurrentDownload() {
        skipController.requestCurrent()
        // The selected worker observes the request in its progress callback.
        // Cancelling the shared engine would also cancel unrelated workers.
        AppLogger.i(TAG, "SC_PLAYLIST_DOWNLOAD_SKIP")
    }

    @Synchronized
    fun cancelDownload() {
        if (isCancelled) return
        controlStateFlow.value = PauseCancelState(paused = false, cancelled = true)
        synchronized(prefetchGenerationLock) {
            // Invalidate callbacks before cancelling work that may already be returning.
            currentPrefetchGeneration = prefetchGenerationSequence.updateAndGet {
                maxOf(it, currentPrefetchGeneration) + 1L
            }
            initialPrefetchJob?.cancel()
            initialPrefetchJob = null
            metadataPrefetch.cancelAllAndClear()
        }
        skipController.reset()
        SoundCloudDownloadEngine.cancelDownload()
        AppLogger.i(TAG, "SC_PLAYLIST_DOWNLOAD_CANCELLED")
    }

    internal suspend fun awaitUnpausedOrCancelled() {
        controlStateFlow.first { !it.paused || it.cancelled }
    }

    @Synchronized
    internal fun beginControlSession() {
        controlStateFlow.value = PauseCancelState()
        SoundCloudDownloadEngine.resetControl()
    }

    @Synchronized
    private fun claimNextIndex(next: AtomicInteger): Int? =
        if (isPaused || isCancelled) null else next.getAndIncrement()

    suspend fun resolveQueue(context: Context, playlistUrl: String): PlaylistQueue = withContext(Dispatchers.IO) {
        val generation = activatePrefetchGeneration(requestedGeneration = 0L)

        val activeRoute = NetworkRouteManager.activateRouteForDownload(context)
        val cleanUrl = SoundCloudUrlNormalizer.normalize(playlistUrl, activeRoute).canonicalUrl
        AppLogger.i(TAG, "SC_FLOW_START host=${DownloadDiagnostics.safeHost(playlistUrl)}")
        AppLogger.i(TAG, "SC_NORMALIZED_URL host=${DownloadDiagnostics.safeHost(cleanUrl)}")
        AppLogger.i(TAG, "SC_PIPELINE_PLAYLIST_START host=${DownloadDiagnostics.safeHost(cleanUrl)} route=${DownloadDiagnostics.safeLabel(activeRoute.strategyId)} proxyConfigured=${!activeRoute.proxyUrl.isNullOrBlank()}")
        val resolved = runCatching {
            AppLogger.i(TAG, "SC_GATEWAY_ATTEMPT host=${DownloadDiagnostics.safeHost(cleanUrl)}")

            val gatewayResult = SoundCloudGatewayMetadataProvider.fetchPlaylistEntries(context, cleanUrl)
            if (gatewayResult != null && gatewayResult.second.isNotEmpty()) {
                AppLogger.i(TAG, "SC_GATEWAY_SUCCESS count=${gatewayResult.second.size}")
                return@runCatching ResolvedPlaylistEntries(gatewayResult.first, gatewayResult.second, route = activeRoute)
            }

            AppLogger.w(TAG, "SC_GATEWAY_FAILED reason=empty_or_disabled")
            AppLogger.i(TAG, "SC_API_RESOLVE_ATTEMPT host=${DownloadDiagnostics.safeHost(cleanUrl)}")
            val apiV2Result = SoundCloudResolver.resolvePlaylist(context, cleanUrl, activeRoute.proxyUrl)
            AppLogger.i(TAG, "SC_API_RESOLVE_SUCCESS entries=${apiV2Result.entries.size} artwork_present=${!apiV2Result.artworkUrl.isNullOrBlank()}")
            return@runCatching ResolvedPlaylistEntries(
                title = apiV2Result.title,
                entries = apiV2Result.entries,
                artworkUrl = apiV2Result.artworkUrl,
                route = activeRoute,
            )
        }.recoverCatching { apiError ->
            if (apiError is kotlinx.coroutines.CancellationException) throw apiError
            AppLogger.w(TAG, "SC_API_RESOLVE_FAILED failure=${DownloadDiagnostics.failureSummary(apiError)}")
            val publicPage = try {
                SoundCloudResolver.resolvePublicPlaylistPage(context, cleanUrl, activeRoute.proxyUrl)
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                AppLogger.w(TAG, "SC_PUBLIC_PAGE_FAILED failure=${DownloadDiagnostics.failureSummary(error)}")
                null
            }
            if (publicPage != null && publicPage.entries.isNotEmpty()) {
                ResolvedPlaylistEntries(publicPage.title, publicPage.entries, publicPage.artworkUrl, activeRoute)
            } else {
                AppLogger.i(TAG, "SC_YTDLP_FALLBACK_START host=${DownloadDiagnostics.safeHost(cleanUrl)}")
                val ytdlpResult = resolvePlaylistViaYtDlpFallback(context, cleanUrl)
                AppLogger.i(TAG, "SC_YTDLP_EXIT_CODE=0")
                ResolvedPlaylistEntries(ytdlpResult.title, ytdlpResult.entries, ytdlpResult.artworkUrl, activeRoute)
            }
        }.getOrElse { throw it }
        AppLogger.i(
            TAG,
            "SC_FLOW_RESULT ${if (resolved.entries.isNotEmpty()) "SUCCESS" else "FAILED"} entries=${resolved.entries.size}"
        )
        AppLogger.i(TAG, "SC_DOWNLOAD_PIPELINE_START playlist=\"${resolved.title}\" total=${resolved.entries.size}")
        AppLogger.i(
            TAG,
            "SC_QUEUE_ROUTE_DEBUG playlist_route=${resolved.route?.strategyId ?: "NULL"} task_route=${resolved.route?.strategyId ?: "NULL"} download_route=${resolved.route?.strategyId ?: "NULL"}"
        )

        val playlistArtworkUrl = resolved.artworkUrl
            ?: resolved.entries.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
        val playlistAuthor = resolved.entries.firstOrNull { !it.artist.isNullOrBlank() }?.artist
        val firstEntry = resolved.entries.firstOrNull()
        AppLogger.i(
            TAG,
            "SC_PIPELINE_PLAYLIST_RESULT entries=${resolved.entries.size} titlePresent=${resolved.title.isNotBlank()} artwork_present=${!playlistArtworkUrl.isNullOrBlank()}"
        )
        AppLogger.i(
            TAG,
            "SC_PIPELINE_QUEUE_CREATED tasks=${resolved.entries.size} route=${DownloadDiagnostics.safeLabel(resolved.route?.strategyId)} proxyConfigured=${!resolved.route?.proxyUrl.isNullOrBlank()} first_track_host=${DownloadDiagnostics.safeHost(firstEntry?.url)}"
        )
        val items = resolved.entries.mapIndexed { index, entry ->
            TrackQueueItem(
                position = index + 1,
                url = entry.url,
                title = entry.title.takeUnless { it.isPlaceholderTitle(index + 1) },
                artist = entry.artist,
                thumbnailUrl = entry.artworkUrl,
                durationSeconds = entry.durationSeconds,
            )
        }
        AppLogger.i(TAG, "SC_PLAYLIST_QUEUE_CREATED playlistName=\"${resolved.title}\" size=${items.size} route=${resolved.route?.strategyId ?: "DIRECT"}")

        // Persist session and tasks in Room for crash recovery
        val persistedItems = persistInitialSession(
            context = context,
            sessionId = cleanUrl,
            playlistUrl = cleanUrl,
            title = resolved.title,
            author = playlistAuthor,
            coverUrl = playlistArtworkUrl,
            items = items,
        )

        PlaylistQueue(
            title = resolved.title,
            author = playlistAuthor,
            trackCount = persistedItems.size,
            sourceUrl = cleanUrl,
            artworkUrl = playlistArtworkUrl,
            items = persistedItems,
            route = resolved.route,
            prefetchGeneration = generation,
        )
    }

    fun prefetchInitial(
        context: Context,
        queue: PlaylistQueue,
        onPrefetchMetadata: (Long, String, SoundCloudMetadata) -> Unit,
    ) {
        val generation = activatePrefetchGeneration(queue.prefetchGeneration)
        synchronized(prefetchGenerationLock) {
            if (!canStartPlaylistPrefetch(generation, currentPrefetchGeneration, isPaused, isCancelled)) return
            initialPrefetchJob?.cancel()
            initialPrefetchJob = scope.launch {
                if (!canStartPlaylistPrefetch(generation, currentPrefetchGeneration, isPaused, isCancelled)) return@launch
                val route = queue.route?.let { ensurePlaylistByedpiReady(context, it) }
                    ?: ensurePlaylistByedpiReady(context, NetworkRouteManager.activateRouteForDownload(context))
                if (generation == currentPrefetchGeneration) {
                    prefetchWindow(context, queue.items, 0, INITIAL_PREFETCH_WINDOW, route, generation, onPrefetchMetadata)
                }
            }
        }
    }

    suspend fun downloadPlaylist(
        context: Context,
        queue: PlaylistQueue,
        onQueueUpdate: (List<TrackQueueItem>) -> Unit,
        onProgress: (DownloadProgress) -> Unit,
        onPrefetchMetadata: (Long, String, SoundCloudMetadata) -> Unit = { _, _, _ -> },
    ): PlaylistDownloadResult = sessionExecutionGate.runExclusive {
        val appContext = context.applicationContext
        val notificationProgress = java.util.concurrent.atomic.AtomicReference(
            PlaylistNotificationProgress.from(queue.items)
        )
        val notificationGate = ProgressEmissionGate()
        fun updateNotification(percent: Int? = null) {
            val snapshot = notificationProgress.get()
            val summary = appContext.getString(com.gxbriel.soundo.R.string.playlist_notification_progress, snapshot.processed, snapshot.total)
            val text = if (snapshot.failed > 0) {
                appContext.getString(com.gxbriel.soundo.R.string.playlist_notification_errors, summary, snapshot.failed)
            } else summary
            DownloadService.updateWork(appContext, queue.title, text, snapshot.percent(percent))
        }
        DownloadService.beginWork(appContext, queue.title)
        try {
            downloadPlaylistSerialized(
                context, queue,
                onQueueUpdate = { items ->
                    val next = PlaylistNotificationProgress.from(items)
                    if (notificationProgress.getAndSet(next) != next) updateNotification()
                    onQueueUpdate(items)
                },
                onProgress = { progress ->
                    if (notificationGate.shouldEmit(progress)) updateNotification(progress.percent)
                    onProgress(progress)
                },
                onPrefetchMetadata = onPrefetchMetadata,
            )
        } finally {
            activeSessionId = null
            DownloadService.endWork(appContext)
        }
    }

    private suspend fun downloadPlaylistSerialized(
        context: Context,
        queue: PlaylistQueue,
        onQueueUpdate: (List<TrackQueueItem>) -> Unit,
        onProgress: (DownloadProgress) -> Unit,
        onPrefetchMetadata: (Long, String, SoundCloudMetadata) -> Unit,
    ): PlaylistDownloadResult = withContext(Dispatchers.IO) {
        val generation = activatePrefetchGeneration(queue.prefetchGeneration)
        val sessionId = queue.sourceUrl ?: queue.title
        val dao = SoundoDatabase.get(context).libraryDao()
        val now = System.currentTimeMillis()

        // Storage pre-check
        val freeBytes = StorageManager.getAvailableStorageBytes(context)
        if (freeBytes < MIN_FREE_SPACE_BYTES) {
            AppLogger.w(TAG, "SC_PLAYLIST_STORAGE_INSUFFICIENT availableBytes=$freeBytes requiredMin=$MIN_FREE_SPACE_BYTES")
            throw SoundCloudException(SoundCloudError.StorageError("Недостаточно свободного места на устройстве"))
        }

        // Update session in DB to DOWNLOADING and clear any previous banner dismissal
        dao.resumePlaylistSession(sessionId, "DOWNLOADING", now)
        activeSessionId = sessionId
        beginControlSession()
        lastPersistedProgress = null

        // The screen may still hold the initial queue after a previous run.
        // Recover durable states before deciding which tracks need another attempt.
        val persistedByPosition = dao.getTasksForSession(sessionId).associateBy { it.position }
        val mutableItems = queue.items.map { item ->
            PlaylistSessionRecovery.withPersistedState(item, persistedByPosition[item.position])
        }.toMutableList()
        // Revalidate only terminal task URIs on resume, not the entire library.
        // Never delete a previous recording when its task needs another attempt.
        for (index in mutableItems.indices) {
            val item = mutableItems[index]
            val terminal = item.downloadState == TrackQueueState.COMPLETED ||
                item.downloadState == TrackQueueState.SKIPPED_EXISTS
            if (terminal) {
                val task = persistedByPosition[item.position]
                val uri = task?.fileUri?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                if (task?.status == "COMPLETED" && uri != null &&
                    SavedAudioMetadata.unchanged(context, uri, task.bytes, task.updatedAtMs)
                ) continue
                val inspection = uri?.let { AudioCodecInspector.inspectAudioUri(context, it) }
                val expected = maxOf(item.durationSeconds ?: 0, task?.durationSeconds ?: 0).toLong() * 1000L
                val valid = inspection != null &&
                    DownloadIntegrity.failure(inspection.actualMimeType, inspection.durationMs, expected, task?.bytes ?: 0L) == null
                if (valid) continue
                AppLogger.w(TAG, "PLAYLIST_RESUME_REVALIDATE_FAILED position=${item.position}")
            }
            if (terminal || item.downloadState == TrackQueueState.FAILED) {
                mutableItems[index] = item.copy(downloadState = TrackQueueState.WAITING, error = null)
                dao.updatePlaylistTaskState(sessionId, item.position, "QUEUED", null, null, null, System.currentTimeMillis())
            }
        }
        val counters = QueueProgressCounters(mutableItems)
        val saved = mutableListOf<DownloadResult>()
        var sessionRoute: ActiveRoute? = queue.route
        val stateLock = Mutex()
        val nextIndex = AtomicInteger(0)
        val primaryActivePosition = AtomicInteger(-1)
        val progressDispatcher = ConflatedProgressDispatcher(scope, onProgress)

        try {
            coroutineScope {
                repeat(TRACK_DOWNLOAD_CONCURRENCY) {
                    launch(Dispatchers.IO) {
                        while (true) {
                            if (isPaused && !isCancelled) {
                                stateLock.withLock {
                                    persistProgress(dao, sessionId, counters, "PAUSED")
                                }
                                awaitUnpausedOrCancelled()
                            }
                            if (isCancelled) {
                                AppLogger.i(TAG, "SC_PLAYLIST_DOWNLOAD_CANCELLED_BREAK")
                                break
                            }

                            val index = claimNextIndex(nextIndex) ?: continue
                            if (index >= mutableItems.size) break
                            val item = stateLock.withLock { mutableItems[index] }
                            val position = index + 1
                            skipController.begin(position)

                            if (skipController.isRequested(position)) {
                                stateLock.withLock {
                                    markTrackSkipped(dao, sessionId, mutableItems, index, onQueueUpdate)
                                }
                                skipController.finish(position)
                                continue
                            }

                            val route = stateLock.withLock { prefetchSessionRoute ?: sessionRoute }
                            var nextPrefetchStarted = false

                            // Check if already completed in DB
                            if (item.downloadState == TrackQueueState.COMPLETED ||
                                item.downloadState == TrackQueueState.SKIPPED ||
                                item.downloadState == TrackQueueState.SKIPPED_EXISTS
                            ) {
                                AppLogger.i(TAG, "SC_PLAYLIST_ALREADY_COMPLETED position=$position host=${DownloadDiagnostics.safeHost(item.url)}")
                                skipController.finish(position)
                                continue
                            }

                            // Per-track storage check
                            val currentFree = StorageManager.getAvailableStorageBytes(context)
                            if (skipController.isRequested(position)) {
                                stateLock.withLock {
                                    markTrackSkipped(dao, sessionId, mutableItems, index, onQueueUpdate)
                                }
                                skipController.finish(position)
                                continue
                            }
                            if (currentFree < MIN_FREE_SPACE_BYTES) {
                                val err = "Недостаточно свободного места на устройстве"
                                stateLock.withLock {
                                    val failedItem = mutableItems[index].copy(downloadState = TrackQueueState.FAILED, error = err)
                                    updateItem(mutableItems, index, failedItem, onQueueUpdate, counters)
                                    dao.updatePlaylistTaskState(sessionId, position, "FAILED", err, null, null, System.currentTimeMillis())
                                    persistProgress(dao, sessionId, counters, "DOWNLOADING")
                                }
                                skipController.finish(position)
                                continue
                            }

                            try {
                                val existing = LibraryRepository.findDownloadedResultBySource(
                                    context = context,
                                    sourceUrl = item.url,
                                    includeMediaStoreFallback = false,
                                    expectedDurationMs = (item.durationSeconds ?: 0).toLong() * 1000L,
                                )
                                if (skipController.isRequested(position)) {
                                    throw SoundCloudException(SoundCloudError.DownloadCancelled())
                                }
                                AppLogger.i(TAG, "SC_DUPLICATE_CHECK id=${item.url} exists=${existing != null}")
                                if (existing != null) {
                                    stateLock.withLock {
                                        val skippedItem = mutableItems[index].copy(
                                            downloadState = TrackQueueState.SKIPPED_EXISTS,
                                            metadataState = TrackQueueState.READY_METADATA,
                                            error = "Already exists"
                                        )
                                        updateItem(mutableItems, index, skippedItem, onQueueUpdate, counters)
                                        dao.updatePlaylistTaskState(sessionId, position, "SKIPPED_EXISTS", "Already exists", existing.uri.toString(), existing.bytes, System.currentTimeMillis())
                                        persistProgress(dao, sessionId, counters, "DOWNLOADING")
                                    }
                                    AppLogger.i(TAG, "SC_DOWNLOAD_SKIPPED_EXISTS position=$position host=${DownloadDiagnostics.safeHost(item.url)}")
                                    AppLogger.i(TAG, "SC_DUPLICATE_SKIPPED position=$position host=${DownloadDiagnostics.safeHost(item.url)}")
                                    continue
                                }
                                AppLogger.i(TAG, "SC_DUPLICATE_MISS position=$position host=${DownloadDiagnostics.safeHost(item.url)}")

                                stateLock.withLock {
                                    updateItem(mutableItems, index, mutableItems[index].copy(downloadState = TrackQueueState.DOWNLOADING), onQueueUpdate, counters)
                                    dao.updatePlaylistTaskState(sessionId, position, "DOWNLOADING", null, null, null, System.currentTimeMillis())
                                }
                                primaryActivePosition.compareAndSet(-1, position)
                                if (primaryActivePosition.get() == position) {
                                    progressDispatcher.emit(DownloadProgress(trackId = item.url, phase = DownloadPhase.PREPARING, statusText = "$position/${mutableItems.size}"))
                                }

                                val requestedRoute = sessionRouteOrFallback(context, route ?: NetworkRouteManager.activateRouteForDownload(context))
                                AppLogger.i(
                                    TAG,
                                    "SC_TRACK_RESOLVE_ROUTE host=${DownloadDiagnostics.safeHost(item.url)} route=${DownloadDiagnostics.safeLabel(requestedRoute.strategyId)} proxyConfigured=${!requestedRoute.proxyUrl.isNullOrBlank()}"
                                )
                                AppLogger.i(
                                    TAG,
                                    "SC_PIPELINE_TRACK_RESOLVE_START host=${DownloadDiagnostics.safeHost(item.url)} resolver=MusicProvider route=${DownloadDiagnostics.safeLabel(requestedRoute.strategyId)} proxyConfigured=${!requestedRoute.proxyUrl.isNullOrBlank()}"
                                )
                                val resolved = executeWithRetry(item.url) {
                                    if (skipController.isRequested(position)) {
                                        throw SoundCloudException(SoundCloudError.DownloadCancelled())
                                    }
                                    metadataFor(
                                        context,
                                        item,
                                        requestedRoute.strategyId,
                                        requestedRoute.proxyUrl,
                                        generation,
                                    )
                                }
                                val downloadRoute = resolved.route
                                // Keep the known playlist duration as a lower bound for validation.
                                val metadata = resolved.metadata.copy(
                                    durationSeconds = maxOf(resolved.metadata.durationSeconds, item.durationSeconds ?: 0),
                                )
                                AppLogger.i(TAG, "SC_TRACK_RESOLVED position=$position metadataReady=true")
                                if (skipController.isRequested(position)) {
                                    throw SoundCloudException(SoundCloudError.DownloadCancelled())
                                }

                                val duplicate = LibraryRepository.findDownloadedResult(context, metadata)
                                if (skipController.isRequested(position)) {
                                    throw SoundCloudException(SoundCloudError.DownloadCancelled())
                                }
                                if (duplicate != null) {
                                    stateLock.withLock {
                                        val skippedItem = mutableItems[index].copy(
                                            downloadState = TrackQueueState.SKIPPED_EXISTS,
                                            metadataState = TrackQueueState.READY_METADATA,
                                            metadata = metadata,
                                            error = "Already exists"
                                        )
                                        updateItem(mutableItems, index, skippedItem, onQueueUpdate, counters)
                                        dao.updatePlaylistTaskState(sessionId, position, "SKIPPED_EXISTS", "Already exists", duplicate.uri.toString(), duplicate.bytes, System.currentTimeMillis())
                                        persistProgress(dao, sessionId, counters, "DOWNLOADING")
                                    }
                                    AppLogger.i(TAG, "SC_DOWNLOAD_SKIPPED_EXISTS position=$position")
                                    continue
                                }

                                stateLock.withLock {
                                    updateItem(mutableItems, index, mutableItems[index].copy(metadata = metadata, metadataState = TrackQueueState.READY_METADATA), onQueueUpdate)
                                }
                                AppLogger.i(TAG, "SC_DOWNLOAD_ROUTE route=${DownloadDiagnostics.safeLabel(downloadRoute.strategyId)} proxyConfigured=${!downloadRoute.proxyUrl.isNullOrBlank()}")
                                AppLogger.i(TAG, "SC_DOWNLOAD_START position=$position url_present=${!metadata.webpageUrl.isNullOrBlank() || !metadata.normalizedUrl.isNullOrBlank()}")
                                AppLogger.i(
                                    TAG,
                                    "SC_PIPELINE_STREAM_START formats=${metadata.formats.size}"
                                )
                                AppLogger.i(
                                    TAG,
                                    "SC_PIPELINE_DOWNLOAD_START route=${DownloadDiagnostics.safeLabel(downloadRoute.strategyId)} proxyConfigured=${!downloadRoute.proxyUrl.isNullOrBlank()}"
                                )

                                // Start metadata prefetch for upcoming tracks immediately while resolving & downloading current track
                                if (!nextPrefetchStarted) {
                                    nextPrefetchStarted = true
                                    prefetchWindow(context, mutableItems, index + 1, PREFETCH_WINDOW, downloadRoute, generation, onPrefetchMetadata)
                                }

                                // JIT stream resolve with priority BACKGROUND through governor
                                val progressGate = ProgressEmissionGate()
                                val result = executeWithRetry(metadata.id) {
                                    if (skipController.isRequested(position)) {
                                        throw SoundCloudException(SoundCloudError.DownloadCancelled())
                                    }
                                    SoundCloudDownloadEngine.executeDownload(
                                        context = context,
                                        metadata = metadata,
                                        proxyUrl = downloadRoute.proxyUrl,
                                        priority = SoundCloudRequestPriority.BACKGROUND,
                                        retryAttempts = 1,
                                        preserveControlState = true,
                                    ) { progress ->
                                        if (isCancelled) {
                                            throw SoundCloudException(SoundCloudError.DownloadCancelled())
                                        }
                                        if (skipController.isRequested(position)) {
                                            throw SoundCloudException(SoundCloudError.DownloadCancelled())
                                        }
                                        if (!progressGate.shouldEmit(progress)) return@executeDownload
                                        AppLogger.i(TAG, "SC_DOWNLOAD_PROGRESS position=$position percent=${progress.percent ?: -1} bytes=${progress.downloadedBytes ?: -1} speed=${progress.speedBytesPerSec ?: -1}")
                                        primaryActivePosition.compareAndSet(-1, position)
                                        if (primaryActivePosition.get() == position) {
                                            progressDispatcher.emit(progress.copy(trackId = metadata.id, statusText = "$position/${mutableItems.size}"))
                                        }
                                    }
                                }
                                stateLock.withLock {
                                    saved += result
                                    sessionRoute = downloadRoute
                                    updatePrefetchSessionRoute(generation, downloadRoute)
                                    updateItem(mutableItems, index, mutableItems[index].copy(downloadState = TrackQueueState.COMPLETED, metadata = metadata), onQueueUpdate, counters)
                                    LibraryRepository.rememberSavedAudioAsync(context, result, metadata.thumbnailUrl, metadata.webpageUrl ?: metadata.originalUrl)
                                    dao.updatePlaylistTaskState(sessionId, position, "COMPLETED", null, result.uri.toString(), result.bytes, System.currentTimeMillis())
                                    persistProgress(dao, sessionId, counters, "DOWNLOADING")
                                }

                                AppLogger.i(TAG, "SC_DOWNLOAD_SUCCESS position=$position")
                                AppLogger.i(TAG, "SC_PIPELINE_STREAM_READY download_url_present=${!metadata.webpageUrl.isNullOrBlank() || !metadata.normalizedUrl.isNullOrBlank()}")
                                AppLogger.i(TAG, "SC_PIPELINE_DOWNLOAD_RESULT SUCCESS reason=none")
                            } catch (t: Throwable) {
                                if (skipController.isRequested(position)) {
                                    stateLock.withLock {
                                        markTrackSkipped(dao, sessionId, mutableItems, index, onQueueUpdate, counters)
                                    }
                                    continue
                                }
                                if (t is CancellationException) {
                                    stateLock.withLock {
                                        val previousState = mutableItems[index].downloadState
                                        mutableItems[index] = mutableItems[index].copy(
                                            downloadState = TrackQueueState.WAITING,
                                            error = null,
                                        )
                                        counters.onStateChanged(previousState, TrackQueueState.WAITING)
                                        runCatching { onQueueUpdate(mutableItems.toList()) }
                                            .onFailure { callbackError ->
                                                if (callbackError !== t) t.addSuppressed(callbackError)
                                            }
                                    }
                                    try {
                                        persistPlaylistCancellationState(
                                            persistTask = {
                                                dao.updatePlaylistTaskState(
                                                    sessionId,
                                                    position,
                                                    "QUEUED",
                                                    null,
                                                    null,
                                                    null,
                                                    System.currentTimeMillis(),
                                                )
                                            },
                                            persistSession = {
                                                stateLock.withLock {
                                                    persistProgress(dao, sessionId, counters, "PAUSED")
                                                }
                                            },
                                        )
                                    } catch (persistenceError: Throwable) {
                                        if (persistenceError !== t) t.addSuppressed(persistenceError)
                                        AppLogger.e(TAG, "SC_PLAYLIST_CANCEL_PERSIST_FAILED position=$position")
                                    }
                                    throw t
                                }
                                if (isCancelled) {
                                    stateLock.withLock {
                                        val queuedItem = mutableItems[index].copy(downloadState = TrackQueueState.WAITING)
                                        updateItem(mutableItems, index, queuedItem, onQueueUpdate, counters)
                                        dao.updatePlaylistTaskState(sessionId, position, "QUEUED", null, null, null, System.currentTimeMillis())
                                    }
                                    AppLogger.i(TAG, "SC_DOWNLOAD_CANCELLED position=$position")
                                    break
                                }
                                if (isPaused && t !is CancellationException) {
                                    stateLock.withLock {
                                        val pausedItem = mutableItems[index].copy(downloadState = TrackQueueState.WAITING, error = null)
                                        updateItem(mutableItems, index, pausedItem, onQueueUpdate, counters)
                                        dao.updatePlaylistTaskState(sessionId, position, "QUEUED", null, null, null, System.currentTimeMillis())
                                        persistProgress(dao, sessionId, counters, "PAUSED")
                                    }
                                    continue
                                }
                                val downloadError = mapDownloadError(t)
                                stateLock.withLock {
                                    updateItem(mutableItems, index, mutableItems[index].copy(downloadState = TrackQueueState.FAILED, error = downloadError.message), onQueueUpdate, counters)
                                    dao.updatePlaylistTaskState(sessionId, position, "FAILED", downloadError.message, null, null, System.currentTimeMillis())
                                    persistProgress(dao, sessionId, counters, "DOWNLOADING")
                                }
                                AppLogger.w(TAG, "SC_DOWNLOAD_FAILED position=$position reason=${downloadError.code} failure=${DownloadDiagnostics.failureSummary(t)}")
                                AppLogger.w(TAG, "SC_PIPELINE_DOWNLOAD_RESULT FAILED reason=${downloadError.code}")
                            } finally {
                                primaryActivePosition.compareAndSet(position, -1)
                                skipController.finish(position)
                            }
                        }
                    }
                }
            }
        } finally {
            withContext(NonCancellable) { progressDispatcher.closeAndJoin() }
        }

        val finalStatus = PlaylistSessionRecovery.statusAfterRun(mutableItems, cancelled = isCancelled)
        if (isCancelled) {
            withContext(NonCancellable) {
                persistProgress(dao, sessionId, counters, finalStatus)
            }
        }

        val skippedCount = counters.skipped
        val alreadyExistingCount = counters.skippedExists
        AppLogger.i(TAG, "SC_DOWNLOAD_QUEUE_CREATED total=${mutableItems.size} skipped=$skippedCount existing=$alreadyExistingCount")
        val completedCount = counters.completed
        val failedCount = counters.failed
        val playlistResult = PlaylistDownloadResult(queue.title, mutableItems.size, completedCount, failedCount, saved)
        
        // Save to Room Library playlist
        val savedPlaylist = SavedPlaylist(
            id = queue.sourceUrl ?: queue.title,
            title = queue.title,
            coverUrl = queue.artworkUrl,
            trackCount = queue.trackCount,
            succeeded = completedCount,
            failed = failedCount,
            previewTracks = queue.items.take(4).map { it.title ?: it.url },
            updatedAtMs = System.currentTimeMillis(),
        )
        LibraryRepository.finishPlaylistDownload(context, savedPlaylist, finalStatus, skippedCount)

        playlistResult
    }

    private suspend fun persistInitialSession(
        context: Context,
        sessionId: String,
        playlistUrl: String,
        title: String,
        author: String?,
        coverUrl: String?,
        items: List<TrackQueueItem>,
    ): List<TrackQueueItem> {
        val dao = SoundoDatabase.get(context).libraryDao()
        val now = System.currentTimeMillis()
        val existingSession = dao.getPlaylistSession(sessionId)
        val existingTasks = if (existingSession != null && existingSession.status in setOf("QUEUED", "DOWNLOADING", "PAUSED", "FAILED")) {
            dao.getTasksForSession(sessionId)
        } else emptyList()
        if (existingTasks.isNotEmpty() && (existingSession?.status == "DOWNLOADING" ||
                existingTasks.map { it.trackUrl } == items.map { it.url })) {
            return existingTasks.map(PlaylistSessionRecovery::toQueueItem)
        }
        val sessionEntity = PlaylistDownloadSessionEntity(
            id = sessionId,
            playlistUrl = playlistUrl,
            title = title,
            author = author,
            coverUrl = coverUrl,
            totalTracks = items.size,
            completedTracks = 0,
            failedTracks = 0,
            skippedTracks = 0,
            // Resolving a preview alone must not create an unfinished download banner.
            status = "PREPARED",
            createdAtMs = now,
            updatedAtMs = now,
        )
        val taskEntities = items.map { item ->
            PlaylistDownloadTaskEntity(
                sessionId = sessionId,
                position = item.position,
                trackUrl = item.url,
                trackId = null,
                title = item.title ?: "Track ${item.position}",
                artist = item.artist,
                artworkUrl = item.thumbnailUrl,
                durationSeconds = item.durationSeconds ?: 0,
                status = "QUEUED",
                error = null,
                fileUri = null,
                bytes = null,
                updatedAtMs = now,
            )
        }
        val reconciled = PlaylistSessionRecovery.reconcileTasks(taskEntities, existingTasks)
        val reconciledSession = sessionEntity.copy(
            completedTracks = reconciled.count { it.status == "COMPLETED" },
            skippedTracks = reconciled.count { it.status == "SKIPPED_EXISTS" },
        )
        dao.replacePlaylistSession(reconciledSession, reconciled)
        AppLogger.i(TAG, "SC_PLAYLIST_PERSISTED sessionId=$sessionId tasks=${taskEntities.size}")
        return reconciled.map(PlaylistSessionRecovery::toQueueItem)
    }

    suspend fun restoreActiveSessions(
        context: Context,
        includeDismissed: Boolean = false,
    ): List<PlaylistQueue> =
        restoreActiveSessionSummaries(context, includeDismissed).map { it.queue }

    suspend fun recoverInterruptedSessions(context: Context) = sessionExecutionGate.runExclusive {
        withContext(Dispatchers.IO) {
            val dao = SoundoDatabase.get(context).libraryDao()
            dao.getActivePlaylistSessions().filter { it.status == "QUEUED" || it.status == "DOWNLOADING" }.forEach { session ->
                dao.resetInterruptedTasks(session.id)
                dao.updatePlaylistSessionStatus(session.id, "PAUSED", System.currentTimeMillis())
            }
        }
    }

    suspend fun restoreActiveSessionSummaries(
        context: Context,
        includeDismissed: Boolean = false,
    ): List<RestoredPlaylistSession> = sessionExecutionGate.runExclusive {
        withContext(Dispatchers.IO) {
            // Recovery mutates durable task/session state; serialize it with active playlist runs.
            val dao = SoundoDatabase.get(context).libraryDao()
            val activeSessions = if (includeDismissed) {
                dao.getActivePlaylistSessions()
            } else {
                dao.getVisibleActivePlaylistSessions()
            }
            activeSessions.map { session ->
                dao.resetInterruptedTasks(session.id)
                val effectiveStatus = if (session.status == "QUEUED" || session.status == "DOWNLOADING") {
                    dao.updatePlaylistSessionStatus(session.id, "PAUSED", System.currentTimeMillis())
                    "PAUSED"
                } else {
                    session.status
                }
                val tasks = dao.getTasksForSession(session.id)
                val restored = PlaylistSessionRecovery.toRestoredSession(session, tasks, effectiveStatus)
                restored.copy(
                    queue = restored.queue.copy(
                        prefetchGeneration = prefetchGenerationSequence.incrementAndGet(),
                    ),
                )
            }
        }
    }

    suspend fun dismissSessionBanner(context: Context, sessionId: String) {
        withContext(Dispatchers.IO) {
            val dao = SoundoDatabase.get(context).libraryDao()
            dao.updatePlaylistSessionDismissedAt(sessionId, System.currentTimeMillis(), System.currentTimeMillis())
            AppLogger.i(TAG, "SC_PLAYLIST_BANNER_DISMISSED sessionId=$sessionId")
        }
    }

    suspend fun loadSession(context: Context, sessionId: String): RestoredPlaylistSession? = withContext(Dispatchers.IO) {
        val dao = SoundoDatabase.get(context).libraryDao()
        val session = dao.getPlaylistSession(sessionId) ?: return@withContext null
        if (session.status !in setOf("QUEUED", "DOWNLOADING", "PAUSED", "FAILED")) return@withContext null
        PlaylistSessionRecovery.toRestoredSession(session, dao.getTasksForSession(sessionId), session.status)
            .let { it.copy(queue = it.queue.copy(prefetchGeneration = prefetchGenerationSequence.incrementAndGet())) }
    }

    suspend fun cancelSession(context: Context, sessionId: String) {
        if (activeSessionId == sessionId) {
            cancelDownload()
        }
        // Wait for the running session to finish its own file cleanup before writing terminal state.
        sessionExecutionGate.runExclusive {
            withContext(NonCancellable + Dispatchers.IO) {
                val dao = SoundoDatabase.get(context).libraryDao()
                val session = dao.getPlaylistSession(sessionId) ?: return@withContext
                if (session.status !in setOf("QUEUED", "DOWNLOADING", "PAUSED", "FAILED", "CANCELLED")) return@withContext
                dao.resetInterruptedTasks(sessionId)
                dao.updatePlaylistSessionStatus(sessionId, "CANCELLED", System.currentTimeMillis())
                AppLogger.i(TAG, "SC_PLAYLIST_SESSION_CANCELLED sessionId=$sessionId")
            }
        }
    }

    internal class QueueProgressCounters(items: List<TrackQueueItem>) {
        var completed: Int = 0
            private set
        var failed: Int = 0
            private set
        var skipped: Int = 0
            private set
        var skippedExists: Int = 0
            private set

        init {
            for (item in items) {
                adjust(item.downloadState, delta = 1)
            }
        }

        fun onStateChanged(oldState: TrackQueueState, newState: TrackQueueState) {
            if (oldState == newState) return
            adjust(oldState, delta = -1)
            adjust(newState, delta = 1)
        }

        private fun adjust(state: TrackQueueState, delta: Int) {
            when (state) {
                TrackQueueState.COMPLETED -> completed += delta
                TrackQueueState.FAILED -> failed += delta
                TrackQueueState.SKIPPED -> skipped += delta
                TrackQueueState.SKIPPED_EXISTS -> {
                    skipped += delta
                    skippedExists += delta
                }
                else -> Unit
            }
        }
    }

    internal suspend fun persistProgress(
        dao: com.gxbriel.soundo.library.LibraryDao,
        sessionId: String,
        counters: QueueProgressCounters,
        status: String,
    ) {
        val completed = counters.completed
        val failed = counters.failed
        val skipped = counters.skipped
        val effectiveStatus = when {
            isCancelled -> "CANCELLED"
            isPaused && status == "DOWNLOADING" -> "PAUSED"
            else -> status
        }
        val key = PersistedProgressKey(sessionId, completed, failed, skipped, effectiveStatus)
        if (lastPersistedProgress == key) return
        dao.updatePlaylistSessionProgress(sessionId, completed, failed, skipped, effectiveStatus, System.currentTimeMillis())
        lastPersistedProgress = key
    }

    private suspend fun markTrackSkipped(
        dao: com.gxbriel.soundo.library.LibraryDao,
        sessionId: String,
        items: MutableList<TrackQueueItem>,
        index: Int,
        onQueueUpdate: (List<TrackQueueItem>) -> Unit,
        counters: QueueProgressCounters? = null,
    ) {
        val item = items[index].copy(downloadState = TrackQueueState.SKIPPED, error = null)
        updateItem(items, index, item, onQueueUpdate, counters)
        dao.updatePlaylistTaskState(sessionId, item.position, "SKIPPED", null, null, null, System.currentTimeMillis())
        if (counters != null) {
            persistProgress(dao, sessionId, counters, "DOWNLOADING")
        }
        AppLogger.i(TAG, "SC_DOWNLOAD_SKIPPED position=${item.position}")
    }

    private data class PlaylistResolution(
        val title: String,
        val entries: List<SoundCloudPlaylistEntry>,
        val artworkUrl: String?,
    )

    private suspend fun resolvePlaylistViaYtDlpFallback(
        context: Context,
        playlistUrl: String,
    ): PlaylistResolution {
        val startMs = System.currentTimeMillis()
        YtDlpRuntimeManager.ensureInitialized(context)
        AppLogger.i(TAG, "SC_YTDLP_FALLBACK_START host=${DownloadDiagnostics.safeHost(playlistUrl)}")
        val route = NetworkRouteManager.activateRouteForDownload(context)
        val isDirect = route.strategyId == "DIRECT" || route.proxyUrl.isNullOrBlank()
        val engine = com.gxbriel.soundo.backend.ByeDpiEngine.getInstance()
        val activeProxy = if (isDirect) {
            null
        } else {
            route.proxyUrl ?: if (engine.isRunning()) engine.proxyEndpoint()?.toSocks5Url() else null
        }
        AppLogger.i(TAG, "SC_PLAYLIST_FALLBACK_ROUTE isDirect=$isDirect proxyConfigured=${!activeProxy.isNullOrBlank()}")

        val request = com.yausername.youtubedl_android.YoutubeDLRequest(playlistUrl).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--skip-download")
            addOption("--force-ipv4")
            addOption("--socket-timeout", "20")
            addOption("--no-geo-bypass")
            addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            addOption("--add-header", "Referer:https://soundcloud.com/")
            addOption("--add-header", "Accept-Language:en-US,en;q=0.9")
            if (!activeProxy.isNullOrBlank()) {
                addOption("--proxy", activeProxy)
            }
        }

        var response: com.yausername.youtubedl_android.YoutubeDLResponse? = null
        try {
            response = YtDlpRuntimeManager.execute(context, request)
            if (response.exitCode != 0 && isDirect) {
                AppLogger.w(TAG, "SC_PLAYLIST_DIRECT_FAILED exit=${response.exitCode}, attempting ByeDPI fallback...")
                val fallbackRoute = NetworkRouteManager.activateRouteForStrategy(context, "BYEDPI_SC_01")
                if (!fallbackRoute.proxyUrl.isNullOrBlank()) {
                    val fallbackReq = com.yausername.youtubedl_android.YoutubeDLRequest(playlistUrl).apply {
                        addOption("--flat-playlist")
                        addOption("--dump-single-json")
                        addOption("--skip-download")
                        addOption("--force-ipv4")
                        addOption("--socket-timeout", "25")
                        addOption("--no-geo-bypass")
                        addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                        addOption("--add-header", "Referer:https://soundcloud.com/")
                        addOption("--add-header", "Accept-Language:en-US,en;q=0.9")
                        addOption("--proxy", fallbackRoute.proxyUrl)
                    }
                    response = YtDlpRuntimeManager.execute(context, fallbackReq)
                }
            }
        } catch (t: Throwable) {
            if (isDirect) {
                AppLogger.w(TAG, "SC_PLAYLIST_DIRECT_ERROR failure=${DownloadDiagnostics.failureSummary(t)} attempting ByeDPI fallback")
                val fallbackRoute = NetworkRouteManager.activateRouteForStrategy(context, "BYEDPI_SC_01")
                if (!fallbackRoute.proxyUrl.isNullOrBlank()) {
                    val fallbackReq = com.yausername.youtubedl_android.YoutubeDLRequest(playlistUrl).apply {
                        addOption("--flat-playlist")
                        addOption("--dump-single-json")
                        addOption("--skip-download")
                        addOption("--force-ipv4")
                        addOption("--socket-timeout", "25")
                        addOption("--no-geo-bypass")
                        addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                        addOption("--add-header", "Referer:https://soundcloud.com/")
                        addOption("--add-header", "Accept-Language:en-US,en;q=0.9")
                        addOption("--proxy", fallbackRoute.proxyUrl)
                    }
                    response = YtDlpRuntimeManager.execute(context, fallbackReq)
                } else throw t
            } else throw t
        }

        AppLogger.i(TAG, "SC_YTDLP_EXIT_CODE=${response?.exitCode}")
        val jsonOutput = response?.out ?: throw SoundCloudException(SoundCloudError.Extraction("yt-dlp returned empty response"))
        val json = org.json.JSONObject(jsonOutput)
        val playlistTitle = json.optString("title").takeIf { it.isNotBlank() } ?: json.optString("playlist").takeIf { it.isNotBlank() } ?: "Плейлист"
        val playlistArtworkUrl = listOf(
            json.optString("thumbnail").takeIf { it.isNotBlank() },
            json.optString("thumbnail_url").takeIf { it.isNotBlank() },
            json.optString("artwork_url").takeIf { it.isNotBlank() },
            json.optString("cover").takeIf { it.isNotBlank() },
            json.optString("cover_url").takeIf { it.isNotBlank() },
        ).firstOrNull()
        val entriesArray = json.optJSONArray("entries") ?: org.json.JSONArray()
        val entries = mutableListOf<SoundCloudPlaylistEntry>()
        for (i in 0 until entriesArray.length()) {
            val item = entriesArray.optJSONObject(i) ?: continue
            val rawUrl = item.optString("url").takeIf { it.isNotBlank() }
                ?: item.optString("webpage_url").takeIf { it.isNotBlank() }
                ?: item.optString("id").takeIf { it.isNotBlank() }?.let { "https://soundcloud.com/track/$it" }
                ?: continue
            val fullUrl = when {
                rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
                rawUrl.contains("soundcloud.com") -> "https://$rawUrl"
                else -> "https://soundcloud.com/$rawUrl"
            }
            entries.add(
                SoundCloudPlaylistEntry(
                    title = item.optString("title").takeIf { it.isNotBlank() } ?: item.optString("fulltitle").takeIf { it.isNotBlank() } ?: "Track ${i + 1}",
                    url = fullUrl,
                    id = item.optString("id").takeIf { it.isNotBlank() },
                    artist = item.optString("uploader").takeIf { it.isNotBlank() } ?: item.optString("artist").takeIf { it.isNotBlank() } ?: item.optString("uploader_id").takeIf { it.isNotBlank() },
                    artworkUrl = item.optString("thumbnail").takeIf { it.isNotBlank() },
                    durationSeconds = item.optInt("duration", 0),
                )
            )
        }
        val resolvedArtwork = playlistArtworkUrl ?: entries.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
        AppLogger.i(TAG, "SC_PLAYLIST_DIAG route=${DownloadDiagnostics.safeLabel(route.strategyId)} proxyConfigured=${!route.proxyUrl.isNullOrBlank()} status=SUCCESS entries=${entries.size} artworkHost=${DownloadDiagnostics.safeHost(resolvedArtwork)} duration_ms=${System.currentTimeMillis() - startMs} error=")
        return PlaylistResolution(playlistTitle, entries, resolvedArtwork)
    }

    private fun prefetchWindow(
        context: Context,
        items: List<TrackQueueItem>,
        startIndex: Int,
        count: Int,
        route: ActiveRoute?,
        generation: Long,
        onPrefetchMetadata: (Long, String, SoundCloudMetadata) -> Unit,
    ) {
        if (generation != currentPrefetchGeneration || sessionRoutesExhausted) return
        items.drop(startIndex).take(count).forEach { item ->
            val key = PrefetchKey(generation, item.url)
            if (item.url.isBlank() || metadataPrefetch.cached(key) != null) return@forEach
            synchronized(prefetchGenerationLock) {
                if (!canStartPlaylistPrefetch(generation, currentPrefetchGeneration, isPaused, isCancelled)) return
                metadataPrefetch.startOrJoin(
                scope = scope,
                key = key,
                work = {
                    prefetchSemaphore.withPermit {
                        if (generation != currentPrefetchGeneration) throw CancellationException("playlist session changed")
                        val activeRoute = ensurePlaylistByedpiReady(context, prefetchSessionRoute ?: route ?: NetworkRouteManager.activateRouteForDownload(context))
                    AppLogger.i(TAG, "SC_PLAYLIST_METADATA_PREFETCH_START track=${item.position} strategy=${DownloadDiagnostics.safeLabel(activeRoute.strategyId)} host=${DownloadDiagnostics.safeHost(item.url)}")
                        fetchPrefetchMetadata(context, item, activeRoute)
                    }
                },
                onSuccess = { result ->
                    if (!isPaused && !isCancelled && updatePrefetchSessionRoute(generation, result.route)) {
                        withContext(Dispatchers.Main) {
                            if (generation == currentPrefetchGeneration && !isPaused && !isCancelled) {
                                onPrefetchMetadata(generation, item.url, result.metadata)
                            }
                        }
                    }
                },
                onFailure = { failure ->
                    if (generation == currentPrefetchGeneration) {
                        AppLogger.w(TAG, "SC_PLAYLIST_METADATA_PREFETCH_FAILED track=${item.position} failure=${DownloadDiagnostics.failureSummary(failure)}")
                    }
                },
                )
            }
        }
    }

    private data class PrefetchKey(val generation: Long, val url: String)
    private data class MetadataRoute(val metadata: SoundCloudMetadata, val route: ActiveRoute)
    private data class PrefetchMetadataRoute(val metadata: SoundCloudMetadata, val route: ActiveRoute)

    private suspend fun fetchPrefetchMetadata(
        context: Context,
        item: TrackQueueItem,
        route: ActiveRoute,
    ): PrefetchMetadataRoute {
        val metadata = withTimeoutOrNull(PREFETCH_TIMEOUT_MS) {
            SoundCloudProvider.fetchMetadata(context, item.url, route.proxyUrl, routeName = route.strategyId, strategyId = route.strategyId)
        } ?: throw SoundCloudException(SoundCloudError.Extraction("metadata prefetch timeout"))
        return PrefetchMetadataRoute(metadata, route)
    }

    private suspend fun metadataFor(
        context: Context,
        item: TrackQueueItem,
        strategyId: String,
        proxyUrl: String?,
        generation: Long,
    ): MetadataRoute {
        val currentRoute = ActiveRoute(strategyId, proxyUrl)
        AppLogger.i(TAG, "SC_TRACK_METADATA_REQUEST host=${DownloadDiagnostics.safeHost(item.url)}")
        val key = PrefetchKey(generation, item.url)
        metadataPrefetch.cached(key)?.let { return MetadataRoute(it.metadata, it.route) }
        val prefetchWait = metadataPrefetch.awaitOrCancel(key, CURRENT_PREFETCH_WAIT_MS, PREFETCH_CANCEL_TIMEOUT_MS)
        if (prefetchWait == PrefetchAwaitResult.STILL_RUNNING) {
            throw SoundCloudException(SoundCloudError.Extraction("metadata prefetch cancellation timeout"))
        }
        // The worker can finish between the first cache lookup and the job lookup.
        metadataPrefetch.cached(key)?.let { return MetadataRoute(it.metadata, it.route) }

        val metadata = try {
            withTimeoutOrNull(METADATA_TIMEOUT_MS) {
                SoundCloudProvider.fetchMetadata(context, item.url, proxyUrl, routeName = strategyId, strategyId = strategyId)
            } ?: throw SoundCloudException(SoundCloudError.Extraction("metadata timeout"))
        } catch (t: Throwable) {
            AppLogger.w(TAG, "SC_TRACK_METADATA_FAILED host=${DownloadDiagnostics.safeHost(item.url)} failure=${DownloadDiagnostics.failureSummary(t)}")
            throw t
        }
        AppLogger.i(TAG, "SC_TRACK_METADATA_SUCCESS host=${DownloadDiagnostics.safeHost(item.url)} artwork_present=${!metadata.thumbnailUrl.isNullOrBlank()} duration=${metadata.durationSeconds}")
        synchronized(prefetchGenerationLock) {
            if (generation == currentPrefetchGeneration && !isPaused && !isCancelled) {
                metadataPrefetch.cache(key, PrefetchMetadataRoute(metadata, currentRoute))
            }
        }
        return MetadataRoute(metadata, currentRoute)
    }

    private suspend fun sessionRouteOrFallback(context: Context, route: ActiveRoute): ActiveRoute = route

    private suspend fun ensurePlaylistByedpiReady(context: Context, route: ActiveRoute): ActiveRoute {
        if (route.strategyId == "DIRECT" || route.proxyUrl.isNullOrBlank()) {
            return route
        }
        val engine = com.gxbriel.soundo.backend.ByeDpiEngine.getInstance()
        if (!engine.isRunning()) {
            AppLogger.i(TAG, "SC_PLAYLIST_BYEDPI_START")
            NetworkRouteManager.activateRouteForDownload(context)
        }
        val proxy = route.proxyUrl ?: engine.proxyEndpoint()?.toSocks5Url() ?: "socks5h://127.0.0.1:10800"
        AppLogger.i(TAG, "SC_PLAYLIST_BYEDPI_READY proxyConfigured=${proxy.isNotBlank()} proxyHost=${DownloadDiagnostics.safeHost(proxy)}")
        return ActiveRoute(route.strategyId.ifBlank { "BYEDPI_SC_01" }, proxy)
    }

    private suspend fun <T> executeWithRetry(
        label: String,
        attempts: Int = 3,
        block: suspend () -> T,
    ): T {
        return DownloadRetryExecutor.execute(
            attempts = attempts,
            beforeAttempt = {
                awaitUnpausedOrCancelled()
                if (isCancelled) throw CancellationException("Playlist download cancelled")
            },
            onRetry = { attempt, delayMs, failure ->
                AppLogger.w(
                    TAG,
                    "SC_DOWNLOAD_RETRY attempt=$attempt delayMs=$delayMs host=${DownloadDiagnostics.safeHost(label)} " +
                        "failure=${DownloadDiagnostics.failureSummary(failure)}",
                )
            },
            operation = block,
        )
    }

    internal suspend fun updateItem(
        items: MutableList<TrackQueueItem>,
        index: Int,
        item: TrackQueueItem,
        onQueueUpdate: (List<TrackQueueItem>) -> Unit,
        counters: QueueProgressCounters? = null,
        emitDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Main,
    ) {
        val previous = items[index]
        if (previous == item) return
        items[index] = item
        counters?.onStateChanged(previous.downloadState, item.downloadState)
        emitQueue(onQueueUpdate, items.toList(), emitDispatcher)
    }

    private suspend fun emitQueue(
        onQueueUpdate: (List<TrackQueueItem>) -> Unit,
        items: List<TrackQueueItem>,
        emitDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Main,
    ) {
        withContext(emitDispatcher) { onQueueUpdate(items) }
    }

    private fun String?.isPlaceholderTitle(position: Int): Boolean {
        val value = this?.trim().orEmpty()
        return value.equals("Track $position", ignoreCase = true) || value.equals("Track", ignoreCase = true)
    }

    private fun mapDownloadError(t: Throwable): DownloadError {
        val raw = t.message?.takeIf { it.isNotBlank() } ?: "Unknown error"
        val lower = raw.lowercase()
        val code = when {
            lower.contains("format") -> "NO_FORMAT"
            lower.contains("geo") || lower.contains("region") -> "GEO_BLOCKED"
            lower.contains("private") || lower.contains("403") || lower.contains("forbidden") -> "PRIVATE_TRACK"
            lower.contains("429") || lower.contains("rate limit") || lower.contains("too many requests") -> "RATE_LIMIT"
            lower.contains("timeout") || lower.contains("timed out") || lower.contains("network") || lower.contains("unreachable") -> "NETWORK_ERROR"
            else -> "UNKNOWN"
        }
        val message = when (code) {
            "NO_FORMAT" -> "Нет доступного формата"
            "GEO_BLOCKED" -> "Трек недоступен в этом регионе"
            "PRIVATE_TRACK" -> "Приватный трек"
            "RATE_LIMIT" -> "Слишком много запросов"
            "NETWORK_ERROR" -> "Сетевая ошибка"
            else -> raw
        }
        return DownloadError(code, message)
    }
}

