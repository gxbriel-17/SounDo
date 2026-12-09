package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.network.ActiveRoute
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SoundCloudMetadataResolver {
    private const val TAG = "SCMetadataResolver"

    suspend fun resolve(
        context: Context,
        rawUrl: String,
        proxyUrl: String? = null,
        routeName: String? = null,
        strategyId: String? = null,
    ): SoundCloudMetadata = withContext(Dispatchers.IO) {
        val normalizedUrl = SoundCloudUrlNormalizer.normalize(rawUrl, ActiveRoute(strategyId ?: routeName ?: "DIRECT", proxyUrl)).canonicalUrl
        AppLogger.i(TAG, "Resolving metadata host=${DownloadDiagnostics.safeHost(normalizedUrl)} proxyConfigured=${!proxyUrl.isNullOrBlank()}")

        // 1. Try resolving using SoundCloudProvider
        SoundCloudProvider.fetchMetadata(
            context,
            normalizedUrl,
            proxyUrl,
            routeName = routeName,
            strategyId = strategyId,
        )
    }
}

