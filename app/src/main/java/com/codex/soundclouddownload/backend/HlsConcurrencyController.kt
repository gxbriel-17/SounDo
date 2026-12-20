package com.gxbriel.soundo.backend

/** Adjust the next track's request limit using completed transfers on the same route. */
internal class HlsConcurrencyController {
    private var limit = 4
    private var cleanTransfers = 0

    @Synchronized fun current(): Int = limit

    @Synchronized fun recordTransfer(hadTransportFailure: Boolean) {
        if (hadTransportFailure) {
            limit = (limit - 1).coerceAtLeast(2)
            cleanTransfers = 0
        } else if (++cleanTransfers >= 2) {
            limit = (limit + 1).coerceAtMost(6)
            cleanTransfers = 0
        }
    }
}
