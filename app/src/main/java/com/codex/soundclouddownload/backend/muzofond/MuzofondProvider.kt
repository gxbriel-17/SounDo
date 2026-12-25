package com.gxbriel.soundo.backend.muzofond

import com.gxbriel.soundo.backend.awaitSearchResponse

import android.content.Context
import android.util.LruCache
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.AudioFormatOption
import com.gxbriel.soundo.backend.DirectMp3DownloadSupport
import com.gxbriel.soundo.backend.DownloadDiagnostics
import com.gxbriel.soundo.backend.DownloadProgress
import com.gxbriel.soundo.backend.DownloadRequestOptions
import com.gxbriel.soundo.backend.DownloadResult
import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.SoundCloudError
import com.gxbriel.soundo.backend.SoundCloudException
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.TrackSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class MuzofondTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val artworkUrl: String?,
    val downloadUrl: String,
    val sourcePageUrl: String?,
) {
    fun toTrackSearchResult(): TrackSearchResult =
        TrackSearchResult(
            id = if (id.startsWith("muzofond_")) id else "muzofond_$id",
            source = SearchSource.MUZOFOND,
            title = title,
            artist = artist,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            canonicalUrl = sourcePageUrl ?: downloadUrl,
            downloadUrl = downloadUrl,
            metadataOrigin = "Muzofond",
        )

    fun toSoundCloudMetadata(): SoundCloudMetadata {
        val durationSec = ((durationMs ?: 0L) / 1000L).toInt()
        val formatOption = AudioFormatOption(
            id = "muzofond_mp3",
            label = "MP3 (Muzofond Direct)",
            formatExpression = downloadUrl,
            ext = "mp3",
            acodec = "mp3",
            protocol = "https",
            bitrate = 320_000L,
            fileSize = null,
            fileSizeApprox = null,
            sampleRate = 44100,
            isOriginal = true,
            quality = "320k",
        )
        return SoundCloudMetadata(
            originalUrl = sourcePageUrl ?: downloadUrl,
            normalizedUrl = downloadUrl,
            id = if (id.startsWith("muzofond_")) id else "muzofond_$id",
            title = title,
            artist = artist,
            uploaderId = artist,
            description = null,
            durationSeconds = durationSec,
            thumbnailUrl = artworkUrl,
            timestamp = null,
            releaseDate = null,
            genre = null,
            album = null,
            trackNumber = null,
            formats = listOf(formatOption),
            webpageUrl = sourcePageUrl,
            sourceName = "Muzofond",
        )
    }
}

object MuzofondHtmlParser {
    private val ITEM_REGEX = Regex("""<li\b[^>]*class="[^"]*\bitem\b[^"]*"[^>]*>.*?(?=<li\b[^>]*class="[^"]*\bitem\b|<div\b[^>]*class="[^"]*pagin|</main>|</body>|$)""", RegexOption.DOT_MATCHES_ALL)
    private val DATA_ID_REGEX = Regex("""data-id="(\d+)"""")
    private val DATA_DURATION_REGEX = Regex("""data-duration="(\d+)"""")
    private val DATA_IMG_REGEX = Regex("""data-img="([^"]+)"""")
    private val DATA_URL_REGEX = Regex("""<li\b[^>]*class="[^"]*\bplay\b[^"]*"[^>]*data-url="([^"]+)"""")
    private val ARTIST_REGEX = Regex("""<span\b[^>]*class="[^"]*\bartist\b[^"]*"[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val TRACK_REGEX = Regex("""<span\b[^>]*class="[^"]*\btrack\b[^"]*"[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val TRACK_LINK_REGEX = Regex("""<a\b[^>]*href="([^"]*?/track/[^"]+)"[^>]*>""", RegexOption.IGNORE_CASE)

    fun parseSearchPage(html: String, baseHost: String = "https://muzofond.fm"): List<MuzofondTrack> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<MuzofondTrack>()
        val seenIds = mutableSetOf<String>()
        for (match in ITEM_REGEX.findAll(html)) {
            val block = match.value
            val downloadUrl = DATA_URL_REGEX.find(block)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.resolveHttpsUrl(it, baseHost) }
                ?: continue
            val rawId = DATA_ID_REGEX.find(block)?.groupValues?.get(1)
                ?: downloadUrl.hashCode().toString()
            if (!seenIds.add(rawId)) continue

            val title = TRACK_REGEX.find(block)?.groupValues?.get(1)
                ?.let { stripTagsAndUnescape(it) }
                ?.takeIf { it.isNotBlank() }
                ?: continue
            val artist = ARTIST_REGEX.find(block)?.groupValues?.get(1)
                ?.let { stripTagsAndUnescape(it) }
                ?.takeIf { it.isNotBlank() }
                ?: "Muzofond"
            val durationMs = DATA_DURATION_REGEX.find(block)?.groupValues?.get(1)?.toLongOrNull()
                ?.takeIf { it > 0L }?.times(1000L)
            val artworkUrl = DATA_IMG_REGEX.find(block)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.resolveHttpsUrl(it, baseHost) }
                ?.let(::upgradeArtworkUrl)
            val pageUrl = TRACK_LINK_REGEX.find(block)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.resolveHttpsUrl(it, baseHost) }

            results += MuzofondTrack(
                id = rawId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                artworkUrl = artworkUrl,
                downloadUrl = downloadUrl,
                sourcePageUrl = pageUrl,
            )
        }
        return results
    }

    internal fun upgradeArtworkUrl(url: String): String =
        url.replace(Regex("""_small(?=\.[a-zA-Z0-9]+(?:\?.*)?$)""", RegexOption.IGNORE_CASE), "_large")

    private fun stripTagsAndUnescape(raw: String): String =
        DirectMp3DownloadSupport.unescapeHtml(raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " "))
}

object MuzofondProvider {
    private const val TAG = "MuzofondProvider"
    private const val PRIMARY_HOST = "https://muzofond.fm"
    const val MUZOFOND_PROVIDER_ENABLED = true

