package com.gxbriel.soundo.network

import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * Injectable profile store contract for route ordering, preferred-route persistence,
 * and failure statistics isolated per network profile ID.
 */
interface RouteProfilePort {
    fun orderedCandidates(profileId: String, defaultPool: List<String>): List<String>
    fun recordSuccess(profileId: String, routeId: String, latencyMs: Long)
    fun recordFailure(profileId: String, routeId: String)
}

class InMemoryRouteProfileStore : RouteProfilePort {
    private val preferredByProfile = ConcurrentHashMap<String, String>()
    private val failuresByProfile = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
    private val successesByProfile = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()

    override fun orderedCandidates(profileId: String, defaultPool: List<String>): List<String> {
        val preferred = preferredByProfile[profileId]
        val failures = failuresByProfile[profileId].orEmpty()
        return defaultPool.sortedWith(
            compareByDescending<String> { it == preferred }
                .thenBy { failures[it] ?: 0 },
        )
    }

    override fun recordSuccess(profileId: String, routeId: String, latencyMs: Long) {
        preferredByProfile[profileId] = routeId
        successesByProfile
            .computeIfAbsent(profileId) { ConcurrentHashMap() }
            .merge(routeId, 1, Int::plus)
    }

    override fun recordFailure(profileId: String, routeId: String) {
        failuresByProfile
            .computeIfAbsent(profileId) { ConcurrentHashMap() }
            .merge(routeId, 1, Int::plus)
    }

    fun preferredRoute(profileId: String): String? = preferredByProfile[profileId]
    fun failureCount(profileId: String, routeId: String): Int = failuresByProfile[profileId]?.get(routeId) ?: 0
    fun successCount(profileId: String, routeId: String): Int = successesByProfile[profileId]?.get(routeId) ?: 0
}

/** Pure policy shared by production retry call sites and unit tests. */
object NetworkRetryPolicy {
    const val MAX_ROUTE_ATTEMPTS = 3

    fun shouldTryAnotherRoute(error: Throwable): Boolean = NetworkErrorClassifier.isNetworkRouteFailure(error)
    fun shouldRetryOnSameRoute(error: Throwable): Boolean =
        NetworkErrorClassifier.classify(error) == NetworkErrorClassifier.ErrorKind.NETWORK_ROUTE

    /** Returns the bounded suffix after [failedIndex], or empty when retry is unsafe. */
    fun <T> candidatesAfterFailure(
        routes: List<T>,
        failedIndex: Int,
        error: Throwable,
        maxAttempts: Int = MAX_ROUTE_ATTEMPTS,
    ): List<T> {
        if (!shouldTryAnotherRoute(error)) return emptyList()
        if (failedIndex !in routes.indices || maxAttempts <= 0 || failedIndex >= maxAttempts - 1) return emptyList()
        return routes.drop(failedIndex + 1).take((maxAttempts - failedIndex - 1).coerceAtLeast(0))
    }

    /**
     * Executes [operation] across ordered routes for [profileId] with bounded attempts/budget,
     * safe cancellation (releasing leases without recording failure), and profile-isolated persistence.
     */
    suspend fun <R> executeWithRouteRetry(
        profileId: String,
        defaultPool: List<String>,
        profilePort: RouteProfilePort,
        maxAttempts: Int = MAX_ROUTE_ATTEMPTS,
        budgetMs: Long = 15_000L,
        clockMs: () -> Long = { System.currentTimeMillis() },
        acquireLease: suspend (routeId: String) -> AutoCloseable = { AutoCloseable { } },
        operation: suspend (routeId: String) -> R,
    ): R {
        val candidates = profilePort.orderedCandidates(profileId, defaultPool)
            .distinct()
            .take(maxAttempts.coerceAtLeast(1))
        val deadline = clockMs() + budgetMs
        var lastError: Throwable? = null

        for ((index, routeId) in candidates.withIndex()) {
            if (index > 0 && clockMs() > deadline) break
            val startMs = clockMs()
            val lease = try {
                acquireLease(routeId)
            } catch (t: Throwable) {
                if (t is CancellationException || t is InterruptedException) throw t
                lastError = t
                if (!shouldTryAnotherRoute(t)) throw t
                profilePort.recordFailure(profileId, routeId)
                continue
            }

            try {
                val result = operation(routeId)
                profilePort.recordSuccess(profileId, routeId, (clockMs() - startMs).coerceAtLeast(0L))
                return result
            } catch (t: Throwable) {
                if (t is CancellationException || t is InterruptedException) throw t
                lastError = t
                if (!shouldTryAnotherRoute(t)) throw t
                profilePort.recordFailure(profileId, routeId)
            } finally {
                runCatching { lease.close() }
            }
        }

        throw lastError ?: IllegalStateException("No route available for profile=$profileId")
    }
}
