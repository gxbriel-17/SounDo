package com.gxbriel.soundo.network

import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

/**
 * Centralised network-vs-content error classifier for SoundCloud routing.
 *
 * The distinction drives the fallback strategy:
 *  - NETWORK_ROUTE failure → try next ByeDPI preset
 *  - CONTENT failure       → surface error to user immediately, no fallback
 *  - PROXY_LOCAL failure   → local proxy engine issue, may retry with different preset
 */
object NetworkErrorClassifier {

    enum class ErrorKind {
        /** DPI/route/TLS/network failure — try next strategy. */
        NETWORK_ROUTE,
        /** 404/403/private/deleted — no strategy will fix this. */
        CONTENT_ERROR,
        /** Local proxy engine not ready / connection refused on 127.x. */
        PROXY_LOCAL,
    }

    // -----------------------------------------------------------------------
    // Content-error keywords (HTTP level, not transport level)
    // -----------------------------------------------------------------------
    private val CONTENT_KEYWORDS = listOf(
        "404", "http error 404",
        "403", "http error 403", "forbidden",
        "429", "too many requests",
        "track not found", "this track was not found", "requested track was not found",
        "geo restriction",
        "private track", "this track is private",
    )

    // -----------------------------------------------------------------------
    // Network-route / transport failure keywords (yt-dlp text output)
    // -----------------------------------------------------------------------
    private val NETWORK_KEYWORDS = listOf(
        "sslv3_alert_handshake_failure",
        "handshake",
        "ssl",
        "tls",
        "certificate",
        "unable to download webpage",
        "urlopen error",
        "proxyerror",
        "connection reset",
        "connection refused",
        "eof",
        "timed out",
        "timeout",
        "sockettimeout",
        "unknownhost",
        "unreachable",
        "enetunreach",
        "network is unreachable",
        "network_block",
    )

    /**
     * Classify an exception thrown during a SoundCloud network operation.
     */
    fun classify(t: Throwable): ErrorKind {
        // Walk the full cause chain
        val causeChain = generateSequence(t) { it.cause }

        // 1. Check exception types first (most reliable)
        for (cause in causeChain) {
            when (cause) {
                is SSLHandshakeException -> return ErrorKind.NETWORK_ROUTE
                is SSLException -> return ErrorKind.NETWORK_ROUTE
                is SocketTimeoutException -> return ErrorKind.NETWORK_ROUTE
                is UnknownHostException -> return ErrorKind.NETWORK_ROUTE
                is ConnectException -> {
                    val msg = cause.message?.lowercase().orEmpty()
                    return if (msg.contains("127.0.0.1") || msg.contains("localhost")) {
                        ErrorKind.PROXY_LOCAL
                    } else {
                        ErrorKind.NETWORK_ROUTE
                    }
                }
                is SocketException -> {
                    val msg = cause.message?.lowercase().orEmpty()
                    return if (
                        (msg.contains("connection refused") || msg.contains("local_proxy_not_ready")) &&
                        (msg.contains("127.0.0.1") || msg.contains("localhost"))
                    ) {
                        ErrorKind.PROXY_LOCAL
                    } else {
                        ErrorKind.NETWORK_ROUTE
                    }
                }
            }
        }

        // 2. Fall back to message-string matching
        val fullMessage = generateSequence(t) { it.cause }
            .joinToString(" ") { "${it.javaClass.simpleName} ${it.message.orEmpty()}" }
            .lowercase()

        // Local proxy markers
        if (
            (fullMessage.contains("connection refused") || fullMessage.contains("local_proxy_not_ready") ||
                fullMessage.contains("socks_precheck")) &&
            (fullMessage.contains("127.0.0.1") || fullMessage.contains("localhost"))
        ) {
            return ErrorKind.PROXY_LOCAL
        }

        // Transport & network keywords take absolute precedence over content errors!
        // If an error is caused by SSL/TLS handshake failure, proxy error, or connection reset,
        // it is a network routing error that can be bypassed by a different ByeDPI strategy.
        if (NETWORK_KEYWORDS.any { fullMessage.contains(it) }) {
            return ErrorKind.NETWORK_ROUTE
        }

        // Genuine content errors (404, 403, private track) only when NO network/SSL error is present
        if (CONTENT_KEYWORDS.any { fullMessage.contains(it) }) {
            return ErrorKind.CONTENT_ERROR
        }

        // Unknown — treat as network failure to allow fallback attempt
        return ErrorKind.NETWORK_ROUTE
    }

    /**
     * Returns true when the error is a transport/DPI/routing failure
     * and trying a different ByeDPI preset may help.
     */
    fun isNetworkRouteFailure(t: Throwable): Boolean =
        classify(t) == ErrorKind.NETWORK_ROUTE || classify(t) == ErrorKind.PROXY_LOCAL

    /**
     * Returns true when the error is a content-level failure (404, 403, private, etc.)
     * and no routing change will fix it. Fallback MUST NOT be attempted.
     */
    fun isContentError(t: Throwable): Boolean = classify(t) == ErrorKind.CONTENT_ERROR
}
