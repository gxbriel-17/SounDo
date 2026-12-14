package com.gxbriel.soundo.backend

import android.media.MediaPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.hitmo.HitmoProvider
import com.gxbriel.soundo.network.NetworkRouteManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live device verification for Issue #98 across SoundCloud, Hitmo, and RuTube.
 */
@RunWith(AndroidJUnit4::class)
class DownloaderLiveE2eDeviceTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() = runBlocking {
        YtDlpRuntimeManager.ensureInitialized(context)
    }

    @Test
    fun soundCloudLiveDownloadAndInspect() = runBlocking {
        val activeRoute = NetworkRouteManager.activateRouteForDownload(context)
        try {
            val url = "https://soundcloud.com/hymbeats/feinin"
            val metadata = SoundCloudProvider.fetchMetadata(context, url, proxyUrl = activeRoute.proxyUrl)
            assertTrue("SoundCloud metadata formats must not be empty", metadata.formats.isNotEmpty())
            val result = SoundCloudProvider.downloadTrack(
                context = context,
                metadata = metadata,
                options = DownloadRequestOptions(audioOutputFormat = AudioOutputFormat.M4A),
                proxyUrl = activeRoute.proxyUrl,
                onProgress = {},
            )
            try {
                val inspected = AudioCodecInspector.inspectAudioUri(context, result.uri)
                assertTrue("SoundCloud track must be > 35s (not preview), got ${inspected.durationMs}ms", inspected.durationMs > 35_000L)
                verifyMediaPlayerCanPrepare(result.uri)
            } finally {
                StorageManager.deleteSavedAudio(context, result.uri)
            }
        } finally {
            ByeDpiEngine.getInstance().stop()
        }
    }

    @Test
    fun hitmoLiveSearchDownloadAndInspect() = runBlocking {
        val results = HitmoSearchProvider.search("kordhell", limit = 5)
        assertTrue("Hitmo search must return at least 1 track", results.isNotEmpty())
        val first = results.first()
        val metadata = HitmoProvider.fetchMetadata(context, first.canonicalUrl, forceRefresh = true)
        assertTrue("Hitmo metadata formats must not be empty", metadata.formats.isNotEmpty())
        val result = HitmoProvider.downloadTrack(
            context = context,
            metadata = metadata,
            onProgress = {},
        )
        try {
            val inspected = AudioCodecInspector.inspectAudioUri(context, result.uri)
            assertTrue("Hitmo track must be real MP3", inspected.isRealMp3)
            assertTrue("Hitmo track duration must be > 15s, got ${inspected.durationMs}ms", inspected.durationMs > 15_000L)
            verifyMediaPlayerCanPrepare(result.uri)
        } finally {
            StorageManager.deleteSavedAudio(context, result.uri)
        }
    }

    @Test
    fun rutubeLiveSearchDownloadAndInspect() = runBlocking {
        val results = RutubeSearchProvider.search("kordhell murder in my mind", limit = 10)
        assertTrue("RuTube search must return at least 1 item", results.isNotEmpty())
        val first = results.firstOrNull { (it.durationMs ?: 0L) in 30_000L..600_000L } ?: results.first()
        val metadata = RutubeProvider.fetchMetadata(context, first.canonicalUrl)
        assertTrue("RuTube metadata formats must not be empty", metadata.formats.isNotEmpty())
        val result = RutubeProvider.downloadTrack(
            context = context,
            metadata = metadata,
            options = DownloadRequestOptions(audioOutputFormat = AudioOutputFormat.M4A),
            onProgress = {},
        )
        try {
            val inspected = AudioCodecInspector.inspectAudioUri(context, result.uri)
            assertTrue("RuTube track duration must be > 10s, got ${inspected.durationMs}ms", inspected.durationMs > 10_000L)
            verifyMediaPlayerCanPrepare(result.uri)
        } finally {
            StorageManager.deleteSavedAudio(context, result.uri)
        }
    }

    private fun verifyMediaPlayerCanPrepare(uri: android.net.Uri) {
        val player = MediaPlayer()
        try {
            player.setDataSource(context, uri)
            player.prepare()
            assertTrue("MediaPlayer duration must be > 0", player.duration > 0)
            player.start()
            val mid = (player.duration / 2).coerceAtLeast(0)
            player.seekTo(mid)
            player.pause()
        } finally {
            player.release()
        }
    }
}
