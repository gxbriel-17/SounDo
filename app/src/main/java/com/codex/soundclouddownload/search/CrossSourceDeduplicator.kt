package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.TrackSourceOption
import kotlin.math.abs

object CrossSourceDeduplicator {

    data class DedupIdentity(
        val compactArtist: String,
        val compactTitle: String,
        val titlePrefixArtist: String,
        val distinctVariants: Set<VariantCategory>,
        val durationMs: Long?,
        val durationSeconds: Long?,
        val normalizedUrl: String,
        val sourceIdKey: String,
        val isrc: String?,
        val isPlaceholderArtist: Boolean,
        val latinTitle: String,
        val latinArtist: String,
    )

    private val TITLE_CLEANUP_REGEX = Regex(
        """\b(official\s*audio|official\s*video|music\s*video|клип|lyrics|lyric\s*video|премьера|audio|single|hq|hd|remastered)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val TRACKING_PARAM_REGEX = Regex("""^(utm_[a-z0-9_]+|si|fbclid|gclid|yclid)$""", RegexOption.IGNORE_CASE)

    private val PLACEHOLDER_ARTISTS = setOf(
        "muzofond",
        "lmusic",
        "zvyki",
        "hitmo",
        "rutube",
        "музыка",
        "исполнитель",
        "unknown",
        "unknownartist",
    )

    private val NON_DISTINCT_VARIANTS = setOf(
        VariantCategory.OFFICIAL_AUDIO,
        VariantCategory.OFFICIAL_VIDEO,
        VariantCategory.LYRICS,
    )

    private fun isAudioCatalogSource(source: SearchSource): Boolean = source != SearchSource.RUTUBE

    fun normalizeCanonicalUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return ""
        val noFragment = trimmed.substringBefore('#')
        val qIdx = noFragment.indexOf('?')
        val base = if (qIdx >= 0) noFragment.substring(0, qIdx) else noFragment
        val query = if (qIdx >= 0) noFragment.substring(qIdx + 1) else ""
        val normalizedBase = base
            .replaceFirst(Regex("""^http://""", RegexOption.IGNORE_CASE), "https://")
            .replaceFirst(Regex("""^(https://)www\.""", RegexOption.IGNORE_CASE), "$1")
            .trimEnd('/')
        if (query.isBlank()) return normalizedBase
        val keptParams = query.split('&')
            .filter { it.isNotBlank() && !TRACKING_PARAM_REGEX.matches(it.substringBefore('=')) }
        return if (keptParams.isEmpty()) normalizedBase else "$normalizedBase?${keptParams.joinToString("&")}"
    }

    fun cleanCanonicalTitle(title: String): String {
        // Strip out noise words (official audio, clip, lyric video, hd)
        var clean = TITLE_CLEANUP_REGEX.replace(title, " ")
        clean = clean.replace(Regex("""\[\s*\]|\(\s*\)"""), " ")
        // Also if title is in format "Artist - Track", extract the track part
        if (clean.contains(" - ") || clean.contains(" — ") || clean.contains(" – ")) {
            val parts = clean.split(Regex("""\s+[-—–]\s+"""), limit = 2)
            if (parts.size == 2 && parts[1].isNotBlank()) {
                clean = parts[1]
            }
        }
        return TextNormalizer.normalizeForComparison(clean)
    }

    private fun latinKey(text: String): String {
        val normalized = TextNormalizer.normalizeForComparison(text)
        val cyrillic = normalized.any { it in 'Ѐ'..'ӿ' }
        return TextNormalizer.compact(if (cyrillic) TextNormalizer.transliterate(normalized) else normalized)
    }

    private fun latinMatch(a: String, b: String): Boolean =
        a.isNotBlank() && b.isNotBlank() && (a == b ||
            (minOf(a.length, b.length) >= 8 && TextNormalizer.similarity(a, b) >= 0.90f))

