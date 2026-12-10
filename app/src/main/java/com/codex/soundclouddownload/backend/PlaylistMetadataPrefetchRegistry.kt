package com.gxbriel.soundo.backend

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class PrefetchAwaitResult { NOT_RUNNING, COMPLETED, CANCELLED, STILL_RUNNING }

/** Thread-safe cache and single-flight registry for playlist metadata prefetch. */
internal class PlaylistMetadataPrefetchRegistry<K : Any, V : Any>(
    private val maxEntries: Int,
) {
    init {
        require(maxEntries > 0)
    }

    private val lock = Any()
    private val cache = LinkedHashMap<K, V>(16, 0.75f, true)
    private val jobs = mutableMapOf<K, Job>()

    fun cached(key: K): V? = synchronized(lock) { cache[key] }

    fun cache(key: K, value: V) = synchronized(lock) {
        cache[key] = value
        while (cache.size > maxEntries) {
            val eldest = cache.entries.iterator()
            eldest.next()
            eldest.remove()
        }
    }

    /** Returns the existing in-flight job, or starts exactly one job for [key]. */
    fun startOrJoin(
        scope: CoroutineScope,
        key: K,
        work: suspend () -> V,
        onSuccess: suspend (V) -> Unit,
        onFailure: suspend (Throwable) -> Unit,
    ): Job = synchronized(lock) {
        jobs[key]?.takeIf { it.isActive }?.let { return@synchronized it }

        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val value = work()
                cache(key, value)
                onSuccess(value)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                onFailure(failure)
            } finally {
                synchronized(lock) {
                    if (jobs[key] === job) jobs.remove(key)
                }
            }
        }
        jobs[key] = job
        job.start()
        job
    }

    fun inFlight(key: K): Job? = synchronized(lock) { jobs[key]?.takeIf { it.isActive } }

    suspend fun awaitOrCancel(
        key: K,
        waitMs: Long,
        cancelWaitMs: Long,
    ): PrefetchAwaitResult {
        val job = inFlight(key) ?: return PrefetchAwaitResult.NOT_RUNNING
        val completed = withTimeoutOrNull(waitMs) {
            job.join()
            true
        } ?: false
        if (completed) return PrefetchAwaitResult.COMPLETED
        if (!job.isActive) return PrefetchAwaitResult.COMPLETED
        val stopped = withTimeoutOrNull(cancelWaitMs) {
            job.cancelAndJoin()
            true
        } ?: false
        return if (stopped || !job.isActive) PrefetchAwaitResult.CANCELLED else PrefetchAwaitResult.STILL_RUNNING
    }

    fun cancelAllAndClear() {
        val activeJobs = synchronized(lock) {
            val jobsToCancel = jobs.values.toList()
            jobs.clear()
            cache.clear()
            jobsToCancel
        }
        activeJobs.forEach { it.cancel() }
    }
}
