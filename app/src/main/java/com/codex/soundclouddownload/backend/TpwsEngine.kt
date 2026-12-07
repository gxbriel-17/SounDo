package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.LocalProxyEndpoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TpwsEngine private constructor() {
    private var activeEndpoint: LocalProxyEndpoint? = null
    private var isRunningState = false

    companion object {
        @Volatile
        private var instance: TpwsEngine? = null

        fun getInstance(): TpwsEngine {
            return instance ?: synchronized(this) {
                instance ?: TpwsEngine().also { instance = it }
            }
        }
    }

    suspend fun start(
        strategyArgs: List<String> = listOf("--disorder"),
        bindAddress: String = "127.0.0.1",
        port: Int = 0
    ): Result<LocalProxyEndpoint> = withContext(Dispatchers.IO) {
        if (isRunningState) {
            stop()
        }

        val actualPort = if (port <= 0) com.gxbriel.soundo.network.DynamicPortManager.findAvailablePort(10901, 11000) else port
        AppLogger.i("TpwsEngine", "Starting tpws JNI engine on $bindAddress:$actualPort with args=${strategyArgs.joinToString(" ")}")
        try {
            val res = SoundCloudTpwsJni.startEngine(bindAddress, actualPort, strategyArgs.toTypedArray())
            if (res == 0 || SoundCloudTpwsJni.isEngineRunning()) {
                val ep = LocalProxyEndpoint(bindAddress, actualPort)
                activeEndpoint = ep
                isRunningState = true
                AppLogger.i("TpwsEngine", "tpws JNI Engine READY: ${ep.toSocks5Url()}")
                Result.success(ep)
            } else {
                val err = SoundCloudTpwsJni.getLastError() ?: "Failed to start tpws engine (code $res)"
                Result.failure(RuntimeException(err))
            }
        } catch (t: Throwable) {
            if (t is CancellationException || t is InterruptedException) throw t
            AppLogger.e("TpwsEngine", "Failed to start tpws: ${t.message}", t)
            Result.failure(t)
        }
    }

    fun stop() {
        if (isRunningState) {
            try {
                SoundCloudTpwsJni.stopEngine()
            } catch (t: Throwable) {
                AppLogger.e("TpwsEngine", "Error stopping tpws: ${t.message}", t)
            } finally {
                isRunningState = false
                activeEndpoint = null
            }
        }
    }

    fun isRunning(): Boolean = isRunningState || SoundCloudTpwsJni.isEngineRunning()
    fun proxyEndpoint(): LocalProxyEndpoint? = activeEndpoint
}

