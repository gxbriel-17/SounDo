package com.gxbriel.soundo.backend

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/**
 * Priority classification for SoundCloud API-v2 requests.
 */
enum class SoundCloudRequestPriority {
    INTERACTIVE,
    BACKGROUND,
}

/**
 * Global Request Governor and Token-Bucket Rate Limiter for api-v2.soundcloud.com.
 *
 * Rules:
 * - Only governs requests targeting host "api-v2.soundcloud.com".
 * - Media CDNs (sndcdn.com, cf-hls-media.sndcdn.com, etc.) are strictly unthrottled.
 * - Uses monotonic clock (SystemClock.elapsedRealtime) for interval precision.
 * - Sustained background rate: ~30 requests/minute (1 token / 2000 ms).
 * - Conservative rate after 429: ~20 requests/minute (1 token / 3000 ms).
 * - Burst capacity: 5 tokens for interactive search and instant actions.
 * - Concurrency limits: MAX_API_V2_CONCURRENCY = 2, MAX_PLAYLIST_API_CONCURRENCY = 1.
 * - Anti-starvation: After 5 consecutive interactive grants, waiting background grants are served.
 * - Resilient 429 backoff: Parses Retry-After (seconds or HTTP-date), with fallback (60s -> 120s -> 300s +/- 10% jitter).
 */
