package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkErrorClassifier.ErrorKind

/** Retain a retryable native failure when the fallback reports an opaque failure. */
internal fun downloadFallbackFailure(native: Throwable?, fallback: Throwable): Throwable {
    if (native == null || native === fallback || fallback is SoundCloudException) return fallback
    return if (NetworkErrorClassifier.classify(native) == ErrorKind.NETWORK_ROUTE &&
        NetworkErrorClassifier.classify(fallback) in setOf(ErrorKind.UNKNOWN, ErrorKind.NETWORK_ROUTE)
    ) native.apply { addSuppressed(fallback) } else fallback
}
