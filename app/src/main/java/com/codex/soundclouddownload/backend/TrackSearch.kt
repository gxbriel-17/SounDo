package com.gxbriel.soundo.backend

import androidx.compose.runtime.Immutable

enum class SearchSource { SOUNDCLOUD, RUTUBE, HITMO, MUZOFOND, LMUSIC, ZVYKI }

@Immutable
data class TrackSearchResult(
    val id: String,
    val source: SearchSource,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val artworkUrl: String?,
    val canonicalUrl: String,
)

enum class SearchStatus { IDLE, SEARCHING, PARTIAL_RESULTS, RESULTS, EMPTY, ERROR }
enum class QuickDownloadStatus { QUEUED, DOWNLOADING, DONE, ERROR }

@Immutable
data class TrackSearchState(
    val query: String = "",
    val status: SearchStatus = SearchStatus.IDLE,
    val results: List<TrackSearchResult> = emptyList(),
    val soundCloudLoading: Boolean = false,
    val error: String? = null,
    val downloadStates: Map<String, QuickDownloadStatus> = emptyMap(),
    val quickQueue: List<TrackSearchResult> = emptyList(),
)
