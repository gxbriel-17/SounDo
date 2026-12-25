package com.gxbriel.soundo.backend

import com.gxbriel.soundo.R

import android.content.Context
import com.gxbriel.soundo.ads.AdManager
import com.gxbriel.soundo.SettingsRepository
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.NetworkRetryPolicy
import com.gxbriel.soundo.network.RouteCacheManager
import com.gxbriel.soundo.network.SoundCloudProbe
import com.gxbriel.soundo.network.StrategyHistoryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import androidx.compose.runtime.Immutable

@Immutable
data class DownloadUiState(
    val input: String = "",
    val metadata: SoundCloudMetadata? = null,
    val playlistQueue: PlaylistQueue? = null,
    val selectedFormatIndex: Int = 0,
    val progress: DownloadProgress = DownloadProgress(),
    val isResolving: Boolean = false,
    val isDownloading: Boolean = false,
    val isPaused: Boolean = false,
    val downloadedResult: DownloadResult? = null,
    val error: String? = null,
    val tasks: List<DownloadTask> = emptyList(),
)

object DownloadRepository {
    private const val TAG = "SC_DOWNLOAD"
    private const val FALLBACK_BUDGET_MS = 15_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(DownloadUiState())
    val state: StateFlow<DownloadUiState> = _state.asStateFlow()
    private val _searchState = MutableStateFlow(TrackSearchState())
    val searchState: StateFlow<TrackSearchState> = _searchState.asStateFlow()
    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private val quickQueue = ArrayDeque<TrackSearchResult>()
    private val quickQueueMutex = Mutex()
    private var quickWorkerJob: Job? = null

    fun enqueueQuickDownload(context: Context, result: TrackSearchResult) {
        scope.launch {
            enqueueQuickDownloadAllowed(context, result)
        }
    }

    private suspend fun enqueueQuickDownloadAllowed(context: Context, result: TrackSearchResult) {
        quickQueueMutex.withLock {
            val current = _searchState.value.downloadStates[result.canonicalUrl]
            if (current == QuickDownloadStatus.QUEUED ||
                current == QuickDownloadStatus.DOWNLOADING ||
                current == QuickDownloadStatus.DONE
            ) return

            quickQueue.addLast(result)
            _searchState.update {
                it.copy(
                    quickQueue = it.quickQueue + result,
                    downloadStates = it.downloadStates + (result.canonicalUrl to QuickDownloadStatus.QUEUED),
                )
            }
            if (quickWorkerJob?.isActive != true) startQuickWorkerLocked(context)
        }
    }

    /** Must be called while holding [quickQueueMutex]. */
    private fun startQuickWorkerLocked(context: Context) {
        val worker = scope.launch(start = CoroutineStart.LAZY) { processQuickQueue(context) }
        quickWorkerJob = worker
        worker.start()
    }

    private suspend fun processQuickQueue(context: Context) {
        val worker = currentCoroutineContext()[Job] ?: return
        try {
            while (true) {
                val result = quickQueueMutex.withLock {
                    if (quickQueue.isEmpty()) return@withLock null
                    quickQueue.removeFirst().also { next ->
                        _searchState.update {
                            it.copy(
                                quickQueue = it.quickQueue.filterNot { item -> item.canonicalUrl == next.canonicalUrl },
                                downloadStates = it.downloadStates + (next.canonicalUrl to QuickDownloadStatus.DOWNLOADING),
                            )
                        }
                    }
                }
                if (result == null) return
                try {
                    val isRutube = RutubeProvider.isRutubeUrl(result.canonicalUrl)
                    val isHitmo = result.source == SearchSource.HITMO ||
                        com.gxbriel.soundo.backend.hitmo.HitmoProvider.isHitmoUrl(result.canonicalUrl)
                    val isMuzofond = result.source == SearchSource.MUZOFOND ||
                        com.gxbriel.soundo.backend.muzofond.MuzofondProvider.isMuzofondUrl(result.canonicalUrl)
                    val isLmusic = result.source == SearchSource.LMUSIC ||
                        com.gxbriel.soundo.backend.lmusic.LmusicProvider.isLmusicUrl(result.canonicalUrl)
                    val isZvyki = result.source == SearchSource.ZVYKI ||
                        com.gxbriel.soundo.backend.zvyki.ZvykiProvider.isZvykiUrl(result.canonicalUrl)
                    val resolvedMetadata: SoundCloudMetadata = if (isRutube) {
                        RutubeProvider.fetchMetadata(context, result.canonicalUrl)
                    } else if (isHitmo) {
                        com.gxbriel.soundo.backend.hitmo.HitmoProvider.fetchMetadata(context, result.canonicalUrl)
                    } else if (isMuzofond) {
                        com.gxbriel.soundo.backend.muzofond.MuzofondProvider.fetchMetadata(context, result.canonicalUrl)
                    } else if (isLmusic) {
                        com.gxbriel.soundo.backend.lmusic.LmusicProvider.fetchMetadata(context, result.canonicalUrl)
                    } else if (isZvyki) {
                        com.gxbriel.soundo.backend.zvyki.ZvykiProvider.fetchMetadata(context, result.canonicalUrl)
                    } else {
                        val normalizedUrl = SoundCloudUrlNormalizer.normalize(result.canonicalUrl)
                        val orderedPool = NetworkRouteManager.buildOrderedPool(
                            context,
                            capability = com.gxbriel.soundo.network.SoundCloudCapability.METADATA,
                            skipTested = true
                        )
                        fetchMetadataWithFallback(
                            context = context,
                            url = normalizedUrl,
                            preferredRoute = null,
                            pool = orderedPool,
                            alreadyTried = mutableSetOf(),
                        ).first
                    }

                    // Search knows the catalog duration, while a provider URL may resolve to a preview.
                    // Keep the search duration as a lower bound so a preview cannot validate as complete audio.
                    val metadata = resolvedMetadata.copy(
                        durationSeconds = DownloadIntegrity.expectedDurationSeconds(
                            resolvedMetadata.durationSeconds,
                            result.durationMs,
                        ),
                    )

                    // Duplicate check
                    val duplicate = findVerifiedDuplicate(context, metadata)

                    if (duplicate != null) {
                        AppLogger.i(TAG, "QUICK_DOWNLOAD_DUPLICATE_SKIPPED existing=true")
                        _searchState.update {
                            it.copy(downloadStates = it.downloadStates + (result.canonicalUrl to QuickDownloadStatus.DONE))
                        }
                        continue
                    }

                    DownloadService.beginWork(context, metadata.title)
                    try {
                        val downloadResult = SoundCloudDownloadEngine.executeDownload(
                            context = context,
                            metadata = metadata,
                            options = DownloadRequestOptions(
                                audioFormatId = null,
                                audioOutputFormat = if (isRutube) AudioOutputFormat.M4A else AudioOutputFormat.ORIGINAL,
                            ),
                            onProgress = { progress ->
                                DownloadService.updateWork(context, metadata.title, progress.statusText.ifBlank { "Загрузка" }, progress.percent)
                            },
                        )

                        LibraryRepository.rememberSavedAudioAsync(
                            context = context,
                            result = downloadResult,
                            thumbnailUrl = metadata.thumbnailUrl,
                            sourceUrl = metadata.webpageUrl ?: metadata.normalizedUrl,
                        )
                        AdManager.interstitial.noteSuccessfulSingleDownload(context)
                        _searchState.update {
                            it.copy(downloadStates = it.downloadStates + (result.canonicalUrl to QuickDownloadStatus.DONE))
                        }
                    } finally {
                        DownloadService.endWork(context)
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException) {
                        _searchState.update {
                            it.copy(downloadStates = it.downloadStates + (result.canonicalUrl to QuickDownloadStatus.ERROR))
                        }
                        throw t
                    }
                    AppLogger.e(TAG, "QUICK_DOWNLOAD_FAILED host=${DownloadDiagnostics.safeHost(result.canonicalUrl)} failure=${DownloadDiagnostics.failureSummary(t)}")
                    _searchState.update { it.copy(downloadStates = it.downloadStates + (result.canonicalUrl to QuickDownloadStatus.ERROR)) }
                }
            }
        } finally {
            withContext(NonCancellable) {
                quickQueueMutex.withLock {
                    if (quickWorkerJob === worker) {
                        quickWorkerJob = null
                        if (quickQueue.isNotEmpty()) startQuickWorkerLocked(context)
                    }
                }
            }
        }
    }

