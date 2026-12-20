package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkErrorClassifier.ErrorKind

/** Retain a retryable native failure when the fallback reports an opaque failure. */
internal fun downloadFallbackFailure(native: Throwable?, fallback: Throwable): Throwable {
    if (native == null || native === fallback) return fallback
    if (native is SoundCloudException && native.error is SoundCloudError.FormatUnavailable &&
        ((fallback is SoundCloudException && (fallback.error is SoundCloudError.Download ||
            fallback.error is SoundCloudError.YtDlpError || fallback.error is SoundCloudError.Extraction)) ||
            (fallback !is SoundCloudException && NetworkErrorClassifier.classify(fallback) == ErrorKind.UNKNOWN))
    ) return native
    if (fallback is SoundCloudException) return fallback
    return if (NetworkErrorClassifier.classify(native) == ErrorKind.NETWORK_ROUTE &&
        NetworkErrorClassifier.classify(fallback) in setOf(ErrorKind.UNKNOWN, ErrorKind.NETWORK_ROUTE)
    ) native.apply { addSuppressed(fallback) } else fallback
}
