package com.gxbriel.soundo.network

import android.content.Context
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.ByeDpiEngine
import com.gxbriel.soundo.backend.CompatStatus
import com.gxbriel.soundo.backend.SoundCloudHostCatalog
import com.gxbriel.soundo.backend.SoundCloudStrategy
import com.gxbriel.soundo.backend.SoundCloudStrategyRegistry
import com.gxbriel.soundo.backend.TpwsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ActiveRoute(
    val strategyId: String,
    val proxyUrl: String?,
)

data class RouteBenchmarkResult(
    val strategyId: String,
    val success: Boolean,
    val metadataMs: Long,
    val firstByteMs: Long,
    val sampleDownloadMs: Long,
    val bytes: Long,
    val speedBytesPerSecond: Long,
    val score: Int,
    val details: String,
)

data class SoundCloudPathTestResult(
    val strategyId: String,
    val web: Boolean,
    val apiV2: Boolean,
    val transcoding: Boolean,
    val audio: Boolean,
    val result: Boolean,
    val details: String,
)

object NetworkRouteManager {
    private const val TAG = "NetworkRouteManager"
    const val DEFAULT_ROUTE_ID = "BYEDPI_SC_01"

    /**
     * Serialises all proxy-engine start/stop/switch operations.
     * ByeDPI native runtime runs as a single instance; concurrent switches would corrupt state.
     */
    val routeMutex = Mutex()

    private val activeTransfersCount = java.util.concurrent.atomic.AtomicInteger(0)

    fun hasActiveTransfer(): Boolean = activeTransfersCount.get() > 0

    fun acquireActiveTransferLease(): AutoCloseable {
        val count = activeTransfersCount.incrementAndGet()
        AppLogger.i(TAG, "SC_ROUTE_TRANSFER_LEASE_ACQUIRED activeCount=$count")
        return AutoCloseable {
            val remaining = activeTransfersCount.decrementAndGet().coerceAtLeast(0)
            AppLogger.i(TAG, "SC_ROUTE_TRANSFER_LEASE_RELEASED activeCount=$remaining")
        }
    }

    fun getCurrentProfileId(context: Context): String =
        NetworkFingerprint.fromContext(context).profileId

    // -----------------------------------------------------------------------
    // Ordered Pool Building (Profile-Specific, Capability-Aware, Degraded -S Demotion, Retry-Resume)
    // -----------------------------------------------------------------------

    /**
     * Constructs the ranked candidate pool for the current network profile and operation capability.
     *
     * Ranking policy:
     *  1. Validated candidates for this network profile (persistent ranked pool sorted by score).
     *  2. Historical successes on this profile for the requested [capability].
     *  3. Clean & SNI unproven candidates (CompatStatus.FULL, SNI_SUBSTITUTED) not in failure backoff.
     *  4. Degraded -S unproven candidates (CompatStatus.MD5SIG_ANDROID_DEGRADED) not in failure backoff.
     *  5. Candidates currently in failure backoff (last resort before complete pool exhaustion).
     *
     * @param capability Specific operation capability to optimize ranking for (e.g. SEARCH, SHORT_LINK).
     * @param skipTested If true, skips strategy fingerprints already tested in the current exploration cycle.
     */
    fun buildOrderedPool(
        context: Context,
        capability: SoundCloudCapability? = null,
        skipTested: Boolean = false,
    ): List<SoundCloudStrategy> {
        val profileId = getCurrentProfileId(context)
        val repo = SoundCloudProfileRepository.getInstance(context)
        val allPool = SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL

        // Tier 1: Validated strategies for this profile
        val validatedList = repo.getRankedPool(profileId, capability)
        val validatedIds = validatedList.map { it.id }.toSet()

        val remaining = allPool.filter { it.id !in validatedIds }

        // Tier 2: Strategies with positive capability history for this specific capability
        val profile = repo.getProfile(profileId)
        val tier2 = if (capability != null) {
            remaining.filter {
                profile.records[it.id]?.validatedCapabilities?.contains(capability) == true
            }
        } else emptyList()
        val tier2Ids = tier2.map { it.id }.toSet()

        val unproven = remaining.filter { it.id !in tier2Ids }

        // Tier 3: Clean & SNI unproven candidates not in backoff
        val tier3 = unproven
            .filter { it.compatStatus == CompatStatus.FULL || it.compatStatus == CompatStatus.SNI_SUBSTITUTED }
            .filter { !repo.shouldBackoff(profileId, it.id) }

        // Tier 4: Degraded -S unproven candidates not in backoff
        val tier4 = unproven
            .filter { it.compatStatus == CompatStatus.MD5SIG_ANDROID_DEGRADED || it.compatStatus == CompatStatus.SNI_AND_MD5SIG_DEGRADED }
            .filter { !repo.shouldBackoff(profileId, it.id) }

        // Tier 5: Candidates currently in failure backoff window
        val tier5 = unproven
            .filter { repo.shouldBackoff(profileId, it.id) }

        val rankedList = (validatedList + tier2 + tier3 + tier4 + tier5).distinctBy { it.id }

        if (!skipTested) {
            AppLogger.i(
                TAG,
                "SC_ROUTE_PROFILE id=$profileId pool_size=${rankedList.size} validated_count=${validatedList.size} cap=${capability?.name ?: "ALL"}"
            )
            return rankedList
        }

        val testedFp = repo.getTestedFingerprints(profileId)
        val priorityList = (validatedList + tier2).distinctBy { it.id }
        val explorationList = (tier3 + tier4 + tier5).distinctBy { it.id }
            .filter { it.fingerprint !in testedFp }

        val combined = (priorityList + explorationList).distinctBy { it.id }

        return if (combined.isNotEmpty()) {
            AppLogger.i(
                TAG,
                "SC_ROUTE_PROFILE id=$profileId filtered_pool_size=${combined.size} skipped_tested=${testedFp.size}"
            )
            combined
        } else {
            // All candidates have been tested in this cycle; reset cycle and return full ranked pool
            AppLogger.i(TAG, "SC_ROUTE_RETRY_RESUME profile=$profileId cycle_reset all_tested")
            repo.resetExplorationCycle(profileId)
            rankedList
        }
    }

