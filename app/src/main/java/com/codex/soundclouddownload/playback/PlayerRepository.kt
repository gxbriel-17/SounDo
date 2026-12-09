package com.gxbriel.soundo.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.SettingsRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.runBlocking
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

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
    private var playRequestJob: Job? = null
    private var originalQueue: List<PlayableTrack> = emptyList()
    private var queue: List<PlayableTrack> = emptyList()
    private var shuffleEnabled: Boolean = false
    private var repeatMode: RepeatMode = RepeatMode.OFF
    private var playbackSpeed: Float = 1.0f
    private var requestedNextTrackId: String? = null
    private var lastProgressPersistElapsedMs = 0L
    private var sleepTimerJob: Job? = null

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
                        startTicker()
                        AppLogger.i(TAG, "PLAYER_CONTROLLER_CONNECTED")
                    } catch (e: Exception) {
                        connectedPlayer?.release()
                        controller = null
                        AppLogger.e(TAG, "PLAYER_CONTROLLER_CONNECT_FAILED", e)
                    } finally {
                        connecting = false
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    fun playTrack(context: Context, track: PlayableTrack, queueTracks: List<PlayableTrack> = listOf(track)) {
        if (queueTracks.isEmpty() || queueTracks.none { it.id == track.id }) return
        connect(context)
        val startIndex = queueTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playRequestJob?.cancel()
        playRequestJob = scope.launch {
            cancelSleepTimer()
            val player = awaitController(context) ?: return@launch
            AppLogger.i(TAG, "PLAYER_ARTWORK_REQUEST trackId=${track.id} localPath=${track.artworkUri?.takeIf { it.scheme == "file" }} remoteUrl=${track.artworkUri?.takeIf { it.scheme?.startsWith("http") == true }} result=${track.artworkUri != null}")
            originalQueue = queueTracks
            queue = queueTracks
            requestedNextTrackId = null
            shuffleEnabled = false
            publishPlaybackControls()
            applyPlaybackModes(player)
            persistQueue(context, startIndex, 0L)
            player.setMediaItems(queueTracks.map { toMediaItem(it, context.applicationContext) }, startIndex, 0L)
            player.prepare()
            player.play()
            updateState(player)
            AppLogger.i(TAG, "PLAYER_PLAY_TRACK queue=${queueTracks.size} index=$startIndex")
        }
    }

    fun playQueue(context: Context, tracks: List<PlayableTrack>, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        connect(context)
        // Media3 owns shuffle order; the timeline and the visible/saved queue share indices.
        val nextQueue = tracks
        playRequestJob?.cancel()
        playRequestJob = scope.launch {
            cancelSleepTimer()
            val player = awaitController(context) ?: return@launch
            originalQueue = tracks
            queue = nextQueue
            requestedNextTrackId = null
            shuffleEnabled = shuffle
            publishPlaybackControls()
            applyPlaybackModes(player)
            persistQueue(context, 0, 0L)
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
    internal fun onServiceStopping(player: Player) {
        // Persist both the queue and the cursor synchronously before the service
        // destroys the ExoPlayer.  Without this the queue was wiped by resetConnection()
        // before the next launch could read it back from SharedPreferences.
        checkpointBeforeShutdown(player)
        val previousController = controller
        previousController?.removeListener(listener)
        resetConnection()
        previousController?.release()
    }

    private fun checkpointBeforeShutdown(player: Player) {
        // onDestroy can follow stop()/onTaskRemoved after their in-memory queue was cleared.
        // Only an explicit clearQueue operation should overwrite the saved session with [].
        if (queue.isEmpty() || player.mediaItemCount == 0) return
        val index = player.currentMediaItemIndex.coerceAtLeast(0)
        persistQueue(null, index, player.currentPosition.coerceAtLeast(0L), force = true)
        persistPlaybackPosition(player, force = true, synchronous = true)
    }

    private fun resetConnection() {
        controller = null
        connecting = false
        tickerJob?.cancel()
        tickerJob = null
        playRequestJob?.cancel()
        cancelSleepTimer()
        originalQueue = emptyList()
        queue = emptyList()
        requestedNextTrackId = null
        _state.value = PlayerUiState(shuffleEnabled = shuffleEnabled, repeatMode = repeatMode)
        _currentTrackState.value = CurrentTrackState()
        _playerProgressState.value = PlayerProgressState()
    }

    fun seekTo(positionMs: Long) {
        val targetPos = positionMs.coerceAtLeast(0L)
        val player = controller ?: return
        player.seekTo(targetPos)
        _state.update { it.copy(positionMs = targetPos) }
        _playerProgressState.update { it.copy(positionMs = targetPos) }
        persistPlaybackPosition(player, force = true, positionMs = targetPos)
    }

    fun removeFromQueue(trackId: String) {
        val player = controller ?: return
        val itemIndex = queue.indexOfFirst { it.id == trackId }
        if (itemIndex < 0) return
        val currentIndex = player.currentMediaItemIndex
        val currentTrack = queue.getOrNull(currentIndex)
        if (currentTrack?.id == trackId) return
        originalQueue = originalQueue.filterNot { it.id == trackId }
        queue = queue.filterNot { it.id == trackId }
        if (requestedNextTrackId == trackId) requestedNextTrackId = null
        player.removeMediaItem(itemIndex)
        applyPlaybackModes(player)
        persistQueue(null, player.currentMediaItemIndex, player.currentPosition, force = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_QUEUE_REMOVE trackId=$trackId queueSize=${queue.size}")
    }

    fun moveInQueue(fromIndex: Int, toIndex: Int) {
        val player = controller ?: return
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) return
        val mutable = queue.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        queue = mutable
        val mutableOrig = originalQueue.toMutableList()
        val origIdx = mutableOrig.indexOfFirst { it.id == item.id }
        if (origIdx >= 0) {
            val origItem = mutableOrig.removeAt(origIdx)
            val newOrigIdx = toIndex.coerceIn(0, mutableOrig.size)
            mutableOrig.add(newOrigIdx, origItem)
            originalQueue = mutableOrig
        }
        player.moveMediaItem(fromIndex, toIndex)
        requestedNextTrackId = null
        applyPlaybackModes(player)
        persistQueue(null, player.currentMediaItemIndex, player.currentPosition, force = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_QUEUE_MOVE from=$fromIndex to=$toIndex")
    }

    fun updateTrackMetadata(trackId: String, title: String, artist: String) {
        if (queue.none { it.id == trackId }) {
            val prefs = appContextRef?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
            val saved = runCatching { JSONArray(prefs.getString(KEY_QUEUE, "[]")) }.getOrNull() ?: return
            for (index in 0 until saved.length()) {
                saved.optJSONObject(index)?.takeIf { it.optString("id") == trackId }?.apply {
                    put("title", title)
                    put("artist", artist)
                }
            }
            prefs.edit().putString(KEY_QUEUE, saved.toString()).apply()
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
            persistQueue(null, player.currentMediaItemIndex, player.currentPosition, force = true)
            updateState(player)
        }
    }

    fun updateTrackArtwork(context: Context, trackId: String, artworkUri: Uri) {
        // Patch saved artwork even when the player is closed, preserving the cursor and modes.
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = runCatching { JSONArray(prefs.getString(KEY_QUEUE, "[]")) }.getOrNull()
        var changed = false
        if (saved != null) {
            for (index in 0 until saved.length()) {
                saved.optJSONObject(index)?.takeIf {
                    it.optString("id") == trackId && it.optString("artworkUri") != artworkUri.toString()
                }?.apply {
                    put("artworkUri", artworkUri.toString())
                    changed = true
                }
            }
            if (changed) prefs.edit().putString(KEY_QUEUE, saved.toString()).apply()
        }
        if (queue.none { it.id == trackId && it.artworkUri != artworkUri }) return
        queue = queue.map { if (it.id == trackId) it.copy(artworkUri = artworkUri) else it }
        originalQueue = originalQueue.map { if (it.id == trackId) it.copy(artworkUri = artworkUri) else it }
        controller?.let { player ->
            queue.forEachIndexed { index, track ->
                if (track.id == trackId) player.replaceMediaItem(index, toMediaItem(track, appContextRef))
            }
            updateState(player)
        }
    }

    fun clearQueue() {
        playRequestJob?.cancel()
        cancelSleepTimer()
        val player = controller
        originalQueue = emptyList()
        queue = emptyList()
        requestedNextTrackId = null
        player?.stop()
        player?.clearMediaItems()
        _state.value = PlayerUiState(
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
        )
        _currentTrackState.value = CurrentTrackState()
        _playerProgressState.value = PlayerProgressState()
        persistQueue(null, 0, 0L, force = true)
        AppLogger.i(TAG, "PLAYER_QUEUE_CLEAR")
    }

    private var sleepTimerEndOfTrack: Boolean = false

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        sleepTimerJob = scope.launch {
            AppLogger.i(TAG, "PLAYER_SLEEP_TIMER_START minutes=$minutes")
            var totalSeconds = minutes * 60
            while (totalSeconds > 0) {
                _state.value = _state.value.copy(
                    sleepTimerMinutes = minutes,
                    sleepTimerRemainingSeconds = totalSeconds,
                    sleepTimerEndOfTrack = false,
                )
                if (totalSeconds <= 15) {
                    val volume = (totalSeconds / 15f).coerceIn(0f, 1f)
                    controller?.volume = volume
                }
                delay(1000L)
                totalSeconds--
            }
            _state.value = _state.value.copy(
                sleepTimerMinutes = null,
                sleepTimerRemainingSeconds = null,
                sleepTimerEndOfTrack = false,
            )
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
        _state.value = _state.value.copy(
            sleepTimerEndOfTrack = true,
            sleepTimerMinutes = null,
            sleepTimerRemainingSeconds = null,
        )
        AppLogger.i(TAG, "PLAYER_SLEEP_TIMER_END_OF_TRACK_ENABLED")
    }

    /** Also called by the service: same-item repeat transitions may be coalesced by MediaController. */
    internal fun onTrackPlaybackBoundary(player: Player) {
        if (!sleepTimerEndOfTrack) return
        sleepTimerEndOfTrack = false
        player.pause()
        _state.value = _state.value.copy(sleepTimerEndOfTrack = false)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_SLEEP_TIMER_END_OF_TRACK_TRIGGERED")
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerEndOfTrack = false
        controller?.volume = 1f
        _state.value = _state.value.copy(
            sleepTimerMinutes = null,
            sleepTimerRemainingSeconds = null,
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
        // Honor the explicit next item, then resume the user's shuffle mode.
        player.shuffleModeEnabled = false
        if (existing >= 0) player.moveMediaItem(existing, adjustedInsert)
        else player.addMediaItem(adjustedInsert, toMediaItem(track, context.applicationContext))
        persistQueue(context, player.currentMediaItemIndex, player.currentPosition, force = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_PLAY_NEXT trackId=${track.id}")
    }

    fun addToQueue(track: PlayableTrack, context: Context) {
        val player = controller ?: run {
            playTrack(context, track)
            return
        }
        if (queue.any { it.id == track.id }) return
        queue = queue + track
        originalQueue = originalQueue + track
        player.addMediaItem(toMediaItem(track, context.applicationContext))
        persistQueue(context, player.currentMediaItemIndex, player.currentPosition, force = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_ADD_TO_QUEUE trackId=${track.id}")
    }

    fun forgetUnavailableTrack(uri: Uri) {
        val removedIndices = queue.indices.filter { queue[it].uri == uri || queue[it].id == uri.toString() }
        val player = controller
        if (player == null || removedIndices.isEmpty()) {
            pruneSavedQueue(uri)
            return
        }
        queue = queue.filterIndexed { index, _ -> index !in removedIndices }
        originalQueue = queue
        if (queue.none { it.id == requestedNextTrackId }) requestedNextTrackId = null
        removedIndices.asReversed().forEach(player::removeMediaItem)
        if (queue.isEmpty()) player.stop()
        applyPlaybackModes(player)
        persistQueue(null, player.currentMediaItemIndex.coerceAtLeast(0), player.currentPosition, force = true)
        updateState(player)
        AppLogger.i(TAG, "PLAYER_FORGET_UNAVAILABLE_QUEUE removed=${removedIndices.size}")
    }

    private fun pruneSavedQueue(uri: Uri) {
        val prefs = appContextRef?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        val saved = runCatching { JSONArray(prefs.getString(KEY_QUEUE, "[]")) }.getOrNull() ?: return
        val oldIndex = prefs.getInt(KEY_INDEX, 0)
        val retained = (0 until saved.length()).filter { index ->
            val item = saved.optJSONObject(index)
            item != null && item.optString("uri") != uri.toString() && item.optString("id") != uri.toString()
        }
        if (retained.size == saved.length()) return
        val currentRemoved = oldIndex !in retained
        val nextIndex = retained.count { it < oldIndex }.coerceAtMost((retained.size - 1).coerceAtLeast(0))
        val editor = prefs.edit().putString(KEY_QUEUE, JSONArray().apply { retained.forEach { put(saved.get(it)) } }.toString())
            .putInt(KEY_INDEX, nextIndex)
            .putLong(KEY_POSITION, if (currentRemoved) 0L else prefs.getLong(KEY_POSITION, 0L))
        if (retained.none { saved.getJSONObject(it).optString("id") == prefs.getString(KEY_PLAY_NEXT, null) }) {
            editor.remove(KEY_PLAY_NEXT)
        }
        editor.apply()
    }

    fun toggleShuffle() {
        val player = controller ?: return
        shuffleEnabled = !shuffleEnabled
        player.shuffleModeEnabled = shuffleEnabled && requestedNextTrackId == null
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

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (requestedNextTrackId != null &&
                (mediaItem?.mediaId == requestedNextTrackId || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            ) {
                requestedNextTrackId = null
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

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                val player = controller
                if (player != null) {
                    runCatching { updateState(player) }
                    delay(if (isPlaybackActive(player)) 250 else 1000)
                } else {
                    delay(1000)
                }
            }
        }
    }

    private var lastPersistedIndex = -1
    private var lastPersistedQueueSignature = ""
    private var queuePersistenceJob: Job? = null
    private var queuePersistenceGeneration = 0L

    private fun updateState(player: Player) {
        runCatching {
            publishPlaybackControls()
            val index = runCatching {
                if (player.mediaItemCount > 0) player.currentMediaItemIndex else -1
            }.getOrDefault(-1)
            val track = queue.getOrNull(index)
            val trackChanged = track?.id != _state.value.currentTrack?.id
            if (track != null && trackChanged) {
                val originalIndex = originalQueue.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: index
                val currentPos = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
                persistQueue(null, originalIndex, currentPos, force = true)
            }
            val isPlaying = isPlaybackActive(player)
            val posMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            val pausedPositionChanged = !isPlaying && posMs != _state.value.positionMs
            if (isPlaying || _state.value.isPlaying || pausedPositionChanged) {
                persistPlaybackPosition(
                    player,
                    force = (_state.value.isPlaying && !isPlaying) || pausedPositionChanged,
                    positionMs = posMs,
                )
            }
            val durMs = runCatching { player.duration.takeIf { it > 0 } }.getOrNull() ?: track?.durationMs ?: 0L
            val bufMs = runCatching { player.bufferedPosition.coerceAtLeast(0L) }.getOrDefault(0L)

            val nextTrackState = CurrentTrackState(
                currentTrack = track,
                isPlaying = isPlaying,
            )
            if (_currentTrackState.value != nextTrackState) {
                _currentTrackState.value = nextTrackState
            }

            val nextProgressState = PlayerProgressState(
                positionMs = posMs,
                durationMs = durMs,
                bufferedPositionMs = bufMs,
            )
            if (_playerProgressState.value != nextProgressState) {
                _playerProgressState.value = nextProgressState
            }

            _state.value = PlayerUiState(
                currentTrack = track,
                isPlaying = isPlaying,
                positionMs = posMs,
                durationMs = durMs,
                queueSize = queue.size,
                currentIndex = index,
                queue = originalQueue.ifEmpty { queue },
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                playbackSpeed = playbackSpeed,
                sleepTimerMinutes = _state.value.sleepTimerMinutes,
                sleepTimerRemainingSeconds = _state.value.sleepTimerRemainingSeconds,
                sleepTimerEndOfTrack = sleepTimerEndOfTrack,
            )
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
        synchronous: Boolean = false,
    ) {
        val appContext = context?.applicationContext ?: appContextRef ?: return
        val persistedQueue = originalQueue.ifEmpty { queue }.toList()
        val currentSignature = "${persistedQueue.size}:${persistedQueue.firstOrNull()?.id}:${persistedQueue.lastOrNull()?.id}:$shuffleEnabled:${repeatMode.name}"
        val queueChanged = currentSignature != lastPersistedQueueSignature || index != lastPersistedIndex
        if (!queueChanged && !force) return

        lastPersistedQueueSignature = currentSignature
        lastPersistedIndex = index
        val shuffleSnapshot = shuffleEnabled
        val repeatSnapshot = repeatMode.name
        val playNextSnapshot = requestedNextTrackId

        val generation = ++queuePersistenceGeneration
        val writeBlock = {
            val array = JSONArray().apply {
                persistedQueue.forEach { track ->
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
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_QUEUE, array.toString())
                .putInt(KEY_INDEX, index)
                .putLong(KEY_POSITION, positionMs)
                .putBoolean(KEY_SHUFFLE, shuffleSnapshot)
                .putString(KEY_REPEAT_MODE, repeatSnapshot)
                .putString(KEY_PLAY_NEXT, playNextSnapshot)
                .apply()
        }

        if (synchronous) {
            queuePersistenceGeneration++
            val previousWrite = queuePersistenceJob
            queuePersistenceJob = null
            runBlocking(Dispatchers.IO) {
                previousWrite?.join()
                val editor = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                val array = JSONArray().apply {
                    persistedQueue.forEach { track ->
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
                    .putInt(KEY_INDEX, index)
                    .putLong(KEY_POSITION, positionMs)
                    .putBoolean(KEY_SHUFFLE, shuffleSnapshot)
                    .putString(KEY_REPEAT_MODE, repeatSnapshot)
                    .putString(KEY_PLAY_NEXT, playNextSnapshot)
                    .commit()
            }
        } else {
            val previousWrite = queuePersistenceJob
            queuePersistenceJob = scope.launch(Dispatchers.IO) {
                try {
                    previousWrite?.join()
                    if (generation != queuePersistenceGeneration) return@launch
                    writeBlock()
                    if (generation == queuePersistenceGeneration) {
                        lastPersistedQueueSignature = currentSignature
                        lastPersistedIndex = index
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    AppLogger.w(TAG, "queue persistence failed: ${failure.message}")
                }
            }
        }
    }

    private fun persistPlaybackPosition(
        player: Player,
        force: Boolean = false,
        positionMs: Long = player.currentPosition,
        synchronous: Boolean = false,
    ) {
        val context = appContextRef ?: return
        if (player.mediaItemCount == 0) return
        val index = player.currentMediaItemIndex
        val track = queue.getOrNull(index) ?: return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastProgressPersistElapsedMs < 5_000L) return

        val originalIndex = originalQueue.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: index
        // Update only the cursor: the potentially large JSON queue is unchanged.
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_INDEX, originalIndex)
            .putLong(KEY_POSITION, positionMs.coerceAtLeast(0L))
        if (synchronous) editor.commit() else editor.apply()
        lastProgressPersistElapsedMs = now
    }

    private fun persistPlaybackModes() {
        val appContext = appContextRef ?: return
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHUFFLE, shuffleEnabled)
            .putString(KEY_REPEAT_MODE, repeatMode.name)
            .putString(KEY_PLAY_NEXT, requestedNextTrackId)
            .apply()
    }

    @Volatile
    private var appContextRef: Context? = null

    private fun restoreQueue(context: Context, player: MediaController) {
        appContextRef = context.applicationContext
        if (player.mediaItemCount > 0) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val restored = runCatching {
            val array = JSONArray(prefs.getString(KEY_QUEUE, "[]") ?: "[]")
            buildList {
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
        }.getOrDefault(emptyList())
        if (restored.isEmpty()) return
        originalQueue = restored
        shuffleEnabled = prefs.getBoolean(KEY_SHUFFLE, false)
        repeatMode = runCatching {
            RepeatMode.valueOf(prefs.getString(KEY_REPEAT_MODE, RepeatMode.OFF.name) ?: RepeatMode.OFF.name)
        }.getOrDefault(RepeatMode.OFF)
        publishPlaybackControls()
        queue = restored
        requestedNextTrackId = prefs.getString(KEY_PLAY_NEXT, null)?.takeIf { id -> restored.any { it.id == id } }
        val index = prefs.getInt(KEY_INDEX, 0).coerceIn(0, restored.lastIndex)
        val position = prefs.getLong(KEY_POSITION, 0L).coerceAtLeast(0L)
        applyPlaybackModes(player)
        player.setMediaItems(queue.map { toMediaItem(it, context.applicationContext) }, index, position)
        player.prepare()
        AppLogger.i(TAG, "PLAYER_QUEUE_RESTORED queue=${restored.size} index=$index positionMs=$position shuffle=$shuffleEnabled repeat=$repeatMode")
    }

    private fun applyPlaybackModes(player: Player) {
        player.shuffleModeEnabled = shuffleEnabled && requestedNextTrackId == null
        player.setPlaybackSpeed(playbackSpeed)
        player.repeatMode = when (repeatMode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

}
