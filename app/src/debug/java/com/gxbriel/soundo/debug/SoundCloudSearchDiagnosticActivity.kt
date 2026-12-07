package com.gxbriel.soundo.debug

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.YtDlpRuntimeManager
import com.gxbriel.soundo.network.NetworkRouteManager
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/** Debug-only, metadata-only scsearch probe. It is not referenced by release sources. */
class SoundCloudSearchDiagnosticActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var output: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        output = TextView(this).apply {
            textSize = 13f
            setPadding(24, 24, 24, 24)
            text = "SoundCloud scsearch diagnostic\nЗапуск..."
        }
        setContentView(output)
        scope.launch(Dispatchers.IO) { runDiagnostic() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun runDiagnostic() {
        val queries = listOf(
            "Crystal Castles Vanished",
            "Burial Archangel",
            "bladee Reality Surf",
            "Aphex Twin Xtal",
            "Мумий Тролль Владивосток 2000",
        )
        val report = StringBuilder("SoundCloud scsearch diagnostic\n\n")
        val startedAll = System.currentTimeMillis()
        queries.forEachIndexed { index, query ->
            val run = index + 1
            val routeStarted = System.currentTimeMillis()
            try {
                val route = NetworkRouteManager.activateRouteForDownload(applicationContext)
                val routeMs = System.currentTimeMillis() - routeStarted
                val proxy = route.proxyUrl?.let(::asSocks5h)
                AppLogger.i(TAG, "SC_SEARCH_DIAG run=$run stage=ROUTE route=${route.strategyId} proxy=${proxy.orEmpty()} proxyUsed=${!proxy.isNullOrBlank()} routeMs=$routeMs")

                val request = YoutubeDLRequest("scsearch5:$query").apply {
                    addOption("--flat-playlist")
                    addOption("--skip-download")
                    addOption("--dump-single-json")
                    addOption("--socket-timeout", 10)
                    addOption("--force-ipv4")
                    addOption("--verbose")
                    if (!proxy.isNullOrBlank()) addOption("--proxy", proxy)
                }

                val searchStarted = System.currentTimeMillis()
                val response = YtDlpRuntimeManager.execute(
                    context = applicationContext,
                    request = request,
                    processId = "diag_sc_$run",
                    redirectErrorStream = true,
                )
                val searchMs = System.currentTimeMillis() - searchStarted
                val totalMs = System.currentTimeMillis() - routeStarted
                val success = response.exitCode == 0
                val rawOutput = response.out.orEmpty()
                val parsed = if (success) parseResults(rawOutput) else emptyList()
                AppLogger.i(TAG, "SC_SEARCH_DIAG run=$run stage=SEARCH query=${query.sanitized()} route=${route.strategyId} proxyUsed=${!proxy.isNullOrBlank()} httpMs=$searchMs totalMs=$totalMs exit=${response.exitCode} results=${parsed.size} success=$success")
                if (success) {
                    parsed.forEachIndexed { resultIndex, result ->
                        AppLogger.i(TAG, "SC_SEARCH_DIAG_RESULT run=$run index=${resultIndex + 1} title=${result.title.sanitized()} artist=${result.artist.sanitized()} url=${result.url} duration=${result.duration ?: ""} thumbnail=${result.thumbnail.orEmpty()}")
                    }
                    if (parsed.isEmpty()) {
                        AppLogger.w(TAG, "SC_SEARCH_DIAG run=$run stage=PARSING no_entries rawHead=${rawOutput.take(1200).sanitized()} rawTail=${rawOutput.takeLast(1200).sanitized()}")
                    }
                } else {
                    val verbose = response.out.orEmpty().takeLast(MAX_VERBOSE_CHARS)
                    AppLogger.e(TAG, "SC_SEARCH_DIAG_VERBOSE run=$run query=${query.sanitized()} exit=${response.exitCode}\n$verbose")
                }
                report.append(String.format(Locale.US, "run %d | %d ms route | %d ms search | %d ms total | exit %d | %d results | %s\n", run, routeMs, searchMs, totalMs, response.exitCode, parsed.size, if (success) "SUCCESS" else "FAILURE"))
            } catch (t: Throwable) {
                val totalMs = System.currentTimeMillis() - routeStarted
                AppLogger.e(TAG, "SC_SEARCH_DIAG run=$run stage=ROUTE_OR_SEARCH query=${query.sanitized()} totalMs=$totalMs failure=${t.javaClass.simpleName}: ${t.message}", t)
                report.append(String.format(Locale.US, "run %d | - | - | %d ms total | exception | 0 results | FAILURE\n", run, totalMs))
            }
        }
        report.append("\nRuns completed in ").append(System.currentTimeMillis() - startedAll).append(" ms\nSee logcat tag SC_SEARCH_DIAG for full normalized metadata and verbose failures.")
        runOnUiThread { output.text = report.toString() }
    }

    private fun parseResults(raw: String): List<Result> {
        val root = findJsonObject(raw) ?: return emptyList()
        val entries = root.optJSONArray("entries") ?: return emptyList()
        return (0 until minOf(entries.length(), 10)).mapNotNull { i ->
            val item = entries.opt(i) as? JSONObject ?: return@mapNotNull null
            Result(
                title = item.optString("title"),
                artist = item.optString("uploader").ifBlank { item.optString("channel") },
                url = item.optString("webpage_url").ifBlank { item.optString("url") },
                duration = if (item.has("duration") && !item.isNull("duration")) item.optDouble("duration") else null,
                thumbnail = item.optString("thumbnail").ifBlank { null },
            )
        }
    }

    private fun findJsonObject(raw: String): JSONObject? {
        val starts = raw.indices.filter { raw[it] == '{' }
        for (start in starts) {
            var end = raw.lastIndexOf('}')
            while (end > start) {
                runCatching { JSONObject(raw.substring(start, end + 1)) }
                    .getOrNull()
                    ?.let { candidate -> if (candidate.has("entries")) return candidate }
                end = raw.lastIndexOf('}', end - 1)
            }
        }
        return null
    }

    private data class Result(val title: String, val artist: String, val url: String, val duration: Double?, val thumbnail: String?)

    private fun asSocks5h(proxy: String): String = when {
        proxy.startsWith("socks5h://", ignoreCase = true) -> proxy
        proxy.startsWith("socks5://", ignoreCase = true) -> "socks5h://${proxy.substringAfter("://")}"
        else -> "socks5h://${proxy.substringAfter("://", proxy)}"
    }

    private fun String.sanitized(): String = replace("\n", " ").replace("\r", " ").take(300)

    companion object {
        private const val TAG = "SC_SEARCH_DIAG"
        private const val MAX_VERBOSE_CHARS = 8_000
    }
}
