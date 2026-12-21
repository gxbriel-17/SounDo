package com.gxbriel.soundo.playback

import android.net.Uri

internal fun projectQueueArtwork(
    queue: List<PlayableTrack>,
    artworks: Map<String, Uri>,
): Pair<List<PlayableTrack>, List<Int>> {
    val changed = mutableListOf<Int>()
    val updated = queue.mapIndexed { index, track ->
        val artwork = artworks[track.id]
        if (artwork != null && artwork != track.artworkUri) {
            changed.add(index)
            track.copy(artworkUri = artwork)
        } else track
    }
    return updated to changed
}
