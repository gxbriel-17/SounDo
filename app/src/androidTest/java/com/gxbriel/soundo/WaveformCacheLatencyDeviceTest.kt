package com.gxbriel.soundo

import android.content.ContentUris
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.waveform.WaveformDiskCache
import com.gxbriel.soundo.waveform.WaveformRepository
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Device-only latency sample for the three owner-provided QA audio fixtures, when present. */
@RunWith(AndroidJUnit4::class)
class WaveformCacheLatencyDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun recordsDownloadedLibraryLatencyWithoutDeletingCache() = runBlocking {
        assumeTrue("Requires explicit library analysis opt-in", InstrumentationRegistry.getArguments().getString("runLibraryWaveform") == "true")
        val cursor = context.contentResolver.query(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE, MediaStore.MediaColumns.VOLUME_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?) AND ${MediaStore.Audio.Media.DURATION} > 0",
            arrayOf("Music/SaunDo/", "Music/SounDo/"), "${MediaStore.Audio.Media._ID} ASC",
        )
        val candidates = cursor?.use { c ->
            buildList {
                while (size < 20 && c.moveToNext()) {
                    val volume = c.getString(3)
                    add(Fixture("", ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), c.getLong(0)), c.getLong(1), c.getLong(2)))
                }
            }
        }.orEmpty()
        var measured = 0
        for (fixture in candidates) {
            val digest = WaveformDiskCache.computeMediaRevisionDigest(context, fixture.uri, fixture.durationMs) ?: continue
            if (WaveformDiskCache.read(context.cacheDir, digest) != null) continue
            val id = "library-latency-${SystemClock.elapsedRealtimeNanos()}"
            val (coldMs, peaks) = timed {
                WaveformRepository.loadOrGenerateLocalWaveform(context, id, fixture.uri, fixture.durationMs)
            }
            assertTrue("Downloaded track waveform generation failed", peaks != null && peaks.size == 256)
            val ram = List(5) { timed { WaveformRepository.loadOrGenerateLocalWaveform(context, id, fixture.uri, fixture.durationMs) } }
            assertTrue(ram.all { it.second != null })
            val file = File(context.cacheDir, "waveforms_v2/${WaveformDiskCache.cacheKeyHex(digest)}.swf2")
            awaitDiskWrite(file)
            val disk = List(5) { i -> timed { WaveformRepository.loadOrGenerateLocalWaveform(context, "$id-disk-$i", fixture.uri, fixture.durationMs) } }
            assertTrue(disk.all { it.second != null })
            Log.i(TAG, "librarySample=$measured bytes=${fixture.bytes} durationMs=${fixture.durationMs} coldMs=$coldMs ramP50Ms=${percentile50(ram.map { it.first })} diskP50Ms=${percentile50(disk.map { it.first })}")
            measured++
            if (measured == 3) break
        }
        assertTrue("No uncached downloaded tracks with stable revisions were available", measured > 0)
    }

    @Test
    fun recordsColdRamAndDiskLatencyForSmallOwnerFixtureSet() = runBlocking {
        val fixtures = listOf("fixture-01.mp3", "fixture-02.mp3", "fixture-03.mp3")
            .mapNotNull(::queryFixture)
        assumeTrue("Install the three owner-provided files in Music/SounDo-Release-QA", fixtures.size == 3)

        fixtures.forEach { fixture ->
            val digest = WaveformDiskCache.computeMediaRevisionDigest(context, fixture.uri, fixture.durationMs)
            assumeTrue("MediaStore did not provide a stable cache revision for ${fixture.displayName}", digest != null)
            val cacheFile = File(context.cacheDir, "waveforms_v2/${WaveformDiskCache.cacheKeyHex(checkNotNull(digest))}.swf2")
            cacheFile.delete() // Isolated benchmark package cache only; force one genuine decoder run.
            File(cacheFile.path + ".bak").delete()
            File(cacheFile.path + ".new").delete()

            val runId = SystemClock.elapsedRealtimeNanos()
            val coldId = "device-waveform-$runId-${fixture.displayName}-cold"
            val (coldMs, coldPeaks) = timed {
                WaveformRepository.loadOrGenerateLocalWaveform(
                    context, coldId, fixture.uri, fixture.durationMs,
                )
            }
            assertTrue("Cold waveform generation failed for ${fixture.displayName}", coldPeaks != null && coldPeaks.size == 256)
            awaitDiskWrite(cacheFile)

            val ramSamples = List(7) {
                timed {
                    WaveformRepository.loadOrGenerateLocalWaveform(
                        context, coldId, fixture.uri, fixture.durationMs,
                    )
                }
            }
            assertTrue("RAM cache returned no peaks for ${fixture.displayName}", ramSamples.all { it.second != null })

            val diskSamples = List(7) { index ->
                timed {
                    WaveformRepository.loadOrGenerateLocalWaveform(
                        context, "device-waveform-${fixture.displayName}-disk-$index", fixture.uri, fixture.durationMs,
                    )
                }
            }
            assertTrue("Disk cache returned no peaks for ${fixture.displayName}", diskSamples.all { it.second != null })
            Log.i(
                TAG,
                "fixture=${fixture.displayName} bytes=${fixture.bytes} durationMs=${fixture.durationMs} " +
                    "coldMs=$coldMs ramP50Ms=${percentile50(ramSamples.map { it.first })} " +
                    "ramP95Ms=${percentile95(ramSamples.map { it.first })} " +
                    "diskP50Ms=${percentile50(diskSamples.map { it.first })} " +
                    "diskP95Ms=${percentile95(diskSamples.map { it.first })} cacheBytes=${cacheFile.length()}",
            )
        }
    }

    @Test
    fun reloadsPersistedProfileAfterBenchmarkAppProcessRestart() = runBlocking {
        val fixture = queryFixture("fixture-03.mp3")
        assumeTrue("Install fixture-03.mp3 before checking process-restart cache", fixture != null)
        val audio = checkNotNull(fixture)
        val digest = WaveformDiskCache.computeMediaRevisionDigest(context, audio.uri, audio.durationMs)
        assumeTrue("MediaStore did not provide a stable cache revision", digest != null)
        val revision = checkNotNull(digest)
        val profile = WaveformDiskCache.read(context.cacheDir, revision)
        assumeTrue("Run the cold/disk cache measurement before the process-restart check", profile != null)

        val started = SystemClock.elapsedRealtimeNanos()
        val peaks = WaveformRepository.loadOrGenerateLocalWaveform(
            context,
            "device-waveform-process-restart-${SystemClock.elapsedRealtimeNanos()}",
            audio.uri,
            audio.durationMs,
        )
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000L
        assertTrue("Waveform repository returned no persisted peaks after process restart", peaks != null)
        assertArrayEquals(checkNotNull(profile).toDisplayPeaks(), checkNotNull(peaks), 0.000001f)
        Log.i(TAG, "processRestartDiskHit fixture=${audio.displayName} elapsedMs=$elapsedMs")
        Unit
    }

    private suspend fun <T> timed(block: suspend () -> T): Pair<Long, T> {
        val started = SystemClock.elapsedRealtimeNanos()
        val result = block()
        return (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000L to result
    }

    private suspend fun awaitDiskWrite(file: File) {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline && (!file.exists() || file.length() == 0L)) {
            kotlinx.coroutines.delay(25L)
        }
        assertTrue("Waveform SWF2 cache write did not finish", file.exists() && file.length() > 0L)
    }

    private fun queryFixture(displayName: String): Fixture? {
        val cursor = context.contentResolver.query(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.MediaColumns.VOLUME_NAME,
            ),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(displayName, "Music/SounDo-Release-QA/"),
            null,
        ) ?: return null
        cursor.use { c ->
            if (!c.moveToFirst()) return null
            val volume = c.getString(c.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME))
            return Fixture(
                displayName = displayName,
                uri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.getContentUri(volume),
                    c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)),
                ),
                durationMs = c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)),
                bytes = c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)),
            )
        }
    }

    private fun percentile50(samples: List<Long>): Long = samples.sorted()[samples.size / 2]

    private fun percentile95(samples: List<Long>): Long {
        val rank = (samples.size * 95 + 99) / 100
        return samples.sorted()[rank.coerceIn(1, samples.size) - 1]
    }

    private data class Fixture(val displayName: String, val uri: android.net.Uri, val durationMs: Long, val bytes: Long)

    private companion object {
        const val TAG = "WaveformCacheLatency"
    }
}
