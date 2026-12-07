package com.gxbriel.soundo.waveform

import android.content.Context
import android.net.Uri
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.network.SoundoNetworkDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import okhttp3.Request
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Manages real SoundCloud waveform peaks with memory/disk LRU caching,
 * single-flight deduplication, bounded payload validation, and max-preserving downsampling.
 *
 * Never generates fake/synthetic waveforms: returns null when real peaks are unavailable.
 */
object WaveformRepository {

    private const val TAG = "WaveformRepository"
    private const val CACHE_VERSION = 1
    private const val DISK_DIR_NAME = "waveforms_v1"
    private const val PREFS_NAME = "waveform_url_index_v1"
    private const val MAX_MEMORY_ENTRIES = 64
    private const val MAX_DISK_FILES = 500
    private const val MAX_PAYLOAD_BYTES = 512 * 1024L
    const val DEFAULT_BARS = 140
    private const val MIN_BARS = 100
    private const val MAX_BARS = 180

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val memoryCache = object : LinkedHashMap<String, FloatArray>(MAX_MEMORY_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean {
            return size > MAX_MEMORY_ENTRIES
        }
    }
    private val inFlight = ConcurrentHashMap<String, Deferred<FloatArray?>>()
    private val localGenerationSemaphore = Semaphore(permits = 1)

    private fun getFromMemory(key: String): FloatArray? = synchronized(memoryCache) { memoryCache[key] }

    private fun putInMemory(key: String, peaks: FloatArray) = synchronized(memoryCache) {
        memoryCache[key] = peaks
    }

    fun rememberWaveformUrl(context: Context, trackId: String?, waveformUrl: String?) {
        val id = trackId?.trim().orEmpty()
        val url = waveformUrl?.trim().orEmpty()
        if (id.isEmpty() || !isValidWaveformUrl(url)) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(id, url)
            .apply()
    }

    fun getRememberedWaveformUrl(context: Context, trackId: String?): String? {
        val id = trackId?.trim().orEmpty()
        if (id.isEmpty()) return null
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(id, null)
            ?.takeIf { isValidWaveformUrl(it) }
    }

