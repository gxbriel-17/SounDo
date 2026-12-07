package com.gxbriel.soundo.network

import android.content.Context
import com.gxbriel.soundo.backend.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

data class ProxyTargetScore(
    val url: String,
    val passed: Boolean,
    val httpCode: Int?,
    val latencyMs: Long,
    val declaredLength: Long = 0,
    val actualLength: Long = 0,
    val error: String?,
)

data class StrategyProxyTestResult(
    val strategyId: String,
    val strategyName: String,
    val passedCount: Int,
    val totalTargets: Int,
    val avgLatencyMs: Long,
    val soundCloudPassed: Boolean = false,
    val targets: List<ProxyTargetScore> = emptyList(),
) {
    val scoreFraction: String get() = "$passedCount/$totalTargets"
    val scorePercentage: Int get() = if (totalTargets > 0) ((passedCount.toFloat() / totalTargets.toFloat()) * 100).toInt() else 0
}

/**
 * High-precision network tester for ByeByeDPI strategies.
 * Provides:
 *  1. Exact official ByeByeDPI benchmark (YouTube + GoogleVideo targets, HttpURLConnection GET, full stream read).
 *  2. Fast representative subset screening (Stage A).
 *  3. Full official benchmark screening (Stage B).
 */
object ByeDpiProxyTester {
    private const val TAG = "ByeDpiProxyTester"

    const val OFFICIAL_PARITY_TIMEOUT_SEC: Long = 5L
    const val OFFICIAL_PARITY_TIMEOUT_MS: Long = 5000L
    const val OFFICIAL_PARITY_CONCURRENCY: Int = 20
    const val OFFICIAL_PARITY_TARGETS_COUNT: Int = 32

    @Volatile
    private var cachedOfficialTargets: List<String>? = null

    @Volatile
    private var cachedFastSubsetTargets: List<String>? = null

    /**
     * Executes the exact 1:1 official ByeByeDPI benchmark (OFFICIAL_PARITY_MODE):
     *  - Timeout: 5000 ms
     *  - Concurrency: 20 parallel requests
     *  - Target Set: Full 32 official sites (proxytest_youtube.sites + proxytest_googlevideo.sites)
     *  - Scorer: HttpURLConnection GET, followRedirects=true, Connection: close, full body stream read
     */
    suspend fun testStrategyOfficialParity(
        context: Context,
        strategyId: String,
        strategyName: String,
        proxyHost: String = "127.0.0.1",
        proxyPort: Int = 10800,
    ): StrategyProxyTestResult {
        val targets = loadOfficialTargets(context)
        return testStrategyOfficialScorer(
            strategyId = strategyId,
            strategyName = strategyName,
            proxyHost = proxyHost,
            proxyPort = proxyPort,
            targets = targets,
            timeoutSec = OFFICIAL_PARITY_TIMEOUT_SEC,
            concurrency = OFFICIAL_PARITY_CONCURRENCY,
        )
    }

    /**
     * Loads the official 32 targets dynamically from bundled assets.
     */
    fun loadOfficialTargets(context: Context): List<String> {
        cachedOfficialTargets?.let { return it }
        val targets = mutableListOf<String>()
        runCatching {
            context.assets.open("proxytest_youtube.sites").bufferedReader().useLines { lines ->
                targets.addAll(lines.map { it.trim() }.filter { it.isNotEmpty() })
            }
            context.assets.open("proxytest_googlevideo.sites").bufferedReader().useLines { lines ->
                targets.addAll(lines.map { it.trim() }.filter { it.isNotEmpty() })
            }
        }.onFailure { e ->
            AppLogger.w(TAG, "Failed to load targets from assets, using fallback: ${e.message}")
            targets.addAll(FALLBACK_OFFICIAL_TARGETS)
        }
        val distinctList = targets.distinct()
        cachedOfficialTargets = distinctList
        return distinctList
    }

    /**
     * Returns a deterministic 8-target representative subset for fast Stage A screening.
     * 4 YouTube domains + 4 GoogleVideo CDN nodes.
     */
    fun getFastSubsetTargets(context: Context): List<String> {
        cachedFastSubsetTargets?.let { return it }
        val all = loadOfficialTargets(context)
        val ytSubset = all.filter { !it.contains("googlevideo.com") }.take(3)
        val gvSubset = all.filter { it.contains("googlevideo.com") }.take(3)
        val subset = (ytSubset + gvSubset).distinct()
        cachedFastSubsetTargets = subset
        return subset
    }

