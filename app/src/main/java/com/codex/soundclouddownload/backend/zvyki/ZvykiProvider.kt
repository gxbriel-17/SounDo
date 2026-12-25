package com.gxbriel.soundo.backend.zvyki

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

data class ZvykiTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val downloadUrl: String,
    val sourcePageUrl: String?,
) {
    fun toTrackSearchResult(): TrackSearchResult =
        TrackSearchResult(
            id = if (id.startsWith("zvyki_")) id else "zvyki_$id",
            source = SearchSource.ZVYKI,
            title = title,
            artist = artist,
            durationMs = durationMs,
            artworkUrl = null,
            canonicalUrl = sourcePageUrl ?: downloadUrl,
            downloadUrl = downloadUrl,
            metadataOrigin = "Zvyki",
        )

    fun toSoundCloudMetadata(): SoundCloudMetadata {
        val durationSec = ((durationMs ?: 0L) / 1000L).toInt()
        val formatOption = AudioFormatOption(
            id = "zvyki_audio",
            label = "Audio (Zvyki Direct)",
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
            id = if (id.startsWith("zvyki_")) id else "zvyki_$id",
            title = title,
            artist = artist,
            uploaderId = artist,
            description = null,
            durationSeconds = durationSec,
            thumbnailUrl = null,
            timestamp = null,
            releaseDate = null,
            genre = null,
            album = null,
            trackNumber = null,
            formats = listOf(formatOption),
            webpageUrl = sourcePageUrl,
            sourceName = "Zvyki",
        )
    }
}