    fun updateInput(value: String) {
        _state.update { it.copy(input = value) }
    }

    fun search(context: Context) {
        val query = state.value.input.trim()
        if (query.isBlank()) return
        val generation = ++searchGeneration
        searchJob?.cancel()
        searchJob = scope.launch {
            _searchState.value = TrackSearchState(query = query, status = SearchStatus.SEARCHING, soundCloudLoading = true)
            supervisorScope {
                val hitmo = async { runCatching { HitmoSearchProvider.search(query, limit = 5) }.onFailure { if (it is CancellationException) throw it } }
                val muzofond = async { runCatching { com.gxbriel.soundo.backend.muzofond.MuzofondSearchProvider.search(query, limit = 5) }.onFailure { if (it is CancellationException) throw it } }
                val lmusic = async { runCatching { com.gxbriel.soundo.backend.lmusic.LmusicSearchProvider.search(query, limit = 5) }.onFailure { if (it is CancellationException) throw it } }
                val zvyki = async { runCatching { com.gxbriel.soundo.backend.zvyki.ZvykiSearchProvider.search(query, limit = 5) }.onFailure { if (it is CancellationException) throw it } }
                val soundcloud = async { runCatching { SoundCloudSearchProvider.search(context, query, limit = 5) }.onFailure { if (it is CancellationException) throw it } }
                val rutube = async { runCatching { RutubeSearchProvider.search(query, limit = 5) }.onFailure { if (it is CancellationException) throw it } }
                val hm = hitmo.await()
                val mf = muzofond.await()
                val lm = lmusic.await()
                val zv = zvyki.await()
                val rt = rutube.await()
                if (generation != searchGeneration) return@supervisorScope
                val hmResults = hm.getOrDefault(emptyList()).take(5)
                val mfResults = mf.getOrDefault(emptyList()).take(5)
                val lmResults = lm.getOrDefault(emptyList()).take(5)
                val zvResults = zv.getOrDefault(emptyList()).take(5)
                val rtResults = rt.getOrDefault(emptyList()).take(5)
                val earlyCombined = com.gxbriel.soundo.search.GlobalSearchMerger.mergeAndRank(
                    query = query,
                    providerResults = listOf(mfResults, lmResults, zvResults, hmResults, rtResults),
                ).take(12)
                _searchState.value = TrackSearchState(
                    query = query,
                    status = if (earlyCombined.isNotEmpty()) SearchStatus.PARTIAL_RESULTS else SearchStatus.SEARCHING,
                    results = earlyCombined,
                    soundCloudLoading = true,
                    error = hm.exceptionOrNull()?.message ?: mf.exceptionOrNull()?.message ?: lm.exceptionOrNull()?.message ?: zv.exceptionOrNull()?.message ?: rt.exceptionOrNull()?.message,
                )
                val sc = soundcloud.await()
                if (generation != searchGeneration) return@supervisorScope
                val scResults = sc.getOrDefault(emptyList()).take(5)
                val merged = com.gxbriel.soundo.search.GlobalSearchMerger.mergeAndRank(
                    query = query,
                    providerResults = listOf(mfResults, lmResults, zvResults, hmResults, scResults, rtResults),
                ).take(15)
                val status = when {
                    merged.isNotEmpty() -> SearchStatus.RESULTS
                    rt.isFailure && sc.isFailure && hm.isFailure && mf.isFailure && lm.isFailure && zv.isFailure -> SearchStatus.ERROR
                    else -> SearchStatus.EMPTY
                }
                _searchState.value = TrackSearchState(query, status, merged, false, if (status == SearchStatus.ERROR) "Не удалось выполнить поиск" else null)
            }
        }
    }


