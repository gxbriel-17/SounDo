package com.gxbriel.soundo.backend

import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Opt-in, cache-only verification. Never writes to MediaStore or the user's library. */
@RunWith(AndroidJUnit4::class)
class SoundCloudPlaylistDownloadTest {
    @Test fun verifyPlaylistSample() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("runSoundCloudPlaylistQa") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        try {
            // Use a free loopback port to avoid colliding with the installed app's proxy.
            val port = java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()).use { it.localPort }
            val endpoint = ByeDpiEngine.getInstance().start(port = port).getOrThrow()
            Log.i("SCPlaylistQa", "configuredProxy=true")
            verifySample(context, endpoint.toSocks5Url(), args)
        } finally {
            ByeDpiEngine.getInstance().stop()
        }
    }

    private suspend fun verifySample(
        context: android.content.Context,
        proxyUrl: String?,
        args: android.os.Bundle,
    ) {
        val playlistUrl = requireNotNull(args.getString("playlistUrl")) { "playlistUrl is required" }
        val playlist = SoundCloudResolver.resolvePlaylist(context, playlistUrl, proxyUrl)
        Log.i("SCPlaylistQa", "resolved=${playlist.entries.size}")
        val start = args.getString("sampleStart")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val count = args.getString("sampleCount")?.toIntOrNull()?.coerceIn(1, 20) ?: 3
        val indices = args.getString("sampleIndices")?.split(",")?.mapNotNull { it.toIntOrNull() }
            ?: (start until minOf(start + count, playlist.entries.size)).toList()
        val entries = indices.distinct().take(20).mapNotNull { index ->
            playlist.entries.getOrNull(index)?.let { index to it }
        }
        assertTrue("Empty sample", entries.isNotEmpty())
        var verified = 0
        var unavailable = 0
        var failed = 0
        for ((index, entry) in entries) {
            val file = File.createTempFile("sc_playlist_qa_", ".tmp", context.cacheDir)
            try {
                val track = SoundCloudNativeResolver.resolveTrack(context, entry.url, proxyUrl)
                val expected = track.durationMs ?: (entry.durationSeconds * 1000L)
                Log.i("SCPlaylistQa", "index=$index formats=" + track.media?.transcodings.orEmpty().joinToString {
                    "${DownloadDiagnostics.safeLabel(it.format.protocol)}:${DownloadDiagnostics.safeLabel(it.quality)}"
                })
                val selected = SoundCloudTranscodingSelector.selectBest(track.media, expected)
                if (track.access.equals("preview", true) || track.access.equals("blocked", true) || selected == null) {
                    unavailable++
                    Log.i("SCPlaylistQa", "index=$index unavailable")
                    continue
                }
                val started = System.nanoTime()
                val candidates = listOf(selected) +
                    SoundCloudTranscodingSelector.alternatives(track.media, selected, expected).take(2)
                for ((candidateIndex, candidate) in candidates.withIndex()) {
                    try {
                        val stream = SoundCloudNativeResolver.resolveStreamUrl(context, candidate, track.trackAuth, proxyUrl)
                        if (SoundCloudTranscodingSelector.isHls(candidate) || stream.contains(".m3u8")) {
                            val duration = SoundCloudNativeDownloader.downloadHlsStream(proxyUrl, stream, file, "qa", {})
                            check(!DownloadIntegrity.isTooShort(duration, expected)) { "IncompleteHls" }
                        } else {
                            val request = okhttp3.Request.Builder().url(stream).build()
                            val client = okhttp3.OkHttpClient.Builder().apply {
                                if (proxyUrl != null) {
                                    val address = proxyUrl.substringAfter("://").split(":")
                                    proxy(java.net.Proxy(java.net.Proxy.Type.SOCKS, java.net.InetSocketAddress(address[0], address[1].toInt())))
                                }
                            }.build()
                            client.newCall(request).execute().use { response ->
                                check(response.isSuccessful) { "HTTP_${response.code}" }
                                val body = checkNotNull(response.body)
                                body.byteStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                                check(body.contentLength() < 0 || body.contentLength() == file.length()) { "IncompleteBody" }
                            }
                        }
                        break
                    } catch (failure: java.io.IOException) {
                        if (candidateIndex == candidates.lastIndex || !HlsSegmentRetry.canUseAlternate(failure)) throw failure
                        Log.i("SCPlaylistQa", "index=$index alternate=true")
                    }
                }
                val transferMs = (System.nanoTime() - started) / 1_000_000
                val inspection = AudioCodecInspector.inspectAudioFile(context, file)
                AudioCodecInspector.requireCompleteAudio(inspection, expected, file.length())
                verified++
                Log.i("SCPlaylistQa", "index=$index verified bytes=${file.length()} transferMs=$transferMs pssKiB=${Debug.getPss()}")
            } catch (e: Exception) {
                failed++
                Log.w("SCPlaylistQa", "index=$index failed=${e.javaClass.simpleName}")
            } finally {
                file.delete()
            }
        }
        Log.i("SCPlaylistQa", "verified=$verified unavailable=$unavailable failed=$failed")
        assertTrue("Sample had $failed failures", failed == 0)
        assertTrue("No verified full tracks", verified > 0)
    }
}
