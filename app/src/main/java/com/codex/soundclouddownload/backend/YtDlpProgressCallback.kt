package com.gxbriel.soundo.backend

import java.util.concurrent.atomic.AtomicReference

/** yt-dlp invokes progress on its own reader thread, outside the caller's try/catch. */
internal fun <T> withSafeYtDlpProgress(
    callback: ((Float, Long, String) -> Unit)?,
    abortProcess: () -> Unit,
    execute: (((Float, Long, String) -> Unit)?) -> T,
): T {
    val callbackFailure = AtomicReference<Throwable?>(null)
    val safeCallback: ((Float, Long, String) -> Unit)? = callback?.let { listener ->
        { progress, eta, line ->
            if (callbackFailure.get() == null) {
                try {
                    listener(progress, eta, line)
                } catch (failure: Throwable) {
                    if (callbackFailure.compareAndSet(null, failure)) {
                        // Keep both the callback error and process cleanup on a controlled path.
                        runCatching { abortProcess() }
                    }
                }
            }
        }
    }
    return try {
        val result = execute(safeCallback)
        callbackFailure.get()?.let { throw it }
        result
    } catch (failure: Throwable) {
        // Killing yt-dlp may produce its own cancellation/IO error. Preserve the original cause.
        throw callbackFailure.get() ?: failure
    }
}