    // -----------------------------------------------------------------------
    // Strategy Activation & Route Lease
    // -----------------------------------------------------------------------

    suspend fun activateRouteForStrategy(
        context: Context,
        strategyId: String,
    ): ActiveRoute = withContext(Dispatchers.IO) {
        routeMutex.withLock {
            val strategy = SoundCloudStrategyRegistry.getById(strategyId)
                ?: error("Unknown connection strategy: $strategyId")
            val proxyUrl = startProxy(strategy, context.applicationContext)
            AppLogger.i(TAG, "SC_ROUTE_ACTIVATE strategy=${strategy.id} engine=${strategy.engine} proxy=${!proxyUrl.isNullOrBlank()}")
            ActiveRoute(strategy.id, proxyUrl)
        }
    }

    suspend fun acquireRouteLease(
        context: Context,
        strategy: SoundCloudStrategy,
    ): RouteLease = withContext(Dispatchers.IO) {
        routeMutex.withLock {
            val proxyUrl = startProxy(strategy, context.applicationContext)
            val profileId = getCurrentProfileId(context)
            val transferHandle = acquireActiveTransferLease()
            AppLogger.i(TAG, "SC_ROUTE_LEASE_ACQUIRED strategy=${strategy.id} profile=$profileId proxy=${!proxyUrl.isNullOrBlank()}")
            RouteLease(
                strategy = strategy,
                proxyUrl = proxyUrl,
                profileId = profileId,
                activeTransferHandle = transferHandle,
            )
        }
    }

    suspend fun activateRouteForDownload(context: Context): ActiveRoute =
        withContext(Dispatchers.IO) {
            val hosts = SoundCloudHostCatalog.load(context.applicationContext)
            AppLogger.i(TAG, "SC_HOSTS_LOADED count=${hosts.size} hasApiV2=${hosts.contains("api-v2.soundcloud.com")}")

            val ordered = buildOrderedPool(context, skipTested = false)
            routeMutex.withLock {
                val fallback = SoundCloudStrategyRegistry.getById(DEFAULT_ROUTE_ID)
                val candidates = (ordered + listOfNotNull(fallback) + SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL)
                    .distinctBy { it.id }

                var lastError: Throwable? = null
                for (candidate in candidates) {
                    AppLogger.i(TAG, "SC_ROUTE_ATTEMPT id=${candidate.id}")
                    val proxyUrl = try {
                        startProxy(candidate, context.applicationContext)
                    } catch (error: Throwable) {
                        if (error is CancellationException || error is InterruptedException) throw error
                        lastError = error
                        RouteCacheManager.recordFailure(
                            context.applicationContext,
                            candidate.id,
                            SoundCloudCapability.DOWNLOAD_INIT,
                        )
                        AppLogger.w(TAG, "SC_ROUTE_START_FAILED id=${candidate.id} engine=${candidate.engine} reason=${error.message}")
                        null
                    }

                    if (candidate.engine == "DIRECT" || !proxyUrl.isNullOrBlank()) {
                        AppLogger.i(TAG, "SC_ROUTE_ACTIVATE strategy=${candidate.id} engine=${candidate.engine} proxy=${!proxyUrl.isNullOrBlank()}")
                        return@withLock ActiveRoute(candidate.id, proxyUrl)
                    }
                }

                throw lastError ?: IllegalStateException("No route could be activated")
            }
        }

