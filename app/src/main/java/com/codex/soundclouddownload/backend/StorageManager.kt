package com.gxbriel.soundo.backend

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap

data class SavedAudioScanResult(
    val files: List<SavedAudioFile>,
    val isComplete: Boolean,
    val failureReason: String? = null,
)

object StorageManager {
    private const val TAG = "StorageManager"
    private const val SOUNDCLOUD_DIR = "SaunDo"
    private const val SOUNDO_RELATIVE_PATH = "Music/SounDo/"
    private const val SOUNDCLOUD_RELATIVE_PATH = "Music/SaunDo/"
    // The legacy SounDo path is identical to SOUNDO_RELATIVE_PATH.
    private val savedAudioPaths = listOf(SOUNDO_RELATIVE_PATH, SOUNDCLOUD_RELATIVE_PATH)
    private const val PLAYLIST_MANIFEST = "playlists.json"

    suspend fun saveAudioFileAtomic(
        context: Context,
        sourceFile: File,
        desiredFileName: String,
        mimeType: String = "audio/mpeg",
        artist: String? = null,
        title: String? = null,
        durationMs: Long? = null,
        sourceTrackId: String? = null,
    ): SaveResult {
        val cleanName = sanitizeFileName(desiredFileName)
        val relativePath = SOUNDCLOUD_RELATIVE_PATH
        val key = trackIdentityKey(
            artist = artist,
            title = title,
            desiredFileName = cleanName,
            sourceTrackId = sourceTrackId,
        )

        return getSaveMutex(key).withLock {
            val existing = findExistingAudioInMediaStore(
                context = context,
                desiredFileName = cleanName,
                artist = artist,
                title = title,
                durationMs = durationMs,
                sourceFileSize = sourceFile.length(),
            )
            if (existing != null) {
                AppLogger.i(TAG, "MEDIASTORE_SAVE_EXISTING key=$key uri=${existing.uri} name=\"${existing.displayName}\"")
                return@withLock SaveResult.Existing(existing)
            }

            AppLogger.i(TAG, "MEDIASTORE_INSERT_START name=\"$cleanName\" mime=$mimeType size=${sourceFile.length()} relativePath=\"$relativePath\" key=$key")
            val created = insertAudioFile(context, sourceFile, cleanName, mimeType, relativePath, durationMs)
            AppLogger.i(TAG, "MEDIASTORE_SAVE_CREATED key=$key uri=${created.uri} name=\"${created.displayName}\"")
            SaveResult.Created(created)
        }
    }

    private fun insertAudioFile(
        context: Context,
        sourceFile: File,
        cleanName: String,
        mimeType: String,
        relativePath: String,
        durationMs: Long?,
    ): SavedAudioFile {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver

            // Let MediaStore allocate a distinct filename for conflicts.
            // Never delete/overwrite an existing recording to repair a new download.
            val contentValues = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, cleanName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                durationMs?.takeIf { it > 0L }?.let { put(MediaStore.Audio.Media.DURATION, it) }
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }

