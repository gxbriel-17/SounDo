package com.gxbriel.soundo.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import com.gxbriel.soundo.MainActivity
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.network.SoundoNetworkDispatcher
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private companion object {
        const val TAG = "PlaybackService"
    }

    private var mediaSession: MediaSession? = null
    private val shutdownScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var sessionBitmapLoader: SoundoSessionBitmapLoader
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: android.content.Intent?) {
            if (intent?.action != android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            val player = mediaSession?.player ?: return
            if (player.isPlaying) {
                player.pause()
                AppLogger.i(TAG, "AUDIO_BECOMING_NOISY_PAUSE")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Media3's delegate resolves NotificationManager in its constructor; the Service must be attached first.
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this))
        sessionBitmapLoader = SoundoSessionBitmapLoader(this)
        val dataSourceFactory = com.gxbriel.soundo.network.SoundoNetworkDispatcher.createMediaDataSourceFactory(this)
        val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(this).apply {
            setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            setEnableDecoderFallback(true)
        }
        val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
            .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING_ALWAYS)
            .setConstantBitrateSeekingEnabled(true)
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                    dataSourceFactory, LocalFragmentExtractorsFactory(this, extractorsFactory),
                )
            )
            .setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .build()
            .also { it.addListener(playerListener) }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setId("soundcloud_archive_playback")
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(sessionBitmapLoader)
            .build()
        ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        AppLogger.i(TAG, "MEDIA_SESSION_READY notification=media3")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player != null) {
            AppLogger.i(TAG, "APP_TASK_REMOVED stopping playback")
            val checkpoint = PlayerRepository.onServiceStopping(player)
            val stoppingSession = mediaSession
            shutdownScope.launch {
                val checkpointSaved = checkpoint?.let { withTimeoutOrNull(5_000L) { it.await() } } ?: true
                if (!checkpointSaved) AppLogger.e(TAG, "PLAYER_SHUTDOWN_CHECKPOINT_FAILED or timed out")
                runCatching { player.stop() }
                runCatching { player.clearMediaItems() }
                runCatching { player.release() }
                stoppingSession?.runCatching { release() }
                if (mediaSession === stoppingSession) mediaSession = null
                stopSelf()
            }
            super.onTaskRemoved(rootIntent)
            return
        }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (::sessionBitmapLoader.isInitialized) sessionBitmapLoader.close()
        runCatching { unregisterReceiver(noisyReceiver) }
        mediaSession?.run {
            val checkpoint = PlayerRepository.onServiceStopping(player)
            if (checkpoint != null) {
                shutdownScope.launch {
                    val saved = withTimeoutOrNull(5_000L) { checkpoint.await() } ?: false
                    if (!saved) AppLogger.e(TAG, "PLAYER_DESTROY_CHECKPOINT_FAILED or timed out")
                }
            }
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                mediaSession?.player?.let(PlayerRepository::onTrackPlaybackBoundary)
            }
            val metadata = mediaItem?.mediaMetadata
            AppLogger.i(
                TAG,
                "MEDIA_NOTIFICATION_METADATA title=\"${metadata?.title?.toString().orEmpty()}\" artist=\"${metadata?.artist?.toString().orEmpty()}\" artwork=${metadata?.artworkUri != null}",
            )
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            AppLogger.i(TAG, "MEDIA_NOTIFICATION_PLAYBACK_STATE playing=$isPlaying")
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                mediaSession?.player?.let(PlayerRepository::onTrackPlaybackBoundary)
            }
        }
    }

    /** Single shared BitmapLoader for MediaSessionLegacyStub and DefaultMediaNotificationProvider. */
    private class SoundoSessionBitmapLoader(
        private val context: Context,
    ) : BitmapLoader {
        private companion object {
            const val NOTIFICATION_ARTWORK_MAX_SIDE = 512
            const val MAX_COMPRESSED_ARTWORK_BYTES = 16 * 1024 * 1024
            const val ARTWORK_CACHE_BYTES = 8 * 1024 * 1024
        }

        private val artworkCache = object : LruCache<String, Bitmap>(ARTWORK_CACHE_BYTES) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
        }
        private val artworkLock = Any()
        private val inFlight = mutableMapOf<String, ListenableFuture<Bitmap>>()
        private val active = AtomicBoolean(true)
        private val executor: ListeningExecutorService = MoreExecutors.listeningDecorator(
            Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "soundo-session-artwork").apply { isDaemon = true }
            },
        )

        override fun supportsMimeType(mimeType: String): Boolean =
            mimeType.startsWith("image/", ignoreCase = true)

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
            val key = "bytes:${data.size}:${data.contentHashCode()}"
            return loadOrCoalesce(key) {
                decodeArtwork(data) ?: throw IllegalStateException("Artwork decode returned null")
            }
        }

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
            val rawUri = uri.toString()
            val key = "uri:$rawUri"
            return loadOrCoalesce(key) {
                loadArtwork(rawUri) ?: throw IllegalStateException("Artwork load returned null")
            }
        }

        private fun loadOrCoalesce(key: String, loader: () -> Bitmap): ListenableFuture<Bitmap> {
            synchronized(artworkLock) {
                if (!active.get()) {
                    return Futures.immediateFailedFuture(IllegalStateException("BitmapLoader closed"))
                }
                artworkCache.get(key)?.let { cached ->
                    return Futures.immediateFuture(cached)
                }
                inFlight[key]?.let { existing ->
                    return existing
                }
                val future = executor.submit<Bitmap> {
                    try {
                        val bitmap = loader()
                        synchronized(artworkLock) {
                            if (active.get() && !Thread.currentThread().isInterrupted) {
                                artworkCache.put(key, bitmap)
                            }
                        }
                        AppLogger.i(TAG, "MEDIA_NOTIFICATION_ARTWORK_READY")
                        bitmap
                    } finally {
                        synchronized(artworkLock) {
                            inFlight.remove(key)
                        }
                    }
                }
                inFlight[key] = future
                return future
            }
        }

        fun close() {
            if (!active.compareAndSet(true, false)) return
            synchronized(artworkLock) {
                inFlight.values.forEach { it.cancel(true) }
                inFlight.clear()
                artworkCache.evictAll()
            }
            executor.shutdownNow()
        }

        private fun loadArtwork(rawUri: String): Bitmap? = runCatching {
            val bytes = when {
                rawUri.startsWith("http://") || rawUri.startsWith("https://") -> {
                    val artworkUrl = notificationArtworkUrl(rawUri)
                    val proxy = SoundoNetworkDispatcher.proxyForUrl(artworkUrl)
                    AppLogger.i(TAG, "MEDIA_NOTIFICATION_ARTWORK_ROUTE route=${SoundoNetworkDispatcher.routeNameForUrl(artworkUrl)}")
                    val connection = (if (proxy != null) URL(artworkUrl).openConnection(proxy) else URL(artworkUrl).openConnection()) as HttpURLConnection
                    try {
                        connection.connectTimeout = 2_500
                        connection.readTimeout = 2_500
                        connection.instanceFollowRedirects = true
                        connection.inputStream.use(::readArtworkBytes)
                    } finally {
                        connection.disconnect()
                    }
                }
                rawUri.startsWith("file://") -> {
                    val file = File(rawUri.removePrefix("file://"))
                    if (file.exists() && file.length() in 1..MAX_COMPRESSED_ARTWORK_BYTES.toLong()) {
                        file.inputStream().use(::readArtworkBytes)
                    } else null
                }
                rawUri.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(rawUri))
                    ?.use(::readArtworkBytes)
                else -> null
            } ?: return null
            decodeArtwork(bytes)
        }.onFailure {
            AppLogger.w(TAG, "MEDIA_NOTIFICATION_ARTWORK_LOAD_FAILED type=${it::class.simpleName}")
        }.getOrNull()

        private fun readArtworkBytes(input: InputStream): ByteArray? {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                if (Thread.currentThread().isInterrupted || !active.get()) return null
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_COMPRESSED_ARTWORK_BYTES) return null
                output.write(buffer, 0, count)
            }
            return output.toByteArray().takeIf { it.isNotEmpty() }
        }

        private fun decodeArtwork(bytes: ByteArray): Bitmap? {
            if (bytes.isEmpty() || bytes.size > MAX_COMPRESSED_ARTWORK_BYTES) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sampleSize = notificationArtworkSampleSize(bounds.outWidth, bounds.outHeight, NOTIFICATION_ARTWORK_MAX_SIDE)
            val decoded = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize },
            ) ?: return null
            return decoded.scaledForNotification()
        }

        private fun notificationArtworkUrl(rawUri: String): String =
            rawUri
                .replace("-original.jpg", "-t500x500.jpg")
                .replace("-original.png", "-t500x500.png")

        private fun Bitmap.scaledForNotification(): Bitmap {
            val maxSide = maxOf(width, height)
            if (maxSide <= NOTIFICATION_ARTWORK_MAX_SIDE) return this
            val scale = NOTIFICATION_ARTWORK_MAX_SIDE.toFloat() / maxSide
            return Bitmap.createScaledBitmap(
                this,
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1),
                true,
            ).also { if (it !== this) recycle() }
        }
    }
}

