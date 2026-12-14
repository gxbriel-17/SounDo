package com.gxbriel.soundo.backend.hitmo

import com.gxbriel.soundo.backend.AppLogger
import org.json.JSONObject

object HitmoHtmlParser {
    private const val TAG = "HitmoHtmlParser"

    // Primary pattern matching individual track container
    private val TRACK_ITEM_REGEX = Regex(
        """<li class="tracks__item track.*?(?=</li>|<li class="tracks__item)""",
        RegexOption.DOT_MATCHES_ALL
    )

    // Full download link inside container (priority over /get/cuts/)
    private val FULL_MUSIC_LINK_REGEX = Regex(
        """href="(/get/music/[^"]+\.mp3)"""",
        RegexOption.IGNORE_CASE
    )

    private val GENERIC_DOWNLOAD_LINK_REGEX = Regex(
        """<a\b(?=[^>]*\bclass="[^"]*track__download-btn[^"]*")(?=[^>]*\bhref="([^"]+)")[^>]*>""",
        RegexOption.IGNORE_CASE
    )

    private val TITLE_REGEX = Regex(
        """<div class="track__title">\s*([^<]+)\s*</div>"""
    )

    private val ARTIST_REGEX = Regex(
        """<div class="track__desc">\s*([^<]+)\s*</div>"""
    )

    private val DURATION_REGEX = Regex(
        """<div class="track__fulltime">\s*([0-9:]+)\s*</div>"""
    )

    private val COVER_IMG_REGEX = Regex(
        """<div class="track__img"[^>]*style="[^"]*url\('?([^'\)"]+)'?\)"""
    )

    private val SONG_PAGE_LINK_REGEX = Regex(
        """href="(/song/[0-9]+)""""
    )

    private val MUSMETA_REGEX = Regex(
        """data-musmeta='([^']+)'"""
    )

    fun parseSearchPage(html: String, baseHost: String = "https://eu.hitmoz.com"): List<HitmoTrack> {
        if (html.isBlank()) return emptyList()

        val results = mutableListOf<HitmoTrack>()
        val seenTrackIds = mutableSetOf<String>()

        try {
            val items = TRACK_ITEM_REGEX.findAll(html)
            for (match in items) {
                val blockHtml = match.value
                val track = parseTrackContainer(blockHtml, baseHost)
                if (track != null && seenTrackIds.add(track.id)) {
                    results.add(track)
                }
            }

            // Fallback: If container regex yielded nothing, try standalone musmeta
            if (results.isEmpty()) {
                val metaMatches = MUSMETA_REGEX.findAll(html)
                for (match in metaMatches) {
                    val jsonStr = match.groupValues[1].trim()
                    val track = parseMusmetaJson(jsonStr, baseHost)
                    if (track != null && seenTrackIds.add(track.id)) {
                        results.add(track)
                    }
                }
            }

            AppLogger.d(TAG, "Parsed ${results.size} tracks from Hitmo HTML (baseHost=$baseHost)")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Error parsing Hitmo search HTML: ${t.message}", t)
        }

        return results
    }

    fun parseSingleTrackPage(html: String, pageUrl: String, baseHost: String = "https://eu.hitmoz.com"): HitmoTrack? {
        val tracks = parseSearchPage(html, baseHost)
        return tracks.firstOrNull()?.copy(sourcePageUrl = pageUrl)
    }

    private fun parseTrackContainer(blockHtml: String, baseHost: String): HitmoTrack? {
        return runCatching {
            // 1. JSON metadata backup if present
            val musmetaJson = MUSMETA_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.let { rawJson ->
                runCatching { JSONObject(rawJson) }.getOrNull()
            }

            // 2. Extract DOM fields
            val domTitle = TITLE_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()
            val domArtist = ARTIST_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()
            val domDurationStr = DURATION_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()
            val domCover = COVER_IMG_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()
            val domSongPage = SONG_PAGE_LINK_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()

            // 3. Priority for full /get/music/... download link over preview /get/cuts/
            val fullMusicLink = FULL_MUSIC_LINK_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()
                ?.takeUnless(::isPreviewAudioUrl)
                ?: GENERIC_DOWNLOAD_LINK_REGEX.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()
                    ?.takeUnless(::isPreviewAudioUrl)
                ?: musmetaJson?.optString("url")?.takeIf { it.isNotBlank() && !isPreviewAudioUrl(it) }

            val title = cleanHtmlEntities(domTitle ?: musmetaJson?.optString("title").orEmpty())
            val artist = cleanHtmlEntities(domArtist ?: musmetaJson?.optString("artist").orEmpty())

            if (title.isBlank() || artist.isBlank() || fullMusicLink.isNullOrBlank()) {
                return null
            }

            val normalizedDownloadUrl = normalizeUrl(fullMusicLink, baseHost) ?: return null
            val rawCover = domCover ?: musmetaJson?.optString("img")
            val normalizedArtworkUrl = normalizeUrl(rawCover, baseHost)

            val rawId = musmetaJson?.optString("id") ?: domSongPage?.substringAfterLast("/") ?: extractIdFromUrl(normalizedDownloadUrl)
            val trackId = cleanId(rawId)

            val durationMs = parseDurationToMs(domDurationStr)

            val normalizedSongPage = domSongPage?.let { normalizeUrl(it, baseHost) }
                ?: deriveSongPageUrl(trackId, baseHost)

            HitmoTrack(
                id = trackId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                artworkUrl = normalizedArtworkUrl,
                downloadUrl = normalizedDownloadUrl,
                sourcePageUrl = normalizedSongPage,
            )
        }.getOrNull()
    }

