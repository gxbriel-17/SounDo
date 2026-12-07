package com.gxbriel.soundo.network

import android.content.Context
import android.content.SharedPreferences
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.SoundCloudStrategy
import com.gxbriel.soundo.backend.SoundCloudStrategyRegistry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Isolated persistent repository for [SoundCloudNetworkProfile] records.
 *
 * Manages per-network ranked candidate pools and exploration cycles across app updates.
 * Invalidates cache records if strategy definitions or SHA-256 fingerprints change.
 */
class SoundCloudProfileRepository(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    companion object {
        private const val TAG = "SCProfileRepo"
        const val PREFS_NAME = "soundo_network_profiles_v2"

        private const val KEY_PROFILE_PREFIX = "sc_profile_"
        private const val KEY_TESTED_FP_PREFIX = "tested_fp_"
        private const val KEY_CYCLE_START_PREFIX = "cycle_start_"

        /** Max validated strategies to persist in ranked pool per network profile. */
        const val MAX_VALIDATED_POOL_SIZE = 8

        /** 20 minutes backoff window after a failure for unproven candidates. */
        private const val FAILURE_BACKOFF_MS = 20 * 60 * 1000L

        /** Exploration cycle expiration (10 minutes). */
        private const val EXPLORATION_CYCLE_TTL_MS = 10 * 60 * 1000L

        @Volatile
        private var instance: SoundCloudProfileRepository? = null

        fun getInstance(context: Context): SoundCloudProfileRepository {
            return instance ?: synchronized(this) {
                instance ?: SoundCloudProfileRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    /**
     * Retrieves the network profile, validating and filtering cached records against the StrategyRegistry.
     */
    fun getProfile(profileId: String): SoundCloudNetworkProfile {
        if (profileId.isBlank()) return SoundCloudNetworkProfile(networkProfileId = profileId)
        val key = KEY_PROFILE_PREFIX + profileId
        val raw = prefs.getString(key, null) ?: return SoundCloudNetworkProfile(networkProfileId = profileId)

        return runCatching {
            val root = JSONObject(raw)
            val storedId = root.optString("profileId", profileId)
            val updatedAt = root.optLong("updatedAt", System.currentTimeMillis())
            val recordsObj = root.optJSONObject("records")
            val validatedRecords = mutableMapOf<String, StrategyValidationRecord>()

            if (recordsObj != null) {
                val keys = recordsObj.keys()
                while (keys.hasNext()) {
                    val stratId = keys.next()
                    val obj = recordsObj.getJSONObject(stratId)
                    val fp = obj.optString("fp", "")

                    // Verify against authoritative registry
                    val strat = SoundCloudStrategyRegistry.getById(stratId)
                    if (strat == null || strat.fingerprint != fp) {
                        AppLogger.w(
                            TAG,
                            "SC_ROUTE_RECORD_INVALIDATED id=$stratId cachedFp=$fp currentFp=${strat?.fingerprint}"
                        )
                        continue
                    }

                    val caps = mutableSetOf<SoundCloudCapability>()
                    val capsArr = obj.optJSONArray("caps")
                    if (capsArr != null) {
                        for (i in 0 until capsArr.length()) {
                            runCatching {
                                caps.add(SoundCloudCapability.valueOf(capsArr.getString(i)))
                            }
                        }
                    }

                    val stateStr = obj.optString("state", StrategyValidationState.UNKNOWN.name)
                    val state = runCatching { StrategyValidationState.valueOf(stateStr) }
                        .getOrDefault(StrategyValidationState.UNKNOWN)

                    validatedRecords[stratId] = StrategyValidationRecord(
                        strategyId = stratId,
                        strategyFingerprint = fp,
                        successCount = obj.optInt("success", 0),
                        networkFailureCount = obj.optInt("failure", 0),
                        consecutiveFailures = obj.optInt("consecutiveFailures", 0),
                        lastSuccessAt = obj.optLong("lastSuccess", 0L),
                        lastFailureAt = obj.optLong("lastFailure", 0L),
                        avgProbeLatencyMs = obj.optLong("avgProbeLatency", 0L),
                        avgRealOperationLatencyMs = obj.optLong("avgRealLatency", 0L),
                        lastCompatibilityScore = obj.optInt("compatScore", 0),
                        validatedCapabilities = caps,
                        state = state,
                    )
                }
            }

            SoundCloudNetworkProfile(
                networkProfileId = storedId,
                updatedAt = updatedAt,
                records = validatedRecords,
            )
        }.getOrElse { error ->
            AppLogger.w(TAG, "Failed to deserialize profile $profileId: ${error.message}")
            SoundCloudNetworkProfile(networkProfileId = profileId)
        }
    }

    /**
     * Records a successful real operation (e.g. metadata extraction, search, short link resolve).
     */
    fun recordRealOperationSuccess(
        profileId: String,
        strategyId: String,
        capability: SoundCloudCapability,
        latencyMs: Long,
    ) {
        val strategy = SoundCloudStrategyRegistry.getById(strategyId) ?: return
        val currentProfile = getProfile(profileId)
        val existing = currentProfile.records[strategyId]
        val now = System.currentTimeMillis()

        val newSuccessCount = (existing?.successCount ?: 0) + 1
        val currentAvg = existing?.avgRealOperationLatencyMs ?: 0L
        val newAvg = if (currentAvg <= 0L) latencyMs else (currentAvg * (newSuccessCount - 1) + latencyMs) / newSuccessCount
        val updatedCaps = (existing?.validatedCapabilities ?: emptySet()) + capability

        val updatedRecord = (existing ?: StrategyValidationRecord(
            strategyId = strategyId,
            strategyFingerprint = strategy.fingerprint,
        )).copy(
            strategyId = strategyId,
            strategyFingerprint = strategy.fingerprint,
            successCount = newSuccessCount,
            consecutiveFailures = 0,
            lastSuccessAt = now,
            avgRealOperationLatencyMs = newAvg,
            validatedCapabilities = updatedCaps,
            state = StrategyValidationState.VALIDATED,
        )

        val updatedRecords = currentProfile.records.toMutableMap()
        updatedRecords[strategyId] = updatedRecord

        // Prune pool if it exceeds MAX_VALIDATED_POOL_SIZE
        val pruned = prunePool(updatedRecords)
        saveProfile(currentProfile.copy(records = pruned, updatedAt = now))

        // Successful operation completes the exploration cycle for this profile
        resetExplorationCycle(profileId)

        AppLogger.i(
            TAG,
            "SC_ROUTE_SUCCESS_RECORDED profile=$profileId id=$strategyId cap=${capability.name} count=$newSuccessCount latency=${latencyMs}ms score=${updatedRecord.computeScore(capability).toInt()}"
        )
    }

    /**
     * Records a transport failure during an operation.
     */
    fun recordNetworkFailure(
        profileId: String,
        strategyId: String,
        capability: SoundCloudCapability? = null,
    ) {
        val strategy = SoundCloudStrategyRegistry.getById(strategyId) ?: return
        val currentProfile = getProfile(profileId)
        val existing = currentProfile.records[strategyId]
        val now = System.currentTimeMillis()

        val newFailCount = (existing?.networkFailureCount ?: 0) + 1
        val newConsecutive = (existing?.consecutiveFailures ?: 0) + 1
        val nextState = when {
            newConsecutive >= 3 && (existing?.successCount ?: 0) == 0 -> StrategyValidationState.BACKOFF
            newConsecutive >= 3 -> StrategyValidationState.PROBATION
            else -> existing?.state ?: StrategyValidationState.UNKNOWN
        }

        val updatedRecord = (existing ?: StrategyValidationRecord(
            strategyId = strategyId,
            strategyFingerprint = strategy.fingerprint,
        )).copy(
            strategyId = strategyId,
            strategyFingerprint = strategy.fingerprint,
            networkFailureCount = newFailCount,
            consecutiveFailures = newConsecutive,
            lastFailureAt = now,
            state = nextState,
        )

        val updatedRecords = currentProfile.records.toMutableMap()
        updatedRecords[strategyId] = updatedRecord

        saveProfile(currentProfile.copy(records = updatedRecords, updatedAt = now))

        AppLogger.i(
            TAG,
            "SC_ROUTE_FAIL_RECORDED profile=$profileId id=$strategyId consecutiveFails=$newConsecutive state=${nextState.name}"
        )
    }

    /**
     * Records calibration benchmark results and updates the validated pool for this profile.
     */
    fun recordCalibrationResults(
        profileId: String,
        results: List<StrategyCalibrationResult>,
    ) {
        val currentProfile = getProfile(profileId)
        val updatedRecords = currentProfile.records.toMutableMap()
        val now = System.currentTimeMillis()

        for (res in results) {
            val strat = SoundCloudStrategyRegistry.getById(res.strategyId) ?: continue
            val existing = updatedRecords[res.strategyId]
            val scorePercent = res.scorePercentage

            val newState = when {
                res.searchValidated -> StrategyValidationState.VALIDATED
                res.hasTimeouts -> StrategyValidationState.UNKNOWN
                else -> StrategyValidationState.BACKOFF
            }

            val updatedCaps = (existing?.validatedCapabilities ?: emptySet()) + res.validatedCapabilities

            val record = (existing ?: StrategyValidationRecord(
                strategyId = res.strategyId,
                strategyFingerprint = strat.fingerprint,
            )).copy(
                strategyId = res.strategyId,
                strategyFingerprint = strat.fingerprint,
                lastCompatibilityScore = scorePercent,
                avgProbeLatencyMs = res.totalLatencyMs,
                validatedCapabilities = updatedCaps,
                state = newState,
            )
            updatedRecords[res.strategyId] = record
        }

        val pruned = prunePool(updatedRecords)
        saveProfile(currentProfile.copy(records = pruned, updatedAt = now))
        AppLogger.i(TAG, "SC_ROUTE_CALIBRATION_SAVED profile=$profileId validatedCount=${pruned.values.count { it.state == StrategyValidationState.VALIDATED }}")
    }

    /**
     * Returns the validated ranked candidate pool for this network profile.
     */
    fun getRankedPool(profileId: String, requestedCapability: SoundCloudCapability? = null): List<SoundCloudStrategy> {
        val profile = getProfile(profileId)
        val validRecords = profile.records.values
            .filter { it.state == StrategyValidationState.VALIDATED || it.successCount > 0 }
            .sortedWith(
                compareByDescending<StrategyValidationRecord> { it.computeScore(requestedCapability) }
                    .thenBy { rec ->
                        SoundCloudStrategyRegistry.getById(rec.strategyId)?.officialIndex ?: Int.MAX_VALUE
                    }
                    .thenBy { it.strategyId }
            )

        return validRecords.mapNotNull { SoundCloudStrategyRegistry.getById(it.strategyId) }
    }

    /**
     * Determines whether a candidate should be placed in failure backoff.
     */
    fun shouldBackoff(profileId: String, strategyId: String): Boolean {
        val profile = getProfile(profileId)
        val record = profile.records[strategyId] ?: return false
        if (record.lastFailureAt <= 0L) return false
        if (record.successCount > 0) return false // Proven strategies are never strictly backoff-blocked
        val elapsed = System.currentTimeMillis() - record.lastFailureAt
        return elapsed < FAILURE_BACKOFF_MS
    }

    // -----------------------------------------------------------------------
    // Exploration Cycle Tracking (Retry Resume)
    // -----------------------------------------------------------------------

    fun markFingerprintTested(profileId: String, fingerprint: String) {
        val currentSet = getTestedFingerprints(profileId).toMutableSet()
        currentSet.add(fingerprint)
        val cycleKey = KEY_CYCLE_START_PREFIX + profileId
        val editor = prefs.edit()
        if (!prefs.contains(cycleKey)) {
            editor.putLong(cycleKey, System.currentTimeMillis())
        }
        editor.putStringSet(KEY_TESTED_FP_PREFIX + profileId, currentSet)
        editor.apply()
    }

    fun getTestedFingerprints(profileId: String): Set<String> {
        val cycleStart = prefs.getLong(KEY_CYCLE_START_PREFIX + profileId, 0L)
        if (cycleStart > 0L && (System.currentTimeMillis() - cycleStart > EXPLORATION_CYCLE_TTL_MS)) {
            resetExplorationCycle(profileId)
            return emptySet()
        }
        return prefs.getStringSet(KEY_TESTED_FP_PREFIX + profileId, emptySet()) ?: emptySet()
    }

    fun resetExplorationCycle(profileId: String) {
        prefs.edit()
            .remove(KEY_TESTED_FP_PREFIX + profileId)
            .remove(KEY_CYCLE_START_PREFIX + profileId)
            .apply()
    }

    fun clearProfile(profileId: String) {
        prefs.edit()
            .remove(KEY_PROFILE_PREFIX + profileId)
            .remove(KEY_TESTED_FP_PREFIX + profileId)
            .remove(KEY_CYCLE_START_PREFIX + profileId)
            .apply()
    }

    // -----------------------------------------------------------------------
    // Private Helpers
    // -----------------------------------------------------------------------

    private fun prunePool(records: Map<String, StrategyValidationRecord>): Map<String, StrategyValidationRecord> {
        if (records.size <= MAX_VALIDATED_POOL_SIZE) return records

        // Separate validated/proven from other records
        val sorted = records.values.sortedWith(
            compareByDescending<StrategyValidationRecord> { it.computeScore() }
                .thenBy { rec ->
                    SoundCloudStrategyRegistry.getById(rec.strategyId)?.officialIndex ?: Int.MAX_VALUE
                }
                .thenBy { it.strategyId }
        )
        val top = sorted.take(MAX_VALIDATED_POOL_SIZE)
        return top.associateBy { it.strategyId }
    }

    private fun saveProfile(profile: SoundCloudNetworkProfile) {
        val root = JSONObject()
        root.put("profileId", profile.networkProfileId)
        root.put("updatedAt", profile.updatedAt)

        val recordsObj = JSONObject()
        for ((stratId, rec) in profile.records) {
            val obj = JSONObject()
            obj.put("id", rec.strategyId)
            obj.put("fp", rec.strategyFingerprint)
            obj.put("success", rec.successCount)
            obj.put("failure", rec.networkFailureCount)
            obj.put("consecutiveFailures", rec.consecutiveFailures)
            obj.put("lastSuccess", rec.lastSuccessAt)
            obj.put("lastFailure", rec.lastFailureAt)
            obj.put("avgProbeLatency", rec.avgProbeLatencyMs)
            obj.put("avgRealLatency", rec.avgRealOperationLatencyMs)
            obj.put("compatScore", rec.lastCompatibilityScore)
            obj.put("state", rec.state.name)

            val capsArr = JSONArray()
            rec.validatedCapabilities.forEach { capsArr.put(it.name) }
            obj.put("caps", capsArr)

            recordsObj.put(stratId, obj)
        }
        root.put("records", recordsObj)

        prefs.edit().putString(KEY_PROFILE_PREFIX + profile.networkProfileId, root.toString()).apply()
    }
}