    fun deriveIdentity(track: TrackSearchResult): DedupIdentity {
        val cleanTitle = cleanCanonicalTitle(track.title)
        val rawArtist = track.officialArtist?.takeIf { it.isNotBlank() } ?: track.artist
        val cleanArtist = TextNormalizer.compact(rawArtist)
        val compactTitle = TextNormalizer.compact(cleanTitle)
        val titlePrefixArtist = if (track.title.contains(" - ") || track.title.contains(" — ") || track.title.contains(" – ")) {
            val prefix = track.title.split(Regex("""\s+[-—–]\s+"""), limit = 2).firstOrNull().orEmpty()
            TextNormalizer.compact(prefix)
        } else {
            ""
        }
        val durMs = track.durationMs?.takeIf { it > 0L }
        val durSec = durMs?.let { it / 1000L }
        val distinctVariants = VariantClassifier.detectVariants(track.title)
            .map { it.category }
            .filter { it !in NON_DISTINCT_VARIANTS }
            .toSet()
        val normalizedIsrc = track.isrc?.uppercase()?.replace("-", "")?.replace(" ", "")?.takeIf { Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}").matches(it) }

        return DedupIdentity(
            compactArtist = cleanArtist,
            compactTitle = compactTitle,
            titlePrefixArtist = titlePrefixArtist,
            distinctVariants = distinctVariants,
            durationMs = durMs,
            durationSeconds = durSec,
            normalizedUrl = normalizeCanonicalUrl(track.canonicalUrl),
            sourceIdKey = "${track.source.name}:${track.id.trim()}",
            isrc = normalizedIsrc,
            isPlaceholderArtist = cleanArtist.isBlank() || cleanArtist in PLACEHOLDER_ARTISTS,
            latinTitle = latinKey(cleanTitle),
            latinArtist = latinKey(rawArtist),
        )
    }

    private fun artistsMatchForDedup(
        a: DedupIdentity,
        b: DedupIdentity,
        strictUnknownDuration: Boolean,
    ): Boolean {
        if (latinMatch(a.latinArtist, b.latinArtist)) return true
        val threshold = if (strictUnknownDuration) 0.94f else 0.88f
        val candidatesA = listOfNotNull(
            a.compactArtist.takeIf { it.isNotBlank() },
            a.titlePrefixArtist.takeIf { it.isNotBlank() },
        )
        val candidatesB = listOfNotNull(
            b.compactArtist.takeIf { it.isNotBlank() },
            b.titlePrefixArtist.takeIf { it.isNotBlank() },
        )
        for (ka in candidatesA) {
            for (kb in candidatesB) {
                if (ka == kb) return true
                if ((!strictUnknownDuration || minOf(ka.length, kb.length) >= 4) &&
                    TextNormalizer.similarity(ka, kb) >= threshold
                ) {
                    return true
                }
            }
        }
        return false
    }

    private fun titlesMatchForDedup(
        a: DedupIdentity,
        b: DedupIdentity,
        strictUnknownDuration: Boolean,
    ): Boolean {
        if (a.compactTitle == b.compactTitle || latinMatch(a.latinTitle, b.latinTitle)) return true
        if (strictUnknownDuration) {
            return minOf(a.compactTitle.length, b.compactTitle.length) >= 4 &&
                TextNormalizer.similarity(a.compactTitle, b.compactTitle) >= 0.94f
        }
        return TextNormalizer.similarity(a.compactTitle, b.compactTitle) >= 0.88f
    }

    private fun matchesDuplicate(
        candId: DedupIdentity,
        candidate: TrackSearchResult,
        seenId: DedupIdentity,
        seenTrack: TrackSearchResult,
        durationToleranceMs: Long,
    ): Boolean {
        // Tier 1: Distinct non-blank ISRCs belong to separate recordings; matching ISRCs with
        // compatible variant category are identical recordings.
        if (candId.isrc != null && seenId.isrc != null && candId.isrc != seenId.isrc) {
            return false
        }
        if (candId.isrc != null && candId.isrc == seenId.isrc && candId.distinctVariants == seenId.distinctVariants) {
            return true
        }

        if (candId.distinctVariants != seenId.distinctVariants) return false

        // Tier 2: Normalized canonical URL or identical (source, id)
        if ((candId.normalizedUrl.isNotBlank() && candId.normalizedUrl == seenId.normalizedUrl) ||
            candId.sourceIdKey == seenId.sourceIdKey
        ) {
            return true
        }

        // Distinct IDs within one catalog are not fuzzy duplicates.
        if (candidate.source == seenTrack.source) return false
        val numbers = Regex("[0-9]+")
        if (numbers.findAll(candidate.title).map { it.value }.toList() !=
            numbers.findAll(seenTrack.title).map { it.value }.toList()) return false
        if (candId.compactTitle.isBlank() || seenId.compactTitle.isBlank()) return false
        if (candId.compactArtist.isBlank() && candId.titlePrefixArtist.isBlank()) return false
        if (seenId.compactArtist.isBlank() && seenId.titlePrefixArtist.isBlank()) return false
        if (candId.distinctVariants != seenId.distinctVariants) return false

        val dur1 = candId.durationMs
        val dur2 = seenId.durationMs

        // Tier 3: Both durations known -> close duration within tolerance (accepted-only, non-transitive)
        if (dur1 != null && dur2 != null) {
            if (abs(dur1 - dur2) <= durationToleranceMs &&
                artistsMatchForDedup(candId, seenId, strictUnknownDuration = false) &&
                titlesMatchForDedup(candId, seenId, strictUnknownDuration = false)
            ) {
                return true
            }
            return false
        }

        // Tier 4: Duration missing on one or both candidates -> secondary verification.
        // Do not collapse unverified unknown-duration video clips from RuTube against audio tracks.
        if (!isAudioCatalogSource(candidate.source) || !isAudioCatalogSource(seenTrack.source)) {
            return false
        }
        if (candId.isPlaceholderArtist || seenId.isPlaceholderArtist) {
            return false
        }
        if (minOf(candId.compactTitle.length, seenId.compactTitle.length) < 2) {
            return false
        }
        return artistsMatchForDedup(candId, seenId, strictUnknownDuration = true) &&
            titlesMatchForDedup(candId, seenId, strictUnknownDuration = true)
    }

