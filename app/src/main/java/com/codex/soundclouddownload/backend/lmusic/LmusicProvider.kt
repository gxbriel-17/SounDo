package com.gxbriel.soundo.backend.lmusic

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

data class LmusicTrack(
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
            id = if (id.startsWith("lmusic_")) id else "lmusic_$id",
            source = SearchSource.LMUSIC,
            title = title,
            artist = artist,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            canonicalUrl = sourcePageUrl ?: downloadUrl,
            downloadUrl = downloadUrl,
            metadataOrigin = "Lmusic",
        )

    fun toSoundCloudMetadata(): SoundCloudMetadata {
        val durationSec = ((durationMs ?: 0L) / 1000L).toInt()
        val formatOption = AudioFormatOption(
            id = "lmusic_mp3",
            label = "MP3 (Lmusic Direct)",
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
            id = if (id.startsWith("lmusic_")) id else "lmusic_$id",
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
            sourceName = "Lmusic",
        )
    }
}

object LmusicHtmlParser {
    private val CARD_REGEX = Regex("""<div\b[^>]*class="[^"]*\bc-card-mp3\b[^"]*"[^>]*>""")
    private val ID_REGEX = Regex("""data-mp3_id="(\d+)"""")
    private val ARTIST_REGEX = Regex("""data-artist_name="([^"]*)"""")
    private val SONG_REGEX = Regex("""data-song_name="([^"]*)"""")
    private val COVER_REGEX = Regex("""data-cover_url="([^"]*)"""")
    private val PAGE_URL_REGEX = Regex("""data-url="([^"]*)"""")
    private val DOWNLOAD_URL_REGEX = Regex("""data-download_url="([^"]*)"""")
    private val STREAM_URL_REGEX = Regex("""data-src_url="([^"]*)"""")

    fun parseSearchPage(html: String, baseHost: String = "https://lmusic.kz"): List<LmusicTrack> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<LmusicTrack>()
        val seenIds = mutableSetOf<String>()
        for (match in CARD_REGEX.findAll(html)) {
            val tag = match.value
            val mp3Id = ID_REGEX.find(tag)?.groupValues?.get(1) ?: continue
            if (!seenIds.add(mp3Id)) continue

            val rawDownload = DOWNLOAD_URL_REGEX.find(tag)?.groupValues?.get(1)
                ?: STREAM_URL_REGEX.find(tag)?.groupValues?.get(1)
            val downloadUrl = DirectMp3DownloadSupport.resolveHttpsUrl(rawDownload, baseHost) ?: continue

            val title = SONG_REGEX.find(tag)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.unescapeHtml(it) }
                ?.takeIf { it.isNotBlank() }
                ?: continue
            val artist = ARTIST_REGEX.find(tag)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.unescapeHtml(it) }
                ?.takeIf { it.isNotBlank() }
                ?: "Lmusic"
            val coverUrl = COVER_REGEX.find(tag)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.resolveHttpsUrl(it, baseHost) }
            val pageUrl = PAGE_URL_REGEX.find(tag)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.resolveHttpsUrl(it, baseHost) }

            results += LmusicTrack(
                id = mp3Id,
                title = title,
                artist = artist,
                durationMs = null,
                artworkUrl = coverUrl,
                downloadUrl = downloadUrl,
                sourcePageUrl = pageUrl,
            )
        }
        return results
    }
}

object LmusicProvider {
    private const val TAG = "LmusicProvider"
    private const val PRIMARY_HOST = "https://lmusic.kz"
    const val LMUSIC_PROVIDER_ENABLED = true

    private val consecutiveFailures = AtomicInteger(0)
    private val circuitCooldownUntilMs = AtomicLong(0L)
    private val metadataCache = LruCache<String, LmusicTrack>(200)

    fun isLmusicUrl(url: String): Boolean =
        url.trim().lowercase().contains("lmusic.kz")

    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> =
        searchOutcome(query, limit, offset = 0).results

    suspend fun searchOutcome(
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): com.gxbriel.soundo.backend.ProviderSearchOutcome = withContext(Dispatchers.IO) {
        com.gxbriel.soundo.backend.ProviderSearchSupport.executeCachedHtmlSearch(
            source = SearchSource.LMUSIC,
            enabled = LMUSIC_PROVIDER_ENABLED,
            query = query,
            limit = limit,
            offset = offset,
            cooldownUntilMs = circuitCooldownUntilMs.get(),
            onSuccess = ::onSuccess,
            onFailure = { onFailure() },
        ) { trimmed ->
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val searchUrl = "$PRIMARY_HOST/search?q=$encoded"
            val request = DirectMp3DownloadSupport.buildBrowserGet(searchUrl, "$PRIMARY_HOST/")
            DirectMp3DownloadSupport.searchHttpClient.newCall(request).awaitSearchResponse().use { response ->
                val code = response.code
                if (!response.isSuccessful) {
                    code to emptyList()
                } else {
                    val html = response.body?.string().orEmpty()
                    val tracks = LmusicHtmlParser.parseSearchPage(html, PRIMARY_HOST)
                    AppLogger.i(TAG, "Lmusic parsed ${tracks.size} tracks")
                    for (track in tracks) {
                        metadataCache.put(track.id, track)
                        metadataCache.put("lmusic_${track.id}", track)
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
        val idFromUrl = Regex("""/(\d+)(?:\?.*)?$""").find(cleanUrl)?.groupValues?.get(1)
        if (!forceRefresh && idFromUrl != null) {
            metadataCache.get(idFromUrl)?.let { return@withContext it.toSoundCloudMetadata() }
        }
        val request = DirectMp3DownloadSupport.buildBrowserGet(cleanUrl, "$PRIMARY_HOST/")
        DirectMp3DownloadSupport.searchHttpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                val html = response.body?.string().orEmpty()
                val track = LmusicHtmlParser.parseSearchPage(html, PRIMARY_HOST).firstOrNull()
                if (track != null) {
                    metadataCache.put(cleanUrl, track)
                    metadataCache.put(track.downloadUrl, track)
                    return@withContext track.toSoundCloudMetadata()
                }
            }
        }
        if (idFromUrl != null) {
            val fallbackTrack = LmusicTrack(
                id = idFromUrl,
                title = "Lmusic #$idFromUrl",
                artist = "Lmusic",
                durationMs = null,
                artworkUrl = null,
                downloadUrl = "$PRIMARY_HOST/api/download/$idFromUrl",
                sourcePageUrl = cleanUrl,
            )
            metadataCache.put(cleanUrl, fallbackTrack)
            return@withContext fallbackTrack.toSoundCloudMetadata()
        }
        throw SoundCloudException(SoundCloudError.Extraction("Не удалось получить аудиоссылку Lmusic"))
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
            providerName = "Lmusic",
            cacheFolder = "lmusic_downloads",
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

object LmusicSearchProvider {
    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> =
        LmusicProvider.search(query, limit)

    suspend fun searchOutcome(
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): com.gxbriel.soundo.backend.ProviderSearchOutcome =
        LmusicProvider.searchOutcome(query, limit, offset)
}
