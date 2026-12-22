package com.gxbriel.soundo.waveform

import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * A cancelled coroutine may finish before a blocking decoder call returns.
 * Keep that call on a single bounded worker and let callers use their fallback
 * immediately if the worker is still occupied.
 */
internal class BoundedDecodeRunner(
    private val executor: ThreadPoolExecutor = ThreadPoolExecutor(
        0, 1, 30, TimeUnit.SECONDS, SynchronousQueue(),
        { task -> Thread(task, "SounDo-WaveformDecode").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    ),
) {
    suspend fun <T> run(onCancel: () -> Unit = {}, decode: (AtomicBoolean) -> T?): T? =
        suspendCancellableCoroutine { continuation ->
            val cancelled = AtomicBoolean(false)
            val task = FutureTask<Unit> {
                val result = if (cancelled.get()) null else runCatching { decode(cancelled) }.getOrNull()
                continuation.resume(result)
            }
            continuation.invokeOnCancellation {
                cancelled.set(true)
                task.cancel(true)
                onCancel()
            }
            try {
                executor.execute(task)
            } catch (_: RejectedExecutionException) {
                continuation.resume(null)
            }
        }
}
