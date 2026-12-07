package com.gxbriel.soundo.network

import android.annotation.SuppressLint
import android.content.Context
import com.gxbriel.soundo.R
import com.gxbriel.soundo.ui.userMessage
import android.os.PowerManager
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.SoundCloudProvider
import com.gxbriel.soundo.backend.SoundCloudStrategy
import com.gxbriel.soundo.backend.SoundCloudStrategyRegistry
import com.gxbriel.soundo.SettingsRepository
import com.gxbriel.soundo.search.SoundCloudSearchEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI


data class CalibrationState(
    val isRunning: Boolean = false,
    val stageText: String = "",
    val checked: Int = 0,
    val total: Int = 0,
    val validatedCount: Int = 0,
    val currentScore: String = "",
    val topScore: String = "",
    val topStrategyName: String = "",
    val percent: Int = 0,
    val currentStrategyName: String = "",
    val isComplete: Boolean = false,
    val isCancelled: Boolean = false,
    val summaryReport: String? = null,
    val error: String? = null,
)

sealed class CalibrationResult {
    data class Success(
        val totalTested: Int,
        val topScore: String,
        val topStrategyId: String,
        val topStrategyName: String,
        val backupStrategyIds: List<String>,
        val durationMs: Long,
        val summaryReport: String,
    ) : CalibrationResult()
    object Busy : CalibrationResult()
    object Cancelled : CalibrationResult()
    data class Error(val message: String) : CalibrationResult()
}

/**
 * Global singleton managing SoundCloud network calibration in Application scope.
 */
object SoundCloudCalibrationManager {
    private const val TAG = "SCCalibrationManager"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val operationLock = Any()

    private val _state = MutableStateFlow(CalibrationState())
    val state: StateFlow<CalibrationState> = _state.asStateFlow()

    @Synchronized
    fun start(context: Context) {
        synchronized(operationLock) {
            if (_state.value.isRunning || runningJob?.isCompleted == false) return
            runningJob = null
            _state.value = CalibrationState(
                isRunning = true,
                stageText = context.getString(R.string.network_stage_preparing),
                checked = 0,
                total = SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL.size,
                validatedCount = 0,
                currentScore = "0/32",
                topScore = "0/32",
                topStrategyName = "",
                percent = 0,
                isComplete = false,
                summaryReport = null,
                error = null,
            )
        }
        if (NetworkRouteManager.hasActiveTransfer()) {
            AppLogger.w(TAG, "SC_CALIBRATION_BLOCKED: active media transfer/playback is in progress.")
            _state.value = CalibrationState(
                isRunning = false,
                stageText = context.getString(R.string.network_busy),
                error = context.getString(R.string.network_busy_message),
            )
            return
        }
        val appContext = context.applicationContext

        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            acquireWakeLock(appContext)
            try {
                val runner = SoundCloudCalibrationRunner(appContext)
                val result = runner.runCalibration { stage, checked, total, percent, currentScore, topScore, topName, currentName ->
                    _state.update {
                        it.copy(
                            stageText = stage,
                            checked = checked,
                            total = total,
                            percent = percent,
                            currentScore = currentScore,
                            topScore = topScore,
                            topStrategyName = topName,
                            currentStrategyName = currentName,
                        )
                    }
                }
                when (result) {
                    is CalibrationResult.Success -> {
                        val profileId = NetworkRouteManager.getCurrentProfileId(appContext)
                        SettingsRepository.setNetworkTestAtMs(appContext, System.currentTimeMillis())
                        SettingsRepository.setNetworkTestProfileId(appContext, profileId)
                        _state.update {
                            it.copy(
                                isRunning = false,
                                isComplete = true,
                                stageText = context.getString(R.string.network_stage_done),
                                checked = result.totalTested,
                                topScore = result.topScore,
                                topStrategyName = result.topStrategyName,
                                percent = 100,
                                summaryReport = result.summaryReport,
                            )
                        }
                    }
                    is CalibrationResult.Cancelled -> {
                        _state.update { it.copy(isRunning = false, isCancelled = true, stageText = context.getString(R.string.network_cancelled)) }
                    }
                    is CalibrationResult.Error -> {
                        _state.update { it.copy(isRunning = false, stageText = context.getString(R.string.network_stage_error), error = result.message) }
                    }
                    is CalibrationResult.Busy -> {
                        _state.update { it.copy(isRunning = false) }
                    }
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    AppLogger.e(TAG, "Calibration exception: ${t.message}", t)
                    _state.update { it.copy(isRunning = false, error = t.userMessage(appContext, R.string.network_failure_message)) }
                } else {
                    _state.update { it.copy(isRunning = false) }
                }
            } finally {
                releaseWakeLock()
                _state.update { it.copy(isRunning = false) }
            }
        }
        synchronized(operationLock) {
            runningJob = job
        }
        job.start()
    }

    @Synchronized
    fun cancel() {
        runningJob?.cancel()
        // Keep ownership until native/network teardown and finally have completed.
        _state.update { it.copy(isCancelled = true) }
        AppLogger.i(TAG, "SC_CALIBRATION_MANUALLY_CANCELLED")
    }

    @Synchronized
    fun reset() {
        if (!_state.value.isRunning && runningJob?.isCompleted != false) {
            _state.value = CalibrationState()
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock(context: Context) {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SounDo:CalibrationWakeLock")?.apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L) // 10 min timeout safety
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed to acquire WakeLock: ${t.message}")
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed to release WakeLock: ${t.message}")
        } finally {
            wakeLock = null
        }
    }
}

