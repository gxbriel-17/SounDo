package com.gxbriel.soundo.network

import android.content.Context
import com.gxbriel.soundo.backend.AppLogger
import org.json.JSONArray
import org.json.JSONObject

data class StrategyStats(
    val strategyId: String,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val lastSuccessAt: Long = 0L,
    val lastFailureAt: Long = 0L,
    val avgLatencyMs: Long = 0L,
) {
    val successRate: Double
        get() {
            val total = successCount + failureCount
            return if (total == 0) 0.0 else successCount.toDouble() / total
        }
}

/**
 * Local-only persistent history store for strategy performance and exploration state.
 * No remote telemetry or network fingerprinting; all statistics stay on-device in SharedPreferences.
 */
object StrategyHistoryStore {
    private const val TAG = "StrategyHistoryStore"
    private const val PREFS_NAME = "soundo_strategy_history"

    private const val KEY_PREFIX_STATS = "stats_"
    private const val KEY_PREFIX_TESTED_FP = "tested_fp_"
    private const val KEY_PREFIX_CYCLE_START = "cycle_start_"

    /** 20 minutes backoff window after a network failure. */
    private const val FAILURE_BACKOFF_WINDOW_MS = 20 * 60 * 1000L

    /** Exploration cycle expires after 10 minutes, resetting tested fingerprints. */
    private const val EXPLORATION_CYCLE_TTL_MS = 10 * 60 * 1000L

    fun recordSuccess(
        context: Context,
        strategyId: String,
        transport: NetworkType,
        latencyMs: Long,
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getStatsForStrategy(context, transport, strategyId)
        val newSuccess = current.successCount + 1
        val newAvg = if (current.avgLatencyMs <= 0L) {
            latencyMs
        } else {
            (current.avgLatencyMs * current.successCount + latencyMs) / newSuccess
        }
        val updated = current.copy(
            successCount = newSuccess,
            lastSuccessAt = System.currentTimeMillis(),
            avgLatencyMs = newAvg,
        )
        saveStats(prefs, transport, updated)
        // A success finishes the exploration cycle for this transport
        resetExplorationCycle(context, transport)
        AppLogger.i(TAG, "SC_ROUTE_RECORD_SUCCESS id=$strategyId transport=$transport count=$newSuccess avgLatency=${newAvg}ms")
    }

    fun recordFailure(
        context: Context,
        strategyId: String,
        transport: NetworkType,
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getStatsForStrategy(context, transport, strategyId)
        val updated = current.copy(
            failureCount = current.failureCount + 1,
            lastFailureAt = System.currentTimeMillis(),
        )
        saveStats(prefs, transport, updated)
        AppLogger.i(TAG, "SC_ROUTE_RECORD_FAILURE id=$strategyId transport=$transport count=${updated.failureCount}")
    }

    fun shouldBackoff(context: Context, strategyId: String, transport: NetworkType): Boolean {
        val stats = getStatsForStrategy(context, transport, strategyId)
        if (stats.lastFailureAt <= 0L) return false
        // If it previously had confirmed successes, do not strictly backoff as it may just be transient
        if (stats.successCount > 0) return false
        val elapsed = System.currentTimeMillis() - stats.lastFailureAt
        return elapsed < FAILURE_BACKOFF_WINDOW_MS
    }

    fun getStats(context: Context, transport: NetworkType): Map<String, StrategyStats> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PREFIX_STATS + transport.name, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = mutableMapOf<String, StrategyStats>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.getString("id")
                map[id] = StrategyStats(
                    strategyId = id,
                    successCount = obj.optInt("success", 0),
                    failureCount = obj.optInt("failure", 0),
                    lastSuccessAt = obj.optLong("last_success", 0L),
                    lastFailureAt = obj.optLong("last_failure", 0L),
                    avgLatencyMs = obj.optLong("avg_latency", 0L),
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    // -----------------------------------------------------------------------
    // Exploration Cycle & Resume on Retry Mechanics
    // -----------------------------------------------------------------------

    /**
     * Marks a strategy fingerprint as already tested in the current exploration cycle.
     */
    fun markFingerprintTested(context: Context, transport: NetworkType, fingerprint: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentSet = getTestedFingerprints(context, transport).toMutableSet()
        currentSet.add(fingerprint)
        val cycleKey = KEY_PREFIX_CYCLE_START + transport.name
        val now = System.currentTimeMillis()
        val editor = prefs.edit()
        if (!prefs.contains(cycleKey)) {
            editor.putLong(cycleKey, now)
        }
        editor.putStringSet(KEY_PREFIX_TESTED_FP + transport.name, currentSet)
        editor.apply()
    }

    /**
     * Returns the set of strategy fingerprints already tested during the current exploration cycle.
     * Automatically clears and returns empty if the cycle has expired (TTL).
     */
    fun getTestedFingerprints(context: Context, transport: NetworkType): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cycleStart = prefs.getLong(KEY_PREFIX_CYCLE_START + transport.name, 0L)
        if (cycleStart > 0L && (System.currentTimeMillis() - cycleStart > EXPLORATION_CYCLE_TTL_MS)) {
            resetExplorationCycle(context, transport)
            return emptySet()
        }
        return prefs.getStringSet(KEY_PREFIX_TESTED_FP + transport.name, emptySet()) ?: emptySet()
    }

    /**
     * Resets the exploration cycle for the transport (e.g. after a success or full exhaustion).
     */
    fun resetExplorationCycle(context: Context, transport: NetworkType) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_PREFIX_TESTED_FP + transport.name)
            .remove(KEY_PREFIX_CYCLE_START + transport.name)
            .apply()
    }

    // -----------------------------------------------------------------------
    // Private Helpers
    // -----------------------------------------------------------------------

    private fun getStatsForStrategy(context: Context, transport: NetworkType, strategyId: String): StrategyStats {
        return getStats(context, transport)[strategyId] ?: StrategyStats(strategyId = strategyId)
    }

    private fun saveStats(prefs: android.content.SharedPreferences, transport: NetworkType, updated: StrategyStats) {
        val currentMap = runCatching {
            val raw = prefs.getString(KEY_PREFIX_STATS + transport.name, null)
            if (raw != null) {
                val arr = JSONArray(raw)
                val map = mutableMapOf<String, StrategyStats>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    map[id] = StrategyStats(
                        strategyId = id,
                        successCount = obj.optInt("success", 0),
                        failureCount = obj.optInt("failure", 0),
                        lastSuccessAt = obj.optLong("last_success", 0L),
                        lastFailureAt = obj.optLong("last_failure", 0L),
                        avgLatencyMs = obj.optLong("avg_latency", 0L),
                    )
                }
                map
            } else mutableMapOf()
        }.getOrDefault(mutableMapOf())

        currentMap[updated.strategyId] = updated

        val outArr = JSONArray()
        for ((_, stats) in currentMap) {
            val obj = JSONObject()
            obj.put("id", stats.strategyId)
            obj.put("success", stats.successCount)
            obj.put("failure", stats.failureCount)
            obj.put("last_success", stats.lastSuccessAt)
            obj.put("last_failure", stats.lastFailureAt)
            obj.put("avg_latency", stats.avgLatencyMs)
            outArr.put(obj)
        }
        prefs.edit().putString(KEY_PREFIX_STATS + transport.name, outArr.toString()).apply()
    }
}
