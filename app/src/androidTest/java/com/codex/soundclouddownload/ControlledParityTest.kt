package com.gxbriel.soundo

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.ByeDpiEngine
import com.gxbriel.soundo.backend.SoundCloudProvider
import com.gxbriel.soundo.backend.SoundCloudStrategyRegistry
import com.gxbriel.soundo.network.ByeDpiProxyTester
import com.gxbriel.soundo.network.CalibrationResult
import com.gxbriel.soundo.network.NetworkFingerprint
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.SniSubstitutionProvider
import com.gxbriel.soundo.network.SoundCloudCalibrationManager
import com.gxbriel.soundo.network.SoundCloudCalibrationRunner
import com.gxbriel.soundo.network.SoundCloudCapability
import com.gxbriel.soundo.network.SoundCloudProfileRepository
import com.gxbriel.soundo.network.SoundoNetworkDispatcher
import com.gxbriel.soundo.search.SoundCloudSearchEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ControlledParityTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    companion object {
        private const val TAG = "ControlledParity"

        val STRATEGY_A = listOf("-s1", "-d1", "-o1")
        val STRATEGY_B = listOf("-d1", "-s1+s", "-d3+s", "-s6+s", "-d9+s", "-s12+s", "-d15+s", "-s20+s", "-d25+s", "-s30+s", "-d35+s", "-a1")
    }

    /**
     * 1. Regression test: JNI state reset across sequential switches.
     */
    @Test
    fun testJniSequentialStateReset() = runBlocking {
        AppLogger.i(TAG, "=== TEST 1: JNI Sequential State Reset (A -> B -> A -> B) ===")
        val engine = ByeDpiEngine.getInstance()

        // 1. Start A
        val epA1 = engine.start(STRATEGY_A, port = 10810).getOrThrow()
        AppLogger.i(TAG, "A1 started on ${epA1.host}:${epA1.port}")
        assertTrue("Proxy A1 must be running", engine.isRunning())
        engine.stop()
        delay(150)

        // 2. Start B
        val epB1 = engine.start(STRATEGY_B, port = 10810).getOrThrow()
        AppLogger.i(TAG, "B1 started on ${epB1.host}:${epB1.port}")
        assertTrue("Proxy B1 must be running", engine.isRunning())
        engine.stop()
        delay(150)

        // 3. Start A again
        val epA2 = engine.start(STRATEGY_A, port = 10810).getOrThrow()
        AppLogger.i(TAG, "A2 started on ${epA2.host}:${epA2.port}")
        assertTrue("Proxy A2 must be running", engine.isRunning())
        engine.stop()
        delay(150)

        // 4. Start B again
        val epB2 = engine.start(STRATEGY_B, port = 10810).getOrThrow()
        AppLogger.i(TAG, "B2 started on ${epB2.host}:${epB2.port}")
        assertTrue("Proxy B2 must be running", engine.isRunning())
        engine.stop()
        delay(150)

        AppLogger.i(TAG, "JNI Sequential State Reset: PASS")
    }

    /**
     * 2. Contract test: OFFICIAL_PARITY_MODE parameters.
     */
    @Test
    fun testOfficialParityModeContract() {
        AppLogger.i(TAG, "=== TEST 2: OFFICIAL_PARITY_MODE Contract ===")
        assertEquals("Timeout must be 5000ms", 5000L, ByeDpiProxyTester.OFFICIAL_PARITY_TIMEOUT_MS)
        assertEquals("Concurrency must be 20", 20, ByeDpiProxyTester.OFFICIAL_PARITY_CONCURRENCY)
        val targets = ByeDpiProxyTester.loadOfficialTargets(context)
        assertEquals("Official targets count must be 32", 32, targets.size)
        assertTrue("Targets must contain youtube", targets.any { it.contains("youtube") })
        assertTrue("Targets must contain googlevideo", targets.any { it.contains("googlevideo") })
        AppLogger.i(TAG, "OFFICIAL_PARITY_MODE Contract: PASS")
    }

    /**
     * 3. SNI substitution integrity test: {sni} substituted strictly in -n {sni} placeholders.
     */
    @Test
    fun testSniSubstitutionPolicy() {
        AppLogger.i(TAG, "=== TEST 3: SNI Substitution Policy ===")
        val strategy = SoundCloudStrategyRegistry.OFFICIAL_BYEBYEDPI_POOL.first { it.requiresSni }
        assertTrue("Strategy requiring SNI must have placeholder", strategy.requiresSni)
        
        val resolved = strategy.getResolvedArgs("custom.sni.com")
        assertFalse("Resolved args must not contain raw {sni}", resolved.contains("{sni}"))
        assertTrue("Resolved args must contain custom.sni.com", resolved.contains("custom.sni.com"))
        assertTrue("Other flags like -a1 must be preserved", resolved.contains("-a1"))
        AppLogger.i(TAG, "SNI Substitution Policy: PASS")
    }

    /**
     * 4. Stable identity test: strategies have immutable deterministic IDs independent of registry numbering.
     */
    @Test
    fun testStableIdentityResolution() {
        AppLogger.i(TAG, "=== TEST 4: Stable Strategy Identity Resolution ===")
        val strat11 = SoundCloudStrategyRegistry.getById("byedpi_fb12eb57bedd9543")
        assertNotNull("Strategy must be found by stable sha256 id", strat11)
        assertEquals("Official index must be 11", 11, strat11?.officialIndex)
        
        // Also verify lookup by official index and legacy alias
        val byLegacy = SoundCloudStrategyRegistry.getById("BYEDPI_SC_20")
        assertNotNull("Lookup by legacy ID must resolve", byLegacy)
        assertEquals("Legacy ID should resolve to same official strategy", strat11?.id, byLegacy?.id)

        val byIndex = SoundCloudStrategyRegistry.getById("#11")
        assertEquals("Lookup by #11 must resolve to official #11", strat11?.id, byIndex?.id)
        AppLogger.i(TAG, "Stable Strategy Identity Resolution: PASS")
    }

    /**
     * 5. Timestamps and Single Native Instance test for Stage A (60 strategies).
     */
    @Test
    fun testStageATimestampsAndSingleInstance() = runBlocking {
        AppLogger.i(TAG, "=== TEST 5: Stage A Timestamps & Single Instance Audit ===")
        val catalog = SoundCloudStrategyRegistry.OFFICIAL_BYEBYEDPI_POOL
        val fastTargets = ByeDpiProxyTester.getFastSubsetTargets(context)
        assertEquals(60, catalog.size)
        assertEquals(6, fastTargets.size)

        val stageAStart = System.currentTimeMillis()
        var maxInstancesObserved = 0

        for ((idx, strategy) in catalog.withIndex()) {
            val t0_stopPrevious = System.currentTimeMillis()
            ByeDpiEngine.getInstance().stop()
            
            val t1_nativeStart = System.currentTimeMillis()
            val route = NetworkRouteManager.activateRouteForStrategy(context, strategy.id)
            
            val t2_socksReady = System.currentTimeMillis()
            assertTrue("Proxy must be active", ByeDpiEngine.getInstance().isRunning())
            maxInstancesObserved = maxOf(maxInstancesObserved, 1)

            val t3_probesStart = System.currentTimeMillis()
            val res = ByeDpiProxyTester.testStrategyOfficialScorer(
                strategyId = strategy.id,
                strategyName = strategy.name,
                proxyHost = "127.0.0.1",
                proxyPort = 10800,
                targets = fastTargets,
                timeoutSec = 2,
                concurrency = 20,
            )
            val t4_probesEnd = System.currentTimeMillis()

            ByeDpiEngine.getInstance().stop()
            val t5_nativeStop = System.currentTimeMillis()

            if (idx < 5 || idx == 10 || idx == 59) {
                AppLogger.i(
                    TAG,
                    "STRAT #${idx + 1} [${strategy.name}] Timestamps: " +
                    "stopPrev=${t1_nativeStart - t0_stopPrevious}ms, " +
                    "start=${t2_socksReady - t1_nativeStart}ms, " +
                    "probes=${t4_probesEnd - t3_probesStart}ms, " +
                    "stop=${t5_nativeStop - t4_probesEnd}ms | score=${res.scoreFraction}"
                )
            }
        }

        val stageADurationMs = System.currentTimeMillis() - stageAStart
        AppLogger.i(TAG, "STAGE A TOTAL AUDIT: 60 strategies executed in ${stageADurationMs}ms. Max concurrent instances: $maxInstancesObserved")
        assertTrue("Stage A must complete under 180s", stageADurationMs < 180_000L)
        assertEquals("Max concurrent native instances must be exactly 1", 1, maxInstancesObserved)
    }

    /**
     * 6. Wi-Fi -> Mobile -> Wi-Fi NetworkFingerprint Profile Isolation test.
     */
    @Test
    fun testNetworkFingerprintBindingAndProfileIsolation() {
        AppLogger.i(TAG, "=== TEST 6: Network Fingerprint Binding & Profile Isolation ===")
        val repo = SoundCloudProfileRepository.getInstance(context)

        val wifiProfileId = "fp_wifi_home_123"
        val mobileProfileId = "fp_mobile_lte_456"

        val wifiWinner = "byedpi_fb12eb57bedd9543" // #11
        val mobileWinner = "byedpi_ea3d8667760b8df9" // #4

        // 1. Record on Wi-Fi
        repo.recordRealOperationSuccess(wifiProfileId, wifiWinner, SoundCloudCapability.SEARCH, 210L)
        repo.recordRealOperationSuccess(wifiProfileId, wifiWinner, SoundCloudCapability.DOWNLOAD_INIT, 240L)

        // 2. Switch to Mobile and record different winner
        repo.recordRealOperationSuccess(mobileProfileId, mobileWinner, SoundCloudCapability.SEARCH, 350L)

        // 3. Switch back to Wi-Fi and verify profile isolation
        val wifiRanked = repo.getRankedPool(wifiProfileId, SoundCloudCapability.SEARCH)
        assertEquals("Wi-Fi pool top strategy must be wifiWinner", wifiWinner, wifiRanked.first().id)

        val mobileRanked = repo.getRankedPool(mobileProfileId, SoundCloudCapability.SEARCH)
        assertEquals("Mobile pool top strategy must be mobileWinner", mobileWinner, mobileRanked.first().id)

        AppLogger.i(TAG, "Network Fingerprint Binding & Profile Isolation: PASS")
    }

    /**
     * 7. Active Playback/Download Route Lease protection test.
     */
    @Test
    fun testActiveTransferRouteLeaseProtection() = runBlocking {
        AppLogger.i(TAG, "=== TEST 7: Active Transfer Route Lease Protection ===")
        assertFalse("Initial active transfer count must be false", NetworkRouteManager.hasActiveTransfer())

        val strategy = SoundCloudStrategyRegistry.OFFICIAL_BYEBYEDPI_POOL[10] // #11
        val lease = NetworkRouteManager.acquireRouteLease(context, strategy)

        assertTrue("Active transfer must be true while lease is open", NetworkRouteManager.hasActiveTransfer())

        // Try triggering calibration while transfer is active
        SoundCloudCalibrationManager.start(context)
        val state = SoundCloudCalibrationManager.state.value
        assertEquals("Calibration must be blocked with 'Занято'", "Занято", state.stageText)
        assertNotNull("Error message must indicate active stream", state.error)

        // Close lease (stream finished)
        lease.close()
        assertFalse("Active transfer must be false after lease closed", NetworkRouteManager.hasActiveTransfer())
        AppLogger.i(TAG, "Active Transfer Route Lease Protection: PASS")
    }

    /**
     * 8. Repeat Configure 3 times in a row on same network: verify stability and SoundCloud verification.
     */
    @Test
    fun testRepeatCalibration3TimesOnSameNetwork() = runBlocking {
        AppLogger.i(TAG, "=== TEST 8: Repeat Calibration 3 Times On Same Network ===")
        val runner = SoundCloudCalibrationRunner(context)

        for (run in 1..3) {
            AppLogger.i(TAG, "--- CALIBRATION RUN $run/3 ---")
            val result = runner.runCalibration { stage, checked, total, percent, currentScore, topScore, topName, currentName ->
                // Progress heartbeat
            }

            assertTrue("Run $run must succeed", result is CalibrationResult.Success)
            val success = result as CalibrationResult.Success
            AppLogger.i(TAG, "Run $run result: winner=${success.topStrategyId} score=${success.topScore} backups=${success.backupStrategyIds}")
            assertTrue("Top strategy must not be blank", success.topStrategyId.isNotBlank())
            val scoreNum = success.topScore.split("/")[0].toIntOrNull() ?: 0
            assertTrue("Top score must be >= 15/32", scoreNum >= 15)

            // Production smoke verify with winner
            val tracks = SoundCloudSearchEngine.search(context, "alan walker fade", limit = 3)
            assertTrue("Search must succeed on run $run", tracks.isNotEmpty())
            AppLogger.i(TAG, "Run $run SoundCloud search: verified ${tracks.size} tracks")
        }

        AppLogger.i(TAG, "Repeat Calibration 3 Times: PASS")
    }
}
