package com.gxbriel.soundo

import android.app.Application
import android.util.Log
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

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch { WaveformRepository.clearLegacyPersistentCache(this@SoundCloudDownloadApp) }
        Log.i("SounDoApp", "Application started")
        AnalyticsManager.initialize(this)
        AdManager.enabled = BuildConfig.ENABLE_ADS
        if (BuildConfig.ENABLE_ADS) {
            AdManager.initialize(this)
        }
    }

    override fun newImageLoader(context: coil3.PlatformContext): ImageLoader {
        return SoundoArtworkImageLoaders.get(this)
    }
}

