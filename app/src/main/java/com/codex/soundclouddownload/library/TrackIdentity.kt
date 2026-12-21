package com.gxbriel.soundo.library

private val trackCopySuffix = Regex("\\s+\\(\\d+\\)$")

internal fun normalizedTrackIdentityTitle(title: String): String =
    title.replace(trackCopySuffix, "").trim().lowercase()

internal fun normalizedTrackIdentityArtist(artist: String): String = artist.trim().lowercase()

internal fun trackIdentityKey(title: String, artist: String): String =
    "${normalizedTrackIdentityTitle(title)}|${normalizedTrackIdentityArtist(artist)}"

data class TrackIdentityCandidate(val id: String, val title: String, val artist: String)
