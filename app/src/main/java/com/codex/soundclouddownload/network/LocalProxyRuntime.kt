package com.gxbriel.soundo.network

import android.content.Context
import android.util.Log
import com.gxbriel.soundo.backend.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

class LocalProxyRuntime {

    companion object {
        private const val TAG = "LocalProxyRuntime"
        @Volatile private var globalEndpoint: LocalProxyEndpoint? = null
        @Volatile var activeStrategy: String? = null
            private set
        @Volatile var activeSessionId: Long = 0
            private set

        private val sessionCounter = AtomicLong(1)
        private val instanceLazy by lazy { LocalProxyRuntime() }

        fun getInstance(): LocalProxyRuntime = instanceLazy

        init {
            runCatching {
                System.loadLibrary("yutudo_net_transport")
            }.onFailure { e ->
                Log.w(TAG, "Native library yutudo_net_transport load notice: ${e.message}")
            }
        }
    }

    private var proxyProcess: Process? = null
    private var endpoint: LocalProxyEndpoint? = null

    external fun nativeStart(
        host: String,
        port: Int,
        strategy: Array<String>
    ): Int

    external fun nativeStop()

    suspend fun start(
        context: Context,
        port: Int = 1080,
        strategyName: String = "ByeDPI",
        args: List<String> = emptyList()
    ): Result<LocalProxyEndpoint> = withContext(Dispatchers.IO) {
        runCatching {
            if (endpoint != null && activeStrategy == strategyName && isListeningOnPort(port)) {
                return@runCatching endpoint!!
            }
            stop()
            waitForPortFree(port, 500)

            AppLogger.i(TAG, "Starting local SOCKS proxy strategy=\"$strategyName\" on 127.0.0.1:$port...")

            if (strategyName.equals("tpws", ignoreCase = true)) {
                val exeFile = extractNativeBinary(context, "tpws")
                if (exeFile != null && exeFile.exists()) {
                    val cmd = mutableListOf(exeFile.absolutePath, "--socks", "--bind-addr=127.0.0.1", "--port=$port", "--disorder")
                    cmd.addAll(args)
                    AppLogger.i(TAG, "Spawning native tpws process: ${cmd.joinToString(" ")}")
                    proxyProcess = ProcessBuilder(cmd).start()
                } else {
                    AppLogger.w(TAG, "tpws binary not found, falling back to native transport engine")
                    nativeStart("127.0.0.1", port, arrayOf("--disorder", "--split-pos=1"))
                }
            } else if (strategyName.equals("ByeDPI", ignoreCase = true)) {
                val exeFile = extractNativeBinary(context, "ciadpi")
                if (exeFile != null && exeFile.exists()) {
                    val cmd = mutableListOf(exeFile.absolutePath, "-i", "127.0.0.1", "-p", port.toString(), "-s", "1", "-o", "1", "-d", "1")
                    cmd.addAll(args)
                    AppLogger.i(TAG, "Spawning native ciadpi process: ${cmd.joinToString(" ")}")
                    proxyProcess = ProcessBuilder(cmd).start()
                } else {
                    AppLogger.i(TAG, "Using embedded JNI ByeDPI desync engine...")
                    val res = nativeStart("127.0.0.1", port, arrayOf("--split-pos=1", "--disorder"))
                    check(res == 0) { "JNI nativeStart failed code=$res" }
                }
            } else {
                val res = nativeStart("127.0.0.1", port, args.toTypedArray())
                check(res == 0) { "Native transport start failed code=$res" }
            }

            val listeningOk = waitUntilListening(port)
            check(listeningOk) { "Local proxy failed to bind/listen on 127.0.0.1:$port" }

            val sessId = sessionCounter.getAndIncrement()
            activeSessionId = sessId
            activeStrategy = strategyName

            LocalProxyEndpoint(host = "127.0.0.1", port = port).also {
                endpoint = it
                globalEndpoint = it
                AppLogger.i(TAG, "Local SOCKS proxy READY: ${it.toSocks5Url()} (session=$sessId)")
            }
        }.preserveCancellation()
    }

    fun stop() {
        runCatching { nativeStop() }
        runCatching {
            proxyProcess?.destroy()
            proxyProcess = null
        }
        endpoint = null
        globalEndpoint = null
        activeStrategy = null
        AppLogger.i(TAG, "Local SOCKS proxy stopped")
    }

    fun isListeningOnPort(port: Int = 1080): Boolean {
        return runCatching {
            Socket().use {
                it.connect(InetSocketAddress("127.0.0.1", port), 100)
            }
            true
        }.getOrDefault(false)
    }

    fun waitForPortFree(port: Int, timeoutMs: Int = 500) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!isListeningOnPort(port)) return
            Thread.sleep(30)
        }
    }

    private fun waitUntilListening(port: Int): Boolean {
        repeat(25) {
            try {
                Socket().use {
                    it.connect(InetSocketAddress("127.0.0.1", port), 200)
                }
                return true
            } catch (_: Throwable) {
                Thread.sleep(100)
            }
        }
        return false
    }

    private fun extractNativeBinary(context: Context, binaryName: String): File? {
        val exeFile = File(context.filesDir, binaryName)
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        val libFile = File(nativeLibDir, "lib$binaryName.so")

        if (libFile.exists()) {
            try {
                if (!exeFile.exists() || exeFile.length() != libFile.length()) {
                    libFile.inputStream().use { input ->
                        exeFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                exeFile.setExecutable(true, false)
                return exeFile
            } catch (e: Exception) {
                AppLogger.w(TAG, "Failed to copy native binary $binaryName: ${e.message}")
            }
        }
        
        if (exeFile.exists() && exeFile.length() > 0) {
            exeFile.setExecutable(true, false)
            return exeFile
        }
        return null
    }
}

