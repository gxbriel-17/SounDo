package com.gxbriel.soundo.backend

import android.content.Context
import android.system.Os
import android.util.Log
import com.gxbriel.soundo.BuildConfig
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

    @Volatile
    private var activeSha256: String = "UNKNOWN"

    @Volatile
    private var ffmpegInitialized: Boolean = false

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
        val diagnostic = "YT_DLP_DIAGNOSTIC version=${DownloadDiagnostics.safeLabel(activeVersion)} " +
            "sha256=$activeSha256 ffmpegInitialized=$ffmpegInitialized " +
            "route=${DownloadDiagnostics.safeLabel(route)} proxyConfigured=${!proxy.isNullOrBlank()} " +
            "extractor=${DownloadDiagnostics.safeLabel(extractor)} host=${DownloadDiagnostics.safeHost(finalUrl)}"
        Log.i(TAG, diagnostic)
        AppLogger.i(TAG, diagnostic)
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
        activeSha256 = "UNKNOWN"
        ffmpegInitialized = false
        Log.i(TAG, "Initializing YoutubeDL & FFmpeg runtimes...")

        var ffmpegInitAttempted = false
        try {
            YoutubeDL.getInstance().init(appContext)
            ffmpegInitAttempted = true
            FFmpeg.getInstance().init(appContext)
            ffmpegInitialized = true
            val ffmpegStatus = "SC_FFMPEG_INIT status=ok artifactVersion=${BuildConfig.YTDLP_ANDROID_ARTIFACT_VERSION}"
            Log.i(TAG, ffmpegStatus)
            AppLogger.i(TAG, ffmpegStatus)

            val baseDir = File(appContext.noBackupFilesDir, "youtubedl-android")
            val ytdlpDir = File(baseDir, "yt-dlp")
            val ytdlpBinary = File(ytdlpDir, "yt-dlp")
            if (!ytdlpDir.exists() && !ytdlpDir.mkdirs()) {
                throw IllegalStateException("Unable to create the bundled yt-dlp directory")
            }
            val rawResId = appContext.resources.getIdentifier("ytdlp", "raw", appContext.packageName)
            if (rawResId == 0) throw IllegalStateException("Pinned yt-dlp asset is missing")
            val tempFile = File.createTempFile("yt-dlp_", ".tmp", ytdlpDir)
            try {
                appContext.resources.openRawResource(rawResId).use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                }
                if (tempFile.length() <= 500000L || !tempFile.setExecutable(true, false)) {
                    throw IllegalStateException("Pinned yt-dlp asset could not be deployed")
                }
                val stagedSha256 = DownloadDiagnostics.sha256(tempFile)
                    ?: throw IllegalStateException("Unable to hash the staged yt-dlp runtime")
                if (!stagedSha256.equals(BuildConfig.YTDLP_BUNDLED_SHA256, ignoreCase = true)) {
                    throw IllegalStateException("Pinned yt-dlp asset checksum mismatch")
                }
                Os.rename(tempFile.absolutePath, ytdlpBinary.absolutePath)
            } finally {
                tempFile.delete()
            }

            val runtimeSha256 = DownloadDiagnostics.sha256(ytdlpBinary)
                ?: throw IllegalStateException("Unable to hash the deployed yt-dlp runtime")
            if (!runtimeSha256.equals(BuildConfig.YTDLP_BUNDLED_SHA256, ignoreCase = true)) {
                throw IllegalStateException("Pinned yt-dlp runtime checksum mismatch")
            }
            activeSha256 = runtimeSha256
            Log.i(TAG, "SC_YTDLP_CHECKSUM status=verified sha256=$runtimeSha256 bytes=${ytdlpBinary.length()}")
            AppLogger.i(TAG, "SC_YTDLP_CHECKSUM status=verified sha256=$runtimeSha256 bytes=${ytdlpBinary.length()}")

            val ver = queryExactYtDlpVersionInternal(appContext) ?: "UNKNOWN"
            if (ver != "UNKNOWN" && ver != BuildConfig.YTDLP_BUNDLED_VERSION) {
                throw IllegalStateException("Pinned yt-dlp runtime version mismatch")
            }
            bundledVersion = ver
            activeVersion = ver

            val runtimeStatus = "SC_YTDLP_RUNTIME actualVersion=$ver expectedVersion=${BuildConfig.YTDLP_BUNDLED_VERSION} " +
                "sha256=$runtimeSha256 versionVerified=${ver != "UNKNOWN"} checksumVerified=true"
            Log.i(TAG, runtimeStatus)
            AppLogger.i(TAG, runtimeStatus)

            state = RuntimeState.READY
            initialized = true

            Log.i(TAG, "Runtime initialized. ActiveVersion=$ver")
            Log.i("SounDo", "SC_YTDLP version=$ver")
            AppLogger.i("SounDo", "SC_YTDLP version=$ver")
        } catch (t: Throwable) {
            initialized = false
            state = RuntimeState.FAILED
            if (ffmpegInitAttempted && !ffmpegInitialized) {
                val ffmpegFailure = "SC_FFMPEG_INIT status=failed error=${t.javaClass.simpleName}"
                Log.e(TAG, ffmpegFailure)
                AppLogger.e(TAG, ffmpegFailure)
            }
            val failure = "Runtime initialization failed error=${t.javaClass.simpleName} " +
                "httpStatuses=${DownloadDiagnostics.httpStatuses(t).joinToString(",")}"
            Log.e(TAG, failure)
            AppLogger.e(TAG, failure)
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
