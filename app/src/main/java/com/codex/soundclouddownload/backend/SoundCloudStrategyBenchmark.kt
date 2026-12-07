package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.PathProbeStatus
import com.gxbriel.soundo.network.SoundCloudProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SoundCloudBenchmarkEntry(
    val strategyName: String,
    val args: String,
    val timestamp: Long,
    val searchStatus: PathProbeStatus,
    val searchLatencyMs: Long,
    val bestRank: Int,
) {
    val strategy: String get() = strategyName
    val success: Boolean get() = searchStatus.isSuccess
    val metadataMs: Long get() = searchLatencyMs
    val formatCount: Int get() = if (success) 1 else 0
    val error: String? get() = when (searchStatus) {
        PathProbeStatus.PASS -> null
        PathProbeStatus.TIMEOUT_INCONCLUSIVE -> "timeout"
        PathProbeStatus.HARD_FAIL -> "search_fail"
        PathProbeStatus.NOT_TESTED -> "not_tested"
    }
}

object SoundCloudStrategyBenchmark {
    private const val TAG = "SCStrategyBenchmark"
    private const val SCREEN_QUERY = "music"

    suspend fun run(
        context: Context,
        onProgress: (String) -> Unit = {},
    ): List<SoundCloudBenchmarkEntry> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val strategies = loadStrategies(appContext)
        val outputDir = benchmarkOutputDir(appContext).apply { mkdirs() }
        val results = mutableListOf<SoundCloudBenchmarkEntry>()
        AppLogger.i(TAG, "SC_BENCHMARK_START query=\"$SCREEN_QUERY\" strategies=${strategies.size}")

        for ((index, strategy) in strategies.withIndex()) {
            onProgress("Проверка ${index + 1}/${strategies.size}: ${strategy.label}")
            AppLogger.i(TAG, "SC_BENCHMARK_ATTEMPT strategy=${strategy.label} args=\"${strategy.rawArgs}\"")
            val startedAt = System.currentTimeMillis()
            val proxyUrl = runCatching {
                ByeDpiEngine.getInstance()
                    .start(strategyArgs = strategy.args, bindAddress = "127.0.0.1", port = 0)
                    .getOrThrow()
                    .toSocks5Url()
            }.getOrNull()

            try {
                val probe = SoundCloudProbe.probeSearchNative(appContext, strategy.label, proxyUrl, timeoutMs = 2200L)
                val bestRank = when (probe.first) {
                    PathProbeStatus.PASS -> 0
                    PathProbeStatus.TIMEOUT_INCONCLUSIVE -> 1
                    else -> 2
                }

                val entry = SoundCloudBenchmarkEntry(
                    strategyName = strategy.label,
                    args = strategy.rawArgs,
                    timestamp = System.currentTimeMillis(),
                    searchStatus = probe.first,
                    searchLatencyMs = probe.second,
                    bestRank = bestRank,
                )
                results += entry

                AppLogger.i(
                    TAG,
                    "SC_BENCHMARK_RESULT strategy=${entry.strategyName} search=${entry.searchStatus.name} latency=${entry.searchLatencyMs}ms elapsedMs=${System.currentTimeMillis() - startedAt}"
                )
                writeBenchmarkOutputs(outputDir, results)
            } finally {
                ByeDpiEngine.getInstance().stop()
            }
        }

        val best = results.minWithOrNull(
            compareBy<SoundCloudBenchmarkEntry> { it.bestRank }
                .thenBy { it.searchLatencyMs.takeIf { time -> time > 0L } ?: Long.MAX_VALUE }
        )

        if (best != null) {
            writeBestStrategy(outputDir, best)
            AppLogger.i(
                TAG,
                "SC_BENCHMARK_BEST strategy=${best.strategyName} search=${best.searchStatus.name} latency=${best.searchLatencyMs}ms"
            )
        }

        onProgress("Benchmark complete")
        results
    }

    private data class ParsedStrategy(
        val label: String,
        val rawArgs: String,
        val args: List<String>,
    )

    private fun loadStrategies(context: Context): List<ParsedStrategy> {
        val lines = context.assets.open("proxytest_strategies.list").bufferedReader().useLines { seq ->
            seq.mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isBlank() || trimmed.startsWith("#")) null else trimmed
            }.toList()
        }
        return lines.mapIndexed { index, raw ->
            val parsed = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
            val matched = SoundCloudStrategyRegistry.STRATEGIES.firstOrNull {
                it.engine == "BYEDPI" && it.cliArgs == parsed
            }
            ParsedStrategy(
                label = matched?.id ?: "LIST_${(index + 1).toString().padStart(3, '0')}",
                rawArgs = raw,
                args = parsed,
            )
        }
    }

    private fun benchmarkOutputDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.cacheDir
        return File(base, "device-logs/byedpi-benchmark")
    }

    private fun writeBenchmarkOutputs(outputDir: File, results: List<SoundCloudBenchmarkEntry>) {
        outputDir.mkdirs()
        val array = JSONArray()
        results.forEach { result ->
            array.put(result.toJson())
        }
        File(outputDir, "results.json").writeText(array.toString(2), Charsets.UTF_8)
    }

    private fun writeBestStrategy(outputDir: File, result: SoundCloudBenchmarkEntry) {
        outputDir.mkdirs()
        File(outputDir, "best_soundcloud_strategy.json").writeText(result.toJson().toString(2), Charsets.UTF_8)
    }

    private fun SoundCloudBenchmarkEntry.toJson(): JSONObject = JSONObject().apply {
        put("strategyName", strategyName)
        put("args", args)
        put("timestamp", timestamp)
        put("searchStatus", searchStatus.name)
        put("searchLatencyMs", searchLatencyMs)
        put("bestRank", bestRank)
    }
}
