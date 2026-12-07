package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.LocalProxyEndpoint
import com.gxbriel.soundo.network.preserveCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class ByeDpiEngine private constructor() {

    companion object {
        private const val TAG = "ByeDpiEngine"
        private val instanceLazy by lazy { ByeDpiEngine() }
        fun getInstance(): ByeDpiEngine = instanceLazy
    }

    @Volatile
    private var currentEndpoint: LocalProxyEndpoint? = null

    @Volatile
    private var currentArgs: List<String>? = null

    /**
     * Serialises start/stop calls so that concurrent route-switch attempts
     * (e.g. search + download racing each other) don't corrupt the native state.
     */
    private val startMutex = Mutex()

    suspend fun start(
        strategyArgs: List<String> = listOf("-s", "1", "-o", "1", "-d", "1"),
        bindAddress: String = "127.0.0.1",
        port: Int = 0
    ): Result<LocalProxyEndpoint> = startMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                check(bindAddress == "127.0.0.1") { "ByeDPI MUST bind only to 127.0.0.1 (localhost)" }

                if (isRunning() && currentEndpoint != null && currentArgs == strategyArgs) {
                    val activeEp = currentEndpoint!!
                    if (isPortOpen(bindAddress, activeEp.port)) {
                        return@runCatching activeEp
                    }
                }

                stop()

                var lastException: Throwable? = null
                for (attempt in 1..3) {
                    val actualPort = if (port <= 0)
                        com.gxbriel.soundo.network.DynamicPortManager.findAvailablePort(10800 + (attempt - 1) * 30, 10990)
                    else
                        port

                    // Wait briefly for the port to be fully released before starting
                    val stopDeadline = System.currentTimeMillis() + 300L
                    while (System.currentTimeMillis() < stopDeadline && isPortOpen(bindAddress, actualPort)) {
                        delay(25)
                    }

                    val fullArgs = mutableListOf(
                        "byedpi",
                        "-i", bindAddress,
                        "-p", actualPort.toString()
                    )
                    fullArgs.addAll(strategyArgs)

                    AppLogger.i(TAG, "Starting ByeDPI JNI engine (attempt $attempt) on $bindAddress:$actualPort with args=${strategyArgs.joinToString(" ")}")
                    val startCode = SoundCloudByeDpiJni.nativeStart(fullArgs.toTypedArray())
                    if (startCode != 0) {
                        lastException = IllegalStateException("nativeStart returned error code: $startCode")
                        delay(if (startCode == -3) 300 else 80)
                        continue
                    }

                    val ready = awaitReady(port = actualPort, timeoutMs = 2000)
                    if (!ready || !isRunning()) {
                        AppLogger.w(TAG, "ByeDPI failed to be ready/running on port $actualPort (attempt $attempt, isRunning=${isRunning()})")
                        stop()
                        lastException = IllegalStateException("ByeDPI failed to bind and listen on $bindAddress:$actualPort within 2000ms")
                        delay(120)
                        continue
                    }

                    val ep = LocalProxyEndpoint(host = bindAddress, port = actualPort)
                    currentEndpoint = ep
                    currentArgs = strategyArgs.toList()
                    AppLogger.i(TAG, "ByeDPI JNI Engine READY: ${ep.toSocks5Url()}")
                    return@runCatching ep
                }
                throw lastException ?: IllegalStateException("Failed to start ByeDPI after 3 attempts")
            }.preserveCancellation()
        }
    }

    suspend fun awaitReady(port: Int = 1080, timeoutMs: Long = 2000): Boolean =
        withContext(Dispatchers.IO) {
            val startTime = System.currentTimeMillis()
            val deadline = startTime + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (isPortOpen("127.0.0.1", port)) return@withContext true
                if (!isRunning() && System.currentTimeMillis() - startTime > 250) {
                    return@withContext false
                }
                delay(30)
            }
            isPortOpen("127.0.0.1", port)
        }

    fun isRunning(): Boolean = SoundCloudByeDpiJni.nativeIsRunning()

    fun proxyEndpoint(): LocalProxyEndpoint? = currentEndpoint

    fun stop() {
        AppLogger.i(TAG, "Stopping ByeDPI JNI engine...")
        SoundCloudByeDpiJni.nativeStop()
        currentEndpoint = null
        currentArgs = null
    }

    fun forceStop() {
        stop()
    }

    fun lastError(): Int = SoundCloudByeDpiJni.nativeGetLastError()

    private fun isPortOpen(host: String, port: Int): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 150)
            }
            true
        }.getOrDefault(false)
}
