package com.gxbriel.soundo.backend

import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

object AppLogger {
    private const val TAG = "SounDo"
    private const val MAX_LOGS = 500

    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val logBuffer = ConcurrentLinkedQueue<String>()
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
        val timestamp = timeFormat.format(Date())
        val entry = "[$timestamp] [$level/$tag] $message"
        logBuffer.add(entry)
        while (logBuffer.size > MAX_LOGS) {
            logBuffer.poll()
        }
        _logFlow.tryEmit(entry)
    }

    fun getLogs(): List<String> = logBuffer.toList()

    fun clear() {
        logBuffer.clear()
    }
}