            val uri: Uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, contentValues)
                ?: throw SoundCloudException(SoundCloudError.StorageError("Не удалось создать запись в MediaStore"))
            AppLogger.i(TAG, "MEDIASTORE_INSERT uri=$uri")

            try {
                resolver.openOutputStream(uri)?.use { outputStream ->
                    FileInputStream(sourceFile).use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                } ?: throw SoundCloudException(SoundCloudError.StorageError("Не удалось открыть поток записи"))

                contentValues.clear()
                contentValues.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)

                AppLogger.i(TAG, "MEDIASTORE_INSERT_COMPLETE uri=$uri pending=false")
                AppLogger.i(TAG, "Audio track saved to MediaStore: $uri ($cleanName)")
                return SavedAudioFile(
                    uri = uri,
                    displayName = cleanName,
                    bytes = sourceFile.length(),
                    relativePath = relativePath,
                    durationMs = durationMs ?: 0L,
                )
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                if (e is kotlinx.coroutines.CancellationException) throw e
                throw SoundCloudException(SoundCloudError.StorageError("Ошибка сохранения аудио: ${e.message}"))
            }
        } else {
            if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                throw SoundCloudException(SoundCloudError.StorageError("Для сохранения музыки требуется разрешение на запись во внешнее хранилище"))
            }
            val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val scDir = File(musicDir, SOUNDCLOUD_DIR).apply { mkdirs() }
            val destFile = uniqueFile(scDir, cleanName)

            sourceFile.copyTo(destFile, overwrite = true)
            val uri = Uri.fromFile(destFile)
            AppLogger.i(TAG, "Audio track saved to file: ${destFile.absolutePath}")
            return SavedAudioFile(
                uri = uri,
                displayName = cleanName,
                bytes = destFile.length(),
                relativePath = destFile.absolutePath,
                durationMs = durationMs ?: 0L,
            )
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    }

    fun listSavedAudioFiles(context: Context): List<SavedAudioFile> {
        return savedAudioPaths.flatMap { querySavedAudioFiles(context, it) }
            .distinctBy { it.uri.toString() }
            .sortedByDescending { it.dateAddedSeconds }
    }

    /** A failed or permission-limited scan must never be treated as an empty library. */
    fun scanSavedAudioFilesForLibrary(context: Context): SavedAudioScanResult {
        return runCatching {
            val storageState = Environment.getExternalStorageState()
            if (storageState != Environment.MEDIA_MOUNTED && storageState != Environment.MEDIA_MOUNTED_READ_ONLY) {
                throw IllegalStateException("external_storage_unavailable:$storageState")
            }
            // SounDo's own downloads are inserted into app-owned MediaStore collections.
            // Android 10+ lets us query those rows without broad audio-library access.
            val files = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                savedAudioPaths.flatMap { querySavedAudioFilesStrict(context, it) }
            } else {
                val permission = Manifest.permission.READ_EXTERNAL_STORAGE
                if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    return@runCatching SavedAudioScanResult(
                        emptyList(), isComplete = false, failureReason = "audio_permission_missing",
                    )
                }
                val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                listOf(File(musicDir, "SounDo"), File(musicDir, SOUNDCLOUD_DIR))
                    .distinctBy { it.absolutePath }
                    .flatMap { directory -> scanLegacyAudioDirectory(directory) }
            }
            SavedAudioScanResult(files.distinctBy { it.uri.toString() }, isComplete = true)
        }.getOrElse { error ->
            AppLogger.w(TAG, "Authoritative MediaStore scan failed: ${error.message}")
            SavedAudioScanResult(emptyList(), isComplete = false, failureReason = error.message ?: "scan_failed")
        }
    }

    fun listPrimarySavedAudioFiles(context: Context): List<SavedAudioFile> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            savedAudioPaths.flatMap { querySavedAudioFiles(context, it) }
                .distinctBy { it.uri.toString() }
                .sortedByDescending { it.dateAddedSeconds }
        } else {
            emptyList()
        }

    fun deleteSavedPlaylistManifest(context: Context) {
        runCatching { playlistManifestFile(context).delete() }
            .onFailure { AppLogger.w(TAG, "Playlist manifest delete failed: ${it.message}") }
    }

    fun deleteSavedAudio(context: Context, uri: Uri): Boolean {
        return runCatching {
            if (uri.scheme == "file") {
                val f = File(uri.path.orEmpty())
                if (f.exists()) f.delete() else true
            } else {
                context.contentResolver.delete(uri, null, null) > 0
            }
        }.getOrElse {
            AppLogger.w(TAG, "Audio delete failed: uri=$uri error=${it.message}")
            false
        }
    }

    private fun readPlaylistManifestEntries(file: File): JSONArray {
        if (!file.exists()) return JSONArray()
        val atomic = android.util.AtomicFile(file)
        val text = atomic.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        return try {
            JSONArray(text)
        } catch (error: org.json.JSONException) {
            // Keep the original bytes for recovery before allowing a new manifest.
            val backup = File(file.parentFile, file.name + ".corrupt-" + java.util.UUID.randomUUID())
            if (!file.renameTo(backup)) throw java.io.IOException("Cannot preserve invalid playlist manifest", error)
            AppLogger.w(TAG, "Invalid playlist manifest preserved as a recovery backup")
            JSONArray()
        }
    }

    private fun writePlaylistManifestEntries(file: File, entries: JSONArray) {
        file.parentFile?.mkdirs()
        val atomic = android.util.AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(entries.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            throw error
        }
    }

    /** Remove only the requested manifest entry, retaining unknown fields of all others. */
    @Synchronized
    fun removePlaylistManifestEntry(context: Context, playlistId: String) {
        val file = playlistManifestFile(context)
        val entries = readPlaylistManifestEntries(file)
        val remaining = JSONArray()
        var removed = false
        for (i in 0 until entries.length()) {
            val entry = entries.opt(i)
            if (entries.optJSONObject(i)?.optString("id") == playlistId) removed = true else remaining.put(entry)
        }
        if (removed) writePlaylistManifestEntries(file, remaining)
    }

    @Synchronized
    fun savePlaylistManifest(context: Context, playlist: SavedPlaylist) {
        val file = playlistManifestFile(context)
        val existing = readPlaylistManifestEntries(file)
        val all = JSONArray()
        for (i in 0 until existing.length()) {
            val entry = existing.opt(i)
            if (existing.optJSONObject(i)?.optString("id") != playlist.id) all.put(entry)
        }
        all.put(JSONObject().apply {
            put("id", playlist.id)
            put("title", playlist.title)
            put("coverUrl", playlist.coverUrl)
            put("trackCount", playlist.trackCount)
            put("succeeded", playlist.succeeded)
            put("failed", playlist.failed)
            put("updatedAtMs", playlist.updatedAtMs)
            put("previewTracks", JSONArray(playlist.previewTracks))
        })
        writePlaylistManifestEntries(file, all)
    }

    fun listSavedPlaylists(context: Context): List<SavedPlaylist> {
        val file = playlistManifestFile(context)
        if (!file.exists() || file.length() == 0L) return emptyList()
        return runCatching {
            val array = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val preview = obj.optJSONArray("previewTracks")
                    add(
                        SavedPlaylist(
                            id = obj.optString("id"),
                            title = obj.optString("title", "Плейлист"),
                            coverUrl = obj.optString("coverUrl").takeIf { it.isNotBlank() && it != "null" },
                            trackCount = obj.optInt("trackCount"),
                            succeeded = obj.optInt("succeeded"),
                            failed = obj.optInt("failed"),
                            previewTracks = buildList {
                                if (preview != null) {
                                    for (j in 0 until preview.length()) add(preview.optString(j))
                                }
                            },
                            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }.filter { it.id.isNotBlank() }
        }.getOrElse {
            AppLogger.w(TAG, "Playlist manifest read failed: ${it.message}")
            emptyList()
        }
    }

    private fun playlistManifestFile(context: Context): File =
        File(context.filesDir, PLAYLIST_MANIFEST)

    private fun uniqueFile(dir: File, desiredName: String): File {
        val baseName = desiredName.substringBeforeLast('.', desiredName)
        val extension = desiredName.substringAfterLast('.', "")
        var candidate = File(dir, desiredName)
        var index = 1
        while (candidate.exists()) {
            val suffix = " ($index)"
            val name = if (extension.isBlank()) "$baseName$suffix" else "$baseName$suffix.$extension"
            candidate = File(dir, name)
            index += 1
        }
        return candidate
    }

    private val saveMutexMap = ConcurrentHashMap<String, Mutex>()

    private fun getSaveMutex(key: String): Mutex =
        saveMutexMap.computeIfAbsent(key) { Mutex() }

    private fun findMediaStoreUriByName(context: Context, displayName: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Audio.Media.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf(displayName)
        return runCatching {
            context.contentResolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
                    android.content.ContentUris.withAppendedId(collection, id)
                } else null
            }
        }.getOrNull()
    }

    fun createDeletePendingIntent(context: Context, uris: List<Uri>): android.app.PendingIntent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val validUris = uris.filter { it.scheme == "content" }
            if (validUris.isNotEmpty()) {
                return runCatching {
                    MediaStore.createDeleteRequest(context.contentResolver, validUris)
                }.getOrNull()
            }
        }
        return null
    }

    fun findExistingAudioInMediaStore(
        context: Context,
        desiredFileName: String,
        artist: String? = null,
        title: String? = null,
        durationMs: Long? = null,
        sourceFileSize: Long? = null,
    ): SavedAudioFile? {
        // A name or size alone cannot prove that a download is complete.
        if (durationMs == null || durationMs <= 0L) return null

        val cleanDesired = normalizeBaseName(sanitizeFileName(desiredFileName), stripCopySuffix = false)
        val desiredCandidate = normalizeBaseName(sanitizeFileName(desiredFileName), stripCopySuffix = true)
        val normalizedArtist = normalizeName(artist.orEmpty(), stripCopySuffix = false)
        val normalizedTitle = normalizeName(title.orEmpty(), stripCopySuffix = false)
        val matchesName: (String) -> Boolean = { displayName ->
            val fileClean = normalizeBaseName(displayName, stripCopySuffix = false)
            val fileCandidate = normalizeBaseName(displayName, stripCopySuffix = true)
            fileClean == cleanDesired ||
                (fileCandidate == desiredCandidate && desiredCandidate.isNotBlank()) ||
                (normalizedArtist.isNotBlank() && normalizedTitle.isNotBlank() &&
                    metadataMatches(fileCandidate, normalizedArtist, normalizedTitle))
        }
        val candidates = querySavedAudioPaths(context, savedAudioPaths, matchesName)
            ?: savedAudioPaths.flatMap { querySavedAudioFiles(context, it, matchesName) }
        val orderedCandidates = candidates
            .distinctBy { it.uri.toString() }
            .sortedWith(compareByDescending<SavedAudioFile> { it.dateAddedSeconds }.thenBy { file ->
                savedAudioPaths.indexOfFirst { it.trimEnd('/') == file.relativePath?.trimEnd('/') }
            })
        return orderedCandidates.firstOrNull { file ->
            // Old short previews may have a misleading MediaStore duration.
            val inspected = AudioCodecInspector.inspectAudioUri(context, file.uri)
            DownloadIntegrity.failure(inspected.actualMimeType, inspected.durationMs, durationMs, file.bytes) == null &&
                hasDurationMatch(inspected.durationMs, durationMs)
        }
    }

    private fun metadataMatches(fileBaseName: String, normalizedArtist: String, normalizedTitle: String): Boolean {
        if (normalizedArtist.isBlank() || normalizedTitle.isBlank()) return false
        val parts = fileBaseName.split(" - ", limit = 2)
        if (parts.size != 2) return false
        val fileArtist = parts[0].trim()
        val fileTitle = parts[1].trim()
        return fileArtist == normalizedArtist && fileTitle == normalizedTitle
    }

    private fun normalizeBaseName(name: String, stripCopySuffix: Boolean): String {
        val withoutExt = name
            .removeSuffix(".m4a")
            .removeSuffix(".mp3")
            .removeSuffix(".opus")
            .removeSuffix(".ogg")
            .removeSuffix(".flac")
        return normalizeName(withoutExt, stripCopySuffix)
    }

    private fun normalizeName(value: String, stripCopySuffix: Boolean): String {
        val candidate = if (stripCopySuffix) value.replace(Regex("\\s+\\(\\d+\\)$"), "") else value
        return candidate.trim().lowercase()
    }

    private fun hasDurationMatch(existingDurationMs: Long, requestedDurationMs: Long?): Boolean {
        if (requestedDurationMs == null || requestedDurationMs <= 0L || existingDurationMs <= 0L) return false
        return kotlin.math.abs(existingDurationMs - requestedDurationMs) <= 5_000L
    }

    private fun hasSizeMatch(existingBytes: Long, requestedBytes: Long?): Boolean {
        if (requestedBytes == null || requestedBytes <= 0L || existingBytes <= 0L) return false
        val diff = kotlin.math.abs(existingBytes - requestedBytes)
        val tolerance = maxOf(4096L, (requestedBytes * 0.02).toLong())
        return diff <= tolerance
    }

    private fun trackIdentityKey(
        artist: String?,
        title: String?,
        desiredFileName: String,
        sourceTrackId: String?,
    ): String {
        sourceTrackId?.takeIf { it.isNotBlank() }?.let { return "source:${it.trim().lowercase()}" }
        val normalizedArtist = normalizeName(artist.orEmpty(), stripCopySuffix = false)
        val normalizedTitle = normalizeName(title.orEmpty(), stripCopySuffix = false)
        if (normalizedTitle.isNotBlank()) return "meta:$normalizedArtist|$normalizedTitle"
        return "file:${normalizeBaseName(desiredFileName, stripCopySuffix = true)}"
    }

    private fun querySavedAudioFiles(
        context: Context,
        relativePath: String,
        nameFilter: ((String) -> Boolean)? = null,
    ): List<SavedAudioFile> = querySavedAudioPaths(context, listOf(relativePath), nameFilter).orEmpty()

    internal fun querySavedAudioPaths(
        context: Context,
        relativePaths: List<String>,
        nameFilter: ((String) -> Boolean)? = null,
    ): List<SavedAudioFile>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
        )
        val paths = relativePaths.flatMap {
            listOf(it.trimEnd('/'), it.trimEnd('/') + "/")
        }.distinct()
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} IN (${paths.joinToString(",") { "?" }})"
        val selectionArgs = paths.toTypedArray()
        return runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val durationColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val pathColumn = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                buildList {
                    while (cursor.moveToNext()) {
                        val displayName = cursor.getString(nameColumn).orEmpty()
                        if (nameFilter != null && !nameFilter(displayName)) continue
                        val id = cursor.getLong(idColumn)
                        add(
                            SavedAudioFile(
                                uri = Uri.withAppendedPath(collection, id.toString()),
                                displayName = displayName,
                                bytes = cursor.getLong(sizeColumn),
                                relativePath = if (pathColumn >= 0) cursor.getString(pathColumn) else null,
                                dateAddedSeconds = cursor.getLong(dateColumn),
                                durationMs = if (durationColumn >= 0) cursor.getLong(durationColumn) else 0L,
                            ),
                        )
                    }
                }
            }
        }.getOrElse {
            AppLogger.w(TAG, "MediaStore query failed for paths=$relativePaths: ${it.message}")
            null
        }
    }

    private fun querySavedAudioFilesStrict(context: Context, relativePath: String): List<SavedAudioFile> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
        )
        val paths = listOf(relativePath.trimEnd('/'), relativePath.trimEnd('/') + "/").distinct()
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} IN (${paths.joinToString(",") { "?" }})"
        val cursor = context.contentResolver.query(collection, projection, selection, paths.toTypedArray(), "${MediaStore.Audio.Media.DATE_ADDED} DESC")
            ?: throw IllegalStateException("mediastore_query_unavailable:$relativePath")
        return cursor.use {
            val idColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val sizeColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateColumn = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val durationColumn = it.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val pathColumn = it.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            buildList {
                while (it.moveToNext()) {
                    val id = it.getLong(idColumn)
                    add(
                        SavedAudioFile(
                            uri = Uri.withAppendedPath(collection, id.toString()),
                            displayName = it.getString(nameColumn).orEmpty(),
                            bytes = it.getLong(sizeColumn),
                            relativePath = if (pathColumn >= 0) it.getString(pathColumn) else null,
                            dateAddedSeconds = it.getLong(dateColumn),
                            durationMs = if (durationColumn >= 0) it.getLong(durationColumn) else 0L,
                        ),
                    )
                }
            }
        }
    }

    private fun scanLegacyAudioDirectory(directory: File): List<SavedAudioFile> {
        val parent = directory.parentFile ?: throw IllegalStateException("audio_directory_parent_missing")
        if (!parent.exists()) return emptyList()
        if (!parent.isDirectory || !parent.canRead()) {
            throw IllegalStateException("audio_directory_parent_unreadable:${parent.absolutePath}")
        }
        if (!directory.exists()) return emptyList()
        if (!directory.isDirectory || !directory.canRead()) {
            throw IllegalStateException("audio_directory_unreadable:${directory.absolutePath}")
        }
        val children = directory.listFiles() ?: throw IllegalStateException("audio_directory_unreadable:${directory.absolutePath}")
        return children.asSequence()
            .filter { it.isFile && it.extension.lowercase() in LEGACY_AUDIO_EXTENSIONS }
            .map { file ->
                SavedAudioFile(
                    uri = Uri.fromFile(file),
                    displayName = file.name,
                    bytes = file.length(),
                    relativePath = file.absolutePath,
                    dateAddedSeconds = file.lastModified() / 1000L,
                )
            }
            .toList()
    }

    private val LEGACY_AUDIO_EXTENSIONS = setOf("aac", "flac", "m4a", "mp3", "ogg", "opus", "wav")

    fun getAvailableStorageBytes(context: Context): Long {
        return runCatching {
            val cacheSpace = context.cacheDir.usableSpace
            val externalSpace = if (Environment.MEDIA_MOUNTED == Environment.getExternalStorageState()) {
                context.getExternalFilesDir(null)?.usableSpace ?: cacheSpace
            } else cacheSpace
            minOf(cacheSpace, externalSpace)
        }.getOrDefault(Long.MAX_VALUE)
    }
}


