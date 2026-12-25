package com.gxbriel.soundo.backend

import androidx.compose.runtime.Immutable

enum class SearchSource { SOUNDCLOUD, RUTUBE, HITMO, MUZOFOND, LMUSIC, ZVYKI }

enum class ProviderStatus {
    SEARCHING,
    SUCCESS,
    EMPTY,
    FAILED,
    TIMEOUT,
    RATE_LIMITED,
    DISABLED,
    CANCELLED,
}

@Immutable
data class TrackSourceOption(
    val id: String,
    val source: SearchSource,
    val canonicalUrl: String,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
    val bitrateKbps: Int? = null,
    val downloadUrl: String? = null,
)

@Immutable
data class TrackSearchResult(
    val id: String,
    val source: SearchSource,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val artworkUrl: String?,
    val canonicalUrl: String,
    val description: String? = null,
    val genre: String? = null,
    val isrc: String? = null,
    val labelName: String? = null,
    val albumTitle: String? = null,
    val officialArtist: String? = null,
    val verified: Boolean = false,
    val playbackCount: Long = 0L,
    val likesCount: Long = 0L,
    val followersCount: Long = 0L,
    val bitrateKbps: Int? = null,
    val containsMusic: Boolean? = null,
    val uploaderName: String? = null,
    val uploaderId: String? = null,
    val releaseDate: String? = null,
    val explicitContent: Boolean? = null,
    val metadataOrigin: String? = null,
    val category: String? = null,
    val downloadUrl: String? = null,
    val alternativeSources: List<TrackSourceOption> = emptyList(),
) {
    fun primarySourceOption(): TrackSourceOption =
        alternativeSources.firstOrNull() ?: TrackSourceOption(
            id = id,
            source = source,
            canonicalUrl = canonicalUrl,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            bitrateKbps = bitrateKbps,
            downloadUrl = downloadUrl,
        )

    fun withSelectedSource(option: TrackSourceOption): TrackSearchResult =
        copy(
            id = option.id,
            source = option.source,
            canonicalUrl = option.canonicalUrl,
            durationMs = option.durationMs,
            artworkUrl = option.artworkUrl ?: artworkUrl,
            bitrateKbps = option.bitrateKbps,
            downloadUrl = option.downloadUrl,
        )
}

@Immutable
data class ProviderSearchOutcome(
    val source: SearchSource,
    val results: List<TrackSearchResult> = emptyList(),
    val status: ProviderStatus,
    val latencyMs: Long = 0L,
    val error: String? = null,
    val hasMore: Boolean = false,
    val candidateCount: Int = results.size,
    val uniqueCount: Int = 0,
    val duplicateCount: Int = 0,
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
    val providerOutcomes: Map<SearchSource, ProviderSearchOutcome> = emptyMap(),
)
