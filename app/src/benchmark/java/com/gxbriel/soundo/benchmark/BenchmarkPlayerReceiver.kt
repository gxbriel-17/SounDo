package com.gxbriel.soundo.benchmark

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Trace
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import com.gxbriel.soundo.permissions.PermissionCapability
import com.gxbriel.soundo.permissions.PermissionCoordinator
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
                    ACTION_PREPARE_PLAYER_BENCHMARK -> prepareBenchmark(appContext)
                    ACTION_START_PLAYER_FIXTURE -> startFixture(appContext)
                    ACTION_CLEAR_PLAYER_FIXTURE -> clearFixture(appContext)
                    ACTION_BEGIN_PLAYER_WINDOW -> beginPlayerWindow()
                    ACTION_END_PLAYER_WINDOW -> endPlayerWindow()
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

    private fun prepareBenchmark(context: Context) {
        // Avoid first-run permission UI in this playback-only scenario. The package remains
        // denied access to shared audio; this records only an attempt in its private prefs.
        PermissionCoordinator.recordRequest(
            context,
            PermissionCapability.values()
                .flatMap { capability -> PermissionCoordinator.permissionsFor(capability, Build.VERSION.SDK_INT) }
                .distinct(),
        )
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

    private fun createSilentWav(directory: File): File {
        val file = File(directory, FIXTURE_FILE_NAME)
        val dataBytes = SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8 * (FIXTURE_DURATION_MS / 1000).toInt()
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
        return file
    }

    companion object {
        const val ACTION_PREPARE_PLAYER_BENCHMARK = "com.gxbriel.soundo.benchmark.action.PREPARE_PLAYER_BENCHMARK"
        const val ACTION_START_PLAYER_FIXTURE = "com.gxbriel.soundo.benchmark.action.START_PLAYER_FIXTURE"
        const val ACTION_CLEAR_PLAYER_FIXTURE = "com.gxbriel.soundo.benchmark.action.CLEAR_PLAYER_FIXTURE"
        const val ACTION_BEGIN_PLAYER_WINDOW = "com.gxbriel.soundo.benchmark.action.BEGIN_PLAYER_WINDOW"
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