    private fun parseMusmetaJson(jsonStr: String, baseHost: String): HitmoTrack? {
        return runCatching {
            val json = JSONObject(jsonStr)
            val title = json.optString("title").trim()
            val artist = json.optString("artist").trim()
            val rawUrl = json.optString("url").trim()
            val rawImg = json.optString("img").trim()
            val jsonId = json.optString("id").trim()

            if (title.isBlank() || artist.isBlank() || rawUrl.isBlank() || isPreviewAudioUrl(rawUrl)) {
                return null
            }

            val normalizedDownloadUrl = normalizeUrl(rawUrl, baseHost) ?: return null
            val normalizedArtworkUrl = normalizeUrl(rawImg, baseHost)
            val trackId = cleanId(jsonId.ifBlank { extractIdFromUrl(normalizedDownloadUrl) })

            HitmoTrack(
                id = trackId,
                title = cleanHtmlEntities(title),
                artist = cleanHtmlEntities(artist),
                durationMs = null,
                artworkUrl = normalizedArtworkUrl,
                downloadUrl = normalizedDownloadUrl,
                sourcePageUrl = deriveSongPageUrl(trackId, baseHost),
            )
        }.getOrNull()
    }

    fun normalizeUrl(raw: String?, baseHost: String): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim().replace("\\/", "/")

        // Reject unsafe schemes
        val lower = trimmed.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("data:") ||
            lower.startsWith("file:") || lower.startsWith("intent:")
        ) {
            return null
        }

        return when {
            trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true) -> {
                trimmed
            }
            trimmed.startsWith("//") -> {
                "https:$trimmed"
            }
            trimmed.startsWith("/") -> {
                val cleanBase = baseHost.removeSuffix("/")
                "$cleanBase$trimmed"
            }
            else -> {
                val cleanBase = baseHost.removeSuffix("/")
                "$cleanBase/$trimmed"
            }
        }
    }

    fun isPreviewAudioUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.contains("/get/cuts/", ignoreCase = true) || url.contains("/preview/", ignoreCase = true)
    }

    fun parseDurationToMs(durationStr: String?): Long? {
        if (durationStr.isNullOrBlank()) return null
        val parts = durationStr.trim().split(":")
        return runCatching {
            when (parts.size) {
                2 -> {
                    val minutes = parts[0].toLong()
                    val seconds = parts[1].toLong()
                    (minutes * 60 + seconds) * 1000L
                }
                3 -> {
                    val hours = parts[0].toLong()
                    val minutes = parts[1].toLong()
                    val seconds = parts[2].toLong()
                    (hours * 3600 + minutes * 60 + seconds) * 1000L
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun cleanId(id: String): String {
        return id.removePrefix("track-id-").removePrefix("track_").trim().ifBlank {
            System.currentTimeMillis().toString()
        }
    }

    private fun extractIdFromUrl(url: String): String {
        val fileName = url.substringAfterLast("/").substringBeforeLast(".")
        val digitsAtEnd = Regex("""_([0-9]{6,10})$""").find(fileName)?.groupValues?.getOrNull(1)
        if (!digitsAtEnd.isNullOrBlank()) return digitsAtEnd

        val parts = url.split("/")
        val digitPart = parts.find { it.length in 6..10 && it.all { c -> c.isDigit() } }
        if (digitPart != null) return digitPart

        return fileName.hashCode().toString()
    }

    private fun deriveSongPageUrl(trackId: String, baseHost: String): String? {
        if (trackId.all { it.isDigit() } && trackId.length in 6..10) {
            val cleanBase = baseHost.removeSuffix("/")
            return "$cleanBase/song/$trackId"
        }
        return null
    }

    private fun cleanHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .trim()
    }
}