    private val consecutiveFailures = AtomicInteger(0)
    private val circuitCooldownUntilMs = AtomicLong(0L)
    private val metadataCache = LruCache<String, MuzofondTrack>(200)

    fun isMuzofondUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("muzofond.fm")
    }

    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> =
        searchOutcome(query, limit, offset = 0).results

    suspend fun searchOutcome(
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): com.gxbriel.soundo.backend.ProviderSearchOutcome = withContext(Dispatchers.IO) {
        com.gxbriel.soundo.backend.ProviderSearchSupport.executeCachedHtmlSearch(
            source = SearchSource.MUZOFOND,
            enabled = MUZOFOND_PROVIDER_ENABLED,
            query = query,
            limit = limit,
            offset = offset,
            cooldownUntilMs = circuitCooldownUntilMs.get(),
            onSuccess = ::onSuccess,
            onFailure = { onFailure() },
        ) { trimmed ->
            val encodedPath = URLEncoder.encode(trimmed, "UTF-8").replace("+", "%20")
            val searchUrl = "$PRIMARY_HOST/search/$encodedPath"
            val request = DirectMp3DownloadSupport.buildBrowserGet(searchUrl, "$PRIMARY_HOST/")
            DirectMp3DownloadSupport.searchHttpClient.newCall(request).awaitSearchResponse().use { response ->
                val code = response.code
                if (!response.isSuccessful) {
                    code to emptyList()
                } else {
                    val html = response.body?.string().orEmpty()
                    val tracks = MuzofondHtmlParser.parseSearchPage(html, PRIMARY_HOST)
                    AppLogger.i(TAG, "Muzofond parsed ${tracks.size} tracks")
                    for (track in tracks) {
                        metadataCache.put(track.id, track)
                        metadataCache.put("muzofond_${track.id}", track)
                        metadataCache.put(track.downloadUrl, track)
                        track.sourcePageUrl?.let { metadataCache.put(it, track) }
                    }
                    code to tracks.map { it.toTrackSearchResult() }
                }
            }
        }
    }

    suspend fun fetchMetadata(
        context: Context,
        url: String,
        forceRefresh: Boolean = false,
    ): SoundCloudMetadata = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!forceRefresh) {
            metadataCache.get(cleanUrl)?.let { return@withContext it.toSoundCloudMetadata() }
        }
        val request = DirectMp3DownloadSupport.buildBrowserGet(cleanUrl, "$PRIMARY_HOST/")
        DirectMp3DownloadSupport.searchHttpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                val html = response.body?.string().orEmpty()
                val track = MuzofondHtmlParser.parseSearchPage(html, PRIMARY_HOST).firstOrNull()
                if (track != null) {
                    metadataCache.put(cleanUrl, track)
                    metadataCache.put(track.downloadUrl, track)
                    return@withContext track.toSoundCloudMetadata()
                }
            }
        }
        throw SoundCloudException(SoundCloudError.Extraction("Не удалось получить аудиоссылку Muzofond"))
    }

    suspend fun downloadTrack(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadResult =
        DirectMp3DownloadSupport.downloadAndSaveMp3(
            context = context,
            tag = TAG,
            providerName = "Muzofond",
            cacheFolder = "muzofond_downloads",
            metadata = metadata,
            referer = "$PRIMARY_HOST/",
            reResolve = {
                val sourceUrl = metadata.webpageUrl ?: metadata.originalUrl
                if (sourceUrl.isBlank()) null
                else fetchMetadata(context, sourceUrl, forceRefresh = true).formats.firstOrNull()?.formatExpression
            },
            onProgress = onProgress,
        )

    private fun onSuccess() {
        consecutiveFailures.set(0)
        circuitCooldownUntilMs.set(0L)
    }

    private fun onFailure() {
        if (consecutiveFailures.incrementAndGet() >= 3) {
            circuitCooldownUntilMs.set(System.currentTimeMillis() + 60_000L)
            consecutiveFailures.set(0)
        }
    }
}

object MuzofondSearchProvider {
    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> =
        MuzofondProvider.search(query, limit)

    suspend fun searchOutcome(
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): com.gxbriel.soundo.backend.ProviderSearchOutcome =
        MuzofondProvider.searchOutcome(query, limit, offset)
}
