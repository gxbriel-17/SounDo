package com.gxbriel.soundo.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.SettingsRepository
import com.gxbriel.soundo.StartupTrace
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object PlayerRepository {
    private const val TAG = "PlayerRepository"
    private const val PREFS = "player_state"
    private const val KEY_QUEUE = "queue"
    private const val KEY_INDEX = "index"
    private const val KEY_POSITION = "position"
    private const val KEY_SHUFFLE = "shuffle"
    private const val KEY_REPEAT_MODE = "repeat_mode"
    private const val KEY_SPEED = "speed"
    private const val KEY_PLAY_NEXT = "play_next_id"
    private const val KEY_PLAY_NEXT_INDEX = "play_next_index"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val persistenceRequests = QueuePersistenceMailbox<QueuePersistenceRequest> { request ->
        request.writeCursor && !request.writeQueue && !request.writeModes &&
            request.metadataPatch == null && request.artworkPatches.isEmpty() && request.pruneUri == null &&
            request.completion == null
    }
    private val persistenceProcessor = QueuePersistenceProcessor<QueuePersistenceRequest>(
        isBarrier = { it.barrier },
        write = { request ->
            runCatching { writePersistenceRequest(request) }
                .onFailure { AppLogger.e(TAG, "PLAYER_QUEUE_PERSIST_FAILED: ${it.message}", it) }
                .getOrDefault(false)
        },
    )
    private val persistenceWorkerLock = Any()
    private var persistenceWorker: Job? = null
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()
    private val _sleepTimerProgress = MutableStateFlow<Pair<Int?, Boolean>>(null to false)
    val sleepTimerProgress: StateFlow<Pair<Int?, Boolean>> = _sleepTimerProgress.asStateFlow()

    /**
     * Progress-isolated state for UnifiedPlayerHost: omits frequent [positionMs] ticks
     * so the host and artwork never recompose 4x/sec during playback.
     */
    val hostState: StateFlow<PlayerUiState> = _state
        .map { it.copy(positionMs = 0L) }
        .stateIn(scope, SharingStarted.Eagerly, PlayerUiState())

    private val _currentTrackState = MutableStateFlow(CurrentTrackState())
    val currentTrackState: StateFlow<CurrentTrackState> = _currentTrackState.asStateFlow()

    private val _playerProgressState = MutableStateFlow(PlayerProgressState())
    val playerProgressState: StateFlow<PlayerProgressState> = _playerProgressState.asStateFlow()

    private val _playbackControlsState = MutableStateFlow(PlaybackControlsState())
    val playbackControlsState: StateFlow<PlaybackControlsState> = _playbackControlsState.asStateFlow()

    private var controller: MediaController? = null
    private var connecting = false
    private var tickerJob: Job? = null
    private var seekObservationJob: Job? = null
    private var playRequestJob: Job? = null
    private var originalQueue: List<PlayableTrack> = emptyList()
    private var queue: List<PlayableTrack> = emptyList()
    private var shuffleEnabled: Boolean = false
    private var repeatMode: RepeatMode = RepeatMode.OFF
    private var playbackSpeed: Float = 1.0f
    private var requestedNextTrackId: String? = null
    private var requestedNextQueueIndex: Int? = null
    private var lastProgressPersistElapsedMs = 0L
    private var lastPersistedIndex = -1
    private val queueRestoreGuard = QueueRestoreGuard()
    private var sleepTimerJob: Job? = null

    private data class QueuePersistenceRequest(
        val context: Context,
        val tracks: List<PlayableTrack>? = null,
        val writeQueue: Boolean = false,
        val index: Int? = null,
        val positionMs: Long? = null,
        val writeCursor: Boolean = false,
        val shuffleEnabled: Boolean? = null,
        val repeatMode: String? = null,
        val requestedNextTrackId: String? = null,
        val requestedNextQueueIndex: Int? = null,
        val writeModes: Boolean = false,
        val metadataPatch: QueueMetadataPatch? = null,
        val artworkPatches: Map<String, String> = emptyMap(),
        val pruneUri: String? = null,
        val barrier: Boolean = false,
        val completion: CompletableDeferred<Boolean>? = null,
    )

    private data class QueueMetadataPatch(val trackId: String, val title: String, val artist: String)

    @OptIn(UnstableApi::class)
    fun connect(context: Context) {
        if (controller != null || connecting) return
        connecting = true
        val appContext = context.applicationContext
        appContextRef = appContext
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(disconnectedController: MediaController) {
                    if (controller === disconnectedController) {
                        resetConnection()
                        AppLogger.i(TAG, "PLAYER_CONTROLLER_DISCONNECTED")
                    }
                }
            })
            .buildAsync()
        val connectTraceCookie = StartupTrace.beginAsync("SounDo:Media3.ConnectAndRestore")
        future.addListener(
            {
                scope.launch {
                    var connectedPlayer: MediaController? = null
                    try {
                        val player = future.get()
                        connectedPlayer = player
                        if (player.mediaItemCount == 0) {
                            playbackSpeed = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                                .getFloat(KEY_SPEED, 1f).takeIf { it.isFinite() }?.coerceIn(0.25f, 3f) ?: 1f
                            player.setPlaybackSpeed(playbackSpeed)
                        }
                        // Read the persisted setting before publishing a ready controller.
                        // An existing playback session must survive Activity recreation.
                        if (SettingsRepository.showLastTrackOnStart(appContext).first()) {
                            restoreQueue(appContext, player)
                        }
                        controller = player
                        player.addListener(listener)
                        updateState(player)
                        AppLogger.i(TAG, "PLAYER_CONTROLLER_CONNECTED")
                    } catch (e: Exception) {
                        connectedPlayer?.release()
                        controller = null
                        AppLogger.e(TAG, "PLAYER_CONTROLLER_CONNECT_FAILED", e)
                    } finally {
                        connecting = false
                        StartupTrace.endAsync("SounDo:Media3.ConnectAndRestore", connectTraceCookie)
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    fun playTrack(context: Context, track: PlayableTrack, queueTracks: List<PlayableTrack> = listOf(track)) {
        val queueSnapshot = queueTracks.toList()
        val startIndex = queueSnapshot.indexOfFirst { it.id == track.id }
        if (startIndex < 0) return
        playQueueItemAt(context, queueSnapshot, startIndex)
    }

    fun playQueueItemAt(context: Context, queueTracks: List<PlayableTrack>, index: Int) {
        if (index !in queueTracks.indices) return
        pendingSeek = null
        invalidateQueueRestore()
        connect(context)
        val queueSnapshot = queueTracks.toList()
        val track = queueSnapshot[index]
        playRequestJob?.cancel()
        playRequestJob = scope.launch {
            cancelSleepTimer()
            val player = awaitController(context) ?: return@launch
            AppLogger.i(TAG, "PLAYER_ARTWORK_REQUEST trackId=${track.id} localPath=${track.artworkUri?.takeIf { it.scheme == "file" }} remoteUrl=${track.artworkUri?.takeIf { it.scheme?.startsWith("http") == true }} result=${track.artworkUri != null}")
            originalQueue = queueSnapshot
            queue = queueSnapshot
            requestedNextTrackId = null
            requestedNextQueueIndex = null
            shuffleEnabled = false
            publishPlaybackControls()
            applyPlaybackModes(player)
            persistQueue(context, index, 0L, queueContentsChanged = true)
            player.setMediaItems(queueSnapshot.map { toMediaItem(it, context.applicationContext) }, index, 0L)
            player.prepare()
            player.play()
            updateState(player)
            AppLogger.i(TAG, "PLAYER_PLAY_TRACK queue=${queueSnapshot.size} index=$index")
        }
    }

    fun playQueue(context: Context, tracks: List<PlayableTrack>, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        pendingSeek = null
        invalidateQueueRestore()
        connect(context)
        // Media3 owns shuffle order; the timeline and the visible/saved queue share indices.
        val nextQueue = tracks.toList()
        playRequestJob?.cancel()
        playRequestJob = scope.launch {
            cancelSleepTimer()
            val player = awaitController(context) ?: return@launch
            originalQueue = nextQueue
            queue = nextQueue
            requestedNextTrackId = null
            requestedNextQueueIndex = null
            shuffleEnabled = shuffle
            publishPlaybackControls()
            applyPlaybackModes(player)
            persistQueue(context, 0, 0L, queueContentsChanged = true)
            player.setMediaItems(nextQueue.map { toMediaItem(it, context.applicationContext) }, 0, 0L)
            player.prepare()
            player.play()
            updateState(player)
            AppLogger.i(TAG, "PLAYER_PLAY_QUEUE originalQueue=${tracks.size} playbackQueue=${nextQueue.size} shuffle=$shuffle")
        }
    }

    fun playPause() {
        controller?.let {
            val willPlay = !it.playWhenReady || it.playbackState == Player.STATE_ENDED
            if (willPlay) {
                if (it.playbackState == Player.STATE_ENDED) it.seekToDefaultPosition(0)
                if (it.playbackState == Player.STATE_IDLE) it.prepare()
                it.play()
            } else {
                it.pause()
            }
            updateState(it)
            persistPlaybackPosition(it, force = true)
            AppLogger.i(TAG, "PLAYER_PLAY_PAUSE willPlay=$willPlay isPlaying=${it.isPlaying}")
        }
    }

    private var lastPrevClickTime = 0L

    fun next() {
        controller?.let {
            if (it.hasNextMediaItem()) {
                it.seekToNextMediaItem()
            } else if (queue.size > 1) {
                it.seekToDefaultPosition(0)
            } else {
                it.seekTo(0L)
            }
            it.prepare()
            it.play()
            updateState(it)
            AppLogger.i(TAG, "PLAYER_NEXT index=${it.currentMediaItemIndex} queueSize=${queue.size}")
        }
    }

    fun previous() {
        controller?.let {
            val now = System.currentTimeMillis()
            val isDoubleTap = (now - lastPrevClickTime) < 1500L
            lastPrevClickTime = now

            if (it.currentPosition > 3000L && !isDoubleTap) {
                it.seekTo(0L)
            } else if (it.hasPreviousMediaItem()) {
                it.seekToPreviousMediaItem()
            } else if (queue.size > 1) {
                it.seekToDefaultPosition(queue.size - 1)
            } else {
                it.seekTo(0L)
            }
            it.prepare()
            it.play()
            updateState(it)
            AppLogger.i(TAG, "PLAYER_PREVIOUS index=${it.currentMediaItemIndex} queueSize=${queue.size}")
        }
    }

    fun stop() {
        invalidateQueueRestore()
        playRequestJob?.cancel()
        controller?.let { player ->
            // Persist the queue and position *before* clearing them so the next
            // launch can restore the last track even when the user closes the mini-player.
            checkpointBeforeShutdown(player)
            originalQueue = emptyList()
            queue = emptyList()
            player.pause()
            player.stop()
            player.clearMediaItems()
        }
        val previousController = controller
        previousController?.removeListener(listener)
        resetConnection()
        previousController?.release()
        AppLogger.i(TAG, "PLAYER_STOP")
    }

    /** Checkpoint before Media3 clears its timeline and resets its cursor to zero. */
    internal fun onServiceStopping(player: Player): Deferred<Boolean>? {
        // Snapshot both before resetConnection(); onTaskRemoved awaits this IO commit
        // before it releases the service player.
        val checkpoint = checkpointBeforeShutdown(player)
        val previousController = controller
        previousController?.removeListener(listener)
        resetConnection()
        previousController?.release()
        return checkpoint
    }

    private fun checkpointBeforeShutdown(player: Player): Deferred<Boolean>? {
        // onDestroy can follow stop()/onTaskRemoved after their in-memory queue was cleared.
        // Only an explicit clearQueue operation should overwrite the saved session with [].
        if (queue.isEmpty() || player.mediaItemCount == 0) return null
        val context = appContextRef ?: return null
        val index = player.currentMediaItemIndex.coerceAtLeast(0)
        val savedQueue = originalQueue.ifEmpty { queue }
        val savedIndex = alignedQueueOccurrenceIndex(queue, savedQueue, index) { it.id } ?: return null
        return enqueueDurablePersistence(
            QueuePersistenceRequest(
                context = context,
                tracks = savedQueue,
                writeQueue = true,
                index = savedIndex,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                writeCursor = true,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode.name,
                requestedNextTrackId = requestedNextTrackId,
                requestedNextQueueIndex = requestedNextQueueIndex,
                writeModes = true,
            ),
        )
    }

    private fun resetConnection() {
        invalidateQueueRestore()
        pendingSeek = null
        controller = null
        connecting = false
        tickerJob?.cancel()
        tickerJob = null
        playRequestJob?.cancel()
        cancelSleepTimer()
        originalQueue = emptyList()
        queue = emptyList()
        requestedNextTrackId = null
        requestedNextQueueIndex = null
        _state.value = PlayerUiState(shuffleEnabled = shuffleEnabled, repeatMode = repeatMode)
        _currentTrackState.value = CurrentTrackState()
        _playerProgressState.value = PlayerProgressState()
    }

    private var pendingSeek: PendingPlayerSeek? = null

    fun seekTo(
        positionMs: Long,
        expectedMediaId: String,
        expectedMediaUri: String,
        expectedMediaItemIndex: Int,
    ): Boolean {
        val player = controller ?: return false
        val itemIdentity = playerItemIdentity(player) ?: return false
        val expectedIdentity = PlayerItemIdentity(expectedMediaItemIndex, expectedMediaId, expectedMediaUri)
        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val canSeek = player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) &&
            player.isCurrentMediaItemSeekable
        val targetPos = resolvePlayerSeekTarget(
            requestedPositionMs = positionMs,
            expectedItemIdentity = expectedIdentity,
            currentItemIdentity = itemIdentity,
            isSeekable = canSeek,
            durationMs = durationMs,
        ) ?: return false

        val request = PendingPlayerSeek(
            itemIdentity = itemIdentity,
            targetPositionMs = targetPos,
            expiresAtElapsedMs = SystemClock.elapsedRealtime() + 600L,
        )
        pendingSeek = request
        player.seekTo(targetPos)
        AppLogger.i(TAG, "PLAYER_SEEK_DISPATCH index=${itemIdentity.mediaItemIndex} durationMs=$durationMs targetMs=$targetPos")
        if (BuildConfig.DEBUG) {
            seekObservationJob?.cancel()
            seekObservationJob = scope.launch {
                var previousDelay = 0L
                for (elapsed in listOf(250L, 1000L, 2000L)) {
                    delay(elapsed - previousDelay)
                    previousDelay = elapsed
                    if (playerItemIdentity(player) != itemIdentity) return@launch
                    AppLogger.i(TAG, "PLAYER_SEEK_OBSERVED elapsedMs=$elapsed targetMs=$targetPos " +
                        "rawPositionMs=${player.currentPosition} durationMs=${player.duration} " +
                        "playing=${player.isPlaying} state=${player.playbackState}")
                }
            }
        }
        updateState(player)
        return true
    }

    fun removeQueueItemAt(index: Int) {
        val player = controller ?: return
        if (index !in queue.indices || index == player.currentMediaItemIndex) return
        val removedTrack = queue[index]
        val updatedQueue = removeQueueOccurrenceAt(queue, index) ?: return
        val savedQueue = originalQueue.ifEmpty { queue }
        val updatedOriginalQueue = removeQueueOccurrenceAt(savedQueue, index) ?: return
        invalidateQueueRestore()
        queue = updatedQueue
        originalQueue = updatedOriginalQueue
        requestedNextTrackId = null
        requestedNextQueueIndex = null
        player.removeMediaItem(index)
        applyPlaybackModes(player)
        persistQueue(null, player.currentMediaItemIndex, player.currentPosition, force = true, queueContentsChanged = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_QUEUE_REMOVE trackId=${removedTrack.id} index=$index queueSize=${queue.size}")
    }

    fun moveInQueue(fromIndex: Int, toIndex: Int) {
        val player = controller ?: return
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) return
        invalidateQueueRestore()
        val updatedQueue = moveQueueOccurrence(queue, fromIndex, toIndex) ?: return
        val savedQueue = originalQueue.ifEmpty { queue }
        val updatedOriginalQueue = moveQueueOccurrence(savedQueue, fromIndex, toIndex) ?: return
        queue = updatedQueue
        originalQueue = updatedOriginalQueue
        player.moveMediaItem(fromIndex, toIndex)
        requestedNextTrackId = null
        requestedNextQueueIndex = null
        applyPlaybackModes(player)
        persistQueue(null, player.currentMediaItemIndex, player.currentPosition, force = true, queueContentsChanged = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_QUEUE_MOVE from=$fromIndex to=$toIndex")
    }

    fun updateTrackMetadata(trackId: String, title: String, artist: String) {
        invalidateQueueRestore()
        if (queue.none { it.id == trackId }) {
            val context = appContextRef ?: return
            enqueuePersistence(
                QueuePersistenceRequest(
                    context = context,
                    metadataPatch = QueueMetadataPatch(trackId, title, artist),
                ),
            )
            return
        }
        val updatedQueue = queue.map { if (it.id == trackId) it.copy(title = title, artist = artist) else it }
        val updatedOrig = originalQueue.map { if (it.id == trackId) it.copy(title = title, artist = artist) else it }
        queue = updatedQueue
        originalQueue = updatedOrig
        controller?.let { player ->
            updatedQueue.forEachIndexed { index, track ->
                if (track.id == trackId) player.replaceMediaItem(index, toMediaItem(track, appContextRef))
            }
            persistQueue(null, player.currentMediaItemIndex, player.currentPosition, force = true, queueContentsChanged = true)
            updateState(player)
        } ?: persistQueue(
            null,
            lastPersistedIndex.coerceAtLeast(0),
            _state.value.positionMs,
            force = true,
            queueContentsChanged = true,
        )
    }

    fun updateTrackArtwork(context: Context, trackId: String, artworkUri: Uri) =
        updateTrackArtworks(context, mapOf(trackId to artworkUri))

    /** Apply a batch with one queue traversal and one queue persistence operation. */
    fun updateTrackArtworks(context: Context, artworks: Map<String, Uri>) {
        if (artworks.isEmpty()) return
        val (updatedQueue, changedIndices) = projectQueueArtwork(queue, artworks)
        if (changedIndices.isEmpty()) {
            // The persisted queue may contain tracks not present in the live queue.
            enqueuePersistence(
                QueuePersistenceRequest(
                    context = context.applicationContext,
                    artworkPatches = artworks.mapValues { it.value.toString() },
                ),
            )
            return
        }
        invalidateQueueRestore()
        queue = updatedQueue
        originalQueue = originalQueue.map { track ->
            artworks[track.id]?.let { track.copy(artworkUri = it) } ?: track
        }
        controller?.let { player ->
            changedIndices.forEach { index -> player.replaceMediaItem(index, toMediaItem(queue[index], appContextRef)) }
            updateState(player)
            persistQueue(null, player.currentMediaItemIndex, player.currentPosition, force = true, queueContentsChanged = true)
        } ?: persistQueue(
            context, lastPersistedIndex.coerceAtLeast(0), _state.value.positionMs,
            force = true, queueContentsChanged = true,
        )
    }

    fun clearQueue(context: Context? = appContextRef): Deferred<Boolean> {
        pendingSeek = null
        invalidateQueueRestore()
        playRequestJob?.cancel()
        cancelSleepTimer()
        val player = controller
        originalQueue = emptyList()
        queue = emptyList()
        requestedNextTrackId = null
        requestedNextQueueIndex = null
        player?.stop()
        player?.clearMediaItems()
        _state.value = PlayerUiState(
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
        )
        _currentTrackState.value = CurrentTrackState()
        _playerProgressState.value = PlayerProgressState()
        // Callers can suspend awaiting this IO commit; UI callbacks must never block on it.
        val appContext = context?.applicationContext ?: appContextRef
        if (appContext == null) return CompletableDeferred<Boolean>().also { it.complete(false) }
        lastPersistedIndex = 0
        val completion = enqueueDurablePersistence(
            QueuePersistenceRequest(
                context = appContext,
                tracks = emptyList(),
                writeQueue = true,
                index = 0,
                positionMs = 0L,
                writeCursor = true,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode.name,
                requestedNextTrackId = null,
                requestedNextQueueIndex = null,
                writeModes = true,
            ),
        )
        AppLogger.i(TAG, "PLAYER_QUEUE_CLEAR")
        return completion
    }

    private var sleepTimerEndOfTrack: Boolean = false

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        sleepTimerJob = scope.launch {
            AppLogger.i(TAG, "PLAYER_SLEEP_TIMER_START minutes=$minutes")
            var totalSeconds = minutes * 60
            while (totalSeconds > 0) {
                if (totalSeconds == minutes * 60) {
                    _state.value = _state.value.copy(
                        sleepTimerMinutes = minutes,
                        sleepTimerEndOfTrack = false,
                    )
                }
                _sleepTimerProgress.value = totalSeconds to false
                if (totalSeconds <= 15) {
                    val volume = (totalSeconds / 15f).coerceIn(0f, 1f)
                    controller?.volume = volume
                }
                delay(1000L)
                totalSeconds--
            }
            _state.value = _state.value.copy(
                sleepTimerMinutes = null,
                sleepTimerEndOfTrack = false,
            )
            _sleepTimerProgress.value = null to false
            controller?.let { player ->
                player.pause()
                player.volume = 1f
                updateState(player)
                AppLogger.i(TAG, "PLAYER_SLEEP_TIMER_TRIGGERED minutes=$minutes")
            }
        }
    }

    fun setSleepTimerEndOfTrack() {
        cancelSleepTimer()
        sleepTimerEndOfTrack = true
        _sleepTimerProgress.value = null to true
        _state.value = _state.value.copy(
            sleepTimerEndOfTrack = true,
            sleepTimerMinutes = null,
        )
        AppLogger.i(TAG, "PLAYER_SLEEP_TIMER_END_OF_TRACK_ENABLED")
    }

    /** Also called by the service: same-item repeat transitions may be coalesced by MediaController. */
    internal fun onTrackPlaybackBoundary(player: Player) {
        if (!sleepTimerEndOfTrack) return
        sleepTimerEndOfTrack = false
        _sleepTimerProgress.value = null to false
        player.pause()
        _state.value = _state.value.copy(sleepTimerEndOfTrack = false)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_SLEEP_TIMER_END_OF_TRACK_TRIGGERED")
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerEndOfTrack = false
        _sleepTimerProgress.value = null to false
        controller?.volume = 1f
        _state.value = _state.value.copy(
            sleepTimerMinutes = null,
            sleepTimerEndOfTrack = false,
        )
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!speed.isFinite()) return
        val clamped = speed.coerceIn(0.25f, 3.0f)
        playbackSpeed = clamped
        controller?.setPlaybackSpeed(clamped)
        appContextRef?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putFloat(KEY_SPEED, clamped)?.apply()
        publishPlaybackControls()
        controller?.let { updateState(it) }
        AppLogger.i(TAG, "PLAYER_PLAYBACK_SPEED speed=$clamped")
    }

    fun playNext(track: PlayableTrack, context: Context) {
        invalidateQueueRestore()
        val player = controller ?: run {
            playTrack(context, track)
            return
        }
        val currentIndex = player.currentMediaItemIndex
        val insertIndex = (currentIndex + 1).coerceIn(0, queue.size)
        val mutable = queue.toMutableList()
        val existing = mutable.indexOfFirst { it.id == track.id }
        if (existing == currentIndex) return
        if (existing >= 0) {
            mutable.removeAt(existing)
        }
        val adjustedInsert = if (existing in 0 until currentIndex) (insertIndex - 1).coerceAtLeast(0) else insertIndex
        mutable.add(adjustedInsert, track)
        queue = mutable
        originalQueue = queue
        requestedNextTrackId = track.id
        requestedNextQueueIndex = adjustedInsert
        // Honor the explicit next item, then resume the user's shuffle mode.
        player.shuffleModeEnabled = false
        if (existing >= 0) player.moveMediaItem(existing, adjustedInsert)
        else player.addMediaItem(adjustedInsert, toMediaItem(track, context.applicationContext))
        persistQueue(context, player.currentMediaItemIndex, player.currentPosition, force = true, queueContentsChanged = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_PLAY_NEXT trackId=${track.id}")
    }

    fun addToQueue(track: PlayableTrack, context: Context) {
        invalidateQueueRestore()
        val player = controller ?: run {
            playTrack(context, track)
            return
        }
        if (queue.any { it.id == track.id }) return
        queue = queue + track
        originalQueue = originalQueue + track
        player.addMediaItem(toMediaItem(track, context.applicationContext))
        persistQueue(context, player.currentMediaItemIndex, player.currentPosition, force = true, queueContentsChanged = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_ADD_TO_QUEUE trackId=${track.id}")
    }

    fun forgetUnavailableTrack(uri: Uri) {
        invalidateQueueRestore()
        val removedIndices = queue.indices.filter { queue[it].uri == uri || queue[it].id == uri.toString() }
        val player = controller
        if (player == null || removedIndices.isEmpty()) {
            pruneSavedQueue(uri)
            return
        }
        queue = queue.filterIndexed { index, _ -> index !in removedIndices }
        originalQueue = queue
        val nextIndex = requestedNextQueueIndex
        if (nextIndex != null) {
            requestedNextQueueIndex = remapQueueOccurrenceIndexAfterRemoval(nextIndex, removedIndices)
            requestedNextTrackId = requestedNextQueueIndex?.let { queue.getOrNull(it)?.id }
        } else if (queue.none { it.id == requestedNextTrackId }) {
            requestedNextTrackId = null
        }
        removedIndices.asReversed().forEach(player::removeMediaItem)
        if (queue.isEmpty()) player.stop()
        applyPlaybackModes(player)
        persistQueue(null, player.currentMediaItemIndex.coerceAtLeast(0), player.currentPosition, force = true, queueContentsChanged = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_FORGET_UNAVAILABLE_QUEUE removed=${removedIndices.size}")
    }

    private fun pruneSavedQueue(uri: Uri) {
        val context = appContextRef ?: return
        enqueuePersistence(QueuePersistenceRequest(context = context, pruneUri = uri.toString()))
    }

    fun toggleShuffle() {
        val player = controller ?: return
        shuffleEnabled = !shuffleEnabled
        player.shuffleModeEnabled = shuffleEnabled && requestedNextQueueIndex == null
        publishPlaybackControls()
        persistPlaybackModes()
        updateState(player)
        AppLogger.i(TAG, "PLAYER_SHUFFLE_TOGGLE enabled=$shuffleEnabled queueSize=${queue.size}")
    }

    fun cycleRepeatMode() {
        val player = controller ?: return
        repeatMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        publishPlaybackControls()
        applyPlaybackModes(player)
        persistPlaybackModes()
        updateState(player)
        AppLogger.i(TAG, "PLAYER_REPEAT_MODE mode=$repeatMode")
    }

    private suspend fun awaitController(context: Context): MediaController? {
        connect(context)
        repeat(30) {
            controller?.let { return it }
            delay(100)
        }
        return controller
    }

    private fun toMediaItem(track: PlayableTrack, context: Context? = null): MediaItem {
        val (title, artist) = notificationTitleAndArtist(track.title, track.artist)
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
        // Only pass public schemes (content://, http://, https://) to MediaSession.
        // Private app file:// URIs fail with ENOENT in SystemUI and cause binder IPC storms.
        val artworkUri = track.artworkUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse)
            ?: track.artworkUri?.takeIf {
                val scheme = it.scheme
                scheme == "content" || scheme == "http" || scheme == "https"
            }
        if (artworkUri != null) {
            metadataBuilder.setArtworkUri(artworkUri)
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.uri)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private fun notificationTitleAndArtist(rawTitle: String, rawArtist: String): Pair<String, String> {
        val cleanTitle = rawTitle.replace(Regex("""\s+\(\d+\)$"""), "")
        val parts = cleanTitle.split(" - ", limit = 2)
        val title = (parts.getOrNull(1) ?: cleanTitle).ifBlank { "Unknown Track" }
        val fallbackArtist = parts.getOrNull(0).orEmpty().ifBlank { "Unknown Artist" }
        val artist = rawArtist
            .takeUnless { it.isBlank() || it.equals("Unknown Artist", ignoreCase = true) }
            ?: fallbackArtist
        return title to artist
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            runCatching { updateState(player) }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val player = controller ?: return
            val request = pendingSeek ?: return
            val itemIdentity = playerItemIdentity(player)
            if (itemIdentity != request.itemIdentity) {
                pendingSeek = null
                return
            }
            if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                val actualPositionMs = player.currentPosition.coerceAtLeast(0L)
                if (kotlin.math.abs(actualPositionMs - request.targetPositionMs) <= 1_000L) {
                    pendingSeek = null
                }
                AppLogger.i(
                    TAG,
                    "PLAYER_SEEK_DISCONTINUITY index=${itemIdentity.mediaItemIndex} reason=$reason " +
                        "targetMs=${request.targetPositionMs} actualMs=$actualPositionMs",
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            controller?.let { player ->
                val request = pendingSeek
                if (request != null && playerItemIdentity(player) != request.itemIdentity) {
                    pendingSeek = null
                }
            }
            if (requestedNextTrackId != null &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                    shouldCompletePlayNextTransition(
                        expectedTrackId = requestedNextTrackId,
                        expectedQueueIndex = requestedNextQueueIndex,
                        actualTrackId = mediaItem?.mediaId,
                        actualQueueIndex = controller?.currentMediaItemIndex,
                    ))
            ) {
                requestedNextTrackId = null
                requestedNextQueueIndex = null
                controller?.shuffleModeEnabled = shuffleEnabled
                persistPlaybackModes()
            }
            if (sleepTimerEndOfTrack && (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
                controller?.let(::onTrackPlaybackBoundary)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (sleepTimerEndOfTrack && playbackState == Player.STATE_ENDED) {
                controller?.let(::onTrackPlaybackBoundary)
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            AppLogger.e(TAG, "EXOPLAYER_PLAYBACK_ERROR code=${error.errorCode} name=${error.errorCodeName} message=${error.message}", error)
            runCatching {
                controller?.let { player ->
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.play()
                    } else if (queue.size > 1) {
                        player.seekToDefaultPosition(0)
                        player.prepare()
                        player.play()
                    } else {
                        player.pause()
                    }
                    updateState(player)
                }
            }
        }
    }

    private fun isPlaybackActive(player: Player): Boolean {
        return runCatching {
            player.isPlaying || (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE)
        }.getOrDefault(false)
    }

    private fun playerItemIdentity(player: Player): PlayerItemIdentity? {
        val index = player.currentMediaItemIndex
        val mediaItem = player.currentMediaItem ?: return null
        if (index < 0 || mediaItem.mediaId.isBlank()) return null
        return PlayerItemIdentity(
            mediaItemIndex = index,
            mediaId = mediaItem.mediaId,
            mediaUri = mediaItem.localConfiguration?.uri?.toString(),
        )
    }

    private fun playerDurationMs(player: Player): Long =
        player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L

    private fun playerCanSeek(player: Player): Boolean =
        player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) && player.isCurrentMediaItemSeekable

    private fun ensureTickerRunning() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (true) {
                val player = controller ?: break
                if (!isPlaybackActive(player) && pendingSeek == null) break
                runCatching { updateProgress(player) }
                delay(250)
            }
            tickerJob = null
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun updateProgress(player: Player) {
        runCatching {
            val index = if (player.mediaItemCount > 0) player.currentMediaItemIndex else -1
            val itemIdentity = playerItemIdentity(player)
            val rawPositionMs = player.currentPosition.coerceAtLeast(0L)
            val projection = projectPlayerPosition(
                rawPositionMs = rawPositionMs,
                itemIdentity = itemIdentity,
                pendingSeek = pendingSeek,
                nowMs = SystemClock.elapsedRealtime(),
            )
            pendingSeek = projection.pendingSeek
            if (isPlaybackActive(player) && projection.pendingSeek == null) {
                persistPlaybackPosition(player, positionMs = rawPositionMs)
            }
            val durationMs = playerDurationMs(player)
            val next = PlayerProgressState(
                positionMs = projection.positionMs,
                durationMs = durationMs,
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                mediaItemIndex = itemIdentity?.mediaItemIndex ?: -1,
                mediaId = itemIdentity?.mediaId,
                mediaUri = itemIdentity?.mediaUri,
                isSeekable = playerCanSeek(player) && durationMs > 0L,
            )
            if (_playerProgressState.value != next) {
                _playerProgressState.value = next
            }
        }.onFailure {
            AppLogger.w(TAG, "updateProgress failed safely: ${it.message}")
        }
    }

    private fun updateState(player: Player) {
        runCatching {
            publishPlaybackControls()
            val index = runCatching {
                if (player.mediaItemCount > 0) player.currentMediaItemIndex else -1
            }.getOrDefault(-1)
            val track = queue.getOrNull(index)
            val trackChanged = track?.id != _state.value.currentTrack?.id || index != _state.value.currentIndex
            if (track != null && trackChanged) {
                val currentPos = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
                val savedQueue = originalQueue.ifEmpty { queue }
                val savedIndex = alignedQueueOccurrenceIndex(queue, savedQueue, index) { it.id }
                if (savedIndex != null) persistQueue(null, savedIndex, currentPos, force = true)
            }
            val isPlaying = isPlaybackActive(player)
            val posMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            val itemIdentity = playerItemIdentity(player)
            val projection = projectPlayerPosition(
                rawPositionMs = posMs,
                itemIdentity = itemIdentity,
                pendingSeek = pendingSeek,
                nowMs = SystemClock.elapsedRealtime(),
            )
            pendingSeek = projection.pendingSeek
            val pausedPositionChanged = !isPlaying && posMs != _state.value.positionMs
            if (projection.pendingSeek == null && (isPlaying || _state.value.isPlaying || pausedPositionChanged)) {
                persistPlaybackPosition(
                    player,
                    force = (_state.value.isPlaying && !isPlaying) || pausedPositionChanged,
                    positionMs = posMs,
                )
            }
            val effectivePosMs = projection.positionMs
            val actualDurationMs = playerDurationMs(player)
            val durMs = actualDurationMs.takeIf { it > 0L } ?: track?.durationMs ?: 0L
            val bufMs = runCatching { player.bufferedPosition.coerceAtLeast(0L) }.getOrDefault(0L)

            val nextTrackState = CurrentTrackState(
                currentTrack = track,
                isPlaying = isPlaying,
            )
            if (_currentTrackState.value != nextTrackState) {
                _currentTrackState.value = nextTrackState
            }

            val nextProgressState = PlayerProgressState(
                positionMs = effectivePosMs,
                durationMs = actualDurationMs,
                bufferedPositionMs = bufMs,
                mediaItemIndex = itemIdentity?.mediaItemIndex ?: -1,
                mediaId = itemIdentity?.mediaId,
                mediaUri = itemIdentity?.mediaUri,
                isSeekable = playerCanSeek(player) && actualDurationMs > 0L,
            )
            if (_playerProgressState.value != nextProgressState) {
                _playerProgressState.value = nextProgressState
            }

            _state.value = PlayerUiState(
                currentTrack = track,
                isPlaying = isPlaying,
                positionMs = effectivePosMs,
                durationMs = durMs,
                queueSize = queue.size,
                currentIndex = index,
                queue = originalQueue.ifEmpty { queue },
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                playbackSpeed = playbackSpeed,
                sleepTimerMinutes = _state.value.sleepTimerMinutes,
                sleepTimerEndOfTrack = sleepTimerEndOfTrack,
            )
            if (isPlaying || pendingSeek != null) {
                ensureTickerRunning()
            } else {
                stopTicker()
            }
        }.onFailure {
            AppLogger.w(TAG, "updateState failed safely: ${it.message}")
        }
    }

    private fun publishPlaybackControls() {
        val next = PlaybackControlsState(
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            playbackSpeed = playbackSpeed,
        )
        if (_playbackControlsState.value != next) {
            _playbackControlsState.value = next
        }
    }

    private fun persistQueue(
        context: Context?,
        index: Int,
        positionMs: Long,
        force: Boolean = false,
        queueContentsChanged: Boolean = false,
    ) {
        val appContext = context?.applicationContext ?: appContextRef ?: return
        val shouldWriteQueue = queueContentsChanged
        val cursorChanged = index != lastPersistedIndex
        if (!shouldWriteQueue && !cursorChanged && !force) return
        lastPersistedIndex = index
        enqueuePersistence(
            QueuePersistenceRequest(
                context = appContext,
                tracks = if (shouldWriteQueue) (originalQueue.ifEmpty { queue }) else null,
                writeQueue = shouldWriteQueue,
                index = index,
                positionMs = positionMs.coerceAtLeast(0L),
                writeCursor = true,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode.name,
                requestedNextTrackId = requestedNextTrackId,
                requestedNextQueueIndex = requestedNextQueueIndex,
                writeModes = true,
            ),
        )
    }

    private fun enqueuePersistence(request: QueuePersistenceRequest) {
        ensurePersistenceWorker()
        persistenceRequests.send(request)
    }

    private fun enqueueDurablePersistence(request: QueuePersistenceRequest): Deferred<Boolean> {
        ensurePersistenceWorker()
        val completion = CompletableDeferred<Boolean>()
        persistenceRequests.send(request.copy(completion = completion))
        return completion
    }

    private suspend fun awaitPendingPersistence(context: Context) {
        ensurePersistenceWorker()
        val completion = CompletableDeferred<Boolean>()
        persistenceRequests.send(QueuePersistenceRequest(context = context, barrier = true, completion = completion))
        check(completion.await()) { "Queue persistence barrier failed" }
    }

    private fun ensurePersistenceWorker() {
        synchronized(persistenceWorkerLock) {
            if (persistenceWorker?.isActive == true) return
            persistenceWorker = scope.launch(Dispatchers.IO) {
                while (true) {
                    val request = persistenceRequests.receive()
                    val success = persistenceProcessor.process(request)
                    if (!success && request.completion == null && !request.barrier) {
                        AppLogger.e(TAG, "PLAYER_QUEUE_PERSIST_FAILED: preferences write was not committed")
                    }
                    request.completion?.complete(success)
                }
            }
        }
    }

    private fun writePersistenceRequest(request: QueuePersistenceRequest): Boolean {
        val prefs = request.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var changed = false
        if (request.writeQueue) {
            val array = JSONArray().apply {
                request.tracks.orEmpty().forEach { track ->
                    put(
                        JSONObject().apply {
                            put("id", track.id)
                            put("title", track.title)
                            put("artist", track.artist)
                            put("uri", track.uri.toString())
                            track.artworkUri?.let { put("artworkUri", it.toString()) }
                            track.artworkUrl?.let { put("artworkUrl", it) }
                        },
                    )
                }
            }
            editor.putString(KEY_QUEUE, array.toString())
            changed = true
        }
        if (request.writeCursor) {
            request.index?.let { editor.putInt(KEY_INDEX, it) }
            request.positionMs?.let { editor.putLong(KEY_POSITION, it.coerceAtLeast(0L)) }
            changed = true
        }
        if (request.writeModes) {
            request.shuffleEnabled?.let { editor.putBoolean(KEY_SHUFFLE, it) }
            request.repeatMode?.let { editor.putString(KEY_REPEAT_MODE, it) }
            editor.putString(KEY_PLAY_NEXT, request.requestedNextTrackId)
            editor.putInt(KEY_PLAY_NEXT_INDEX, request.requestedNextQueueIndex ?: -1)
            changed = true
        }
        if (request.metadataPatch != null || request.artworkPatches.isNotEmpty() || request.pruneUri != null) {
            val saved = runCatching { JSONArray(prefs.getString(KEY_QUEUE, "[]") ?: "[]") }
                .getOrElse {
                    AppLogger.e(TAG, "PLAYER_QUEUE_PATCH_READ_FAILED: ${it.message}", it)
                    return false
                }
            var patched = false
            var queueReplacement: JSONArray? = null
            var nextCursor: Int? = null
            var nextPosition: Long? = null
            var clearPlayNext = false
            var retainedPlayNext: String? = null
            var retainedPlayNextIndex: Int? = null
            request.pruneUri?.let { pruneUri ->
                val oldIndex = prefs.getInt(KEY_INDEX, 0)
                val retainedIndices = (0 until saved.length()).filter { index ->
                    val item = saved.optJSONObject(index)
                    item != null && item.optString("uri") != pruneUri && item.optString("id") != pruneUri
                }
                if (retainedIndices.size != saved.length()) {
                    val currentRemoved = oldIndex !in retainedIndices
                    nextCursor = retainedIndices.count { it < oldIndex }
                        .coerceAtMost((retainedIndices.size - 1).coerceAtLeast(0))
                    nextPosition = if (currentRemoved) 0L else prefs.getLong(KEY_POSITION, 0L)
                    retainedPlayNext = prefs.getString(KEY_PLAY_NEXT, null)
                    val savedNextIndex = prefs.getInt(KEY_PLAY_NEXT_INDEX, -1)
                    if (savedNextIndex >= 0) {
                        val indexedTrackId = saved.optJSONObject(savedNextIndex)?.optString("id")
                        if (indexedTrackId == retainedPlayNext) {
                            retainedPlayNextIndex = retainedIndices.indexOf(savedNextIndex).takeIf { it >= 0 }
                            clearPlayNext = retainedPlayNextIndex == null
                        } else {
                            clearPlayNext = true
                        }
                    } else {
                        clearPlayNext = retainedIndices.none { index ->
                            saved.optJSONObject(index)?.optString("id") == retainedPlayNext
                        }
                    }
                    queueReplacement = JSONArray().apply { retainedIndices.forEach { put(saved.get(it)) } }
                    patched = true
                }
            }
            for (index in 0 until saved.length()) {
                val item = saved.optJSONObject(index) ?: continue
                request.metadataPatch?.takeIf { item.optString("id") == it.trackId }?.let { patch ->
                    item.put("title", patch.title)
                    item.put("artist", patch.artist)
                    patched = true
                }
                request.artworkPatches[item.optString("id")]?.let { artworkUri ->
                    if (item.optString("artworkUri") != artworkUri) {
                        item.put("artworkUri", artworkUri)
                        patched = true
                    }
                }
            }
            if (patched) {
                editor.putString(KEY_QUEUE, (queueReplacement ?: saved).toString())
                nextCursor?.let { editor.putInt(KEY_INDEX, it) }
                nextPosition?.let { editor.putLong(KEY_POSITION, it) }
                if (clearPlayNext) {
                    editor.remove(KEY_PLAY_NEXT)
                    editor.remove(KEY_PLAY_NEXT_INDEX)
                } else if (retainedPlayNext != null && request.pruneUri != null) {
                    editor.putString(KEY_PLAY_NEXT, retainedPlayNext)
                    retainedPlayNextIndex?.let { editor.putInt(KEY_PLAY_NEXT_INDEX, it) }
                }
                changed = true
            }
        }
        if (!changed) return true
        if (request.completion != null) return editor.commit()
        editor.apply()
        return true
    }

    private fun persistPlaybackPosition(
        player: Player,
        force: Boolean = false,
        positionMs: Long = player.currentPosition,
    ) {
        val context = appContextRef ?: return
        if (player.mediaItemCount == 0) return
        val index = player.currentMediaItemIndex
        val track = queue.getOrNull(index) ?: return
        val now = SystemClock.elapsedRealtime()
        val request = pendingSeek
        if (request != null && request.itemIdentity == playerItemIdentity(player) &&
            now < request.expiresAtElapsedMs &&
            kotlin.math.abs(player.currentPosition.coerceAtLeast(0L) - request.targetPositionMs) > 1_000L
        ) {
            return
        }
        if (!force && now - lastProgressPersistElapsedMs < 5_000L) return

        val savedQueue = originalQueue.ifEmpty { queue }
        val savedIndex = alignedQueueOccurrenceIndex(queue, savedQueue, index) { it.id } ?: return
        enqueuePersistence(
            QueuePersistenceRequest(
                context = context,
                index = savedIndex,
                positionMs = positionMs.coerceAtLeast(0L),
                writeCursor = true,
            ),
        )
        lastProgressPersistElapsedMs = now
    }

    private fun persistPlaybackModes() {
        val appContext = appContextRef ?: return
        enqueuePersistence(
            QueuePersistenceRequest(
                context = appContext,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode.name,
                requestedNextTrackId = requestedNextTrackId,
                requestedNextQueueIndex = requestedNextQueueIndex,
                writeModes = true,
            ),
        )
    }

    @Volatile
    private var appContextRef: Context? = null

    private suspend fun restoreQueue(context: Context, player: MediaController) {
        appContextRef = context.applicationContext
        if (player.mediaItemCount > 0) return
        val restoreRevision = queueRestoreGuard.snapshot()
        // A queue clear, prune or metadata patch may have been queued just before reconnect.
        // Read only after those writes have reached the same ordered persistence worker.
        try {
            awaitPendingPersistence(context.applicationContext)
        } catch (error: Exception) {
            AppLogger.e(TAG, "PLAYER_QUEUE_RESTORE_BARRIER_FAILED: ${error.message}", error)
            return
        }
        val payload = runCatching {
            withContext(Dispatchers.IO) {
                val values = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
                val rawQueue = values[KEY_QUEUE] as? String ?: "[]"
                val tracks = JSONArray(rawQueue).let { array ->
                    buildList(array.length()) {
                        for (i in 0 until array.length()) {
                            val item = array.optJSONObject(i) ?: continue
                            val uri = item.optString("uri").takeIf { it.isNotBlank() } ?: continue
                            add(
                                PlayableTrack(
                                    id = item.optString("id").ifBlank { uri },
                                    title = item.optString("title"),
                                    artist = item.optString("artist"),
                                    uri = Uri.parse(uri),
                                    artworkUri = item.optString("artworkUri").takeIf { it.isNotBlank() }?.let(Uri::parse),
                                    artworkUrl = item.optString("artworkUrl").takeIf { it.isNotBlank() },
                                ),
                            )
                        }
                    }
                }
                if (tracks.isEmpty()) return@withContext null
                val restoredIndex = (values[KEY_INDEX] as? Int ?: 0).coerceIn(0, tracks.lastIndex)
                val restoredRepeat = runCatching {
                    RepeatMode.valueOf(values[KEY_REPEAT_MODE] as? String ?: RepeatMode.OFF.name)
                }.getOrDefault(RepeatMode.OFF)
                val persistedNextTrackId = values[KEY_PLAY_NEXT] as? String
                val persistedNextIndex = values[KEY_PLAY_NEXT_INDEX] as? Int ?: -1
                val restoredNextIndex = resolveRequestedNextOccurrenceIndex(
                    trackIds = tracks.map { it.id },
                    persistedTrackId = persistedNextTrackId,
                    persistedQueueIndex = persistedNextIndex.takeIf { it >= 0 },
                )
                RestoredQueuePayload(
                    tracks = tracks,
                    shuffleEnabled = values[KEY_SHUFFLE] as? Boolean ?: false,
                    repeatMode = restoredRepeat,
                    requestedNextTrackId = restoredNextIndex?.let { tracks[it].id },
                    requestedNextQueueIndex = restoredNextIndex,
                    index = restoredIndex,
                    positionMs = (values[KEY_POSITION] as? Long ?: 0L).coerceAtLeast(0L),
                )
            }
        }.onFailure { AppLogger.e(TAG, "PLAYER_QUEUE_RESTORE_READ_FAILED: ${it.message}", it) }
            .getOrNull() ?: return

        // The player can receive a new queue while preferences are read on IO.
        if (player.mediaItemCount > 0 || !queueRestoreGuard.isCurrent(restoreRevision)) return
        originalQueue = payload.tracks
        shuffleEnabled = payload.shuffleEnabled
        repeatMode = payload.repeatMode
        publishPlaybackControls()
        queue = payload.tracks
        requestedNextTrackId = payload.requestedNextTrackId
        requestedNextQueueIndex = payload.requestedNextQueueIndex
        lastPersistedIndex = payload.index
        applyPlaybackModes(player)
        player.setMediaItems(queue.map { toMediaItem(it, context.applicationContext) }, payload.index, payload.positionMs)
        player.prepare()
        AppLogger.i(TAG, "PLAYER_QUEUE_RESTORED queue=${payload.tracks.size} index=${payload.index} positionMs=${payload.positionMs} shuffle=$shuffleEnabled repeat=$repeatMode")
    }

    private data class RestoredQueuePayload(
        val tracks: List<PlayableTrack>,
        val shuffleEnabled: Boolean,
        val repeatMode: RepeatMode,
        val requestedNextTrackId: String?,
        val requestedNextQueueIndex: Int?,
        val index: Int,
        val positionMs: Long,
    )

    private fun invalidateQueueRestore() {
        queueRestoreGuard.invalidate()
    }

    private fun applyPlaybackModes(player: Player) {
        player.shuffleModeEnabled = shuffleEnabled && requestedNextQueueIndex == null
        player.setPlaybackSpeed(playbackSpeed)
        player.repeatMode = when (repeatMode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

}