    internal fun mergeTrackSources(primary: TrackSearchResult, duplicate: TrackSearchResult): TrackSearchResult {
        val combinedOptions = LinkedHashMap<String, TrackSourceOption>()
        fun addOption(opt: TrackSourceOption) {
            val key = "${opt.source.name}:${normalizeCanonicalUrl(opt.canonicalUrl)}"
            combinedOptions.putIfAbsent(key, opt)
        }
        addOption(primary.primarySourceOption())
        primary.alternativeSources.forEach(::addOption)
        addOption(duplicate.primarySourceOption())
        duplicate.alternativeSources.forEach(::addOption)

        val optionsList = combinedOptions.values.toList()
        return primary.copy(
            durationMs = primary.durationMs?.takeIf { it > 0L } ?: duplicate.durationMs?.takeIf { it > 0L },
            artworkUrl = primary.artworkUrl ?: duplicate.artworkUrl,
            description = primary.description ?: duplicate.description,
            genre = primary.genre ?: duplicate.genre,
            isrc = primary.isrc?.takeIf { it.isNotBlank() } ?: duplicate.isrc,
            labelName = primary.labelName ?: duplicate.labelName,
            albumTitle = primary.albumTitle ?: duplicate.albumTitle,
            officialArtist = primary.officialArtist ?: duplicate.officialArtist,
            bitrateKbps = primary.bitrateKbps ?: duplicate.bitrateKbps,
            containsMusic = primary.containsMusic ?: duplicate.containsMusic,
            alternativeSources = optionsList,
        )
    }

    /**
     * Multi-tier deduplication preserving order and merging duplicate sources into
     * `alternativeSources` on the primary card.
     */
    fun deduplicate(
        results: List<TrackSearchResult>,
        durationToleranceMs: Long = 5_000L,
        preferAudioSourceSwap: Boolean = false,
    ): List<TrackSearchResult> {
        if (results.isEmpty()) return results
        if (results.size == 1) {
            val only = results[0]
            return if (only.alternativeSources.isEmpty()) {
                listOf(only.copy(alternativeSources = listOf(only.primarySourceOption())))
            } else {
                results
            }
        }

        val merged = mutableListOf<TrackSearchResult>()
        val seenIdentities = mutableListOf<Pair<DedupIdentity, Int>>()

        for (candidate in results) {
            val identity = deriveIdentity(candidate)
            var matchedSlotIndex = -1

            for ((seenId, mergedIdx) in seenIdentities) {
                if (matchesDuplicate(identity, candidate, seenId, merged[mergedIdx], durationToleranceMs)) {
                    matchedSlotIndex = mergedIdx
                    break
                }
            }

            if (matchedSlotIndex != -1) {
                val existingTrack = merged[matchedSlotIndex]
                val shouldSwapPrimary = preferAudioSourceSwap &&
                    existingTrack.source == SearchSource.RUTUBE &&
                    isAudioCatalogSource(candidate.source)
                val updated = if (shouldSwapPrimary) {
                    mergeTrackSources(candidate, existingTrack)
                } else {
                    mergeTrackSources(existingTrack, candidate)
                }
                merged[matchedSlotIndex] = updated
                val identityIndex = seenIdentities.indexOfFirst { it.second == matchedSlotIndex }
                if (identityIndex >= 0) seenIdentities[identityIndex] = deriveIdentity(updated) to matchedSlotIndex
                if (shouldSwapPrimary) {
                    val entryIdx = seenIdentities.indexOfFirst { it.second == matchedSlotIndex }
                    if (entryIdx >= 0) {
                        seenIdentities[entryIdx] = identity to matchedSlotIndex
                    }
                }
            } else {
                val seeded = if (candidate.alternativeSources.isEmpty()) {
                    candidate.copy(alternativeSources = listOf(candidate.primarySourceOption()))
                } else {
                    candidate
                }
                val newIdx = merged.size
                merged.add(seeded)
                seenIdentities.add(identity to newIdx)
            }
        }

        return merged
    }
}
