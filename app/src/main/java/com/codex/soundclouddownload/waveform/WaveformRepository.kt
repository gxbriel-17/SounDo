package com.gxbriel.soundo.waveform

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

/** Best-effort, process-memory-only waveform loader. Null means use the normal seek bar. */
object WaveformRepository {
    private const val MEMORY_CACHE_ENTRIES = 256
    private const val REQUEST_TIMEOUT_SECONDS = 8L
    private const val MAX_REDIRECTS = 3
    private const val TOTAL_FETCH_TIMEOUT_MS = 10_000L
    // One budget includes queueing and all decoder fallbacks.
    internal const val LOCAL_GENERATION_TIMEOUT_MS = 120_000L
    private const val STREAM_CHUNK_BYTES = 8_192

    private val cache = WaveformSessionCache(
        maxEntries = MEMORY_CACHE_ENTRIES,
        fetcher = { url, peakCount -> fetch(url, peakCount) },
    )
    private val localCache = WaveformSessionCache(
        maxEntries = 64,
        fetcher = { _, _ -> null },
    )
    private val localGenerationSemaphore = Semaphore(permits = 1)
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var prewarmJob: Job? = null
    @Volatile private var prewarmTrackId: String? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /** Remove persistent waveform data written by releases before the session-only cache. */
    suspend fun clearLegacyPersistentCache(context: Context) = withContext(Dispatchers.IO) {
        runCatching { File(context.cacheDir, "waveforms_v1").deleteRecursively() }
        runCatching {
            context.applicationContext
                .getSharedPreferences("waveform_url_index_v1", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
    }

    suspend fun load(trackId: String, waveformUrl: String?, peakCount: Int = WaveformData.DEFAULT_PEAK_COUNT): FloatArray? {
        if (trackId.isBlank() || peakCount !in 24..256 || !isAllowedUrl(waveformUrl)) return null
        val url = waveformUrl!!
        val key = cacheKey(trackId, url, peakCount)
        return cache.get(key, url, peakCount)
    }

    fun isAllowedUrl(value: String?): Boolean {
        val parsed = value?.takeIf { it.length <= 2048 }?.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps || parsed.port != 443 || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
        if (parsed.host !in setOf("wave.sndcdn.com", "wis.sndcdn.com")) return false
        return parsed.encodedPath.length in 1..1024 && parsed.encodedPath.endsWith(".json", ignoreCase = true)
    }

    fun getCachedSync(
        trackId: String,
        waveformUrl: String?,
        peakCount: Int = WaveformData.DEFAULT_PEAK_COUNT,
    ): FloatArray? {
        if (trackId.isBlank() || peakCount !in 24..256 || !isAllowedUrl(waveformUrl)) return null
        return cache.peek(cacheKey(trackId, waveformUrl!!, peakCount))
    }

    fun prewarmLocalWaveform(
        context: Context,
        trackId: String,
        audioUri: Uri,
        durationMs: Long = 0L,
        peakCount: Int = WaveformPcmAccumulator.DISPLAY_BARS,
    ) {
        if (trackId.isBlank() || audioUri.scheme !in setOf("content", "file") || peakCount !in 24..256) return
        val appContext = context.applicationContext
        prewarmJob?.cancel()
        prewarmTrackId = trackId
        prewarmJob = persistScope.launch {
            loadOrGenerateLocalWaveformInternal(
                context = appContext,
                trackId = trackId,
                audioUri = audioUri,
                durationMs = durationMs,
                peakCount = peakCount,
                isPrewarm = true,
            )
        }
    }

    /** Generate or load persistent SWF2 peaks from a local file on a low-priority decoder thread. */
    suspend fun loadOrGenerateLocalWaveform(
        context: Context,
        trackId: String,
        audioUri: Uri,
        durationMs: Long = 0L,
        peakCount: Int = WaveformPcmAccumulator.DISPLAY_BARS,
    ): FloatArray? = loadOrGenerateLocalWaveformInternal(
        context = context,
        trackId = trackId,
        audioUri = audioUri,
        durationMs = durationMs,
        peakCount = peakCount,
        isPrewarm = false,
    )

    private suspend fun loadOrGenerateLocalWaveformInternal(
        context: Context,
        trackId: String,
        audioUri: Uri,
        durationMs: Long,
        peakCount: Int,
        isPrewarm: Boolean,
    ): FloatArray? = withContext(Dispatchers.IO) {
        if (!isPrewarm && prewarmTrackId != trackId) {
            prewarmJob?.cancel()
        }
        if (trackId.isBlank() || audioUri.scheme !in setOf("content", "file") || peakCount !in 24..256) return@withContext null
        val appContext = context.applicationContext
        val digest = WaveformDiskCache.computeMediaRevisionDigest(appContext, audioUri, durationMs)
        val key = digest?.let { localCacheKey(trackId, audioUri, peakCount, WaveformDiskCache.cacheKeyHex(it)) }
        key?.let { cacheKey ->
            localCache.peek(cacheKey)?.let { return@withContext it }
        }
        if (digest != null) {
            WaveformDiskCache.read(appContext.cacheDir, digest)?.let { cachedProfile ->
                val peaks = cachedProfile.toDisplayPeaks(peakCount)
                key?.let { localCache.put(it, peaks) }
                return@withContext peaks
            }
        }

        withWaveformGenerationPermit(localGenerationSemaphore, LOCAL_GENERATION_TIMEOUT_MS) {
            key?.let { cacheKey ->
                localCache.peek(cacheKey)?.let { return@withWaveformGenerationPermit it }
            }
            if (digest != null) {
                WaveformDiskCache.read(appContext.cacheDir, digest)?.let { cachedProfile ->
                    val peaks = cachedProfile.toDisplayPeaks(peakCount)
                    key?.let { localCache.put(it, peaks) }
                    return@withWaveformGenerationPermit peaks
                }
            }
            val profile = LocalWaveformGenerator.generateProfile(
                appContext,
                audioUri,
                durationMs,
            ) ?: return@withWaveformGenerationPermit null
            currentCoroutineContext().ensureActive()
            val peaks = profile.toDisplayPeaks(peakCount)
            key?.let { localCache.put(it, peaks) }
            if (digest != null) {
                persistScope.launch {
                    WaveformDiskCache.write(appContext.cacheDir, digest, profile)
                }
            }
            peaks
        }
    }

    private fun localCacheKey(trackId: String, audioUri: Uri, peakCount: Int, revision: String): String =
        "local\u0000$trackId\u0000$audioUri\u0000$peakCount\u0000$revision"

    private suspend fun fetch(initialUrl: String, peakCount: Int): FloatArray? =
        withTimeoutOrNull(TOTAL_FETCH_TIMEOUT_MS) {
            var url = initialUrl.toHttpUrlOrNull() ?: return@withTimeoutOrNull null
            repeat(MAX_REDIRECTS + 1) { redirectIndex ->
                currentCoroutineContext().ensureActive()
                val response = executeCancellable(
                    client.newCall(Request.Builder().url(url).header("Accept", "application/json").build()),
                )
                response.use {
                    if (it.code in 300..399) {
                        val location = it.header("Location") ?: return@withTimeoutOrNull null
                        val next = url.resolve(location) ?: return@withTimeoutOrNull null
                        if (redirectIndex == MAX_REDIRECTS || !isAllowedUrl(next.toString())) return@withTimeoutOrNull null
                        url = next
                        return@repeat
                    }
                    if (!it.isSuccessful || it.request.url.host !in setOf("wave.sndcdn.com", "wis.sndcdn.com")) {
                        return@withTimeoutOrNull null
                    }
                    val body = it.body ?: return@withTimeoutOrNull null
                    if (body.contentLength() > WaveformData.MAX_JSON_BYTES) return@withTimeoutOrNull null
                    val json = readBoundedUtf8(body.source(), WaveformData.MAX_JSON_BYTES) ?: return@withTimeoutOrNull null
                    return@withTimeoutOrNull WaveformData.parse(json, peakCount)
                }
            }
            null
        }

    private suspend fun readBoundedUtf8(source: okio.BufferedSource, maxBytes: Int): String? {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(STREAM_CHUNK_BYTES)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = source.read(chunk, 0, chunk.size)
            if (read == -1) break
            if (out.size() + read > maxBytes) return null
            out.write(chunk, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private suspend fun executeCancellable(call: Call): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, error: IOException) {
                if (continuation.isActive) continuation.resumeWith(Result.failure(error))
            }

            override fun onResponse(call: Call, response: Response) {
                if (continuation.isActive) {
                    continuation.resume(response) { _, undelivered, _ -> undelivered.close() }
                } else {
                    response.close()
                }
            }
        })
    }

