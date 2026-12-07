package com.gxbriel.soundo.backend

object SoundCloudTpwsJni {
    init {
        try {
            System.loadLibrary("tpws")
            AppLogger.i("TpwsJni", "Native libtpws.so loaded successfully")
        } catch (e: UnsatisfiedLinkError) {
            AppLogger.e("TpwsJni", "Failed to load libtpws.so: ${e.message}", e)
        }
    }

    external fun startEngine(bindAddress: String, port: Int, args: Array<String>): Int
    external fun stopEngine(): Int
    external fun isEngineRunning(): Boolean
    external fun getLastError(): String?
}

