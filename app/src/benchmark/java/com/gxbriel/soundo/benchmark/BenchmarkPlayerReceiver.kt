package com.gxbriel.soundo.benchmark

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import com.gxbriel.soundo.library.SoundoDatabase
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.library.LibraryResourceAudit
import com.gxbriel.soundo.library.LibrarySyncState
import com.gxbriel.soundo.library.TrackEntity
import com.gxbriel.soundo.library.TrackOrigin
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import com.gxbriel.soundo.ui.components.LibraryJankCounters
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import com.gxbriel.soundo.waveform.LocalWaveformGenerator
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Benchmark-only synthetic playback control. It never queries MediaStore or shared storage. */
class BenchmarkPlayerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appContext = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_START_LIBRARY_SYNC_AUDIT -> {
                        check(appContext.packageName == BENCHMARK_PACKAGE)
                        check(LibraryRepository.syncState.value != LibrarySyncState.SYNCING)
                        LibraryResourceAudit.begin()
                        LibraryRepository.syncFromStorageAsync(appContext, force = true)
                    }
                    ACTION_FINISH_LIBRARY_SYNC_AUDIT -> {
                        check(appContext.packageName == BENCHMARK_PACKAGE)
                        pending.setResultData(LibraryResourceAudit.finish())
                    }
                    ACTION_PREPARE_PLAYER_BENCHMARK -> prepareBenchmark(appContext)
                    ACTION_START_PLAYER_FIXTURE -> startFixture(appContext)
                    ACTION_CLEAR_PLAYER_FIXTURE -> clearFixture(appContext)
                    ACTION_PREPARE_LIBRARY_FIXTURE -> withContext(Dispatchers.IO) { prepareLibrary(appContext) }
                    ACTION_CLEAR_LIBRARY_FIXTURE -> withContext(Dispatchers.IO) { clearLibrary(appContext) }
                    ACTION_BEGIN_PLAYER_WINDOW -> beginPlayerWindow()
                    ACTION_END_PLAYER_WINDOW -> endPlayerWindow()
                    ACTION_START_WAVEFORM_AUDIT -> {
                        check(appContext.packageName == BENCHMARK_PACKAGE)
                        synchronized(waveformLock) {
                            check(waveformResult == null) { "Audit already running or unread" }
                            waveformResult = "running"
                        }
                        auditScope.launch {
                            waveformResult = try {
                                withContext(Dispatchers.IO) { auditWaveform(appContext) }
                            } catch (error: Throwable) {
                                "error=${error.javaClass.simpleName}"
                            }
                        }
                    }
                    ACTION_READ_WAVEFORM_AUDIT -> {
                        val result = synchronized(waveformLock) {
                            checkNotNull(waveformResult).also {
                                if (it != "running") waveformResult = null
                            }
                        }
                        pending.setResultData(result)
                    }
                    ACTION_BEGIN_LIBRARY_DIAGNOSTICS -> {
                        check(appContext.packageName == BENCHMARK_PACKAGE)
                        LibraryJankCounters.setEnabled(false)
                        LibraryJankCounters.reset("benchmark_begin")
                        LibraryJankCounters.setEnabled(true)
                    }
                    ACTION_END_LIBRARY_DIAGNOSTICS -> {
                        check(appContext.packageName == BENCHMARK_PACKAGE)
                        LibraryJankCounters.snapshot("benchmark_end")
                        LibraryJankCounters.setEnabled(false)
                    }
                    ACTION_BEGIN_LIBRARY_ALLOCATION_WINDOW -> {
                        check(appContext.packageName == BENCHMARK_PACKAGE)
                        check(allocationWindow == null)
                        allocationWindow = AllocationSnapshot.capture()
                    }
                    ACTION_END_LIBRARY_ALLOCATION_WINDOW -> {
                        check(appContext.packageName == BENCHMARK_PACKAGE)
                        val start = checkNotNull(allocationWindow)
                        allocationWindow = null
                        val end = AllocationSnapshot.capture()
                        pending.setResultData(
                            "wallMs=${end.wallMs - start.wallMs} cpuMs=${end.cpuMs - start.cpuMs} " +
                                "allocatedBytes=${end.allocatedBytes - start.allocatedBytes} " +
                                "gcCount=${end.gcCount - start.gcCount}",
                        )
                    }
                    else -> error("Unknown benchmark player action")
                }
                pending.setResultCode(RESULT_SUCCESS)
            } catch (error: Throwable) {
                pending.setResultCode(RESULT_FAILURE)
                pending.setResultData(error.message)
            } finally {
                pending.finish()
                scope.cancel()
            }
        }
    }

    private suspend fun auditWaveform(context: Context): String {
        val tracks = SoundoDatabase.get(context).libraryDao().getTracks()
            .filter { it.fileUri.startsWith("content://") && it.durationMs > 100_000L }
            .take(3)
        fun fdCount(): Int = File("/proc/self/fd").list()?.size ?: -1
        val samples = mutableListOf<String>()
        for (track in tracks) {
            val uri = Uri.parse(track.fileUri)
            repeat(2) {
                val before = fdCount()
                val start = SystemClock.elapsedRealtime()
                val profile = LocalWaveformGenerator.generateProfile(context, uri, track.durationMs)
                val elapsed = SystemClock.elapsedRealtime() - start
                delay(500)
                samples += "ms=$elapsed,complete=${profile != null},fd=${before}/${fdCount()}"
            }
            val before = fdCount()
            val start = SystemClock.elapsedRealtime()
            val cancelled = withTimeoutOrNull(25) {
                LocalWaveformGenerator.generateProfile(context, uri, track.durationMs)
            } == null
            delay(1000)
            samples += "cancelMs=${SystemClock.elapsedRealtime() - start - 1000},cancelled=$cancelled,fd=$before/${fdCount()}"
        }
        return "tracks=${tracks.size};" + samples.joinToString(";")
    }

    private fun prepareBenchmark(context: Context) {
        // The playback-only benchmark must not synthesize permission history.
        check(
            context.getSharedPreferences(BENCHMARK_PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(DISABLE_AURORA_KEY, true)
                .commit(),
        ) { "Could not persist benchmark-only Aurora state" }
    }

    private suspend fun startFixture(context: Context) {
        PlayerRepository.clearQueue(context).await()
        val fixture = createSilentWav(context.cacheDir)
        val track = PlayableTrack(
            id = FIXTURE_ID,
            title = FIXTURE_TITLE,
            artist = "SounDo benchmark",
            uri = Uri.fromFile(fixture),
            durationMs = FIXTURE_DURATION_MS,
            bytes = fixture.length(),
        )
        PlayerRepository.playTrack(context, track)
        withTimeout(20_000L) {
            PlayerRepository.currentTrackState.first { it.trackId == FIXTURE_ID && it.isPlaying }
            PlayerRepository.playerProgressState.first { it.positionMs > 0L }
        }
    }

    private suspend fun clearFixture(context: Context) {
        endPlayerWindow()
        PlayerRepository.clearQueue(context).await()
        File(context.cacheDir, FIXTURE_FILE_NAME).delete()
        context.getSharedPreferences(BENCHMARK_PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .remove(DISABLE_AURORA_KEY)
            .commit()
    }

    private suspend fun prepareLibrary(context: Context) {
        check(context.packageName == BENCHMARK_PACKAGE)
        val dao = SoundoDatabase.get(context).libraryDao()
        check(dao.getTracks().all { it.id.startsWith(LIBRARY_ID_PREFIX) }) {
            "Refusing to modify a non-fixture library"
        }
        val directory = File(context.cacheDir, LIBRARY_DIRECTORY).apply { mkdirs() }
        val tracks = (0 until LIBRARY_TRACK_COUNT).map { index ->
            val audio = File(directory, "track-$index.wav")
            if (!audio.exists()) writeSilentWav(audio, 2_000L)
            val artwork = File(directory, "art-${index % 8}.png")
            if (!artwork.exists()) {
                val bitmap = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                canvas.drawColor(android.graphics.Color.HSVToColor(floatArrayOf((index % 8) * 45f, 0.7f, 0.8f)))
                artwork.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            TrackEntity(
                id = "$LIBRARY_ID_PREFIX$index",
                soundcloudId = null,
                title = "SounDo scroll fixture %02d".format(index),
                artist = "SounDo benchmark",
                artworkUrl = null,
                localArtworkUri = Uri.fromFile(artwork).toString(),
                fileUri = Uri.fromFile(audio).toString(),
                displayName = audio.name,
                relativePath = null,
                bytes = audio.length(),
                durationMs = 2_000L,
                sourceUrl = null,
                downloadState = "DOWNLOADED",
                origin = TrackOrigin.UNKNOWN,
                createdAt = 1_000L + index,
                updatedAt = 1_000L + index,
            )
        }
        dao.upsertTracks(tracks)
    }

    private suspend fun clearLibrary(context: Context) {
        check(context.packageName == BENCHMARK_PACKAGE)
        val dao = SoundoDatabase.get(context).libraryDao()
        for (index in 0 until LIBRARY_TRACK_COUNT) dao.deleteTrack("$LIBRARY_ID_PREFIX$index")
        val directory = File(context.cacheDir, LIBRARY_DIRECTORY)
        for (index in 0 until LIBRARY_TRACK_COUNT) File(directory, "track-$index.wav").delete()
        for (index in 0 until 8) File(directory, "art-$index.png").delete()
        directory.delete()
    }

    private fun beginPlayerWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !traceWindowActive) {
            Trace.beginAsyncSection(TRACE_NAME, TRACE_COOKIE)
            traceWindowActive = true
        }
    }

    private fun endPlayerWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && traceWindowActive) {
            Trace.endAsyncSection(TRACE_NAME, TRACE_COOKIE)
            traceWindowActive = false
        }
    }

    private fun createSilentWav(directory: File): File =
        File(directory, FIXTURE_FILE_NAME).also { writeSilentWav(it, FIXTURE_DURATION_MS) }

    private fun writeSilentWav(file: File, durationMs: Long) {
        val dataBytes = SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8 * (durationMs / 1000).toInt()
        val header = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray())
            .putInt(dataBytes + 36)
            .put("WAVEfmt ".toByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(CHANNELS.toShort())
            .putInt(SAMPLE_RATE)
            .putInt(SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8)
            .putShort((CHANNELS * BITS_PER_SAMPLE / 8).toShort())
            .putShort(BITS_PER_SAMPLE.toShort())
            .put("data".toByteArray())
            .putInt(dataBytes)
            .array()
        file.outputStream().buffered().use { output ->
            output.write(header)
            val silence = ByteArray(64 * 1024)
            var remaining = dataBytes
            while (remaining > 0) {
                val count = minOf(remaining, silence.size)
                output.write(silence, 0, count)
                remaining -= count
            }
        }
    }

    companion object {
        private data class AllocationSnapshot(
            val wallMs: Long, val cpuMs: Long, val allocatedBytes: Long, val gcCount: Long,
        ) {
            companion object {
                fun capture() = AllocationSnapshot(
                    SystemClock.elapsedRealtime(),
                    Process.getElapsedCpuTime(),
                    checkNotNull(Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()),
                    checkNotNull(Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull()),
                )
            }
        }

        private val auditScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val waveformLock = Any()
        @Volatile private var waveformResult: String? = null
        const val ACTION_START_WAVEFORM_AUDIT = "com.gxbriel.soundo.benchmark.action.START_WAVEFORM_AUDIT"
        const val ACTION_READ_WAVEFORM_AUDIT = "com.gxbriel.soundo.benchmark.action.READ_WAVEFORM_AUDIT"

        @Volatile private var allocationWindow: AllocationSnapshot? = null
        const val ACTION_START_LIBRARY_SYNC_AUDIT = "com.gxbriel.soundo.benchmark.action.START_LIBRARY_SYNC_AUDIT"
        const val ACTION_FINISH_LIBRARY_SYNC_AUDIT = "com.gxbriel.soundo.benchmark.action.FINISH_LIBRARY_SYNC_AUDIT"
        const val ACTION_BEGIN_LIBRARY_ALLOCATION_WINDOW = "com.gxbriel.soundo.benchmark.action.BEGIN_LIBRARY_ALLOCATION_WINDOW"
        const val ACTION_END_LIBRARY_ALLOCATION_WINDOW = "com.gxbriel.soundo.benchmark.action.END_LIBRARY_ALLOCATION_WINDOW"
        private const val BENCHMARK_PACKAGE = "com.gxbriel.soundo.benchmark"
        private const val LIBRARY_DIRECTORY = "benchmark-scroll-fixture"
        private const val LIBRARY_ID_PREFIX = "soundo-benchmark-scroll-"
        private const val LIBRARY_TRACK_COUNT = 377
        const val ACTION_PREPARE_LIBRARY_FIXTURE = "com.gxbriel.soundo.benchmark.action.PREPARE_LIBRARY_FIXTURE"
        const val ACTION_CLEAR_LIBRARY_FIXTURE = "com.gxbriel.soundo.benchmark.action.CLEAR_LIBRARY_FIXTURE"
        const val ACTION_PREPARE_PLAYER_BENCHMARK = "com.gxbriel.soundo.benchmark.action.PREPARE_PLAYER_BENCHMARK"
        const val ACTION_START_PLAYER_FIXTURE = "com.gxbriel.soundo.benchmark.action.START_PLAYER_FIXTURE"
        const val ACTION_CLEAR_PLAYER_FIXTURE = "com.gxbriel.soundo.benchmark.action.CLEAR_PLAYER_FIXTURE"
        const val ACTION_BEGIN_PLAYER_WINDOW = "com.gxbriel.soundo.benchmark.action.BEGIN_PLAYER_WINDOW"
        const val ACTION_BEGIN_LIBRARY_DIAGNOSTICS = "com.gxbriel.soundo.benchmark.action.BEGIN_LIBRARY_DIAGNOSTICS"
        const val ACTION_END_LIBRARY_DIAGNOSTICS = "com.gxbriel.soundo.benchmark.action.END_LIBRARY_DIAGNOSTICS"
        const val ACTION_END_PLAYER_WINDOW = "com.gxbriel.soundo.benchmark.action.END_PLAYER_WINDOW"

        const val FIXTURE_TITLE = "SounDo benchmark fixture"
        private const val FIXTURE_ID = "soundo-benchmark-player-fixture"
        private const val FIXTURE_FILE_NAME = "benchmark-player-fixture.wav"
        private const val TRACE_NAME = "SounDo:PlayerProgressBenchmarkWindow"
        private const val TRACE_COOKIE = 8301
        private const val BENCHMARK_PREFERENCES = "soundo_benchmark_preferences"
        private const val DISABLE_AURORA_KEY = "disable_aurora"
        private const val RESULT_SUCCESS = 1
        private const val RESULT_FAILURE = 0
        private const val FIXTURE_DURATION_MS = 120_000L
        private const val SAMPLE_RATE = 8_000
        private const val CHANNELS = 1
        private const val BITS_PER_SAMPLE = 16
        private const val WAV_HEADER_BYTES = 44

        @Volatile
        private var traceWindowActive = false
    }
}