class SoundCloudApiV2RequestGovernor(
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val randomJitterProvider: (Double) -> Double = { Random.nextDouble(0.9, 1.1) },
) {
    companion object {
        private const val TAG = "SCApiGovernor"
        const val GOVERNED_HOST = "api-v2.soundcloud.com"

        const val BURST_CAPACITY = 5.0
        const val NORMAL_REFILL_INTERVAL_MS = 2000L // ~30 req/min
        const val CONSERVATIVE_REFILL_INTERVAL_MS = 3000L // ~20 req/min after 429
        const val MAX_CONSECUTIVE_INTERACTIVE = 5

        const val MAX_API_V2_CONCURRENCY = 2
        const val MAX_PLAYLIST_API_CONCURRENCY = 1

        @Volatile
        private var instance: SoundCloudApiV2RequestGovernor? = null

        fun get(): SoundCloudApiV2RequestGovernor {
            return instance ?: synchronized(this) {
                instance ?: SoundCloudApiV2RequestGovernor().also { instance = it }
            }
        }

        fun isGovernedHost(urlOrHost: String?): Boolean {
            if (urlOrHost.isNullOrBlank()) return false
            val host = try {
                if (urlOrHost.contains("://")) URI(urlOrHost).host ?: "" else urlOrHost.substringBefore("/").substringBefore(":")
            } catch (_: Throwable) {
                urlOrHost
            }
            return host.equals(GOVERNED_HOST, ignoreCase = true)
        }

        internal fun diagnosticHost(value: String?): String =
            if (isGovernedHost(value)) GOVERNED_HOST else "unknown"
    }

    private val mutex = Mutex()
    private val globalConcurrencySemaphore = Semaphore(MAX_API_V2_CONCURRENCY)
    private val playlistConcurrencySemaphore = Semaphore(MAX_PLAYLIST_API_CONCURRENCY)

    @Volatile private var tokens: Double = BURST_CAPACITY
    @Volatile private var lastRefillMonotonicMs: Long = clock()
    @Volatile private var refillIntervalMs: Long = NORMAL_REFILL_INTERVAL_MS

    @Volatile private var consecutiveInteractiveCount: Int = 0
    @Volatile private var waitingBackgroundCount: Int = 0

    @Volatile private var cooldownUntilMonotonicMs: Long = 0L
    @Volatile private var consecutive429Count: Int = 0

    val isInCooldown: Boolean
        get() = clock() < cooldownUntilMonotonicMs

    val remainingCooldownMs: Long
        get() = (cooldownUntilMonotonicMs - clock()).coerceAtLeast(0L)

    suspend fun <T> execute(
        urlOrHost: String?,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        block: suspend () -> T
    ): T {
        if (!isGovernedHost(urlOrHost)) {
            // Media CDN or non-API endpoint: completely unthrottled execution
            return block()
        }

        acquire(priority, urlOrHost)

        val isPlaylistBackground = priority == SoundCloudRequestPriority.BACKGROUND
        return if (isPlaylistBackground) {
            playlistConcurrencySemaphore.withPermit {
                globalConcurrencySemaphore.withPermit {
                    block()
                }
            }
        } else {
            globalConcurrencySemaphore.withPermit {
                block()
            }
        }
    }

    suspend fun acquire(
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        hostTag: String? = GOVERNED_HOST
    ) {
        val acquireStart = clock()

        if (priority == SoundCloudRequestPriority.BACKGROUND) {
            mutex.withLock { waitingBackgroundCount++ }
        }

        try {
            while (true) {
                var waitTimeMs = 0L
                var tokensBefore = 0.0
                var tokensAfter = 0.0

                mutex.withLock {
                    val now = clock()

                    // 1. Check 429 cooldown
                    if (now < cooldownUntilMonotonicMs) {
                        waitTimeMs = cooldownUntilMonotonicMs - now
                        AppLogger.w(TAG, "SC_API_GOVERNOR_COOLDOWN remainingMs=$waitTimeMs priority=$priority")
                        return@withLock
                    }

                    // 2. Refill tokens monotonically
                    val elapsedSinceRefill = now - lastRefillMonotonicMs
                    if (elapsedSinceRefill > 0) {
                        val addedTokens = elapsedSinceRefill.toDouble() / refillIntervalMs.toDouble()
                        tokens = (tokens + addedTokens).coerceAtMost(BURST_CAPACITY)
                        lastRefillMonotonicMs = now
                    }

                    // 3. Anti-starvation check: If interactive has dominated and background is waiting, give background a turn
                    val forceBackgroundTurn = priority == SoundCloudRequestPriority.INTERACTIVE &&
                            waitingBackgroundCount > 0 &&
                            consecutiveInteractiveCount >= MAX_CONSECUTIVE_INTERACTIVE

                    if (forceBackgroundTurn) {
                        waitTimeMs = refillIntervalMs
                        return@withLock
                    }

                    // 4. Check token availability
                    if (tokens >= 1.0) {
                        tokensBefore = tokens
                        tokens -= 1.0
                        tokensAfter = tokens

                        if (priority == SoundCloudRequestPriority.INTERACTIVE) {
                            consecutiveInteractiveCount++
                        } else {
                            consecutiveInteractiveCount = 0
                        }

                        val waitElapsed = clock() - acquireStart
                        AppLogger.i(
                            TAG,
                            "SC_API_GOVERNOR_ACQUIRE type=$priority host=${diagnosticHost(hostTag)} waitMs=$waitElapsed tokensBefore=${String.format(Locale.US, "%.2f", tokensBefore)} tokensAfter=${String.format(Locale.US, "%.2f", tokensAfter)}"
                        )
                        return
                    } else {
                        // Need to wait for next token
                        val needed = 1.0 - tokens
                        waitTimeMs = (needed * refillIntervalMs).toLong().coerceAtLeast(50L)
                    }
                }

                if (waitTimeMs > 0) {
                    delay(waitTimeMs)
                }
            }
        } finally {
            if (priority == SoundCloudRequestPriority.BACKGROUND) {
                mutex.withLock { waitingBackgroundCount = (waitingBackgroundCount - 1).coerceAtLeast(0) }
            }
        }
    }

    suspend fun onHttp429(retryAfterHeader: String? = null, hostTag: String? = GOVERNED_HOST) {
        mutex.withLock {
            consecutive429Count++
            refillIntervalMs = CONSERVATIVE_REFILL_INTERVAL_MS // Switch to conservative rate ~20/min

            val parsedSeconds = parseRetryAfter(retryAfterHeader)
            val baseBackoffSec = if (parsedSeconds != null && parsedSeconds > 0) {
                parsedSeconds.toDouble()
            } else {
                when (consecutive429Count) {
                    1 -> 60.0
                    2 -> 120.0
                    else -> 300.0
                }
            }

            // Apply +/- 10% jitter
            val jitteredSec = (baseBackoffSec * randomJitterProvider(baseBackoffSec)).coerceAtLeast(5.0).coerceAtMost(360.0)
            val backoffMs = (jitteredSec * 1000).toLong()

            cooldownUntilMonotonicMs = clock() + backoffMs
            tokens = 0.0 // Drain bucket during cooldown

            AppLogger.w(
                TAG,
                "SC_API_GOVERNOR_429 host=${diagnosticHost(hostTag)} consecutive429=$consecutive429Count cooldownMs=$backoffMs refillMode=CONSERVATIVE"
            )
        }
    }

    suspend fun onHttpSuccess() {
        mutex.withLock {
            if (consecutive429Count > 0 && clock() > cooldownUntilMonotonicMs) {
                consecutive429Count = 0
                AppLogger.i(TAG, "SC_API_GOVERNOR_RECOVERED mode=NORMAL")
            }
        }
    }

    private fun parseRetryAfter(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()

        // 1. Try delta seconds integer
        trimmed.toLongOrNull()?.let { return it }

        // 2. Try HTTP-date formats (RFC 1123, RFC 850, asctime)
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEEE, dd-MMM-yy HH:mm:ss z",
            "EEE MMM d HH:mm:ss yyyy"
        )
        for (pattern in formats) {
            try {
                val df = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }
                val date: Date? = df.parse(trimmed)
                if (date != null) {
                    val deltaMs = date.time - System.currentTimeMillis()
                    return (deltaMs / 1000L).coerceAtLeast(1L)
                }
            } catch (_: Throwable) {}
        }
        return null
    }

    fun getAvailableTokens(): Double {
        val now = clock()
        val elapsed = (now - lastRefillMonotonicMs).coerceAtLeast(0)
        return (tokens + elapsed.toDouble() / refillIntervalMs.toDouble()).coerceAtMost(BURST_CAPACITY)
    }

    fun getRefillIntervalMs(): Long = refillIntervalMs

    fun isRateLimited(): Boolean = isInCooldown

    // Testing helper to reset governor state
    fun resetForTesting(initialTokens: Double = BURST_CAPACITY, refillMs: Long = NORMAL_REFILL_INTERVAL_MS) {
        tokens = initialTokens
        lastRefillMonotonicMs = clock()
        refillIntervalMs = refillMs
        cooldownUntilMonotonicMs = 0L
        consecutive429Count = 0
        consecutiveInteractiveCount = 0
        waitingBackgroundCount = 0
    }
}
