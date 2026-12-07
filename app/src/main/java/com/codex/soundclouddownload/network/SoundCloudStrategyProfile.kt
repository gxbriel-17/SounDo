package com.gxbriel.soundo.network

import com.gxbriel.soundo.backend.SoundCloudStrategy

/**
 * SoundCloud operational capabilities for route learning.
 */
enum class SoundCloudCapability {
    SHORT_LINK,      // on.soundcloud.com -> 302 location resolution
    CANONICAL_URL,   // soundcloud.com/artist/track HTTP/TLS accessibility
    METADATA,        // api-v2.soundcloud.com and metadata extractor
    SEARCH,          // scsearch queries via yt-dlp
    DOWNLOAD_INIT,   // media CDN URL resolution & first byte acquisition
}

enum class StrategyValidationState {
    VALIDATED,  // Confirmed working via real operations or full calibration
    PROBATION,  // Tested positive in probe, pending real operation confirmation
    BACKOFF,    // Recently failed on this profile, temporarily deprioritized
    UNKNOWN,    // Not yet tested on this profile
}

/**
 * Historical telemetry and validation evidence for a strategy candidate on a specific network profile.
 */
data class StrategyValidationRecord(
    val strategyId: String,
    val strategyFingerprint: String,
    val successCount: Int = 0,
    val networkFailureCount: Int = 0,
    val consecutiveFailures: Int = 0,
    val lastSuccessAt: Long = 0L,
    val lastFailureAt: Long = 0L,
    val avgProbeLatencyMs: Long = 0L,
    val avgRealOperationLatencyMs: Long = 0L,
    val lastCompatibilityScore: Int = 0, // 0..100
    val validatedCapabilities: Set<SoundCloudCapability> = emptySet(),
    val state: StrategyValidationState = StrategyValidationState.UNKNOWN,
) {
    val totalAttempts: Int get() = successCount + networkFailureCount

    val successRate: Double
        get() = if (totalAttempts == 0) 0.0 else successCount.toDouble() / totalAttempts

    /**
     * Computes ranking score for this strategy on the network profile.
     * Factors in real operations, success rate, recency, low failure streak, and capability confirmations.
     * Latency is strictly excluded from ranking and preserved only as diagnostic telemetry.
     */
    fun computeScore(requestedCapability: SoundCloudCapability? = null): Double {
        var score = 0.0

        // Real operation successes are the strongest signal (up to +70 pts)
        score += (successRate * 40.0)
        score += minOf(successCount * 5.0, 30.0)

        // Capability-specific bonus (up to +15 pts)
        if (requestedCapability != null && validatedCapabilities.contains(requestedCapability)) {
            score += 15.0
        } else {
            score += minOf(validatedCapabilities.size * 3.0, 15.0)
        }

        // Recency bonus: operations within last 24h get up to +10 pts
        if (lastSuccessAt > 0L) {
            val hoursSinceSuccess = (System.currentTimeMillis() - lastSuccessAt) / (1000.0 * 60 * 60)
            if (hoursSinceSuccess < 24.0) {
                score += (24.0 - hoursSinceSuccess) / 2.4
            }
        }

        // Consecutive failures penalty
        score -= (consecutiveFailures * 12.0)

        // Compatibility / screening test score contribution (up to +10 pts)
        if (lastCompatibilityScore > 0) {
            score += (lastCompatibilityScore / 10.0)
        }

        return score.coerceAtLeast(0.0)
    }
}

/**
 * Isolated profile record for a single network environment.
 */
data class SoundCloudNetworkProfile(
    val networkProfileId: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val records: Map<String, StrategyValidationRecord> = emptyMap(),
)

/**
 * An active, thread-safe lease on a validated route.
 * Propagated through the entire download/extraction pipeline (shortlink -> canonical -> metadata -> download init)
 * ensuring that the same working strategy is used without resetting to default.
 */
data class RouteLease(
    val strategy: SoundCloudStrategy,
    val proxyUrl: String?,
    val profileId: String,
    val leaseTimestamp: Long = System.currentTimeMillis(),
    val activeTransferHandle: AutoCloseable? = null,
) : AutoCloseable {
    val strategyId: String get() = strategy.id

    override fun close() {
        activeTransferHandle?.close()
    }
}

enum class PathProbeStatus {
    PASS,
    HARD_FAIL,
    TIMEOUT_INCONCLUSIVE,
    NOT_TESTED;

    val isSuccess: Boolean get() = this == PASS
    val isTimeout: Boolean get() = this == TIMEOUT_INCONCLUSIVE
    val isHardFail: Boolean get() = this == HARD_FAIL
}

/**
 * Detailed multi-capability matrix result of a strategy calibration test.
 */
data class StrategyCalibrationResult(
    val strategyId: String,
    val strategyFingerprint: String,
    val pathResults: Map<SoundCloudCapability, PathProbeStatus> = emptyMap(),
    val pathLatencies: Map<SoundCloudCapability, Long> = emptyMap(),
    val totalLatencyMs: Long = 0L,
    val validatedCapabilities: Set<SoundCloudCapability> = emptySet(),
    val details: String = "",
) {
    val webValidated: Boolean get() = pathResults[SoundCloudCapability.CANONICAL_URL]?.isSuccess == true
    val apiValidated: Boolean get() = pathResults[SoundCloudCapability.METADATA]?.isSuccess == true
    val searchValidated: Boolean get() = pathResults[SoundCloudCapability.SEARCH]?.isSuccess == true
    val shortLinkValidated: Boolean get() = pathResults[SoundCloudCapability.SHORT_LINK]?.isSuccess == true
    val downloadValidated: Boolean get() = pathResults[SoundCloudCapability.DOWNLOAD_INIT]?.isSuccess == true

    /**
     * Full chain is validated if essential audio flow capabilities (WEB/CANONICAL, API/METADATA, SEARCH) pass.
     */
    val fullChainValidated: Boolean
        get() = webValidated && apiValidated && searchValidated

    val hasTimeouts: Boolean
        get() = pathResults.values.any { it.isTimeout }

    val isHardFail: Boolean
        get() = pathResults.values.any { it.isHardFail } && !hasAnyPass

    val hasAnyPass: Boolean
        get() = validatedCapabilities.isNotEmpty()

    val criticalPassed: Int
        get() = (if (webValidated) 1 else 0) + (if (apiValidated) 1 else 0) + (if (searchValidated) 1 else 0)

    val criticalTotal: Int get() = 3

    val overallPassed: Int get() = validatedCapabilities.size
    val overallTotal: Int get() = SoundCloudCapability.entries.size

    val isCriticalSuccess: Boolean get() = fullChainValidated
    val scorePercentage: Int get() = if (overallTotal > 0) (overallPassed * 100) / overallTotal else 0
}