    fun updateSelectedFormat(index: Int) {
        _state.update { it.copy(selectedFormatIndex = index.coerceAtLeast(0)) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearResult() {
        _state.update { it.copy(downloadedResult = null) }
    }

    fun resolveInput(context: Context) {
        val input = state.value.input.trim()
        if (input.isBlank() || state.value.isResolving || state.value.isDownloading) return

        scope.launch {
            _state.update {
                it.copy(
                    isResolving = true,
                    error = null,
                    metadata = null,
                    playlistQueue = null,
                    tasks = emptyList(),
                    downloadedResult = null,
                    progress = DownloadProgress(),
                )
            }
            try {
                val source = SourceDetector.detect(input)
                when (source) {
                    SupportedSource.UNSUPPORTED -> {
                        if (input.contains("://")) setError("Этот источник пока не поддерживается") else search(context)
                        return@launch
                    }
                    SupportedSource.RUTUBE -> {
                        val metadata = RutubeProvider.fetchMetadata(context, input)
                        AppLogger.i(TAG, "RUTUBE_TRACK_RESOLVED metadataReady=true")
                        _state.update {
                            it.copy(
                                metadata = metadata,
                                progress = DownloadProgress(),
                                tasks = listOf(
                                    DownloadTask(
                                        id = metadata.id,
                                        playlistId = null,
                                        routeStrategyId = "DIRECT",
                                        routeProxyUrl = null,
                                        title = metadata.title,
                                        artist = metadata.artist,
                                        artworkUrl = metadata.thumbnailUrl,
                                        status = DownloadStatus.QUEUED,
                                        progress = 0f,
                                        downloadedBytes = null,
                                        totalBytes = null,
                                        error = null,
                                        errorMessage = null,
                                    )
                                ),
                            )
                        }
                    }
                    SupportedSource.HITMO -> {
                        val metadata = com.gxbriel.soundo.backend.hitmo.HitmoProvider.fetchMetadata(context, input)
                        AppLogger.i(TAG, "HITMO_TRACK_RESOLVED metadataReady=true")
                        _state.update {
                            it.copy(
                                metadata = metadata,
                                progress = DownloadProgress(),
                                tasks = listOf(
                                    DownloadTask(
                                        id = metadata.id,
                                        playlistId = null,
                                        routeStrategyId = "DIRECT",
                                        routeProxyUrl = null,
                                        title = metadata.title,
                                        artist = metadata.artist,
                                        artworkUrl = metadata.thumbnailUrl,
                                        status = DownloadStatus.QUEUED,
                                        progress = 0f,
                                        downloadedBytes = null,
                                        totalBytes = null,
                                        error = null,
                                        errorMessage = null,
                                    )
                                ),
                            )
                        }
                    }
                    SupportedSource.MUZOFOND -> {
                        val metadata = com.gxbriel.soundo.backend.muzofond.MuzofondProvider.fetchMetadata(context, input)
                        AppLogger.i(TAG, "MUZOFOND_TRACK_RESOLVED metadataReady=true")
                        _state.update {
                            it.copy(
                                metadata = metadata,
                                progress = DownloadProgress(),
                                tasks = listOf(
                                    DownloadTask(
                                        id = metadata.id,
                                        playlistId = null,
                                        routeStrategyId = "DIRECT",
                                        routeProxyUrl = null,
                                        title = metadata.title,
                                        artist = metadata.artist,
                                        artworkUrl = metadata.thumbnailUrl,
                                        status = DownloadStatus.QUEUED,
                                        progress = 0f,
                                        downloadedBytes = null,
                                        totalBytes = null,
                                        error = null,
                                        errorMessage = null,
                                    )
                                ),
                            )
                        }
                    }
                    SupportedSource.LMUSIC -> {
                        val metadata = com.gxbriel.soundo.backend.lmusic.LmusicProvider.fetchMetadata(context, input)
                        AppLogger.i(TAG, "LMUSIC_TRACK_RESOLVED metadataReady=true")
                        _state.update {
                            it.copy(
                                metadata = metadata,
                                progress = DownloadProgress(),
                                tasks = listOf(
                                    DownloadTask(
                                        id = metadata.id,
                                        playlistId = null,
                                        routeStrategyId = "DIRECT",
                                        routeProxyUrl = null,
                                        title = metadata.title,
                                        artist = metadata.artist,
                                        artworkUrl = metadata.thumbnailUrl,
                                        status = DownloadStatus.QUEUED,
                                        progress = 0f,
                                        downloadedBytes = null,
                                        totalBytes = null,
                                        error = null,
                                        errorMessage = null,
                                    )
                                ),
                            )
                        }
                    }
                    SupportedSource.ZVYKI -> {
                        val metadata = com.gxbriel.soundo.backend.zvyki.ZvykiProvider.fetchMetadata(context, input)
                        AppLogger.i(TAG, "ZVYKI_TRACK_RESOLVED metadataReady=true")
                        _state.update {
                            it.copy(
                                metadata = metadata,
                                progress = DownloadProgress(),
                                tasks = listOf(
                                    DownloadTask(
                                        id = metadata.id,
                                        playlistId = null,
                                        routeStrategyId = "DIRECT",
                                        routeProxyUrl = null,
                                        title = metadata.title,
                                        artist = metadata.artist,
                                        artworkUrl = metadata.thumbnailUrl,
                                        status = DownloadStatus.QUEUED,
                                        progress = 0f,
                                        downloadedBytes = null,
                                        totalBytes = null,
                                        error = null,
                                        errorMessage = null,
                                    )
                                ),
                            )
                        }
                    }
                    SupportedSource.SOUNDCLOUD -> {
                        // -------------------------------------------------------
                        // Ordered pool — preferred strategy first, then the rest.
                        // Filtered to skip fingerprints already tested in this cycle.
                        // Bounded by FALLBACK_BUDGET_MS so user is never frozen.
                        // -------------------------------------------------------
                        val normalizedInput = SoundCloudUrlNormalizer.normalize(input)
                        val isShort = input.contains("on.soundcloud.com", ignoreCase = true)
                        val requestedCapability = if (isShort) com.gxbriel.soundo.network.SoundCloudCapability.SHORT_LINK else com.gxbriel.soundo.network.SoundCloudCapability.METADATA
                        val orderedPool = NetworkRouteManager.buildOrderedPool(context, capability = requestedCapability, skipTested = true)
                        val triedIds = mutableSetOf<String>()

                        if (SoundCloudProvider.isSoundCloudPlaylistUrl(normalizedInput)) {
                            val queue = PlaylistDownloadOrchestrator.resolveQueue(context, normalizedInput)
                            val tasks = buildPlaylistTasks(context, queue)
                            AppLogger.i(TAG, "SC_DOWNLOAD_PIPELINE_START playlist=\"${queue.title}\" total=${queue.items.size}")
                            _state.update {
                                it.copy(
                                    playlistQueue = queue,
                                    tasks = tasks,
                                    )
                            }
                            AppLogger.i(TAG, "SC_DOWNLOAD_QUEUE_CREATED total=${queue.items.size} skipped=${tasks.count { it.status == DownloadStatus.SKIPPED || it.status == DownloadStatus.SKIPPED_EXISTS }} download=${tasks.count { it.status != DownloadStatus.SKIPPED && it.status != DownloadStatus.SKIPPED_EXISTS }}")
                        } else {
                            // ---- Exact-operation metadata fetch with route fallback ----
                            val metadata = fetchMetadataWithFallback(
                                context = context,
                                url = normalizedInput,
                                preferredRoute = null,
                                pool = orderedPool,
                                alreadyTried = triedIds,
                            )
                            AppLogger.i(TAG, "SC_TRACK_RESOLVED metadataReady=true")
                            val (trackMetadata, trackRoute) = metadata
                            _state.update {
                                it.copy(
                                    metadata = trackMetadata,
                                    progress = DownloadProgress(),
                                    tasks = listOf(
                                        DownloadTask(
                                            id = trackMetadata.id,
                                            playlistId = null,
                                            routeStrategyId = trackRoute.strategyId,
                                            routeProxyUrl = trackRoute.proxyUrl,
                                            title = trackMetadata.title,
                                            artist = trackMetadata.artist,
                                            artworkUrl = trackMetadata.thumbnailUrl,
                                            status = DownloadStatus.QUEUED,
                                            progress = 0f,
                                            downloadedBytes = null,
                                            totalBytes = null,
                                            error = null,
                                            errorMessage = null,
                                        )
                                    ),
                                )
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                val error = mapError(t)
                setError(error.message)
                AppLogger.e(TAG, "TRACK_RESOLVE_FAILED reason=${error.code} failure=${DownloadDiagnostics.failureSummary(t)}")
            } finally {
                setResolving(false)
            }
        }
    }


    fun startPlaylistDownload(context: Context) {
        val queue = state.value.playlistQueue ?: return
        if (state.value.isDownloading) return
        scope.launch {
            setDownloading(true)
            setError(null)
            _state.update { it.copy(progress = DownloadProgress(), isPaused = false) }
            try {
            AppLogger.i(TAG, "SC_DOWNLOAD_QUEUE_START tasks_count=${state.value.tasks.size}")
            AppLogger.i(
                TAG,
                "SC_QUEUE_ROUTE_DEBUG playlist_route=${queue.route?.strategyId ?: "NULL"} task_route=${state.value.tasks.firstOrNull()?.routeStrategyId ?: "NULL"} download_route=${state.value.tasks.firstOrNull { it.status != DownloadStatus.SKIPPED && it.status != DownloadStatus.SKIPPED_EXISTS }?.routeStrategyId ?: "NULL"}"
            )
            AppLogger.i(TAG, "SC_DOWNLOAD_QUEUE_CREATED total=${queue.items.size} skipped=${state.value.tasks.count { it.status == DownloadStatus.SKIPPED || it.status == DownloadStatus.SKIPPED_EXISTS }} download=${state.value.tasks.count { it.status != DownloadStatus.SKIPPED && it.status != DownloadStatus.SKIPPED_EXISTS }}")
                PlaylistDownloadOrchestrator.downloadPlaylist(
                    context = context,
                    queue = queue,
                    onQueueUpdate = { items ->
                        syncPlaylistItems(queue, items)
                    },
                    onProgress = { progress ->
                        _state.update { current ->
                            val activeTrackId = progress.trackId
                            current.copy(
                                progress = progress,
                                tasks = current.tasks.map { task ->
                                    if (activeTrackId == null || task.id == activeTrackId || task.status == DownloadStatus.DOWNLOADING) {
                                        task.copy(
                                            progress = progress.percent?.coerceIn(0, 100)?.div(100f) ?: task.progress,
                                            downloadedBytes = progress.downloadedBytes ?: task.downloadedBytes,
                                            totalBytes = progress.totalBytes ?: task.totalBytes,
                                        )
                                    } else task
                                },
                            )
                        }
                    },
                )
            } catch (t: Throwable) {
                val error = mapError(t)
                setError(error.message)
                AppLogger.e(TAG, "SC_DOWNLOAD_FAILED reason=${error.code} failure=${DownloadDiagnostics.failureSummary(t)}")
            } finally {
                setDownloading(false)
            }
        }
    }

    fun startTrackDownload(context: Context) {
        val current = state.value
        val metadata = current.metadata ?: return
        if (current.isDownloading) return
        scope.launch {
            DownloadService.beginWork(context, metadata.title)
            setDownloading(true)
            setError(null)
            AppLogger.i(TAG, "SC_DOWNLOAD_PIPELINE_START host=${DownloadDiagnostics.safeHost(metadata.normalizedUrl)}")
            _state.update {
                it.copy(
                    isPaused = false,
                    tasks = listOf(
                        DownloadTask(
                            id = metadata.id,
                            playlistId = null,
                            routeStrategyId = null,
                            routeProxyUrl = null,
                            title = metadata.title,
                            artist = metadata.artist,
                            artworkUrl = metadata.thumbnailUrl,
                            status = DownloadStatus.DOWNLOADING,
                            progress = 0f,
                            downloadedBytes = null,
                            totalBytes = null,
                            error = null,
                            errorMessage = null,
                        )
                    ),
                    progress = DownloadProgress(),
                    downloadedResult = null,
                )
            }

            try {
                val duplicate = findVerifiedDuplicate(context, metadata)
                AppLogger.i(TAG, "SC_DUPLICATE_CHECK id=${metadata.id} exists=${duplicate != null}")
                if (duplicate != null) {
                    _state.update {
                        it.copy(
                            downloadedResult = duplicate,
                            tasks = it.tasks.map { task ->
                                if (task.id == metadata.id) {
                                    task.copy(
                                        status = DownloadStatus.SKIPPED_EXISTS,
                                        progress = 1f,
                                        downloadedBytes = duplicate.bytes,
                                        totalBytes = duplicate.bytes,
                                        error = DownloadError("SKIPPED_EXISTS", "Already exists"),
                                        errorMessage = duplicate.displayName,
                                    )
                                } else task
                            },
                        )
                    }
                    AppLogger.i(TAG, "SC_DOWNLOAD_SKIPPED_EXISTS existing=true")
                    AppLogger.i(TAG, "SC_DUPLICATE_SKIPPED existing=true")
                    return@launch
                }
                AppLogger.i(TAG, "SC_DUPLICATE_MISS existing=false")

                val isRutube = metadata.id.startsWith("rutube_") || RutubeProvider.isRutubeUrl(metadata.originalUrl)
                val format = if (current.selectedFormatIndex > 0) metadata.formats.getOrNull(current.selectedFormatIndex) else null
                AppLogger.i(TAG, "TRACK_DOWNLOAD_START isRutube=$isRutube formatSelected=${format != null}")
                val progressCallback: (DownloadProgress) -> Unit = { progress ->
                    DownloadService.updateWork(context, metadata.title, progress.statusText.ifBlank { "Загрузка" }, progress.percent)
                    val nextProgress = if (progress.trackId == null) progress.copy(trackId = metadata.id) else progress
                    _state.update { currentState ->
                        currentState.copy(
                            progress = nextProgress,
                            tasks = currentState.tasks.map { task ->
                                if (task.id == metadata.id || nextProgress.trackId == task.id) {
                                    task.copy(
                                        status = when (nextProgress.phase) {
                                            DownloadPhase.PAUSED -> DownloadStatus.DOWNLOADING
                                            DownloadPhase.PREPARING -> DownloadStatus.PREPARING
                                            DownloadPhase.DOWNLOADING -> DownloadStatus.DOWNLOADING
                                            DownloadPhase.PROCESSING, DownloadPhase.SAVING -> DownloadStatus.DOWNLOADING
                                            DownloadPhase.COMPLETED -> DownloadStatus.COMPLETED
                                        },
                                        progress = nextProgress.percent?.coerceIn(0, 100)?.div(100f) ?: task.progress,
                                        downloadedBytes = nextProgress.downloadedBytes ?: task.downloadedBytes,
                                        totalBytes = nextProgress.totalBytes ?: task.totalBytes,
                                        error = null,
                                    )
                                } else task
                            },
                        )
                    }
                }
                val result = SoundCloudDownloadEngine.executeDownload(
                    context = context,
                    metadata = metadata,
                    options = DownloadRequestOptions(
                        audioFormatId = format?.formatExpression,
                        audioOutputFormat = if (isRutube) AudioOutputFormat.M4A else AudioOutputFormat.ORIGINAL,
                    ),
                    onProgress = progressCallback,
                )

                _state.update {
                    it.copy(
                        downloadedResult = result,
                        tasks = it.tasks.map { task ->
                            if (task.id == metadata.id) task.copy(status = DownloadStatus.COMPLETED, progress = 1f, error = null, errorMessage = null) else task
                        },
                    )
                }
                LibraryRepository.rememberSavedAudioAsync(
                    context = context,
                    result = result,
                    thumbnailUrl = metadata.thumbnailUrl,
                    sourceUrl = metadata.webpageUrl ?: metadata.normalizedUrl,
                )
                AdManager.interstitial.noteSuccessfulSingleDownload(context)
                AppLogger.i(TAG, "SC_DOWNLOAD_SUCCESS saved=true")
            } catch (t: Throwable) {
                val error = mapError(t)
                setError(error.message)
                _state.update {
                    it.copy(
                        tasks = it.tasks.map { task ->
                            if (task.id == metadata.id) task.copy(status = DownloadStatus.FAILED, error = error, errorMessage = error.message) else task
                        },
                    )
                }
                AppLogger.e(TAG, "SC_DOWNLOAD_FAILED reason=${error.code} failure=${DownloadDiagnostics.failureSummary(t)}")
            } finally {
                setDownloading(false)
                DownloadService.endWork(context)
            }
        }
    }

    fun cancelDownload() {
        PlaylistDownloadOrchestrator.cancelDownload()
        SoundCloudDownloadEngine.cancelDownload()
        RutubeProvider.cancelDownload()
    }

    private var lastActivePlaylistQueue: PlaylistQueue? = null

    fun dismissActivePlaylist() {
        _state.value.playlistQueue?.let { lastActivePlaylistQueue = it }
        _state.update { it.copy(playlistQueue = null) }
        AppLogger.i(TAG, "PLAYLIST_VIEW_DISMISSED")
    }

    fun dismissActiveMetadata() {
        _state.update { it.copy(metadata = null, downloadedResult = null, error = null) }
        AppLogger.i(TAG, "METADATA_VIEW_DISMISSED")
    }

    fun restoreActivePlaylist(queue: PlaylistQueue? = null) {
        val targetQueue = queue ?: lastActivePlaylistQueue
        if (targetQueue != null) {
            _state.update { it.copy(playlistQueue = targetQueue) }
            AppLogger.i(TAG, "PLAYLIST_VIEW_RESTORED restored=true")
        }
    }

    fun cancelAndClearDownloadState() {
        PlaylistDownloadOrchestrator.cancelDownload()
        SoundCloudDownloadEngine.cancelDownload()
        RutubeProvider.cancelDownload()
        _state.value = DownloadUiState()
        AppLogger.i(TAG, "DOWNLOAD_STATE_CLEARED")
    }

    fun pauseDownloads() {
        PlaylistDownloadOrchestrator.pauseDownload()
        SoundCloudDownloadEngine.pauseDownload()
        _state.update { it.copy(isPaused = true) }
    }

    fun resumeDownloads() {
        PlaylistDownloadOrchestrator.resumeDownload()
        SoundCloudDownloadEngine.resumeDownload()
        _state.update { it.copy(isPaused = false) }
    }

    fun skipCurrentDownload() {
        PlaylistDownloadOrchestrator.skipCurrentDownload()
        SoundCloudDownloadEngine.cancelDownload()
    }

    fun retryFailedDownloads(context: Context) {
        scope.launch {
            if (state.value.playlistQueue != null) {
                startPlaylistDownload(context)
            } else if (state.value.metadata != null) {
                startTrackDownload(context)
            }
        }
    }

    private fun setResolving(value: Boolean) {
        _state.update { it.copy(isResolving = value) }
    }

    private fun setDownloading(value: Boolean) {
        _state.update { it.copy(isDownloading = value, isPaused = if (value) it.isPaused else false) }
    }

    private fun setError(value: String?) {
        _state.update { it.copy(error = value) }
    }

    private suspend fun findVerifiedDuplicate(
        context: Context,
        metadata: SoundCloudMetadata,
    ): DownloadResult? {
        if (metadata.durationSeconds <= 0) {
            AppLogger.w(TAG, "DOWNLOAD_DUPLICATE_CHECK_SKIPPED reason=unknown_expected_duration")
            return null
        }
        return withContext(Dispatchers.IO) {
            LibraryRepository.findDownloadedResult(context, metadata)
        }
    }

    private suspend fun buildPlaylistTasks(context: Context, queue: PlaylistQueue): List<DownloadTask> = withContext(Dispatchers.IO) {
        val playlistId = queue.sourceUrl ?: queue.title
        queue.items.map { item -> item.toDownloadTask(playlistId = playlistId, route = queue.route) }
    }

    private fun syncPlaylistItems(queue: PlaylistQueue, items: List<TrackQueueItem>) {
        val playlistId = queue.sourceUrl ?: queue.title
        _state.update { current ->
            val previousTasks = current.tasks.associateBy { it.id }
            val createdTasks = items.map { item ->
                item.toDownloadTask(playlistId, queue.route, previousTasks[item.url])
            }
            AppLogger.i(
                TAG,
                "SC_SYNC_ITEMS_RESULT input_count=${items.size} created_tasks=${createdTasks.size}"
            )
            current.copy(
                playlistQueue = queue.copy(items = items),
                tasks = createdTasks,
            )
        }
    }

    private fun TrackQueueItem.toDownloadTask(
        playlistId: String?,
        route: com.gxbriel.soundo.network.ActiveRoute? = null,
        previous: DownloadTask? = null,
    ): DownloadTask {
        val resolvedMetadata = metadata
        val resolvedTitle = resolvedMetadata?.title
            ?: title
            ?: "Track $position"
        val resolvedArtist = resolvedMetadata?.artist ?: artist
        val resolvedArtwork = resolvedMetadata?.thumbnailUrl ?: thumbnailUrl
        val resolvedDuration = resolvedMetadata?.durationSeconds ?: durationSeconds
        val status = when {
            previous?.status == DownloadStatus.SKIPPED_EXISTS -> DownloadStatus.SKIPPED_EXISTS
            downloadState == TrackQueueState.DOWNLOADING -> DownloadStatus.DOWNLOADING
            downloadState == TrackQueueState.COMPLETED -> DownloadStatus.COMPLETED
            downloadState == TrackQueueState.SKIPPED -> DownloadStatus.SKIPPED
            downloadState == TrackQueueState.SKIPPED_EXISTS -> DownloadStatus.SKIPPED_EXISTS
            downloadState == TrackQueueState.FAILED -> DownloadStatus.FAILED
            metadataState == TrackQueueState.PREFETCHING -> DownloadStatus.RESOLVING
            metadataState == TrackQueueState.READY_METADATA -> DownloadStatus.PREPARING
            else -> DownloadStatus.QUEUED
        }
        AppLogger.i(
            TAG,
            "SC_TASK_CREATED position=$position host=${DownloadDiagnostics.safeHost(url)} metadataReady=${resolvedMetadata != null} duration=$resolvedDuration artworkPresent=${!resolvedArtwork.isNullOrBlank()} route=${DownloadDiagnostics.safeLabel(route?.strategyId)}"
        )
        return DownloadTask(
            id = url,
            playlistId = playlistId,
            routeStrategyId = route?.strategyId,
            routeProxyUrl = route?.proxyUrl,
            title = resolvedTitle,
            artist = resolvedArtist,
            artworkUrl = resolvedArtwork,
            status = status,
            progress = previous?.progress ?: when (status) {
                DownloadStatus.COMPLETED, DownloadStatus.SKIPPED, DownloadStatus.SKIPPED_EXISTS -> 1f
                else -> 0f
            },
            downloadedBytes = previous?.downloadedBytes,
            totalBytes = previous?.totalBytes,
            error = previous?.error,
            errorMessage = error ?: previous?.errorMessage,
        )
    }

    private fun mapError(t: Throwable): DownloadError {
        val raw = t.message?.takeIf { it.isNotBlank() } ?: "Неизвестная ошибка"
        val lower = raw.lowercase()

        // 1. Network route failures or OpenSSL/TLS failures are always sanitized for the user
        val code = when {
            lower.contains("cancel") || lower.contains("отменен") -> "CANCELLED"
            lower.contains("404") || lower.contains("not found") || lower.contains("не найден") -> "NOT_FOUND"
            lower.contains("private") || lower.contains("auth") || lower.contains("403") || lower.contains("доступ ограничен") -> "PRIVATE_TRACK"
            lower.contains("geo") || lower.contains("region") || lower.contains("country") -> "GEO_BLOCKED"
            lower.contains("no format") || lower.contains("format unavailable") || lower.contains("нет доступного") -> "NO_FORMAT"
            lower.contains("storage") || lower.contains("space") || lower.contains("недостаточно") -> "STORAGE_ERROR"
            lower.contains("429") || lower.contains("rate limit") || lower.contains("too many requests") -> "RATE_LIMIT"
            lower.contains("поддерживается") -> "UNSUPPORTED"
            NetworkErrorClassifier.isNetworkRouteFailure(t) ||
                lower.contains("ssl") ||
                lower.contains("handshake") ||
                lower.contains("tls") ||
                lower.contains("urlopen error") ||
                lower.contains("unable to download webpage") ||
                lower.contains("client_id") ||
                lower.contains("network") ||
                lower.contains("unreachable") ||
                lower.contains("timeout") ||
                lower.contains("timed out") ||
                lower.contains("сетевая") -> "NETWORK_ERROR"
            else -> "UNKNOWN"
        }
        val message = when (code) {
            "CANCELLED" -> "Загрузка отменена"
            "NO_FORMAT" -> "Нет доступного формата"
            "GEO_BLOCKED" -> "Трек недоступен в этом регионе"
            "PRIVATE_TRACK" -> "Приватный трек или доступ ограничен"
            "NOT_FOUND" -> "Трек или видео не найдены (404)"
            "STORAGE_ERROR" -> "Недостаточно свободного места на устройстве"
            "NETWORK_ERROR" -> "Не удалось подключиться к сервису. Нажмите «Повторить» для продолжения."
            "RATE_LIMIT" -> "Загрузка временно приостановлена и продолжится автоматически."
            "UNSUPPORTED" -> "Этот источник пока не поддерживается"
            else -> {
                if (lower.contains("traceback") || lower.contains("exception") || lower.contains("youtubedl") || lower.contains("ffmpeg") || lower.contains("error")) {
                    "Ошибка подключения к сервису. Нажмите «Повторить»."
                } else {
                    raw
                }
            }
        }
        return DownloadError(code = code, message = message)
    }

    /**
     * Fetches metadata using exact-operation validation, traversing the adaptive candidate pool
     * bounded by FALLBACK_BUDGET_MS (15s). Network failures trigger the next candidate;
     * content errors (404, 403, 429) are surfaced immediately without fallback.
     *
     * @return Pair(metadata, working route)
     */
    private suspend fun fetchMetadataWithFallback(
        context: Context,
        url: String,
        preferredRoute: com.gxbriel.soundo.network.ActiveRoute?,
        pool: List<SoundCloudStrategy>,
        alreadyTried: MutableSet<String>,
    ): Pair<SoundCloudMetadata, com.gxbriel.soundo.network.ActiveRoute> = withContext(Dispatchers.IO) {
        val profileId = NetworkRouteManager.getCurrentProfileId(context)
        val repo = com.gxbriel.soundo.network.SoundCloudProfileRepository.getInstance(context)
        val deadline = System.currentTimeMillis() + FALLBACK_BUDGET_MS
        val isShortLink = url.contains("on.soundcloud.com", ignoreCase = true)

        // If we already have a working preferred route, try it first
        if (preferredRoute != null && preferredRoute.strategyId !in alreadyTried) {
            alreadyTried += preferredRoute.strategyId
            repo.markFingerprintTested(profileId, preferredRoute.strategyId)
            AppLogger.i(TAG, "SC_ROUTE_ATTEMPT id=${preferredRoute.strategyId} (preferred)")
            val startOp = System.currentTimeMillis()
            try {
                val effectiveUrl = if (isShortLink) {
                    val resolved = SoundCloudUrlNormalizer.resolveShortLinkFast(url, preferredRoute)
                    SoundCloudUrlNormalizer.normalize(resolved).ifBlank { url }
                } else url

                val meta = SoundCloudProvider.fetchMetadata(
                    context = context,
                    url = effectiveUrl,
                    proxyUrl = preferredRoute.proxyUrl,
                    routeName = preferredRoute.strategyId,
                    strategyId = preferredRoute.strategyId,
                )
                val duration = System.currentTimeMillis() - startOp
                if (isShortLink) {
                    RouteCacheManager.recordSuccess(context, preferredRoute.strategyId, duration, com.gxbriel.soundo.network.SoundCloudCapability.SHORT_LINK)
                }
                RouteCacheManager.recordSuccess(context, preferredRoute.strategyId, duration, com.gxbriel.soundo.network.SoundCloudCapability.CANONICAL_URL)
                RouteCacheManager.recordSuccess(context, preferredRoute.strategyId, duration, com.gxbriel.soundo.network.SoundCloudCapability.METADATA)

                AppLogger.i(TAG, "SC_ROUTE_SUCCESS route=${DownloadDiagnostics.safeLabel(preferredRoute.strategyId)} latency=${duration}ms")
                return@withContext Pair(meta, preferredRoute)
            } catch (t: Throwable) {
                if (t is CancellationException || t is InterruptedException) throw t
                if (NetworkErrorClassifier.isContentError(t)) {
                    AppLogger.i(TAG, "SC_ROUTE_CONTENT_ERROR no_fallback strategy=${preferredRoute.strategyId}")
                    throw t
                }
                if (!NetworkRetryPolicy.shouldTryAnotherRoute(t)) throw t
                RouteCacheManager.recordFailure(context, preferredRoute.strategyId, com.gxbriel.soundo.network.SoundCloudCapability.METADATA)
                AppLogger.i(
                    TAG,
                    "SC_ROUTE_FAIL route=${DownloadDiagnostics.safeLabel(preferredRoute.strategyId)} type=${NetworkErrorClassifier.classify(t).name} failure=${DownloadDiagnostics.failureSummary(t)}"
                )
            }
        }

        // Traverse remaining pool strategies bounded by FALLBACK_BUDGET_MS (15 seconds)
        var lastError: Throwable? = null
        for (strategy in pool) {
            if (strategy.id in alreadyTried) continue
            if (System.currentTimeMillis() > deadline) {
                AppLogger.w(TAG, "SC_ROUTE_BUDGET_EXHAUSTED during metadata fetch elapsed > ${FALLBACK_BUDGET_MS}ms")
                break
            }
            alreadyTried += strategy.id
            repo.markFingerprintTested(profileId, strategy.fingerprint)
            AppLogger.i(TAG, "SC_ROUTE_ATTEMPT route=${DownloadDiagnostics.safeLabel(strategy.id)} fingerprintPresent=${strategy.fingerprint.isNotBlank()}")

            val route = try {
                NetworkRouteManager.activateRouteForStrategy(context, strategy.id)
            } catch (e: Throwable) {
                if (e is CancellationException || e is InterruptedException) throw e
                AppLogger.w(TAG, "SC_ROUTE_FAIL id=${DownloadDiagnostics.safeLabel(strategy.id)} failure=${DownloadDiagnostics.failureSummary(e)}")
                lastError = e
                null
            } ?: continue

            // Lightweight probe for unproven candidates to avoid hanging
            val isPreferred = strategy.id == RouteCacheManager.getLastWorkingStrategy(context)
            val hasPriorSuccess = (repo.getProfile(profileId).records[strategy.id]?.successCount ?: 0) > 0
            if (!isPreferred && !hasPriorSuccess) {
                val probeTarget = if (isShortLink) "https://on.soundcloud.com" else "https://soundcloud.com"
                val probeTimeout = if (strategy.usesAuto) 3500L else 2200L
                val probe = SoundCloudProbe.probeSoundCloudTls(strategy.id, route.proxyUrl, timeoutMs = probeTimeout, targetUrl = probeTarget)
                if (!probe.isTransportSuccess) {
                    RouteCacheManager.recordFailure(context, strategy.id, com.gxbriel.soundo.network.SoundCloudCapability.METADATA)
                    AppLogger.i(TAG, "SC_ROUTE_FAIL route=${DownloadDiagnostics.safeLabel(strategy.id)} probeFailed=${probe.error != null} failure=${probe.error?.let { DownloadDiagnostics.failureSummary(it) } ?: "unknown"}")
                    lastError = probe.error ?: SoundCloudException(SoundCloudError.Extraction("Вариант подключения не прошёл проверку"))
                    continue
                }
            }

            val startOp = System.currentTimeMillis()
            try {
                val effectiveUrl = if (isShortLink) {
                    val resolved = SoundCloudUrlNormalizer.resolveShortLinkFast(url, route)
                    SoundCloudUrlNormalizer.normalize(resolved).ifBlank { url }
                } else url

                val meta = SoundCloudProvider.fetchMetadata(
                    context = context,
                    url = effectiveUrl,
                    proxyUrl = route.proxyUrl,
                    routeName = route.strategyId,
                    strategyId = route.strategyId,
                    timeoutSeconds = "8",
                )
                val duration = System.currentTimeMillis() - startOp
                if (isShortLink) {
                    RouteCacheManager.recordSuccess(context, route.strategyId, duration, com.gxbriel.soundo.network.SoundCloudCapability.SHORT_LINK)
                }
                RouteCacheManager.recordSuccess(context, route.strategyId, duration, com.gxbriel.soundo.network.SoundCloudCapability.CANONICAL_URL)
                RouteCacheManager.recordSuccess(context, route.strategyId, duration, com.gxbriel.soundo.network.SoundCloudCapability.METADATA)

                AppLogger.i(TAG, "SC_ROUTE_SUCCESS route=${DownloadDiagnostics.safeLabel(route.strategyId)} latency=${duration}ms")
                AppLogger.i(TAG, "SC_ROUTE_SAVE_VALIDATED route=${DownloadDiagnostics.safeLabel(route.strategyId)} profileValidated=true")
                return@withContext Pair(meta, route)
            } catch (t: Throwable) {
                if (t is CancellationException || t is InterruptedException) throw t
                if (NetworkErrorClassifier.isContentError(t)) {
                    AppLogger.i(TAG, "SC_ROUTE_CONTENT_ERROR no_fallback strategy=${strategy.id}")
                    throw t
                }
                if (!NetworkRetryPolicy.shouldTryAnotherRoute(t)) throw t
                RouteCacheManager.recordFailure(context, strategy.id, com.gxbriel.soundo.network.SoundCloudCapability.METADATA)
                AppLogger.i(
                    TAG,
                    "SC_ROUTE_FAIL route=${DownloadDiagnostics.safeLabel(strategy.id)} type=${NetworkErrorClassifier.classify(t).name} failure=${DownloadDiagnostics.failureSummary(t)}"
                )
                lastError = t
            }
        }
        AppLogger.i(TAG, "SC_ROUTE_POOL_EXHAUSTED tried=${alreadyTried.size}")
        throw lastError
            ?: SoundCloudException(SoundCloudError.Extraction("Не удалось подключиться. Нажмите «Повторить», чтобы продолжить поиск подключения."))
    }

    /** Delegates to the centralised NetworkErrorClassifier. */
    private fun isSoundCloudNetworkFailure(t: Throwable): Boolean =
        NetworkErrorClassifier.isNetworkRouteFailure(t)
}


