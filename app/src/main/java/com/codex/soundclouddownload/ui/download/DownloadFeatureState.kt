package com.gxbriel.soundo

import androidx.compose.runtime.*
import com.gxbriel.soundo.backend.*
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow

internal object DownloadSearchState {
    var input by mutableStateOf("")
    var hasSubmittedSearch by mutableStateOf(false)
}

internal class DownloadSearchResultsState {
    var searchResults by mutableStateOf<List<TrackSearchResult>>(emptyList())
    var providerOutcomes by mutableStateOf<Map<SearchSource, ProviderSearchOutcome>>(emptyMap())
    var isResolving by mutableStateOf(false)
    var resolveJob: kotlinx.coroutines.Job? = null

    fun clearResults() {
        val job = resolveJob
        resolveJob = null
        job?.cancel()
        searchResults = emptyList()
        providerOutcomes = emptyMap()
        isResolving = false
        DownloadSearchState.hasSubmittedSearch = false
    }
}

internal object PlaylistScreenState {
    var playlistQueue by mutableStateOf<PlaylistQueue?>(null)
    var playlistItems by mutableStateOf<List<TrackQueueItem>>(emptyList())
    var requestedSessionId by mutableStateOf<String?>(null)

    fun closePreviewIfIdle(id: String) {
        if (!SingleDownloadState.isDownloading && (playlistQueue?.sourceUrl ?: playlistQueue?.title) == id) {
            playlistQueue = null
            playlistItems = emptyList()
            DownloadSearchState.hasSubmittedSearch = false
        }
    }
}

internal object SingleDownloadState {
    var metadata by mutableStateOf<SoundCloudMetadata?>(null)
    var selectedFormat by mutableIntStateOf(0)
    val progress = MutableStateFlow(DownloadProgress())
    var isDownloading by mutableStateOf(false)
    var isPaused by mutableStateOf(false)
    var downloadedResult by mutableStateOf<DownloadResult?>(null)
    var quickQueueIds by mutableStateOf(setOf<String>())
    var activeSingleDownloadKeys by mutableStateOf(setOf<String>())
    var completedSingleDownloads by mutableStateOf<Map<String, DownloadResult>>(emptyMap())

    fun singleDownloadKeys(trackId: String?, vararg urls: String?): Set<String> = buildSet {
        addAll(SingleDownloadIdentity.keys(trackId, *urls))
    }

    fun isSingleDownloadActive(keys: Set<String>): Boolean =
        SingleDownloadIdentity.intersects(activeSingleDownloadKeys, keys)

    fun completedSingleDownload(keys: Set<String>): DownloadResult? =
        keys.firstNotNullOfOrNull(completedSingleDownloads::get)

    fun beginSingleDownload(keys: Set<String>): Boolean {
        if (isDownloading || keys.isEmpty()) return false
        activeSingleDownloadKeys = keys
        isDownloading = true
        progress.value = DownloadProgress(
            trackId = keys.firstOrNull { it.startsWith("id:") }?.removePrefix("id:"),
            phase = DownloadPhase.PREPARING,
        )
        return true
    }

    fun addActiveSingleDownloadKeys(keys: Set<String>) {
        activeSingleDownloadKeys = activeSingleDownloadKeys + keys
    }

    fun rememberCompletedSingleDownload(keys: Set<String>, result: DownloadResult) {
        completedSingleDownloads = CompletedSingleDownloadCache.remember(completedSingleDownloads, keys, result)
    }

    fun forgetDeletedTrack(trackUri: String) {
        completedSingleDownloads = CompletedSingleDownloadCache.withoutIdentity(completedSingleDownloads, trackUri) { it.uri.toString() }
    }

    fun clearCompletedSingleDownloads() {
        completedSingleDownloads = emptyMap()
    }

    fun quickDownloadKeys(result: TrackSearchResult): Set<String> =
        SingleDownloadIdentity.keys(result.id, result.canonicalUrl)

    fun finishSingleDownload() {
        activeSingleDownloadKeys = emptySet()
        isDownloading = false
    }
}

internal object DownloadUiState {
    var error by mutableStateOf<String?>(null)
    var pendingSharedUrl by mutableStateOf<String?>(null)

    fun receiveSharedUrl(url: String) {
        DownloadSearchState.input = url
        pendingSharedUrl = url
    }
}

internal object DownloadWorkScope {
    val scope = MainScope()
}
