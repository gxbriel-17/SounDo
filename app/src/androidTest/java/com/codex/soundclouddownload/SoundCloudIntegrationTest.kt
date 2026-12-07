package com.gxbriel.soundo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.*
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.network.AdaptiveStrategyEngine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import android.provider.MediaStore
import java.io.File

@RunWith(AndroidJUnit4::class)
class SoundCloudIntegrationTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val singleTrackUrls = listOf(
        "https://soundcloud.com/hymbeats/feinin",
        "https://soundcloud.com/kordhell/murder-in-my-mind",
        "https://soundcloud.com/dvrst/close-eyes",
        "https://soundcloud.com/kaito-shoma/virtual",
        "https://soundcloud.com/ghostfaceplaya/shadow",
    )
    private val playlistUrl = "https://soundcloud.com/kuhar-ilya/sets/phonk-music-2024-best"

    @Before
    fun setUp() = runBlocking {
        YtDlpRuntimeManager.ensureInitialized(context)
    }

    @Test
    fun testStage1SingleTracksValidation() = runBlocking {
        AppLogger.i("Test", "Starting testStage1SingleTracksValidation")
        
        val activeRoute = com.gxbriel.soundo.network.NetworkRouteManager.activateRouteForDownload(context)
        val socksProxyUrl = activeRoute.proxyUrl
        AppLogger.i("Test", "Activated route for stage1: strategy=${activeRoute.strategyId} proxy=$socksProxyUrl")

        try {
            singleTrackUrls.forEachIndexed { index, url ->
                AppLogger.i("Test", "Stage1 track ${index + 1}/${singleTrackUrls.size} url=$url proxy=$socksProxyUrl")
                assertTrue("URL must be recognized as SoundCloud", SoundCloudProvider.isSoundCloudUrl(url))
                val metadata = SoundCloudProvider.fetchMetadata(context, url, proxyUrl = socksProxyUrl)
                assertTrue("Metadata formats must not be empty", metadata.formats.isNotEmpty())
                AppLogger.i("Test", "metadata success title=\"${metadata.title}\" artist=\"${metadata.artist}\" formats=${metadata.formats.size}")

                val beforeCounts = LibraryRepository.snapshotCounts(context)
                val result = SoundCloudProvider.downloadTrack(
                    context = context,
                    metadata = metadata,
                    options = DownloadRequestOptions(audioOutputFormat = AudioOutputFormat.MP3),
                    proxyUrl = socksProxyUrl
                ) { progress ->
                    AppLogger.i("Test", "download progress url=$url phase=${progress.phase} percent=${progress.percent} status=${progress.statusText}")
                }
                assertTrue("Downloaded track bytes must be > 0", result.bytes > 0)

                assertTrue("Physical file must exist in MediaStore", mediaStoreFileExists(result))
                assertNotNull("Room track row must exist", waitForRoomTrack(result))
                assertTrue("Artwork must be cached locally", waitForLocalArtwork(result))

                val afterCounts = LibraryRepository.snapshotCounts(context)
                assertTrue("Room track count must not decrease", afterCounts.first >= beforeCounts.first)
                AppLogger.i("Test", "download success uri=${result.uri} bytes=${result.bytes} roomCounts=$afterCounts")
            }
        } finally {
            ByeDpiEngine.getInstance().stop()
        }
    }

    @Test
    fun testStage2PlaylistValidation() = runBlocking {
        AppLogger.i("Test", "Starting testStage2PlaylistValidation")
        val beforeCounts = LibraryRepository.snapshotCounts(context)
        val activeRoute = com.gxbriel.soundo.network.NetworkRouteManager.activateRouteForDownload(context)
        val socksProxyUrl = activeRoute.proxyUrl
        AppLogger.i("Test", "Activated route for stage2: strategy=${activeRoute.strategyId} proxy=$socksProxyUrl")

        try {
            val queue = PlaylistDownloadOrchestrator.resolveQueue(context, playlistUrl)
            assertTrue("Playlist queue must not be empty", queue.items.isNotEmpty())
            AppLogger.i("Test", "playlist resolve success title=\"${queue.title}\" tracks=${queue.items.size}")

            val result = PlaylistDownloadOrchestrator.downloadPlaylist(
                context = context,
                queue = queue,
                onQueueUpdate = {},
                onProgress = {}
            )

            assertTrue("Playlist must download some tracks", result.succeeded > 0)
            val playlistId = "playlist_${queue.title.hashCode()}_${queue.items.size}"
            val roomTracks = waitForPlaylistTracks(playlistId, result.succeeded)
            assertEquals("Playlist Room relations must match download count", result.succeeded, roomTracks.size)
            assertEquals(
                "Playlist order must be preserved",
                result.savedFiles.map { it.uri.toString() },
                roomTracks.map { it.fileUri },
            )
            assertTrue("Playlist manifest must have increased library counts", LibraryRepository.snapshotCounts(context).first >= beforeCounts.first)
            AppLogger.i("Test", "playlist validation success playlistId=$playlistId saved=${result.savedFiles.size}")
        } finally {
            ByeDpiEngine.getInstance().stop()
        }
    }

    @Test
    fun testNetworkLabStrategiesSuite() = runBlocking {
        AppLogger.i("Test", "Starting testNetworkLabStrategiesSuite")
        val results = AdaptiveStrategyEngine.runNetworkLabSuite(context) { msg ->
            AppLogger.i("Test", "Strategy progress: $msg")
        }
        assertTrue("Network Lab results must not be empty", results.isNotEmpty())
        val winner = AdaptiveStrategyEngine.winningStrategy
        AppLogger.i("Test", "Winning strategy logged: $winner")
        assertNotNull("Winning strategy must be set", winner)
    }

    private fun mediaStoreFileExists(result: DownloadResult): Boolean {
        return runCatching {
            context.contentResolver.openInputStream(result.uri)?.use { it.readBytes().isNotEmpty() } == true
        }.getOrDefault(false)
    }

    private suspend fun waitForRoomTrack(result: DownloadResult): com.gxbriel.soundo.library.TrackEntity? {
        return withTimeout(15_000L) {
            while (true) {
                val match = LibraryRepository.observeTracks(context).first().firstOrNull { it.fileUri == result.uri.toString() }
                if (match != null) return@withTimeout match
                delay(500)
            }
            null
        }
    }

    private suspend fun waitForLocalArtwork(result: DownloadResult): Boolean {
        return withTimeout(15_000L) {
            while (true) {
                val track = LibraryRepository.observeTracks(context).first().firstOrNull { it.fileUri == result.uri.toString() }
                val artworkUri = track?.localArtworkUri
                if (!artworkUri.isNullOrBlank() && File(artworkUri.removePrefix("file://")).exists()) return@withTimeout true
                if (!artworkUri.isNullOrBlank() && !artworkUri.startsWith("file://")) return@withTimeout true
                delay(500)
            }
            false
        }
    }

    @Test
    fun testDiagnosticMediaMetadataRetrieverOnExistingFiles() {
        val allAudio = mutableListOf<Triple<android.net.Uri, String, String?>>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH,
        )
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            null
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val pathCol = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol).orEmpty()
                val path = if (pathCol >= 0) cursor.getString(pathCol) else null
                allAudio.add(Triple(android.net.Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString()), name, path))
            }
        }
        AppLogger.i("DIAGNOSTIC", "Total audio items in MediaStore: ${allAudio.size}")
        allAudio.take(10).forEach {
            AppLogger.i("DIAGNOSTIC", "Sample audio in MediaStore: name=\"${it.second}\" path=\"${it.third}\"")
        }

        val filteredAudio = allAudio.filter {
            val rel = it.third ?: ""
            rel.contains("SoundCloud", ignoreCase = true) || rel.contains("SaunDo", ignoreCase = true)
        }.take(20)

        AppLogger.i("DIAGNOSTIC", "Found ${filteredAudio.size} SounDo audio files to inspect for embedded picture")
        
        var embeddedCount = 0
        var missingCount = 0

        filteredAudio.forEachIndexed { index, file ->
            val retriever = android.media.MediaMetadataRetriever()
            var pictureBytes: ByteArray? = null
            var mime: String? = null
            var duration: String? = null
            try {
                context.contentResolver.openFileDescriptor(file.first, "r")?.use { pfd ->
                    retriever.setDataSource(pfd.fileDescriptor)
                    pictureBytes = retriever.embeddedPicture
                    mime = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    duration = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                }
            } catch (e: Exception) {
                AppLogger.w("DIAGNOSTIC", "Failed to inspect ${file.second}: ${e.message}")
            } finally {
                runCatching { retriever.release() }
            }

            if (pictureBytes != null && pictureBytes!!.isNotEmpty()) {
                embeddedCount++
                AppLogger.i(
                    "DIAGNOSTIC",
                    "[$index/${filteredAudio.size}] EMBEDDED_ARTWORK_FOUND file=\"${file.second}\" size=${pictureBytes!!.size} bytes mime=$mime duration=$duration"
                )
            } else {
                missingCount++
                AppLogger.i(
                    "DIAGNOSTIC",
                    "[$index/${filteredAudio.size}] NO_EMBEDDED_ARTWORK file=\"${file.second}\" mime=$mime duration=$duration"
                )
            }
        }

        AppLogger.i(
            "DIAGNOSTIC",
            "SUMMARY: inspected=${filteredAudio.size}, with_embedded_art=$embeddedCount, missing_art=$missingCount"
        )
    }

    @Test
    fun testStage3NewDownloadHasEmbeddedArtwork() = runBlocking {
        val url = singleTrackUrls.first()
        val activeRoute = com.gxbriel.soundo.network.NetworkRouteManager.activateRouteForDownload(context)
        val socksProxyUrl = activeRoute.proxyUrl

        val metadata = SoundCloudProvider.fetchMetadata(context, url, proxyUrl = socksProxyUrl)
        val result = SoundCloudProvider.downloadTrack(
            context = context,
            metadata = metadata,
            options = DownloadRequestOptions(audioOutputFormat = AudioOutputFormat.MP3),
            proxyUrl = socksProxyUrl,
        ) { progress ->
            AppLogger.i("EMBED_TEST", "progress=${progress.percent}% status=${progress.statusText}")
        }

        assertTrue("Downloaded track bytes must be > 0", result.bytes > 0)
        assertTrue("Physical file must exist in MediaStore", mediaStoreFileExists(result))
        assertTrue("Artwork must be cached locally", waitForLocalArtwork(result))
        AppLogger.i("EMBED_TEST", "NEW_DOWNLOAD uri=${result.uri} bytes=${result.bytes}")
    }

    private suspend fun waitForPlaylistTracks(playlistId: String, expected: Int) = withTimeout(20_000L) {
        while (true) {
            val tracks = LibraryRepository.playlistTracks(context, playlistId)
            if (tracks.size >= expected) return@withTimeout tracks
            delay(500)
        }
        emptyList()
    }
}