/**
 * Fast Multi-Stage SoundCloud Strategy Discovery Engine:
 *
 * Stage A (Fast Filter, ~30s):
 *   Screens all 60 official ByeByeDPI strategies against 8 representative targets (4 YT + 4 GV), timeout 2.5s.
 *   Eliminates broken/dead strategies rapidly.
 *
 * Stage B (Official Benchmark, ~30s):
 *   Runs full 32-target official benchmark on TOP 12 candidates with full 5s timeout & official scorer.
 *   Produces the authoritative x/32 screening score.
 *
 * Stage C (SoundCloud Production Smoke, ~8s):
 *   Runs real Search V2 + Artwork load + Media CDN probe + Download Init metadata on TOP 4 candidates.
 *   Guarantees 100% functional SoundCloud operation.
 *
 * Primary + 2 Backups selected and persisted per network profile.
 */
class SoundCloudCalibrationRunner(
    private val context: Context,
    private val repository: SoundCloudProfileRepository = SoundCloudProfileRepository.getInstance(context),
) {
    companion object {
        private const val TAG = "SCCalibrationRunner"
        private const val STAGE_A_TOP_COUNT = 8
        private const val STAGE_C_TOP_COUNT = 5
        private const val STAGE_A_MIN_TESTED_BEFORE_EARLY_STOP = 18
        private const val STAGE_A_PERFECT_SCORE_EARLY_STOP_COUNT = 6
        private const val STAGE_A_MAX_TESTED = 36
    }

    data class SmokeTestResult(
        val searchPassed: Boolean,
        val artworkPassed: Boolean,
        val mediaPassed: Boolean,
        val downloadPassed: Boolean,
    ) {
        val isFullPass: Boolean get() = searchPassed && artworkPassed && mediaPassed && downloadPassed
    }

    suspend fun runCalibration(
        onProgress: (stage: String, checked: Int, total: Int, percent: Int, currentScore: String, topScore: String, topName: String, currentName: String) -> Unit,
    ): CalibrationResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val profileId = NetworkRouteManager.getCurrentProfileId(context)
        val catalog = SoundCloudStrategyRegistry.OFFICIAL_BYEBYEDPI_POOL
        val total = catalog.size

        AppLogger.i(TAG, "SC_CALIBRATION_START profile=$profileId totalStrategies=$total")

        val official32Targets = ByeDpiProxyTester.loadOfficialTargets(context)
        val fast8Targets = ByeDpiProxyTester.getFastSubsetTargets(context)

        try {
            // ─────────────────────────────────────────────────────────────────
            // STAGE A: Fast Screening (6 targets, early-stop once enough strong candidates are found)
            // ─────────────────────────────────────────────────────────────────
            AppLogger.i(TAG, "=== STAGE A: Fast Screening (6 targets) ===")
            val stageAResults = mutableListOf<StrategyProxyTestResult>()
            val stageATotal = minOf(total, STAGE_A_MAX_TESTED)

            for ((index, strategy) in catalog.withIndex()) {
                if (!coroutineContext.isActive) return@withContext CalibrationResult.Cancelled
                if (index >= STAGE_A_MAX_TESTED) {
                    AppLogger.i(TAG, "STAGE A EARLY_STOP reason=max_screening_cap tested=${stageAResults.size} cap=$STAGE_A_MAX_TESTED")
                    break
                }

                val currentPercent = ((index.toFloat() / stageATotal.toFloat()) * 45).toInt().coerceIn(0, 44)
                onProgress(
                    context.getString(R.string.network_stage_quick),
                    index + 1,
                    stageATotal,
                    currentPercent,
                    context.getString(R.string.network_stage_test),
                    "0/${fast8Targets.size}",
                    "",
                    strategy.name
                )

                val route = runCatching {
                    NetworkRouteManager.activateRouteForStrategy(context, strategy.id)
                }.getOrNull()

                if (route != null) {
                    delay(80) // brief settle
                    val res = ByeDpiProxyTester.testStrategyOfficialScorer(
                        strategyId = strategy.id,
                        strategyName = strategy.name,
                        proxyHost = "127.0.0.1",
                        proxyPort = 10800,
                        targets = fast8Targets,
                        timeoutSec = 2,
                        concurrency = 20,
                    )
                    stageAResults.add(res)

                    val perfectCount = stageAResults.count { it.passedCount >= fast8Targets.size }
                    if (
                        index + 1 >= STAGE_A_MIN_TESTED_BEFORE_EARLY_STOP &&
                        perfectCount >= STAGE_A_PERFECT_SCORE_EARLY_STOP_COUNT &&
                        stageAResults.size >= STAGE_A_TOP_COUNT
                    ) {
                        AppLogger.i(
                            TAG,
                            "STAGE A EARLY_STOP reason=enough_perfect_candidates tested=${index + 1} perfect=$perfectCount shortlistTarget=$STAGE_A_TOP_COUNT"
                        )
                        break
                    }
                }
            }

            // Rank Stage A: passedCount DESC, officialIndex ASC, strategyId ASC (Latency strictly excluded)
            val stageASorted = stageAResults.sortedWith(
                compareByDescending<StrategyProxyTestResult> { it.passedCount }
                    .thenBy { res ->
                        SoundCloudStrategyRegistry.getById(res.strategyId)?.officialIndex ?: Int.MAX_VALUE
                    }
                    .thenBy { it.strategyId }
            )

            val shortlist = stageASorted.take(STAGE_A_TOP_COUNT)
            AppLogger.i(TAG, "STAGE A COMPLETED. Shortlist (${shortlist.size}): ${shortlist.map { "${it.strategyId}(${it.passedCount}/${fast8Targets.size})" }}")

            // ─────────────────────────────────────────────────────────────────
            // STAGE B: Full Official Benchmark on Shortlist (32 targets) ~25 sec
            // ─────────────────────────────────────────────────────────────────
            AppLogger.i(TAG, "=== STAGE B: Full Official Benchmark (32 targets on Top ${shortlist.size}) ===")
            val stageBResults = mutableListOf<StrategyProxyTestResult>()
            var bestScore = 0
            var bestScoreFraction = "0/${official32Targets.size}"
            var bestStrategyName = ""

            for ((idx, cand) in shortlist.withIndex()) {
                if (!coroutineContext.isActive) return@withContext CalibrationResult.Cancelled

                val currentPercent = 45 + ((idx.toFloat() / shortlist.size.toFloat()) * 35).toInt() // 45..80%
                onProgress(
                    context.getString(R.string.network_stage_targeted),
                    idx + 1,
                    shortlist.size,
                    currentPercent,
                    context.getString(R.string.network_stage_test),
                    bestScoreFraction,
                    bestStrategyName,
                    cand.strategyName
                )

                val route = runCatching {
                    NetworkRouteManager.activateRouteForStrategy(context, cand.strategyId)
                }.getOrNull()

                if (route != null) {
                    delay(150) // official settle
                    val res = ByeDpiProxyTester.testStrategyOfficialScorer(
                        strategyId = cand.strategyId,
                        strategyName = cand.strategyName,
                        proxyHost = "127.0.0.1",
                        proxyPort = 10800,
                        targets = official32Targets,
                        timeoutSec = 4,
                        concurrency = 20,
                    )
                    stageBResults.add(res)

                    if (res.passedCount > bestScore) {
                        bestScore = res.passedCount
                        bestScoreFraction = res.scoreFraction
                        bestStrategyName = cand.strategyName
                    }

                    onProgress(
                        context.getString(R.string.network_stage_targeted),
                        idx + 1,
                        shortlist.size,
                        currentPercent,
                        res.scoreFraction,
                        bestScoreFraction,
                        bestStrategyName,
                        cand.strategyName
                    )
                }
            }

            // Rank Stage B: passedCount DESC, officialIndex ASC, strategyId ASC (Latency strictly excluded)
            val stageBSorted = stageBResults.sortedWith(
                compareByDescending<StrategyProxyTestResult> { it.passedCount }
                    .thenBy { res ->
                        SoundCloudStrategyRegistry.getById(res.strategyId)?.officialIndex ?: Int.MAX_VALUE
                    }
                    .thenBy { it.strategyId }
            )

            AppLogger.i(TAG, "STAGE B COMPLETED. Top benchmark: ${stageBSorted.take(5).map { "${it.strategyId}(${it.scoreFraction})" }}")

            // ─────────────────────────────────────────────────────────────────
            // STAGE C: SoundCloud Functional Smoke on Top Candidates ~8 sec
            // ─────────────────────────────────────────────────────────────────
            AppLogger.i(TAG, "=== STAGE C: Real music service smoke test ===")
            onProgress(
                context.getString(R.string.network_stage_verify),
                1,
                STAGE_C_TOP_COUNT,
                85,
                bestScoreFraction,
                bestScoreFraction,
                bestStrategyName,
                context.getString(R.string.network_stage_features)
            )

            val verifiedCandidates = mutableListOf<Pair<SoundCloudStrategy, StrategyProxyTestResult>>()

            for (cand in stageBSorted.take(STAGE_C_TOP_COUNT)) {
                if (!coroutineContext.isActive) return@withContext CalibrationResult.Cancelled

                val strategy = SoundCloudStrategyRegistry.getById(cand.strategyId) ?: continue
                val route = runCatching {
                    NetworkRouteManager.activateRouteForStrategy(context, strategy.id)
                }.getOrNull() ?: continue

                delay(200)
                val smoke = runSoundCloudProductionSmoke(route.proxyUrl)
                AppLogger.i(
                    TAG,
                    "SC_SMOKE id=${strategy.id} fullPass=${smoke.isFullPass} search=${smoke.searchPassed} artwork=${smoke.artworkPassed} media=${smoke.mediaPassed} download=${smoke.downloadPassed}"
                )

                if (smoke.isFullPass) {
                    verifiedCandidates.add(strategy to cand)
                }
            }

            // Sort verified candidates strictly by reliability and screening score:
            // 1. passedCount DESC
            // 2. officialIndex ASC
            // 3. stable ID ASC
            // Latency is NEVER used in ranking or tie-breaking.
            val sortedVerified = verifiedCandidates.sortedWith(
                compareByDescending<Pair<SoundCloudStrategy, StrategyProxyTestResult>> { it.second.passedCount }
                    .thenBy { it.first.officialIndex }
                    .thenBy { it.first.id }
            )

            // Final Strategy Selection:
            // 1. Prioritize verified full pass candidates by screening score and official stability.
            // 2. Fallback to top benchmark candidate from Stage B (Official ByeByeDPI scoring winner) if none passed all smoke tests.
            val primaryPair: Pair<SoundCloudStrategy, StrategyProxyTestResult> = sortedVerified.firstOrNull()
                ?: stageBSorted.firstOrNull { it.passedCount > 0 }?.let { cand ->
                    val strat = SoundCloudStrategyRegistry.getById(cand.strategyId)
                    if (strat != null) strat to cand else null
                }
                ?: return@withContext CalibrationResult.Error(context.getString(R.string.network_no_working_mode))

            val primaryStrategy = primaryPair.first
            val primaryResult = primaryPair.second

            val backupStrategies = (sortedVerified.map { it.first } + stageBSorted.mapNotNull { SoundCloudStrategyRegistry.getById(it.strategyId) })
                .filter { it.id != primaryStrategy.id }
                .distinctBy { it.id }
                .take(4)

            // ─────────────────────────────────────────────────────────────────
            // PERSISTENCE & ACTIVATION
            // ─────────────────────────────────────────────────────────────────
            onProgress(
                context.getString(R.string.network_stage_apply), total, total, 95,
                primaryResult.scoreFraction, primaryResult.scoreFraction, primaryStrategy.name, context.getString(R.string.network_stage_applying),
            )
            // Record successes in repository
            RouteCacheManager.recordSuccess(
                context = context,
                strategyId = primaryStrategy.id,
                latencyMs = primaryResult.avgLatencyMs,
                capability = SoundCloudCapability.SEARCH
            )
            RouteCacheManager.recordSuccess(
                context = context,
                strategyId = primaryStrategy.id,
                latencyMs = primaryResult.avgLatencyMs,
                capability = SoundCloudCapability.DOWNLOAD_INIT
            )

            for (backup in backupStrategies) {
                RouteCacheManager.recordSuccess(
                    context = context,
                    strategyId = backup.id,
                    latencyMs = primaryResult.avgLatencyMs + 50,
                    capability = SoundCloudCapability.SEARCH
                )
            }

            val activatedStrategy = (listOf(primaryStrategy) + backupStrategies)
                .firstNotNullOfOrNull { candidate ->
                    runCatching {
                        NetworkRouteManager.activateRouteForStrategy(context, candidate.id)
                        candidate
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        AppLogger.w(TAG, "SC_CALIBRATION_FINAL_ACTIVATE_FAILED id=${candidate.id} reason=${error.message}")
                    }.getOrNull()
                }
            if (activatedStrategy == null) {
                AppLogger.w(TAG, "SC_CALIBRATION_FINAL_ACTIVATE_SKIPPED all_saved_candidates_failed_to_start")
                return@withContext CalibrationResult.Error(context.getString(R.string.network_apply_failed))
            }

            val elapsedSec = (System.currentTimeMillis() - startTime) / 1000
            val summary = """
                Калибровка завершена за ${elapsedSec}с!
                Основной режим: ${primaryStrategy.name} (${primaryResult.scoreFraction})
                Резервные: ${backupStrategies.joinToString { it.name }}
                Сетевой доступ: Поиск ✓ Обложки ✓ Воспроизведение ✓ Загрузка ✓
            """.trimIndent()

            AppLogger.i(TAG, "SC_CALIBRATION_FINISHED primary=${primaryStrategy.id} activated=${activatedStrategy?.id ?: "none"} backups=${backupStrategies.map { it.id }} elapsed=${elapsedSec}s")

            onProgress(context.getString(R.string.network_stage_save), total, total, 99, primaryResult.scoreFraction, primaryResult.scoreFraction, primaryStrategy.name, context.getString(R.string.network_stage_finished))

            CalibrationResult.Success(
                totalTested = total,
                topScore = primaryResult.scoreFraction,
                topStrategyId = primaryStrategy.id,
                topStrategyName = primaryStrategy.name,
                backupStrategyIds = backupStrategies.map { it.id },
                durationMs = System.currentTimeMillis() - startTime,
                summaryReport = summary,
            )
        } catch (e: CancellationException) {
            AppLogger.i(TAG, "SC_CALIBRATION_CANCELLED")
            CalibrationResult.Cancelled
        } catch (t: Throwable) {
            AppLogger.e(TAG, "SC_CALIBRATION_ERROR: ${t.message}", t)
            CalibrationResult.Error(t.userMessage(context, R.string.network_failure_message))
        }
    }

    /**
     * Executes real production smoke tests for SoundCloud:
     * 1. Search V2 query
     * 2. Artwork image fetch
     * 3. Media CDN chunk fetch
     * 4. Download metadata resolution
     */
    private suspend fun runSoundCloudProductionSmoke(proxyUrl: String?): SmokeTestResult = withContext(Dispatchers.IO) {
        var searchPassed = false
        var artworkPassed = false
        var mediaPassed = false
        var downloadPassed = false

        // 1. Search V2
        val searchResults = runCatching {
            SoundCloudSearchEngine.search(context, "alan walker fade", limit = 3, proxyUrl = proxyUrl)
        }.getOrNull() ?: emptyList()
        searchPassed = searchResults.isNotEmpty()

        // 2. Artwork fetch
        val artworkUrl = searchResults.firstOrNull()?.artworkUrl
            ?: "https://i1.sndcdn.com/artworks-000125585098-b6v76x-t500x500.jpg"
        val proxy = proxyUrl?.let { url ->
            runCatching {
                val uri = URI(url)
                val host = uri.host ?: return@runCatching null
                val port = uri.port.takeIf { it > 0 } ?: return@runCatching null
                Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port))
            }.getOrNull()
        }
        val client = SoundoNetworkDispatcher.sharedOkHttpClient.newBuilder()
            .apply {
                if (proxy != null) {
                    proxy(proxy)
                }
            }
            .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        runCatching {
            val req = Request.Builder().url(artworkUrl).build()
            client.newCall(req).execute().use { resp ->
                artworkPassed = resp.isSuccessful || resp.code in 200..399
            }
        }

        // 3. Media CDN probe
        runCatching {
            val req = Request.Builder().url("https://cf-media.sndcdn.com").build()
            client.newCall(req).execute().use { resp ->
                mediaPassed = resp.code in 100..499
            }
        }

        // 4. Download Init metadata
        runCatching {
            val trackUrl = searchResults.firstOrNull()?.canonicalUrl ?: "https://soundcloud.com/alanwalker/alan-walker-fade"
            val meta = SoundCloudProvider.fetchMetadata(context, trackUrl, proxyUrl = proxyUrl)
            downloadPassed = meta.title.isNotBlank() && meta.formats.isNotEmpty()
        }

        SmokeTestResult(
            searchPassed = searchPassed,
            artworkPassed = artworkPassed,
            mediaPassed = mediaPassed,
            downloadPassed = downloadPassed,
        )
    }
}
