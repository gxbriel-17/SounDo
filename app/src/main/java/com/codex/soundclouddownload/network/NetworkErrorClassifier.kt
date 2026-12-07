package com.gxbriel.soundo.network

import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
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
        /** Server requested the client to slow down; never route around this response. */
        RATE_LIMIT,
        /** Cancellation and unknown/internal errors must not be interpreted as transport failures. */
        CANCELLATION,
        UNKNOWN,
        /** Local proxy engine not ready / connection refused on 127.x. */
        PROXY_LOCAL,
    }

    // -----------------------------------------------------------------------
    // Content-error keywords (HTTP level, not transport level)
    // -----------------------------------------------------------------------
    private val CONTENT_KEYWORDS = listOf(
        "404", "http error 404",
        "403", "http error 403", "forbidden",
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

        if (causeChain.any { it is CancellationException || it is InterruptedException }) {
            return ErrorKind.CANCELLATION
        }

        val fullMessage = generateSequence(t) { it.cause }
            .joinToString(" ") { "${it.javaClass.simpleName} ${it.message.orEmpty()}" }
            .lowercase()
        val hasExplicitHttpStatus = fullMessage.contains("http error") || fullMessage.contains("http/") ||
            fullMessage.contains("status code") || fullMessage.contains("response code")
        if (fullMessage.contains("429") || fullMessage.contains("too many requests") || fullMessage.contains("rate limit")) {
            return ErrorKind.RATE_LIMIT
        }
        if (hasExplicitHttpStatus && CONTENT_KEYWORDS.any { fullMessage.contains(it) }) {
            return ErrorKind.CONTENT_ERROR
        }

        // 1. Check exception types first (most reliable)
        for (cause in causeChain) {
            when (cause) {
                is SSLHandshakeException -> {
                    if (hasExplicitHttpStatus && CONTENT_KEYWORDS.any { fullMessage.contains(it) }) return ErrorKind.CONTENT_ERROR
                    return ErrorKind.NETWORK_ROUTE
                }
                is SSLException -> {
                    if (hasExplicitHttpStatus && CONTENT_KEYWORDS.any { fullMessage.contains(it) }) return ErrorKind.CONTENT_ERROR
                    return ErrorKind.NETWORK_ROUTE
                }
                is SocketTimeoutException -> {
                    if (hasExplicitHttpStatus && CONTENT_KEYWORDS.any { fullMessage.contains(it) }) return ErrorKind.CONTENT_ERROR
                    return ErrorKind.NETWORK_ROUTE
                }
                is UnknownHostException -> {
                    if (hasExplicitHttpStatus && CONTENT_KEYWORDS.any { fullMessage.contains(it) }) return ErrorKind.CONTENT_ERROR
                    return ErrorKind.NETWORK_ROUTE
                }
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
                is java.io.IOException -> {
                    if (hasExplicitHttpStatus && CONTENT_KEYWORDS.any { fullMessage.contains(it) }) return ErrorKind.CONTENT_ERROR
                    // If the IOException is the HTTP wrapper itself, its name/message already carries
                    // a response status; otherwise it is a transport failure.
                    val looksLikeHttp = cause.javaClass.simpleName.contains("Http", ignoreCase = true) ||
                        cause.message?.contains("HTTP", ignoreCase = true) == true
                    if (!looksLikeHttp) return ErrorKind.NETWORK_ROUTE
                }
            }
        }

        // 2. Fall back to message-string matching
        // Proxy-local failures must not be hidden by generic HTTP/content words in wrappers.
        if (
            (fullMessage.contains("connection refused") || fullMessage.contains("local_proxy_not_ready") ||
                fullMessage.contains("socks_precheck")) &&
            (fullMessage.contains("127.0.0.1") || fullMessage.contains("localhost"))
        ) return ErrorKind.PROXY_LOCAL

        // HTTP statuses are server responses even when generic network wording is also present.
        if (fullMessage.contains("429") || fullMessage.contains("too many requests") || fullMessage.contains("rate limit")) {
            return ErrorKind.RATE_LIMIT
        }
        if (hasExplicitHttpStatus && CONTENT_KEYWORDS.any { fullMessage.contains(it) }) return ErrorKind.CONTENT_ERROR

        // Local proxy markers
        if (
            (fullMessage.contains("connection refused") || fullMessage.contains("local_proxy_not_ready") ||
                fullMessage.contains("socks_precheck")) &&
            (fullMessage.contains("127.0.0.1") || fullMessage.contains("localhost"))
        ) {
            return ErrorKind.PROXY_LOCAL
        }

        // Transport & network keywords are checked only after explicit server responses.
        // If an error is caused by SSL/TLS handshake failure, proxy error, or connection reset,
        // it is a network routing error that can be bypassed by a different ByeDPI strategy.
        if (NETWORK_KEYWORDS.any { fullMessage.contains(it) }) {
            return ErrorKind.NETWORK_ROUTE
        }

        if (CONTENT_KEYWORDS.any { fullMessage.contains(it) }) return ErrorKind.CONTENT_ERROR

        return ErrorKind.UNKNOWN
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
    fun isContentError(t: Throwable): Boolean = classify(t) == ErrorKind.CONTENT_ERROR || classify(t) == ErrorKind.RATE_LIMIT

}
