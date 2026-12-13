package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.NetworkRetryPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Shared bounded retry policy for every direct and orchestrated download entry point. */
internal object DownloadRetryExecutor {
    private const val DEFAULT_ATTEMPTS = 3

    suspend fun <T> execute(
        attempts: Int = DEFAULT_ATTEMPTS,
        beforeAttempt: suspend () -> Unit = {},
        wait: suspend (Long) -> Unit = { delay(it) },
        onRetry: (attempt: Int, delayMs: Long, failure: Throwable) -> Unit = { _, _, _ -> },
        operation: suspend () -> T,
    ): T {
        require(attempts > 0) { "attempts must be positive" }
        var lastFailure: Throwable? = null
        repeat(attempts) { index ->
            beforeAttempt()
            try {
                return operation()
            } catch (failure: Throwable) {
                if (failure is CancellationException || failure is InterruptedException) throw failure
                if (index >= attempts - 1 || !NetworkRetryPolicy.shouldRetryOnSameRoute(failure)) {
                    throw failure
                }
                val delayMs = 750L * (index + 1)
                lastFailure = failure
                onRetry(index + 1, delayMs, failure)
                wait(delayMs)
            }
        }
        throw lastFailure ?: IllegalStateException("download retry failed without an error")
    }
}