    fun isValidWaveformUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.startsWith("https://") && url.length <= 1024
    }

    private fun cacheKey(trackId: String, targetBars: Int): String =
        "v${CACHE_VERSION}:${trackId.trim()}:$targetBars"

    /**
     * Instant synchronous memory cache lookup (safe to call on main thread).
     */
    fun getCachedSync(trackId: String, targetBars: Int = DEFAULT_BARS): FloatArray? {
        val id = trackId.trim()
        if (id.isEmpty()) return null
        return getFromMemory(cacheKey(id, targetBars.coerceIn(MIN_BARS, MAX_BARS)))
    }

    /**
     * Loads real waveform peaks off-main: Memory LRU -> Disk LRU -> Network (if URL known).
     * Shares in-flight work across duplicate callers and respects coroutine cancellation.
     */
    suspend fun loadWaveform(
        context: Context,
        trackId: String,
        explicitWaveformUrl: String? = null,
        targetBars: Int = DEFAULT_BARS,
    ): FloatArray? {
        val id = trackId.trim()
        if (id.isEmpty()) return null
        val bars = targetBars.coerceIn(MIN_BARS, MAX_BARS)
        val key = cacheKey(id, bars)

        getFromMemory(key)?.let { return it }

        val appContext = context.applicationContext
        val resolvedUrl = explicitWaveformUrl?.takeIf { isValidWaveformUrl(it) }
            ?: getRememberedWaveformUrl(appContext, id)

        val deferred = inFlight.computeIfAbsent(key) {
            scope.async {
                try {
                    readFromDisk(appContext, key)?.let { diskPeaks ->
                        putInMemory(key, diskPeaks)
                        return@async diskPeaks
                    }

                    if (resolvedUrl == null) return@async null

                    val jsonText = fetchWaveformJson(resolvedUrl) ?: return@async null
                    val peaks = parseAndDownsampleWaveformJson(jsonText, bars) ?: return@async null
                    putInMemory(key, peaks)
                    writeToDisk(appContext, key, peaks)
                    peaks
                } finally {
                    inFlight.remove(key)
                }
            }
        }

        return try {
            deferred.await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Waveform load failed for $id: ${t.message}")
            null
        }
    }

    /**
     * Loads a cached profile or derives it from a local audio file. Decoding runs
     * on a dedicated background thread and only the compact peak array is cached.
     */
    suspend fun loadOrGenerateLocalWaveform(
        context: Context,
        trackId: String,
        audioUri: Uri,
        durationMs: Long = 0L,
        targetBars: Int = DEFAULT_BARS,
    ): FloatArray? = withContext(Dispatchers.IO) {
        val id = trackId.trim()
        if (id.isEmpty() || audioUri.scheme !in setOf("content", "file")) return@withContext null
        val appContext = context.applicationContext
        val bars = targetBars.coerceIn(MIN_BARS, MAX_BARS)
        val key = cacheKey(id, bars)

        getFromMemory(key)?.let { return@withContext it }
        readFromDisk(appContext, key)?.let { diskPeaks ->
            putInMemory(key, diskPeaks)
            return@withContext diskPeaks
        }

        localGenerationSemaphore.acquire()
        try {
            getFromMemory(key)?.let { return@withContext it }
            readFromDisk(appContext, key)?.let { diskPeaks ->
                putInMemory(key, diskPeaks)
                return@withContext diskPeaks
            }

            val peaks = LocalWaveformGenerator.generate(appContext, audioUri, durationMs, bars)
                ?: return@withContext null
            putInMemory(key, peaks)
            writeToDisk(appContext, key, peaks)
            peaks
        } finally {
            localGenerationSemaphore.release()
        }
    }

    private fun fetchWaveformJson(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        return SoundoNetworkDispatcher.sharedOkHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                AppLogger.d(TAG, "Waveform HTTP ${response.code} for $url")
                return null
            }
            val body = response.body ?: return null
            val contentLength = body.contentLength()
            if (contentLength > MAX_PAYLOAD_BYTES) {
                AppLogger.w(TAG, "Waveform payload too large: $contentLength bytes")
                return null
            }
            val bytes = body.source().use { source ->
                val buffer = okio.Buffer()
                var total = 0L
                while (true) {
                    val read = source.read(buffer, 8192L)
                    if (read == -1L) break
                    total += read
                    if (total > MAX_PAYLOAD_BYTES) {
                        AppLogger.w(TAG, "Waveform stream exceeded $MAX_PAYLOAD_BYTES bytes")
                        return null
                    }
                }
                buffer.readByteArray()
            }
            bytes.toString(Charsets.UTF_8)
        }
    }

    /**
     * Parses SoundCloud waveform JSON (`{"width":..., "height":..., "samples":[...]}`),
     * validates bounds/types, normalizes to [0f, 1f], and downsamples with max-preservation.
     */
    fun parseAndDownsampleWaveformJson(
        jsonText: String,
        targetBars: Int = DEFAULT_BARS,
    ): FloatArray? {
        if (jsonText.isBlank() || jsonText.length > MAX_PAYLOAD_BYTES) return null
        return try {
            val root = JSONObject(jsonText)
            val samplesArr = root.optJSONArray("samples") ?: return null
            val len = samplesArr.length()
            if (len <= 0) return null

            val height = root.optDouble("height", Double.NaN)
            val raw = FloatArray(len)
            var maxObserved = 0f
            for (i in 0 until len) {
                val v = samplesArr.optDouble(i, Double.NaN)
                if (v.isNaN() || v.isInfinite()) return null
                val f = max(0f, v.toFloat())
                raw[i] = f
                if (f > maxObserved) maxObserved = f
            }

            val divisor = when {
                !height.isNaN() && height > 0.0 -> max(height.toFloat(), maxObserved)
                maxObserved > 0f -> maxObserved
                else -> 1f
            }

            val normalized = FloatArray(len) { i ->
                (raw[i] / divisor).coerceIn(0f, 1f)
            }

            val bars = targetBars.coerceIn(MIN_BARS, MAX_BARS)
            downsampleMaxPreserving(normalized, bars)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Downsamples [samples] to [targetBars] using max-preserving bucketing so transients remain crisp.
     */
    fun downsampleMaxPreserving(samples: FloatArray, targetBars: Int): FloatArray {
        if (samples.isEmpty() || targetBars <= 0) return FloatArray(0)
        if (samples.size <= targetBars) return samples.copyOf()

        val result = FloatArray(targetBars)
        val step = samples.size.toDouble() / targetBars.toDouble()
        for (i in 0 until targetBars) {
            val start = (i * step).toInt().coerceIn(0, samples.size - 1)
            val end = max(start + 1, min(samples.size, ceil((i + 1) * step).toInt()))
            var peak = 0f
            for (j in start until end) {
                if (samples[j] > peak) peak = samples[j]
            }
            result[i] = peak
        }
        return result
    }

    private fun diskFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, DISK_DIR_NAME).apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.wf")
    }

    private fun readFromDisk(context: Context, key: String): FloatArray? {
        val file = diskFile(context, key)
        if (!file.exists() || file.length() < 8L) return null
        return try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val version = input.readInt()
                if (version != CACHE_VERSION) return null
                val count = input.readInt()
                if (count !in 1..MAX_BARS) return null
                FloatArray(count) { input.readFloat().coerceIn(0f, 1f) }
            }.also {
                file.setLastModified(System.currentTimeMillis())
            }
        } catch (_: Throwable) {
            file.delete()
            null
        }
    }

    private fun writeToDisk(context: Context, key: String, peaks: FloatArray) {
        val file = diskFile(context, key)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        try {
            DataOutputStream(tmp.outputStream().buffered()).use { out ->
                out.writeInt(CACHE_VERSION)
                out.writeInt(peaks.size)
                for (p in peaks) out.writeFloat(p)
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            evictDiskIfNeeded(file.parentFile)
        } catch (_: Throwable) {
            tmp.delete()
        }
    }

    private fun evictDiskIfNeeded(dir: File?) {
        if (dir == null || !dir.isDirectory) return
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".wf") } ?: return
        if (files.size <= MAX_DISK_FILES) return
        files.sortBy { it.lastModified() }
        val toDelete = files.size - MAX_DISK_FILES
        for (i in 0 until toDelete) {
            files[i].delete()
        }
    }

    fun clearMemoryCacheForTests() {
        synchronized(memoryCache) { memoryCache.clear() }
    }
}