    suspend fun activateFallbackRouteForDownload(
        context: Context,
        failedStrategyId: String,
    ): ActiveRoute = withContext(Dispatchers.IO) {
        val pool = buildOrderedPool(context, skipTested = false)
        val next = pool.firstOrNull { it.id != failedStrategyId }
            ?: SoundCloudStrategyRegistry.getById(DEFAULT_ROUTE_ID)
            ?: SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL.first()
        AppLogger.i(TAG, "SC_ROUTE_FALLBACK_DOWNLOAD next=${next.id} failed=$failedStrategyId")
        activateRouteForStrategy(context, next.id)
    }

    fun selectRouteForPlaylistTrack(context: Context): SoundCloudStrategy {
        val profileId = getCurrentProfileId(context)
        val pool = SoundCloudProfileRepository.getInstance(context).getRankedPool(profileId)
        return pool.firstOrNull()
            ?: SoundCloudStrategyRegistry.getById(DEFAULT_ROUTE_ID)
            ?: SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL.first()
    }

    // -----------------------------------------------------------------------
    // Diagnostics & Lab
    // -----------------------------------------------------------------------

    suspend fun runSoundCloudPathDiagnostic(
        context: Context,
        onProgress: (String) -> Unit,
    ): List<SoundCloudPathTestResult> = withContext(Dispatchers.IO) {
        val route = activateRouteForDownload(context)
        onProgress("Диагностика подключения...")
        val web = SoundCloudProbe.probeWeb(route.strategyId, route.proxyUrl)
        val api = SoundCloudProbe.probeApi(route.strategyId, route.proxyUrl)
        val search = SoundCloudProbe.probeSearchNative(context, route.strategyId, route.proxyUrl)
        val shortLink = SoundCloudProbe.probeShortLinkRedirect(route.strategyId, route.proxyUrl)
        val dl = SoundCloudProbe.probeDownloadInit(route.strategyId, route.proxyUrl)

        val criticalPassed = web.first.isSuccess && api.first.isSuccess && search.first.isSuccess
        val allPassed = criticalPassed && shortLink.first.isSuccess && dl.first.isSuccess
        val passedCount = listOf(web, api, search, shortLink, dl).count { it.first.isSuccess }

        listOf(
            SoundCloudPathTestResult(
                strategyId = route.strategyId,
                web = web.first.isSuccess,
                apiV2 = api.first.isSuccess,
                transcoding = search.first.isSuccess,
                audio = dl.first.isSuccess,
                result = criticalPassed,
                details = "Passed $passedCount/5 capabilities (fullChain=$allPassed)",
            )
        )
    }

    suspend fun runByeDpiCompatibilityTest(
        context: Context,
        onProgress: (String) -> Unit,
    ): List<RouteBenchmarkResult> = withContext(Dispatchers.IO) {
        val route = activateRouteForDownload(context)
        onProgress("Проверка ${route.strategyId}...")
        val probe = SoundCloudProbe.probeSoundCloudTls(route.strategyId, route.proxyUrl)
        listOf(
            RouteBenchmarkResult(
                strategyId = route.strategyId,
                success = probe.isTransportSuccess,
                metadataMs = probe.latencyMs,
                firstByteMs = 0,
                sampleDownloadMs = 0,
                bytes = 0,
                speedBytesPerSecond = 0,
                score = if (probe.isTransportSuccess) 100 else 0,
                details = if (probe.isTransportSuccess) "HTTP ${probe.httpCode} in ${probe.latencyMs}ms" else probe.error?.message ?: "Failed",
            )
        )
    }

    // -----------------------------------------------------------------------
    // Internal Proxy Launcher
    // -----------------------------------------------------------------------

    private suspend fun startProxy(strategy: SoundCloudStrategy, context: Context): String? {
        return when (strategy.engine) {
            "DIRECT" -> null
            "TPWS" -> {
                val endpoint = LocalProxyRuntime.getInstance().start(
                    context = context,
                    port = 10800,
                    strategyName = "tpws",
                    args = strategy.cliArgs,
                ).getOrNull()
                endpoint?.toSocks5Url()
                    ?: throw IllegalStateException("TPWS failed to start for ${strategy.id}")
            }
            else -> {
                val endpoint = ByeDpiEngine.getInstance().start(
                    strategyArgs = strategy.cliArgs,
                    bindAddress = "127.0.0.1",
                    port = 10800,
                ).getOrNull()
                endpoint?.toSocks5Url()
                    ?: throw IllegalStateException("ByeDPI failed to start for ${strategy.id}; lastError=${ByeDpiEngine.getInstance().lastError()}")
            }
        }
    }
}
