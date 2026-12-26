package com.gxbriel.soundo.waveform

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** The budget covers both waiting for the decoder and every fallback. */
internal suspend fun <T> withWaveformGenerationPermit(
    semaphore: Semaphore,
    timeoutMs: Long,
    block: suspend () -> T,
): T? = withTimeoutOrNull(timeoutMs) { semaphore.withPermit { block() } }
