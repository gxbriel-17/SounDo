package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.TrackSearchResult

data class PublisherMetadata(
    val artist: String? = null,
    val albumTitle: String? = null,
    val isrc: String? = null,
    val releaseTitle: String? = null,
    val cLine: String? = null,
    val pLine: String? = null,
    val containsMusic: Boolean? = null,
)

data class SoundCloudSearchUser(
    val id: String,
    val username: String,
    val fullName: String? = null,
    val permalink: String? = null,
    val permalinkUrl: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val followersCount: Long = 0L,
    val trackCount: Int = 0,
    val description: String? = null,
)

data class SoundCloudTranscodingFormat(
    val protocol: String = "progressive",
    val mimeType: String = "audio/mpeg",
)

data class SoundCloudTranscoding(
    val url: String,
    val preset: String = "mp3_0_0",
    val durationMs: Long? = null,
    val snipped: Boolean = false,
    val format: SoundCloudTranscodingFormat = SoundCloudTranscodingFormat(),
    val quality: String = "sq",
)

data class SoundCloudMedia(
    val transcodings: List<SoundCloudTranscoding> = emptyList(),
)

data class SoundCloudSearchTrack(
    val id: String,
    val title: String,
    val uploader: SoundCloudSearchUser? = null,
    val canonicalUrl: String,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
    val description: String? = null,
    val publisherMetadata: PublisherMetadata? = null,
    val genre: String? = null,
    val playbackCount: Long = 0L,
    val likesCount: Long = 0L,
    val repostsCount: Long = 0L,
    val commentCount: Long = 0L,
    val labelName: String? = null,
    val isExplicit: Boolean = false,
    val trackAuth: String? = null,
    val media: SoundCloudMedia? = null,
    val waveformUrl: String? = null,
    val access: String? = null,
    val source: SearchSource = SearchSource.SOUNDCLOUD,
    val bitrateKbps: Int? = null,
) {
    fun toTrackSearchResult(): TrackSearchResult {
        val displayArtist = uploader?.username
            ?.ifBlank { publisherMetadata?.artist }
            ?: publisherMetadata?.artist
            ?: "Музыка"

        return TrackSearchResult(
            id = id,
            source = source,
            title = title.ifBlank { "Трек" },
            artist = displayArtist,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            canonicalUrl = canonicalUrl,
            description = description,
            genre = genre,
            isrc = publisherMetadata?.isrc,
            labelName = labelName,
            albumTitle = publisherMetadata?.albumTitle,
            officialArtist = publisherMetadata?.artist,
            verified = uploader?.verified == true,
            playbackCount = playbackCount,
            likesCount = likesCount,
            followersCount = uploader?.followersCount ?: 0L,
            bitrateKbps = bitrateKbps,
            containsMusic = publisherMetadata?.containsMusic,
            uploaderName = uploader?.username,
            uploaderId = uploader?.id,
            explicitContent = isExplicit,
            metadataOrigin = "SoundCloud",
        )
    }
}

data class CandidateSignals(
    val stringSimilarity: Float = 0.0f,
    val exactMatch: Boolean = false,
    val tokenCoverage: Float = 0.0f,
    val verifiedBonus: Float = 0.0f,
    val cappedFollowersScore: Float = 0.0f,
    val hasTracksBonus: Float = 0.0f,
    val publisherConsistencyScore: Float = 0.0f,
    val rawScore: Float = 0.0f,
)

data class ArtistResolution(
    val candidateUser: SoundCloudSearchUser?,
    val confidence: Float,
    val signals: CandidateSignals,
    val notes: List<String> = emptyList(),
) {
    val isConfident: Boolean get() = candidateUser != null && confidence >= 0.55f
    val isHighConfidence: Boolean get() = candidateUser != null && confidence >= 0.75f
}

data class ReleaseConfidence(
    val score: Float,
    val signals: List<String>,
)

data class RankedCandidate(
    val track: SoundCloudSearchTrack,
    val queryRelevance: Float,
    val artistAffinity: Float,
    val releaseConfidence: Float,
    val metadataQuality: Float,
    val cappedPopularity: Float,
    val variantScoreDelta: Float,
    val noisePenalty: Float,
    val finalScore: Float,
    val debugSignals: List<String> = emptyList(),
)
