package com.gxbriel.soundo.backend

/**
 * Compares useful, already-requested HLS media segments. A successful but slow
 * direct transfer is not a connectivity failure. Keep the two policies separate.
 *
 * One proxy sample at a time; other workers continue downloading directly.
 * No extra HTTP requests, no new proxy providers, no signed URLs in state.
 */
internal class HlsMediaRouteSpeedPolicy(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    internal data class Key(val host: String, val proxyIdentity: Any)
    internal data class Choice internal constructor(
        internal val key: Key,
        internal val generation: Long,
        internal val probeId: Long?,
        val useProxy: Boolean,
    )

    internal data class Comparison(val directBytesPerSec: Long, val proxyBytesPerSec: Long, val proxyWins: Boolean)

    private enum class Phase { DIRECT, PROBE, KEEP_DIRECT, KEEP_PROXY }

    private class State(val generation: Long, var until: Long) {
        var phase = Phase.DIRECT
        var directRate = 0.0
        var directSamples = 0
        var proxyRate = 0.0
        var proxySamples = 0
        var probeCount = 0
        var activeProbe: Long? = null
    }

    private val states = LinkedHashMap<Key, State>(16, 0.75f, true)
    private var sequence = 0L
    private var network: String? = null

    @Synchronized fun clear() { states.clear() }

    @Synchronized fun networkChanged(identity: String?) {
        if (network != identity) {
            states.clear()
            network = identity
        }
    }

    /** Caller must first verify direct eligibility, configured proxy and policy override. */
    @Synchronized fun choose(host: String, proxyIdentity: Any): Choice {
        val key = Key(host, proxyIdentity)
        val now = nowMs()
        val state = states[key]?.takeIf { it.until > now } ?: State(++sequence, now + STATE_MS).also {
            states[key] = it
            if (states.size > MAX_HOSTS) states.remove(states.entries.first().key)
        }
        val probe = if (state.phase == Phase.PROBE && state.activeProbe == null) {
            (++sequence).also { state.activeProbe = it; state.probeCount++ }
        } else null
        return Choice(key, state.generation, probe, probe != null || state.phase == Phase.KEEP_PROXY)
    }

    /** Only complete, validated non-init segments from the same trusted host are samples. */
    @Synchronized fun completed(choice: Choice, bytes: Long, elapsedNanos: Long): Comparison? {
        val state = current(choice) ?: return null
        val valid = bytes >= MIN_SAMPLE_BYTES && elapsedNanos > 0
        val rate = if (valid) bytes.toDouble() * 1_000_000_000.0 / elapsedNanos else 0.0
        if (choice.probeId != null) {
            if (state.activeProbe != choice.probeId) return null
            state.activeProbe = null
            if (valid) {
                state.proxyRate += rate
                state.proxySamples++
            }
            if (state.proxySamples >= SAMPLES) {
                val direct = state.directRate / state.directSamples
                val proxy = state.proxyRate / state.proxySamples
                val wins = proxy >= direct * MIN_GAIN
                settle(state, wins)
                return Comparison(direct.toLong(), proxy.toLong(), wins)
            } else if (state.probeCount >= MAX_PROBES) {
                settle(state, false)
            }
        } else if (!choice.useProxy && state.phase == Phase.DIRECT && valid) {
            if (rate < SLOW_BYTES_PER_SEC) {
                state.directRate += rate
                state.directSamples++
                if (state.directSamples >= SAMPLES) state.phase = Phase.PROBE
            } else {
                state.directSamples = 0
                state.directRate = 0.0
            }
        }
        return null
    }

    /** Release a probe even on cancellation/invalid sample; never let a late ticket release a newer probe. */
    @Synchronized fun release(choice: Choice) {
        val state = current(choice) ?: return
        if (choice.probeId != null && state.activeProbe == choice.probeId) {
            state.activeProbe = null
            if (state.probeCount >= MAX_PROBES) settle(state, false)
        }
    }

    /** A transient failure of a voluntarily selected proxy permits a direct retry. */
    @Synchronized fun proxyTransportFailed(choice: Choice) {
        val state = current(choice) ?: return
        if ((choice.probeId != null && state.activeProbe == choice.probeId) ||
            (choice.useProxy && choice.probeId == null && state.phase == Phase.KEEP_PROXY)
        ) settle(state, false)
    }

    private fun current(choice: Choice): State? =
        states[choice.key]?.takeIf { it.generation == choice.generation && it.until > nowMs() }

    private fun settle(state: State, proxyWins: Boolean) {
        state.phase = if (proxyWins) Phase.KEEP_PROXY else Phase.KEEP_DIRECT
        state.activeProbe = null
        state.until = nowMs() + if (proxyWins) STATE_MS else DIRECT_RECHECK_MS
    }

    private companion object {
        const val SLOW_BYTES_PER_SEC = 96 * 1024
        const val MIN_SAMPLE_BYTES = 32 * 1024L
        const val SAMPLES = 2
        const val MAX_PROBES = 4
        const val MIN_GAIN = 1.5
        const val STATE_MS = 600_000L
        const val DIRECT_RECHECK_MS = 120_000L
        const val MAX_HOSTS = 64
    }
}
