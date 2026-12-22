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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Opt-in live measurements. Uses cache files only and never writes to the user's library. */
@RunWith(AndroidJUnit4::class)
class SoundCloudHlsDeviceBenchmark {
    @Test fun compareSegmentLimits() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("runScHlsBench") == "true")
        val fixtureUrl = requireNotNull(args.getString("scBenchPlaylistUrl")) {
            "Provide a playlist URL you are authorized to download for this benchmark"
        }
        require(args.getString("scBenchAuthorized") == "true") {
            "Confirm authorization for the benchmark fixture"
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Other SounDo installations may already own the default proxy port.
        val port = java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()).use { it.localPort }
        val proxyUrl = ByeDpiEngine.getInstance().start(port = port).getOrThrow().toSocks5Url()
        try {
            val playlist = SoundCloudResolver.resolvePlaylist(context, fixtureUrl, proxyUrl)
            val rounds = if (args.getString("scBenchRound") == "all") (0..4).toList()
                else listOf(args.getString("scBenchRound")?.toIntOrNull()?.coerceIn(0, 4) ?: 0)
            val short = playlist.entries.firstOrNull { it.durationSeconds in 45..100 }
            val long = playlist.entries.firstOrNull { it.durationSeconds in 180..360 }
            assertTrue("Need short and long full tracks", short != null && long != null)
            val selected = if (args.getString("scBenchMode") == "playlist") playlist.entries.take(10) else listOf(short!!, long!!)
            val playlistMode = args.getString("scBenchMode") == "playlist"
            var failures = 0
            for (round in rounds) for ((trackIndex, entry) in selected.withIndex()) {
              try {
                val track = SoundCloudNativeResolver.resolveTrack(context, entry.url, proxyUrl)
                val hls = track.media?.transcodings.orEmpty().filter {
                    it.format.protocol.equals("hls", true) && SoundCloudTranscodingSelector.isFullCandidate(it, track.durationMs ?: 0)
                }.let { SoundCloudTranscodingSelector.selectBest(com.gxbriel.soundo.search.SoundCloudMedia(it), track.durationMs ?: 0) }
                check(hls != null && !track.access.equals("preview", true) && !track.access.equals("blocked", true)) { "Full HLS unavailable at index $trackIndex" }
                val limits = if (playlistMode) listOf(4) else listOf(4, 6, 8).let { it.drop(round % 3) + it.take(round % 3) }
                val routes = listOf(false, true).let { if (round % 2 == 0) it else it.reversed() }
                // Reuse one signed stream for each comparison. Re-resolving per sample
                // adds API throttling and changes the CDN URL between candidates.
                val stream = try {
                    SoundCloudNativeResolver.resolveStreamUrl(context, hls, track.trackAuth, proxyUrl, SoundCloudRequestPriority.BACKGROUND)
                } catch (e: java.io.IOException) {
                    failures++
                    Log.w("SCHlsBench", "round=$round track=$trackIndex stage=resolve failed=${e.javaClass.simpleName}")
                    continue
                }
                for (limit in limits) for (direct in routes) {
                    val temp = File.createTempFile("sc_bench_", ".tmp", context.cacheDir)
                    val running = AtomicBoolean(true)
                    val peak = AtomicInteger(0)
                    val sampler = Thread {
                        while (running.get()) {
                            peak.updateAndGet { maxOf(it, Debug.getPss().toInt()) }
                            try { Thread.sleep(100) } catch (_: InterruptedException) { break }
                        }
                    }.apply { start() }
                    val start = System.nanoTime()
                    try {
                        val duration = SoundCloudNativeDownloader.downloadHlsStream(
                            proxyUrl = if (direct) null else proxyUrl,
                            playlistUrl = stream, outputFile = temp, trackId = "benchmark", onProgress = {},
                            parallelismOverride = limit, preferConfigured = !direct,
                        )
                        val elapsed = (System.nanoTime() - start) / 1_000_000
                        val inspection = AudioCodecInspector.inspectAudioFile(context, temp)
                        AudioCodecInspector.requireCompleteAudio(inspection, track.durationMs ?: duration, temp.length())
                        Log.i("SCHlsBench", "round=$round track=$trackIndex route=${if (direct) "direct" else "configured"} limit=$limit elapsedMs=$elapsed bytes=${temp.length()} peakPssKiB=${peak.get()}")
                    } catch (e: Exception) {
                        failures++
                        Log.w("SCHlsBench", "round=$round track=$trackIndex route=${if (direct) "direct" else "configured"} limit=$limit failed=${e.javaClass.simpleName}")
                    } finally {
                        running.set(false); sampler.interrupt(); sampler.join(); temp.delete()
                    }
                }
              } catch (e: Exception) {
                failures++
                Log.w("SCHlsBench", "round=$round track=$trackIndex stage=prepare failed=${e.javaClass.simpleName}")
              }
            }
            assertTrue("$failures benchmark transfers failed; inspect sanitized SCHlsBench results", failures == 0)
        } finally { ByeDpiEngine.getInstance().stop() }
    }
}
