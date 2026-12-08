package com.gxbriel.soundo

import android.app.Application
import android.util.Log
import androidx.tracing.Trace
import androidx.tracing.trace
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.ads.AdManager
import com.gxbriel.soundo.analytics.AnalyticsManager
import com.gxbriel.soundo.ui.components.SoundoArtworkImageLoaders
import com.gxbriel.soundo.waveform.WaveformRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SoundCloudDownloadApp : Application(), SingletonImageLoader.Factory {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() = trace("SounDo:ApplicationOnCreate") {
        super.onCreate()
        applicationScope.launch {
            Trace.beginAsyncSection("SounDo:WaveformLegacyCacheCleanup", 0)
            try {
                WaveformRepository.clearLegacyPersistentCache(this@SoundCloudDownloadApp)
            } finally {
                Trace.endAsyncSection("SounDo:WaveformLegacyCacheCleanup", 0)
            }
        }
        Log.i("SounDoApp", "Application started")
        trace("SounDo:AnalyticsInitialize") {
            AnalyticsManager.initialize(this)
        }
        com.gxbriel.soundo.pro.ProEntitlementRepository.init(this)
        AdManager.enabled = BuildConfig.ENABLE_ADS && !com.gxbriel.soundo.pro.ProEntitlementRepository.isProActive
        if (AdManager.enabled) {
            trace("SounDo:AdManagerInitialize") {
                AdManager.initialize(this)
            }
        }
    }

    override fun newImageLoader(context: coil3.PlatformContext): ImageLoader = trace("SounDo:CoilImageLoaderCreate") {
        SoundoArtworkImageLoaders.get(this)
    }
}