object ZvykiHtmlParser {
    private val TRACK_ITEM_REGEX = Regex(
        """<li\b[^>]*class="[^"]*\btrack\b[^"]*"[^>]*>.*?(?=</li>|<li\b[^>]*class="[^"]*\btrack\b|$)""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val DATA_ID_REGEX = Regex("""data-id="(\d+)"""")
    private val DATA_MP3_REGEX = Regex("""data-mp3="([^"]+)"""")
    private val DATA_DURATION_REGEX = Regex("""data-duration="(\d+)"""")
    private val ARTIST_REGEX = Regex("""<span\b[^>]*class="[^"]*\bcartist\b[^"]*"[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val TITLE_REGEX = Regex("""<span\b[^>]*class="[^"]*\bctitle\b[^"]*"[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val PAGE_LINK_REGEX = Regex("""href="(/song/[^"]+)"""")

    fun parseSearchPage(html: String, baseHost: String = "https://zvyki.com"): List<ZvykiTrack> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<ZvykiTrack>()
        val seenIds = mutableSetOf<String>()
        for (match in TRACK_ITEM_REGEX.findAll(html)) {
            val block = match.value
            val downloadUrl = DATA_MP3_REGEX.find(block)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.resolveHttpsUrl(it, baseHost) }
                ?: continue
            val rawId = DATA_ID_REGEX.find(block)?.groupValues?.get(1)
                ?: downloadUrl.hashCode().toString()
            if (!seenIds.add(rawId)) continue

            val title = TITLE_REGEX.find(block)?.groupValues?.get(1)
                ?.let { stripTagsAndUnescape(it) }
                ?.takeIf { it.isNotBlank() }
                ?: continue
            val artist = ARTIST_REGEX.find(block)?.groupValues?.get(1)
                ?.let { stripTagsAndUnescape(it) }
                ?.takeIf { it.isNotBlank() }
                ?: "Zvyki"
            val durationMs = DATA_DURATION_REGEX.find(block)?.groupValues?.get(1)?.toLongOrNull()
                ?.takeIf { it > 0L }
            val pageUrl = PAGE_LINK_REGEX.find(block)?.groupValues?.get(1)
                ?.let { DirectMp3DownloadSupport.resolveHttpsUrl(it, baseHost) }

            results += ZvykiTrack(
                id = rawId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                downloadUrl = downloadUrl,
                sourcePageUrl = pageUrl,
            )
        }
        return results
    }

    private fun stripTagsAndUnescape(raw: String): String =
        DirectMp3DownloadSupport.unescapeHtml(raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " "))
}

object ZvykiProvider {
    private const val TAG = "ZvykiProvider"
    private const val PRIMARY_HOST = "https://zvyki.com"
    const val ZVYKI_PROVIDER_ENABLED = true

    private val consecutiveFailures = AtomicInteger(0)
    private val circuitCooldownUntilMs = AtomicLong(0L)
    private val metadataCache = LruCache<String, ZvykiTrack>(200)

    fun isZvykiUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("zvyki.com")
    }

    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> =
        searchOutcome(query, limit, offset = 0).results

    suspend fun searchOutcome(
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): com.gxbriel.soundo.backend.ProviderSearchOutcome = withContext(Dispatchers.IO) {
        val support = com.gxbriel.soundo.backend.ProviderSearchSupport
        val source = SearchSource.ZVYKI
        val trimmed = query.trim()
        if (!ZVYKI_PROVIDER_ENABLED) return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(source, status = com.gxbriel.soundo.backend.ProviderStatus.DISABLED)
        if (trimmed.isBlank()) return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(source, status = com.gxbriel.soundo.backend.ProviderStatus.EMPTY)
        support.getCachedSlice(source, trimmed, offset, limit)?.let { return@withContext it }
        if (System.currentTimeMillis() < circuitCooldownUntilMs.get())
            return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(source, status = com.gxbriel.soundo.backend.ProviderStatus.FAILED, error = "circuit cooldown")
        val started = System.currentTimeMillis()
        try {
            val next = support.nextPage(source, trimmed, offset)
            if (offset > 0 && next == null) return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(
                source, status = com.gxbriel.soundo.backend.ProviderStatus.EMPTY)
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = next?.first ?: "$PRIMARY_HOST/api/search?q=$encoded"
            val request = DirectMp3DownloadSupport.buildBrowserGet(url, "$PRIMARY_HOST/")
            DirectMp3DownloadSupport.searchHttpClient.newCall(request).awaitSearchResponse().use { response ->
                if (response.code == 404 && offset == 0)
                    return@use com.gxbriel.soundo.backend.ProviderSearchOutcome(source, status = com.gxbriel.soundo.backend.ProviderStatus.EMPTY)
                if (!response.isSuccessful) {
                    onFailure()
                    return@use support.httpFailure(source, response.code, System.currentTimeMillis() - started)
                }
                val html = response.body?.string().orEmpty()
                val tracks = ZvykiHtmlParser.parseSearchPage(html, PRIMARY_HOST)
                for (track in tracks) {
                    metadataCache.put(track.id, track)
                    metadataCache.put("zvyki_${track.id}", track)
                    metadataCache.put(track.downloadUrl, track)
                    track.sourcePageUrl?.let { metadataCache.put(it, track) }
                }
                onSuccess()
                val mapped = tracks.map { it.toTrackSearchResult() }
                if (next != null) {
                    val rows = (next.second + mapped).distinctBy { it.id }.take(limit)
                    com.gxbriel.soundo.backend.ProviderSearchOutcome(source, rows,
                        if (rows.isEmpty()) com.gxbriel.soundo.backend.ProviderStatus.EMPTY else com.gxbriel.soundo.backend.ProviderStatus.SUCCESS,
                        System.currentTimeMillis() - started)
                } else {
                    support.sliceOutcome(source, trimmed, mapped, offset, limit, System.currentTimeMillis() - started,
                        nextUrl = support.nextSearchUrl(html, PRIMARY_HOST, source))
                }
            }
        } catch (t: Throwable) {
            support.failureOutcome(source, t, System.currentTimeMillis() - started).also { onFailure() }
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
                val track = ZvykiHtmlParser.parseSearchPage(html, PRIMARY_HOST).firstOrNull()
                if (track != null) {
                    metadataCache.put(cleanUrl, track)
                    metadataCache.put(track.downloadUrl, track)
                    return@withContext track.toSoundCloudMetadata()
                }
            }
        }
        throw SoundCloudException(SoundCloudError.Extraction("Не удалось получить аудиоссылку Zvyki"))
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
            providerName = "Zvyki",
            cacheFolder = "zvyki_downloads",
            metadata = metadata,
            referer = "$PRIMARY_HOST/",
            requireRealMp3 = false,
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

object ZvykiSearchProvider {
    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> =
        ZvykiProvider.search(query, limit)

    suspend fun searchOutcome(
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): com.gxbriel.soundo.backend.ProviderSearchOutcome =
        ZvykiProvider.searchOutcome(query, limit, offset)
}
