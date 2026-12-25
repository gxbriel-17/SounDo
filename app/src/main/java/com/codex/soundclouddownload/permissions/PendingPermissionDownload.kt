package com.gxbriel.soundo.permissions

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.TrackSearchResult
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

enum class PermissionDownloadActionType {
    QUICK_TRACK,
    TRACK_CARD,
    PLAYLIST,
    RETRY_PLAYLIST,
}

data class PendingPermissionDownloadAction(
    val id: String,
    val type: PermissionDownloadActionType,
    val url: String,
    val sourceId: String? = null,
    val formatKey: String? = null,
    val searchResult: TrackSearchResult? = null,
) {
    companion object {
        fun create(
            type: PermissionDownloadActionType,
            url: String,
            sourceId: String? = null,
            formatKey: String? = null,
            searchResult: TrackSearchResult? = null,
        ) = PendingPermissionDownloadAction(
            id = UUID.randomUUID().toString(),
            type = type,
            url = url,
            sourceId = sourceId,
            formatKey = formatKey,
            searchResult = searchResult,
        )
    }
}

/** Saved state plus an atomic claim prevent permission callbacks and recreation from starting twice. */
internal class PendingPermissionActionStateMachine(
    private val savedState: SavedStateHandle,
    private val processToken: String,
) {
    fun current(): PendingPermissionDownloadAction? {
        val id = savedState.get<String>(KEY_ID) ?: return null
        val type = savedState.get<String>(KEY_TYPE)
            ?.let { runCatching { PermissionDownloadActionType.valueOf(it) }.getOrNull() }
            ?: return null.also { clear() }
        val url = savedState.get<String>(KEY_URL)?.takeIf(String::isNotBlank)
            ?: return null.also { clear() }
        val source = savedState.get<String>(KEY_SEARCH_SOURCE)?.let { runCatching { SearchSource.valueOf(it) }.getOrNull() }
        val result = source?.let {
            TrackSearchResult(savedState.get<String>(KEY_SOURCE_ID).orEmpty(), it,
                savedState.get<String>(KEY_TITLE).orEmpty(), savedState.get<String>(KEY_ARTIST).orEmpty(),
                savedState.get<Long>(KEY_DURATION), savedState.get<String>(KEY_ARTWORK), url,
                downloadUrl = savedState.get<String>(KEY_DOWNLOAD_URL))
        }
        return PendingPermissionDownloadAction(
            id = id,
            type = type,
            url = url,
            sourceId = savedState.get(KEY_SOURCE_ID),
            formatKey = savedState.get(KEY_FORMAT_KEY),
            searchResult = result,
        )
    }

    fun enqueue(action: PendingPermissionDownloadAction): Boolean {
        if (current() != null) return false
        savedState[KEY_ID] = action.id
        savedState[KEY_TYPE] = action.type.name
        savedState[KEY_URL] = action.url
        savedState[KEY_SOURCE_ID] = action.sourceId
        savedState[KEY_FORMAT_KEY] = action.formatKey
        val result = action.searchResult
        savedState[KEY_SEARCH_SOURCE] = result?.source?.name
        savedState[KEY_TITLE] = result?.title
        savedState[KEY_ARTIST] = result?.artist
        savedState[KEY_DURATION] = result?.durationMs
        savedState[KEY_ARTWORK] = result?.artworkUrl
        savedState[KEY_DOWNLOAD_URL] = result?.downloadUrl
        savedState[KEY_PHASE] = PHASE_WAITING
        savedState[KEY_OWNER] = null
        return true
    }

    fun claim(storageGranted: Boolean): PendingPermissionDownloadAction? {
        if (!storageGranted) return null
        val action = current() ?: return null
        val phase = savedState.get<String>(KEY_PHASE)
        val owner = savedState.get<String>(KEY_OWNER)
        if (phase == PHASE_RUNNING && owner == processToken) return null

        savedState[KEY_PHASE] = PHASE_RUNNING
        savedState[KEY_OWNER] = processToken
        return action
    }

    fun finish(actionId: String): Boolean {
        if (savedState.get<String>(KEY_ID) != actionId) return false
        clear()
        return true
    }

    fun release(actionId: String): Boolean {
        if (savedState.get<String>(KEY_ID) != actionId) return false
        savedState[KEY_PHASE] = PHASE_WAITING
        savedState[KEY_OWNER] = null
        return true
    }

    fun cancel() = clear()

    private fun clear() {
        listOf(KEY_ID, KEY_TYPE, KEY_URL, KEY_SOURCE_ID, KEY_FORMAT_KEY, KEY_PHASE, KEY_OWNER,
            KEY_SEARCH_SOURCE, KEY_TITLE, KEY_ARTIST, KEY_DURATION, KEY_ARTWORK, KEY_DOWNLOAD_URL)
            .forEach { savedState.remove<Any?>(it) }
    }

    private companion object {
        const val KEY_ID = "permission_download.id"
        const val KEY_TYPE = "permission_download.type"
        const val KEY_URL = "permission_download.url"
        const val KEY_SOURCE_ID = "permission_download.source_id"
        const val KEY_FORMAT_KEY = "permission_download.format_key"
        const val KEY_SEARCH_SOURCE = "permission_download.search_source"
        const val KEY_TITLE = "permission_download.title"
        const val KEY_ARTIST = "permission_download.artist"
        const val KEY_DURATION = "permission_download.duration"
        const val KEY_ARTWORK = "permission_download.artwork"
        const val KEY_DOWNLOAD_URL = "permission_download.download_url"
        const val KEY_PHASE = "permission_download.phase"
        const val KEY_OWNER = "permission_download.owner"
        const val PHASE_WAITING = "waiting"
        const val PHASE_RUNNING = "running"
    }
}

class PermissionActionViewModel(
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val processToken = UUID.randomUUID().toString()
    private val stateMachine = PendingPermissionActionStateMachine(savedState, processToken)
    private val _pendingAction = MutableStateFlow(stateMachine.current())
    val pendingAction: StateFlow<PendingPermissionDownloadAction?> = _pendingAction.asStateFlow()
    private var executionJob: Job? = null

    @Synchronized
    fun enqueue(action: PendingPermissionDownloadAction): Boolean {
        if (!stateMachine.enqueue(action)) return false
        _pendingAction.value = action
        return true
    }

    @Synchronized
    fun runWhenStorageGranted(
        storageGranted: Boolean,
        execute: suspend (PendingPermissionDownloadAction) -> Unit,
    ): Boolean {
        val action = stateMachine.claim(storageGranted) ?: return false
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                execute(action)
            } catch (cancelled: CancellationException) {
                stateMachine.release(action.id)
                _pendingAction.value = stateMachine.current()
                throw cancelled
            } catch (failure: Throwable) {
                stateMachine.finish(action.id)
                _pendingAction.value = stateMachine.current()
                throw failure
            }
            stateMachine.finish(action.id)
            _pendingAction.value = stateMachine.current()
        }
        executionJob = job
        job.start()
        return true
    }

    @Synchronized
    fun cancelPendingAction() {
        executionJob?.cancel()
        executionJob = null
        stateMachine.cancel()
        _pendingAction.value = null
    }
}
