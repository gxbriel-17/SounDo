package com.gxbriel.soundo.playback

import android.app.PendingIntent
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.core.content.ContextCompat
import com.gxbriel.soundo.MainActivity
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.network.SoundoNetworkDispatcher
import com.google.common.collect.ImmutableList
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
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
    private lateinit var notificationArtworkProvider: ArtworkMediaNotificationProvider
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
        notificationArtworkProvider = ArtworkMediaNotificationProvider(this)
        setMediaNotificationProvider(notificationArtworkProvider)
        val dataSourceFactory = com.gxbriel.soundo.network.SoundoNetworkDispatcher.createMediaDataSourceFactory(this)
        val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(this).apply {
            setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            setEnableDecoderFallback(true)
        }
        val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
            .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
            .setConstantBitrateSeekingEnabled(true)
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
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
        if (::notificationArtworkProvider.isInitialized) notificationArtworkProvider.close()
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

    private class ArtworkMediaNotificationProvider(
        private val context: Context,
    ) : MediaNotification.Provider {
        private companion object {
            const val NOTIFICATION_ARTWORK_MAX_SIDE = 512
            const val MAX_COMPRESSED_ARTWORK_BYTES = 16 * 1024 * 1024
            const val ARTWORK_CACHE_BYTES = 8 * 1024 * 1024
        }

        private data class ArtworkKey(
            val mediaId: String,
            val uri: String?,
            val artworkDataIdentity: Int,
            val artworkDataSize: Int,
            val maxSide: Int,
        )

        private val delegate = DefaultMediaNotificationProvider(context)
        private val artworkCache = object : LruCache<ArtworkKey, Bitmap>(ARTWORK_CACHE_BYTES) {
            override fun sizeOf(key: ArtworkKey, value: Bitmap): Int = value.allocationByteCount
        }
        private val artworkLock = Any()
        private val artworkLoading = mutableMapOf<ArtworkKey, FutureTask<Unit>>()
        private val active = AtomicBoolean(true)
        private val artworkExecutor = ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(1),
            { runnable -> Thread(runnable, "soundo-notification-artwork").apply { isDaemon = true } },
            ThreadPoolExecutor.AbortPolicy(),
        )

        private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

        override fun createNotification(
            mediaSession: MediaSession,
            customLayout: ImmutableList<CommandButton>,
            actionFactory: MediaNotification.ActionFactory,
            callback: MediaNotification.Provider.Callback,
        ): MediaNotification {
            val mediaNotification = delegate.createNotification(mediaSession, customLayout, actionFactory, callback)
            val mediaItem = mediaSession.player.currentMediaItem ?: return mediaNotification
            val metadata = mediaItem.mediaMetadata
            val artwork = cachedOrLoadArtwork(
                mediaId = mediaItem.mediaId,
                rawUri = metadata.artworkUri?.toString(),
                artworkData = metadata.artworkData,
                mediaSession = mediaSession,
                customLayout = customLayout,
                actionFactory = actionFactory,
                callback = callback,
            )
            if (artwork != null) {
                val notification = Notification.Builder
                    .recoverBuilder(context, mediaNotification.notification)
                    .setLargeIcon(artwork)
                    .build()
                AppLogger.i(TAG, "MEDIA_NOTIFICATION_ARTWORK_READY")
                return MediaNotification(mediaNotification.notificationId, notification)
            } else {
                AppLogger.w(TAG, "MEDIA_NOTIFICATION_ARTWORK_MISSING")
            }
            return mediaNotification
        }

        fun close() {
            if (!active.compareAndSet(true, false)) return
            synchronized(artworkLock) {
                artworkLoading.values.forEach { it.cancel(true) }
                artworkLoading.clear()
                artworkCache.evictAll()
            }
            artworkExecutor.shutdownNow()
            mainHandler.removeCallbacksAndMessages(null)
        }

        override fun handleCustomCommand(
            session: MediaSession,
            action: String,
            extras: android.os.Bundle,
        ): Boolean = delegate.handleCustomCommand(session, action, extras)

        private fun cachedOrLoadArtwork(
            mediaId: String,
            rawUri: String?,
            artworkData: ByteArray?,
            mediaSession: MediaSession,
            customLayout: ImmutableList<CommandButton>,
            actionFactory: MediaNotification.ActionFactory,
            callback: MediaNotification.Provider.Callback,
        ): Bitmap? {
            if (rawUri.isNullOrBlank() && artworkData == null) return null
            val key = artworkKey(mediaId, rawUri, artworkData)
            synchronized(artworkLock) {
                if (!active.get()) return null
                artworkCache.get(key)?.let { return it }
                artworkLoading.entries.toList().forEach { (pendingKey, task) ->
                    if (pendingKey != key) {
                        artworkLoading.remove(pendingKey)
                        task.cancel(true)
                    }
                }
                artworkExecutor.purge()
                if (artworkLoading.containsKey(key)) return null
                lateinit var task: FutureTask<Unit>
                task = FutureTask {
                    try {
                        val bitmap = if (artworkData != null) decodeArtwork(artworkData) else loadArtwork(rawUri.orEmpty())
                        val cached = bitmap != null && synchronized(artworkLock) {
                            if (!active.get() || Thread.currentThread().isInterrupted) {
                                false
                            } else {
                                artworkCache.put(key, bitmap)
                                true
                            }
                        }
                        if (cached) {
                            mainHandler.post {
                                if (isCurrentArtwork(mediaSession, key)) {
                                    callback.onNotificationChanged(
                                        createNotification(mediaSession, customLayout, actionFactory, callback),
                                    )
                                }
                            }
                        }
                    } finally {
                        synchronized(artworkLock) {
                            if (artworkLoading[key] === task) artworkLoading.remove(key)
                        }
                    }
                    Unit
                }
                artworkLoading[key] = task
                try {
                    artworkExecutor.execute(task)
                } catch (_: RejectedExecutionException) {
                    artworkLoading.remove(key, task)
                }
            }
            return null
        }

        private fun isCurrentArtwork(mediaSession: MediaSession, expected: ArtworkKey): Boolean {
            if (!active.get()) return false
            val mediaItem = mediaSession.player.currentMediaItem ?: return false
            val metadata = mediaItem.mediaMetadata
            return artworkKey(mediaItem.mediaId, metadata.artworkUri?.toString(), metadata.artworkData) == expected
        }

        private fun artworkKey(mediaId: String, uri: String?, data: ByteArray?): ArtworkKey = ArtworkKey(
            mediaId = mediaId,
            uri = uri,
            artworkDataIdentity = data?.let(System::identityHashCode) ?: 0,
            artworkDataSize = data?.size ?: 0,
            maxSide = NOTIFICATION_ARTWORK_MAX_SIDE,
        )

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
                    val file = java.io.File(rawUri.removePrefix("file://"))
                    if (file.exists() && file.length() in 1..MAX_COMPRESSED_ARTWORK_BYTES.toLong()) {
                        file.inputStream().use(::readArtworkBytes)
                    } else null
                }
                rawUri.startsWith("content://") -> context.contentResolver.openInputStream(android.net.Uri.parse(rawUri))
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
            if (maxSide <= 512) return this
            val scale = 512f / maxSide
            return Bitmap.createScaledBitmap(
                this,
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1),
                true,
            ).also { if (it !== this) recycle() }
        }
    }
}

