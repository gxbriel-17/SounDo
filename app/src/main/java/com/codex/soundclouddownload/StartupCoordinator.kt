package com.gxbriel.soundo

import android.content.Context
import androidx.tracing.trace
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.playback.PlayerRepository
import java.util.concurrent.atomic.AtomicBoolean

/** Process-scoped, single-flight startup work that must not delay the first interactive frame. */
internal object StartupCoordinator {
    private val firstFrameReached = AtomicBoolean(false)

    fun onFirstInteractiveFrame(context: Context) {
        if (!firstFrameReached.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        try {
            trace("SounDo:StartupCoordinator") {
                PlayerRepository.connect(appContext)
                LibraryRepository.syncFromStorageAsync(appContext)
            }
        } catch (error: Exception) {
            firstFrameReached.set(false)
            AppLogger.e("StartupCoordinator", "STARTUP_OPTIONAL_WORK_FAILED", error)
        }
    }

    /** A warm Activity restart may retry a Media3 connection that failed asynchronously. */
    fun connectForWarmStart(context: Context) {
        if (firstFrameReached.get()) PlayerRepository.connect(context.applicationContext)
    }
}
