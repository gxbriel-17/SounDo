package com.gxbriel.soundo.backend

import android.util.Log

object SoundCloudByeDpiJni {
    private const val TAG = "ByeDpiJni"

    init {
        runCatching {
            System.loadLibrary("byedpi")
        }.onFailure { e ->
            Log.e(TAG, "Failed to load libbyedpi.so: ${e.message}", e)
        }
    }

    external fun nativeStart(args: Array<String>): Int
    external fun nativeStop()
    external fun nativeIsRunning(): Boolean
    external fun nativeGetLastError(): Int
}

