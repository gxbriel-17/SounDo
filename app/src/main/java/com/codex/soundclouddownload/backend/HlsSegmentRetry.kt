package com.gxbriel.soundo.backend

import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.SocketTimeoutException

internal class HlsHttpException(
    val status: Int,
    message: String = "HLS segment HTTP $status",
) : IOException(message)
internal class HlsUnsupportedManifestException(val reason: String) :
    IOException("Unsupported or incomplete HLS media playlist: $reason")

/** Retry one transient segment failure without restarting the entire track. */
internal object HlsSegmentRetry {
    fun canUseAlternate(failure: IOException): Boolean =
        failure is HlsUnsupportedManifestException || isTransient(failure)

    fun shouldUseHttp1(failure: IOException): Boolean =
        failure is SocketTimeoutException || failure is EOFException || failure is SocketException ||
            failure.javaClass.simpleName == "StreamResetException"

    fun isTransient(failure: IOException): Boolean = when (failure) {
        is HlsHttpException -> failure.status in setOf(500, 502, 503, 504)
        is SocketTimeoutException, is SocketException, is EOFException, is java.net.UnknownHostException -> true
        is InterruptedIOException -> failure.message?.contains("timeout", ignoreCase = true) == true
        else -> failure.message?.startsWith("Incomplete HLS segment") == true ||
            (failure.javaClass.simpleName == "StreamResetException" &&
                listOf("REFUSED_STREAM", "CANCEL", "INTERNAL_ERROR").any { failure.message?.contains(it) == true })
    }

    fun <T> execute(wait: () -> Unit = { Thread.sleep(250) }, onRetry: () -> Unit = {}, fetch: () -> T): T {
        return try {
            fetch()
        } catch (failure: IOException) {
            val retryable = isTransient(failure)
            if (!retryable || Thread.currentThread().isInterrupted || SoundCloudDownloadEngine.isCancelled()) throw failure
            onRetry()
            wait()
            if (Thread.currentThread().isInterrupted || SoundCloudDownloadEngine.isCancelled()) {
                throw InterruptedException("HLS download cancelled")
            }
            fetch()
        }
    }
}
