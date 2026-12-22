package com.gxbriel.soundo.library

import com.gxbriel.soundo.playback.PlayableTrack

/** A single publication of the visible rows and their matching playback queue. */
internal data class LibraryTrackProjection(
    val tracks: List<TrackUiModel>,
    val playable: List<PlayableTrack>,
)

internal fun projectLibraryTracks(tracks: List<TrackUiModel>): LibraryTrackProjection =
    LibraryTrackProjection(tracks, tracks.map { it.toPlayableTrack() })

/** A retained asynchronous result must never outlive permission to display it. */
internal fun accessibleDeviceTracks(
    tracks: List<TrackUiModel>,
    audioAccessGranted: Boolean,
    deviceAudioEnabled: Boolean,
): List<TrackUiModel> = if (audioAccessGranted && deviceAudioEnabled) tracks else emptyList()