    private fun cacheKey(trackId: String, url: String, count: Int): String {
        return "$trackId\u0000$url\u0000$count"
    }
}

/** Single-flight LRU whose lifetime is the app process; it never writes waveform data to disk. */
internal class WaveformSessionCache(
    private val maxEntries: Int,
    private val fetcher: suspend (String, Int) -> FloatArray?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private data class Request(val token: Any, val deferred: Deferred<FloatArray?>, var waiters: Int)

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, FloatArray>(16, 0.75f, true)
    private val requests = mutableMapOf<String, Request>()

    suspend fun get(key: String, url: String, peakCount: Int): FloatArray? {
        if (maxEntries <= 0) return null
        val request = mutex.withLock {
            synchronized(entries) { entries[key]?.copyOf() }?.let { return@withLock null to it }
            val existing = requests[key]
            if (existing != null && existing.deferred.isActive) {
                existing.waiters += 1
                existing to null
            } else {
                val token = Any()
                val created = Request(
                    token,
                    scope.async {
                        val peaks = fetcher(url, peakCount)
                        currentCoroutineContext().ensureActive()
                        if (peaks != null) mutex.withLock {
                            if (requests[key]?.token === token) putEntry(key, peaks)
                        }
                        peaks
                    },
                    waiters = 1,
                )
                requests[key] = created
                created to null
            }
        }
        request.second?.let { return it }
        val shared = requireNotNull(request.first)
        try {
            return shared.deferred.await()?.copyOf()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    shared.waiters -= 1
                    if (shared.waiters == 0 && requests[key] === shared) {
                        requests.remove(key)
                        if (shared.deferred.isActive) shared.deferred.cancel()
                    }
                }
            }
        }
    }

    fun peek(key: String): FloatArray? = synchronized(entries) { entries[key]?.copyOf() }

    suspend fun put(key: String, peaks: FloatArray) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        putEntry(key, peaks)
    }

    private fun putEntry(key: String, peaks: FloatArray) = synchronized(entries) {
        entries[key] = peaks.copyOf()
        while (entries.size > maxEntries) entries.remove(entries.keys.first())
    }

    suspend fun clear() = mutex.withLock {
        synchronized(entries) { entries.clear() }
        requests.values.forEach { it.deferred.cancel() }
        requests.clear()
    }
}
