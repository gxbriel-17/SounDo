package com.gxbriel.soundo.backend

import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogger {
    private const val TAG = "SounDo"
    private const val MAX_LOGS = 500

    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
    private val logLock = Any()
    private val logBuffer = ArrayDeque<String>(MAX_LOGS)
    private val _logFlow = MutableSharedFlow<String>(extraBufferCapacity = 100)
    val logFlow: SharedFlow<String> = _logFlow.asSharedFlow()

    fun i(tag: String = TAG, message: String) {
        safeLog { Log.i(tag, message) }
        appendLog("INFO", tag, message)
    }

    fun d(tag: String = TAG, message: String) {
        safeLog { Log.d(tag, message) }
        appendLog("DEBUG", tag, message)
    }

    fun w(tag: String = TAG, message: String, throwable: Throwable? = null) {
        safeLog { Log.w(tag, message, throwable) }
        appendLog("WARN", tag, "$message ${throwable?.message ?: ""}")
    }

    fun e(tag: String = TAG, message: String, throwable: Throwable? = null) {
        safeLog { Log.e(tag, message, throwable) }
        appendLog("ERROR", tag, "$message ${throwable?.message ?: ""}")
    }

    private inline fun safeLog(block: () -> Unit) {
        try {
            block()
        } catch (_: RuntimeException) {
            // JVM unit tests may not have an android.util.Log backend.
        }
    }

    private fun appendLog(level: String, tag: String, message: String) {
        val timestamp = timeFormat.get()?.format(Date()).orEmpty()
        val entry = "[$timestamp] [$level/$tag] $message"
        synchronized(logLock) {
            if (logBuffer.size >= MAX_LOGS) {
                logBuffer.removeFirst()
            }
            logBuffer.addLast(entry)
        }
        _logFlow.tryEmit(entry)
    }

    fun getLogs(): List<String> = synchronized(logLock) { logBuffer.toList() }

    fun clear() {
        synchronized(logLock) {
            logBuffer.clear()
        }
    }
}

