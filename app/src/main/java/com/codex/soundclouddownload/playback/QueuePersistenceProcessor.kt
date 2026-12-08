package com.gxbriel.soundo.playback

import kotlinx.coroutines.CancellationException

/** Carries persistence failures forward until an ordered barrier observes them. */
internal class QueuePersistenceProcessor<T>(
    private val isBarrier: (T) -> Boolean,
    private val write: suspend (T) -> Boolean,
) {
    private var failedSinceBarrier = false

    suspend fun process(request: T): Boolean {
        val success = try {
            write(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!success) failedSinceBarrier = true
        if (!isBarrier(request)) return success

        val barrierSucceeded = success && !failedSinceBarrier
        failedSinceBarrier = false
        return barrierSucceeded
    }
}
