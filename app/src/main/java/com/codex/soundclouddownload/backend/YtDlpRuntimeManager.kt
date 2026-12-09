package com.gxbriel.soundo.backend

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class RuntimeState {
    INITIALIZING,
    READY,
    BUSY,
    RECOVERING,
    FAILED
}

/**
 * Process-wide singleton that serializes yt-dlp engine access.
 * Reused from VideoDownloader with SoundCloud logging.
 */
object YtDlpRuntimeManager {
    private const val TAG = "YtDlpRuntimeManager"

    private val executionGate = Mutex()

    @Volatile
    var state: RuntimeState = RuntimeState.INITIALIZING
        private set

    @Volatile
    private var initialized = false

    @Volatile
    var activeVersion: String = "UNKNOWN"
        private set

    @Volatile
    var bundledVersion: String = "UNKNOWN"
        private set

    suspend fun ensureInitialized(context: Context) {
        if (initialized && state == RuntimeState.READY) return
        executionGate.withLock {
            if (initialized && state == RuntimeState.READY) return@withLock
            initInternal(context.applicationContext)
        }
    }

    suspend fun getInfo(
        context: Context,
        request: YoutubeDLRequest,
        onGateAcquired: (() -> Unit)? = null
    ): VideoInfo = executeSerialized(context, onGateAcquired) {
        YoutubeDL.getInstance().getInfo(request)
    }

    suspend fun execute(
        context: Context,
        request: YoutubeDLRequest,
        processId: String? = null,
        redirectErrorStream: Boolean = false,
        onGateAcquired: (() -> Unit)? = null,
        callback: ((Float, Long, String) -> Unit)? = null
    ): YoutubeDLResponse = executeSerialized(context, onGateAcquired) {
        val executionProcessId = processId ?: "soundo-${UUID.randomUUID()}"
        withSafeYtDlpProgress(callback, abortProcess = { destroyProcess(executionProcessId) }) { safeCallback ->
            if (redirectErrorStream) {
                YoutubeDL.getInstance().execute(request, executionProcessId, true, safeCallback)
            } else {
                YoutubeDL.getInstance().execute(request, executionProcessId, safeCallback)
            }
        }
    }

    fun destroyProcess(processId: String): Boolean {
        return runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }.getOrDefault(false)
    }

    suspend fun executeDiagnostic(
        context: Context,
        request: YoutubeDLRequest,
        route: String? = null,
        proxy: String? = null,
        extractor: String? = null,
        finalUrl: String? = null
    ): YoutubeDLResponse {
        Log.i(
            TAG,
            "YT_DLP_DIAGNOSTIC version=$activeVersion route=${route.orEmpty()} proxy=${proxy.orEmpty()} extractor=${extractor.orEmpty()} finalUrl=${finalUrl.orEmpty()}"
        )
        return execute(
            context = context,
            request = request,
            redirectErrorStream = true
        )
    }

    fun isZipOrHeaderError(t: Throwable): Boolean {
        val msg = (t.message ?: "") + " " + (t.cause?.message ?: "")
        return msg.contains("ZipImportError", ignoreCase = true) ||
                msg.contains("bad local file header", ignoreCase = true) ||
                msg.contains("invalid zip", ignoreCase = true) ||
                msg.contains("bad zipfile", ignoreCase = true) ||
                msg.contains("cannot import name", ignoreCase = true)
    }

    private fun initInternal(appContext: Context) {
        state = RuntimeState.INITIALIZING
        initialized = false
        Log.i(TAG, "Initializing YoutubeDL & FFmpeg runtimes...")

        try {
            YoutubeDL.getInstance().init(appContext)
            FFmpeg.getInstance().init(appContext)

            val baseDir = File(appContext.noBackupFilesDir, "youtubedl-android")
            val ytdlpDir = File(baseDir, "yt-dlp")
            val ytdlpBinary = File(ytdlpDir, "yt-dlp")
            try {
                val rawResId = appContext.resources.getIdentifier("ytdlp", "raw", appContext.packageName)
                if (rawResId != 0) {
                    appContext.resources.openRawResource(rawResId).use { input ->
                        ytdlpDir.mkdirs()
                        val tempFile = File(ytdlpDir, "yt-dlp.tmp")
                        tempFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                        if (tempFile.length() > 500000L) {
                            tempFile.setExecutable(true, false)
                            if (ytdlpBinary.exists()) ytdlpBinary.delete()
                            tempFile.renameTo(ytdlpBinary)
                            Log.i(TAG, "Deployed bundled yt-dlp (${ytdlpBinary.length()} bytes)")
                        } else {
                            tempFile.delete()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Notice on bundled yt-dlp deployment: ${e.message}")
            }

            val ver = queryExactYtDlpVersionInternal(appContext) ?: "UNKNOWN"
            bundledVersion = ver
            activeVersion = ver

            state = RuntimeState.READY
            initialized = true

            Log.i(TAG, "Runtime initialized. ActiveVersion=$ver")
            Log.i("SounDo", "SC_YTDLP version=$ver")
            AppLogger.i("SounDo", "SC_YTDLP version=$ver")
        } catch (t: Throwable) {
            initialized = false
            state = RuntimeState.FAILED
            Log.e(TAG, "Runtime initialization failed: ${t.message}", t)
            throw t
        }
    }

    private fun recoverRuntimeInternal(appContext: Context) {
        Log.w(TAG, "Self-heal: restoring bundled engine...")
        state = RuntimeState.RECOVERING
        initialized = false
        try {
            initInternal(appContext)
            Log.i(TAG, "Self-heal successful. Restored version: $activeVersion")
        } catch (t: Throwable) {
            initialized = false
            state = RuntimeState.FAILED
            Log.e(TAG, "Self-heal recovery failed", t)
            throw SoundCloudException(SoundCloudError.BackendInitializationFailure("Ошибка восстановления: ${t.message}"))
        }
    }

    private suspend fun <T> executeSerialized(
        context: Context,
        onGateAcquired: (() -> Unit)? = null,
        block: suspend () -> T
    ): T = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        ensureInitialized(appContext)
        executionGate.withLock {
            onGateAcquired?.invoke()
            state = RuntimeState.BUSY
            try {
                try {
                    block()
                } catch (t: Throwable) {
                    if (isZipOrHeaderError(t)) {
                        Log.w(TAG, "ZIP corruption detected — self-heal", t)
                        recoverRuntimeInternal(appContext)
                        block()
                    } else {
                        throw t
                    }
                }
            } finally {
                if (state == RuntimeState.BUSY) {
                    state = RuntimeState.READY
                }
            }
        }
    }

    private fun queryExactYtDlpVersionInternal(context: Context): String? {
        val executedVer = runCatching {
            val req = YoutubeDLRequest("").apply { addOption("--version") }
            val res = YoutubeDL.getInstance().execute(req)
            if (res.exitCode == 0) res.out.trim().lines().firstOrNull { it.matches(Regex("[0-9]{4}\\.[0-9]{2}\\.[0-9]{2}.*")) } else null
        }.getOrNull()
        if (!executedVer.isNullOrBlank()) return executedVer
        // Stored library preference is not evidence of the executable version.
        Log.w(TAG, "Unable to verify running yt-dlp version")
        return null
    }
}
