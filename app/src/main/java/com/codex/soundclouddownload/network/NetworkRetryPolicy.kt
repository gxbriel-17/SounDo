package com.gxbriel.soundo.network

import kotlinx.coroutines.CancellationException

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
}

/** Keep cancellation and thread interruption visible when legacy APIs return [Result]. */
fun <T> Result<T>.preserveCancellation(): Result<T> = onFailure { error ->
    if (error is CancellationException || error is InterruptedException) throw error
}
