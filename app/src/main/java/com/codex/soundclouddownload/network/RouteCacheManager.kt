package com.gxbriel.soundo.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.SoundCloudStrategy
import com.gxbriel.soundo.backend.SoundCloudStrategyRegistry

enum class NetworkType {
    WIFI,
    CELLULAR,
    ETHERNET,
    VPN,
    OTHER,
}

/**
 * Manages caching and true fingerprint-based validation of preferred routing strategies.
 * Integrates with both legacy transport-level stores and the modern per-network [SoundCloudProfileRepository].
 */
object RouteCacheManager {
    private const val TAG = "RouteCacheManager"
    private const val PREFS_NAME = "soundcloud_route_cache"

    private const val KEY_ID_PREFIX = "pref_strategy_id_"
    private const val KEY_FP_PREFIX = "pref_strategy_fp_"

    fun getCurrentNetworkType(context: Context): NetworkType {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkType.OTHER
        val activeNetwork = cm.activeNetwork ?: return NetworkType.OTHER
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return NetworkType.OTHER

        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkType.VPN
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
            else -> NetworkType.OTHER
        }
    }

    /**
     * Retrieves the preferred strategy for the current network profile, verifying that its
     * stored fingerprint matches the current catalog definition.
     */
    fun getValidatedPreferredStrategy(context: Context): SoundCloudStrategy? {
        val profileId = NetworkRouteManager.getCurrentProfileId(context)
        val repo = SoundCloudProfileRepository.getInstance(context)
        val profilePool = repo.getRankedPool(profileId)
        if (profilePool.isNotEmpty()) {
            return profilePool.first()
        }

        // Fallback to transport cache
        val transport = getCurrentNetworkType(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cachedId = prefs.getString(KEY_ID_PREFIX + transport.name, null) ?: return null
        val cachedFp = prefs.getString(KEY_FP_PREFIX + transport.name, null) ?: return null

        val strategy = SoundCloudStrategyRegistry.getById(cachedId)
        if (strategy == null || strategy.fingerprint != cachedFp) {
            AppLogger.w(
                TAG,
                "SC_ROUTE_FINGERPRINT_MISMATCH transport=$transport cachedId=$cachedId cachedFp=$cachedFp actualFp=${strategy?.fingerprint} -> invalidating cache"
            )
            clearPreferred(context, transport)
            return null
        }
        return strategy
    }

    /**
     * Convenience method returning the strategyId of the validated preferred strategy.
     */
    fun getLastWorkingStrategy(context: Context): String? =
        getValidatedPreferredStrategy(context)?.id

    /**
     * Records a strategy as verified working route for the current network profile and transport.
     */
    fun recordSuccess(
        context: Context,
        strategyId: String,
        latencyMs: Long = 0L,
        capability: SoundCloudCapability = SoundCloudCapability.METADATA,
    ) {
        val strategy = SoundCloudStrategyRegistry.getById(strategyId) ?: run {
            AppLogger.w(TAG, "Cannot record success for unknown strategy: $strategyId")
            return
        }
        val profileId = NetworkRouteManager.getCurrentProfileId(context)
        SoundCloudProfileRepository.getInstance(context).recordRealOperationSuccess(
            profileId = profileId,
            strategyId = strategyId,
            capability = capability,
            latencyMs = latencyMs,
        )

        val transport = getCurrentNetworkType(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString(KEY_ID_PREFIX + transport.name, strategy.id)
            putString(KEY_FP_PREFIX + transport.name, strategy.fingerprint)
            apply()
        }
        StrategyHistoryStore.recordSuccess(context, strategy.id, transport, latencyMs)
        AppLogger.i(TAG, "SC_ROUTE_SAVED_PREFERRED id=${strategy.id} fp=${strategy.fingerprint} profile=$profileId transport=$transport")
    }

    /**
     * Records a network failure for a strategy.
     */
    fun recordFailure(
        context: Context,
        strategyId: String,
        capability: SoundCloudCapability? = null,
    ) {
        val profileId = NetworkRouteManager.getCurrentProfileId(context)
        SoundCloudProfileRepository.getInstance(context).recordNetworkFailure(
            profileId = profileId,
            strategyId = strategyId,
            capability = capability,
        )

        val transport = getCurrentNetworkType(context)
        StrategyHistoryStore.recordFailure(context, strategyId, transport)
        val currentPreferred = getValidatedPreferredStrategy(context)
        if (currentPreferred?.id == strategyId) {
            AppLogger.w(TAG, "SC_ROUTE_DEMOTE_PREFERRED id=$strategyId failed on profile=$profileId transport=$transport")
            clearPreferred(context, transport)
        }
    }

    private const val KEY_DIRECT_FAIL_PREFIX = "direct_fail_count_"

    fun recordDirectFailure(context: Context) {
        val transport = getCurrentNetworkType(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = KEY_DIRECT_FAIL_PREFIX + transport.name
        val current = prefs.getInt(key, 0)
        prefs.edit().putInt(key, current + 1).apply()
        AppLogger.i(TAG, "Direct failure count for $transport: ${current + 1}")
    }

    fun shouldSkipLongDirectProbe(context: Context): Boolean {
        val transport = getCurrentNetworkType(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = KEY_DIRECT_FAIL_PREFIX + transport.name
        return prefs.getInt(key, 0) >= 2
    }

    /**
     * Clears the cached preferred strategy for a specific transport, or all transports if null.
     */
    fun clearPreferred(context: Context, transport: NetworkType? = null) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (transport != null) {
            editor.remove(KEY_ID_PREFIX + transport.name)
            editor.remove(KEY_FP_PREFIX + transport.name)
        } else {
            for (t in NetworkType.values()) {
                editor.remove(KEY_ID_PREFIX + t.name)
                editor.remove(KEY_FP_PREFIX + t.name)
            }
        }
        editor.apply()
    }
}