    /**
     * Tests a strategy against a target set using the 1:1 official ByeByeDPI scoring algorithm.
     */
    suspend fun testStrategyOfficialScorer(
        strategyId: String,
        strategyName: String,
        proxyHost: String = "127.0.0.1",
        proxyPort: Int = 10800,
        targets: List<String>,
        timeoutSec: Long = 5,
        concurrency: Int = 20,
    ): StrategyProxyTestResult = withContext(Dispatchers.IO) {
        val semaphore = Semaphore(concurrency)
        val deferred = targets.map { site ->
            async {
                semaphore.withPermit {
                    checkSiteAccessOfficial(proxyHost, proxyPort, site, timeoutSec)
                }
            }
        }
        val results = deferred.awaitAll()
        val passedList = results.filter { it.passed }
        val passedCount = passedList.size
        val avgLatency = if (passedList.isNotEmpty()) {
            passedList.map { it.latencyMs }.average().toLong()
        } else {
            0L
        }

        AppLogger.i(
            TAG,
            "OFFICIAL_SCORER_RESULT strategy=$strategyId score=$passedCount/${targets.size} avgLatency=${avgLatency}ms"
        )

        StrategyProxyTestResult(
            strategyId = strategyId,
            strategyName = strategyName,
            passedCount = passedCount,
            totalTargets = targets.size,
            avgLatencyMs = avgLatency,
            targets = results,
        )
    }

    private fun checkSiteAccessOfficial(
        proxyHost: String,
        proxyPort: Int,
        site: String,
        timeoutSec: Long
    ): ProxyTargetScore {
        val start = System.currentTimeMillis()
        val formattedUrl = if (site.startsWith("http://") || site.startsWith("https://")) site else "https://$site"
        val url = try {
            URL(formattedUrl)
        } catch (e: Exception) {
            return ProxyTargetScore(
                url = site,
                passed = false,
                httpCode = null,
                latencyMs = 0,
                error = "Invalid URL: ${e.message}"
            )
        }

        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(proxyHost, proxyPort))
        var connection: HttpURLConnection? = null
        return try {
            connection = url.openConnection(proxy) as HttpURLConnection
            connection.connectTimeout = (timeoutSec * 1000).toInt()
            connection.readTimeout = (timeoutSec * 1000).toInt()
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Connection", "close")

            val responseCode = connection.responseCode
            val declaredLength = connection.contentLengthLong

            var actualLength = 0L
            try {
                val inputStream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
                if (inputStream != null) {
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    val limit = if (declaredLength > 0) declaredLength else 1024L * 1024
                    while (actualLength < limit) {
                        val remaining = limit - actualLength
                        val toRead = if (remaining > buffer.size) buffer.size else remaining.toInt()
                        bytesRead = inputStream.read(buffer, 0, toRead)
                        if (bytesRead == -1) break
                        actualLength += bytesRead
                    }
                }
            } catch (_: IOException) {
                // Stream read interrupted by DPI
            }

            val passed = declaredLength <= 0L || actualLength >= declaredLength
            val duration = System.currentTimeMillis() - start
            ProxyTargetScore(
                url = site,
                passed = passed,
                httpCode = responseCode,
                latencyMs = duration,
                declaredLength = declaredLength,
                actualLength = actualLength,
                error = if (passed) null else "Incomplete stream: actual $actualLength < declared $declaredLength",
            )
        } catch (e: Exception) {
            val duration = System.currentTimeMillis() - start
            ProxyTargetScore(
                url = site,
                passed = false,
                httpCode = null,
                latencyMs = duration,
                error = e.message ?: e.javaClass.simpleName,
            )
        } finally {
            connection?.disconnect()
        }
    }

    private val FALLBACK_OFFICIAL_TARGETS = listOf(
        "youtu.be", "youtube.com", "i.ytimg.com", "i9.ytimg.com",
        "yt3.ggpht.com", "yt4.ggpht.com", "googleapis.com", "jnn-pa.googleapis.com",
        "googleusercontent.com", "signaler-pa.youtube.com", "youtubei.googleapis.com",
        "manifest.googlevideo.com", "yt3.googleusercontent.com",
        "rr1---sn-4axm-n8vs.googlevideo.com", "rr1---sn-gvnuxaxjvh-o8ge.googlevideo.com",
        "rr1---sn-ug5onuxaxjvh-p3ul.googlevideo.com", "rr1---sn-ug5onuxaxjvh-n8v6.googlevideo.com",
        "rr4---sn-q4flrnsl.googlevideo.com", "rr10---sn-gvnuxaxjvh-304z.googlevideo.com",
        "rr14---sn-n8v7kn7r.googlevideo.com", "rr16---sn-axq7sn76.googlevideo.com",
        "rr1---sn-8ph2xajvh-5xge.googlevideo.com", "rr1---sn-gvnuxaxjvh-5gie.googlevideo.com",
        "rr12---sn-gvnuxaxjvh-bvwz.googlevideo.com", "rr5---sn-n8v7knez.googlevideo.com",
        "rr1---sn-u5uuxaxjvhg0-ocje.googlevideo.com", "rr2---sn-q4fl6ndl.googlevideo.com",
        "rr5---sn-gvnuxaxjvh-n8vk.googlevideo.com", "rr4---sn-jvhnu5g-c35d.googlevideo.com",
        "rr1---sn-q4fl6n6y.googlevideo.com", "rr2---sn-hgn7ynek.googlevideo.com",
        "rr1---sn-xguxaxjvh-gufl.googlevideo.com"
    )
}
