package com.gxbriel.soundo.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.coroutineContext

internal data class DeviceAudioScanResult(
    val indexedCount: Int,
    val isComplete: Boolean,
    val failureReason: String? = null,
)

/** Keep queried metadata in sync with cursor reads without requesting unsupported columns. */
@Suppress("DEPRECATION")
internal fun deviceAudioProjection(sdkInt: Int): Array<String> = buildList {
    add(MediaStore.Audio.Media._ID)
    add(MediaStore.Audio.Media.TITLE)
    add(MediaStore.Audio.Media.ARTIST)
    add(MediaStore.Audio.Media.ALBUM)
    add(MediaStore.Audio.Media.ALBUM_ID)
    add(MediaStore.MediaColumns.DISPLAY_NAME)
    add(MediaStore.Audio.Media.DURATION)
    add(MediaStore.Audio.Media.SIZE)
    add(MediaStore.Audio.Media.MIME_TYPE)
    add(MediaStore.Audio.Media.DATE_MODIFIED)
    if (sdkInt >= Build.VERSION_CODES.Q) {
        add(MediaStore.MediaColumns.RELATIVE_PATH)
        add(MediaStore.MediaColumns.VOLUME_NAME)
    } else {
        add(MediaStore.Audio.Media.DATA)
    }
    if (sdkInt >= Build.VERSION_CODES.R) add(MediaStore.MediaColumns.GENERATION_MODIFIED)
}.toTypedArray()

/** A bounded, permission-gated MediaStore scan. Only complete snapshots are published. */
internal object LocalAudioIndexRepository {
    private const val BATCH_SIZE = 250
    private val scanMutex = Mutex()

    suspend fun getPage(context: Context, limit: Int, offset: Int) =
        SoundoDatabase.get(context).libraryDao().getDeviceAudioPage(limit.coerceIn(1, 250), offset.coerceAtLeast(0))

    suspend fun getSortedPage(context: Context, sort: String, limit: Int, offset: Int) =
        SoundoDatabase.get(context).libraryDao().getSortedDeviceAudioPage(
            sort, limit.coerceIn(1, BATCH_SIZE), offset.coerceAtLeast(0),
        )

    /** Search every published page under the same scan lock, including non-ASCII case matching. */
    suspend fun getMatching(context: Context, query: String): List<DeviceAudioEntity> = scanMutex.withLock {
        matchingDeviceAudio(SoundoDatabase.get(context).libraryDao(), query, BATCH_SIZE)
    }

    suspend fun getCount(context: Context): Int = SoundoDatabase.get(context).libraryDao().getDeviceAudioCount()

    suspend fun scanAndStore(context: Context): DeviceAudioScanResult = scanMutex.withLock {
        val appContext = context.applicationContext
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (appContext.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            return@withLock DeviceAudioScanResult(0, isComplete = false, failureReason = "audio_permission_missing")
        }

        val dao = SoundoDatabase.get(appContext).libraryDao()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val indexedVolumes = dao.getIndexedDeviceAudioVolumes().toSet()
            val mountedVolumes = try {
                MediaStore.getExternalVolumeNames(appContext)
            } catch (_: Exception) {
                return@withLock DeviceAudioScanResult(0, isComplete = false, failureReason = "volume_list_unavailable")
            }
            if (!mountedVolumes.containsAll(indexedVolumes)) {
                return@withLock DeviceAudioScanResult(0, isComplete = false, failureReason = "indexed_volume_unavailable")
            }
        }
        val scanId = UUID.randomUUID().toString()
        dao.clearDeviceAudioStaging()
        try {
            queryIntoStaging(appContext, dao, scanId, System.currentTimeMillis())
            val published = dao.commitDeviceAudioScan(scanId, scanComplete = true)
            DeviceAudioScanResult(published, isComplete = true)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { runCatching { dao.deleteDeviceAudioStaging(scanId) } }
            throw cancelled
        } catch (_: SecurityException) {
            runCatching { dao.deleteDeviceAudioStaging(scanId) }
            DeviceAudioScanResult(0, isComplete = false, failureReason = "audio_permission_revoked")
        } catch (_: Exception) {
            runCatching { dao.deleteDeviceAudioStaging(scanId) }
            DeviceAudioScanResult(0, isComplete = false, failureReason = "mediastore_query_failed")
        }
    }

    private suspend fun queryIntoStaging(
        context: Context,
        dao: LibraryDao,
        scanId: String,
        indexedAtMs: Long,
    ): Int {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = deviceAudioProjection(Build.VERSION.SDK_INT)
        val selection = buildList {
            add("${MediaStore.Audio.Media.IS_MUSIC} != 0")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add("${MediaStore.Audio.Media.IS_PENDING} = 0")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
        }.joinToString(" AND ")
        val cursor = context.contentResolver.query(
            collection,
            projection,
            selection,
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC, ${MediaStore.Audio.Media._ID} ASC",
        ) ?: throw IllegalStateException("mediastore_cursor_unavailable")

        var count = 0
        val batch = ArrayList<DeviceAudioScanStageEntity>(BATCH_SIZE)
        cursor.use { c ->
            val idIndex = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleIndex = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistIndex = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumIndex = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdIndex = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val displayNameIndex = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val relativePathIndex = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            } else -1
            val legacyDataIndex = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Audio.Media.DATA)
            } else -1
            val durationIndex = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeIndex = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val mimeIndex = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val modifiedIndex = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val volumeIndex = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME) else -1
            val generationIndex = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.MediaColumns.GENERATION_MODIFIED) else -1

            while (c.moveToNext()) {
                coroutineContext.ensureActive()
                val id = c.getLong(idIndex)
                val volume = if (volumeIndex >= 0) c.getString(volumeIndex) else null
                val albumId = if (albumIdIndex >= 0 && !c.isNull(albumIdIndex)) c.getLong(albumIdIndex) else 0L
                val itemUri = if (!volume.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id)
                } else {
                    ContentUris.withAppendedId(collection, id)
                }
                batch += DeviceAudioScanStageEntity(
                    scanId = scanId,
                    contentUri = itemUri.toString(),
                    volumeName = volume,
                    title = c.stringOrEmpty(titleIndex),
                    artist = c.stringOrEmpty(artistIndex),
                    album = c.stringOrEmpty(albumIndex),
                    artworkUri = if (albumId > 0L) {
                        val albums = if (!volume.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaStore.Audio.Albums.getContentUri(volume)
                        } else MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI
                        ContentUris.withAppendedId(albums, albumId).toString()
                    } else null,
                    displayName = c.stringOrNull(displayNameIndex),
                    relativePath = if (relativePathIndex >= 0) c.stringOrNull(relativePathIndex)
                    else c.stringOrNull(legacyDataIndex)?.let { java.io.File(it).parent },
                    durationMs = c.longOrZero(durationIndex).coerceAtLeast(0L),
                    sizeBytes = c.longOrZero(sizeIndex).coerceAtLeast(0L),
                    mimeType = c.stringOrNull(mimeIndex),
                    dateModifiedSeconds = c.longOrZero(modifiedIndex),
                    generationModified = if (generationIndex >= 0 && !c.isNull(generationIndex)) c.getLong(generationIndex) else null,
                    indexedAtMs = indexedAtMs,
                )
                if (batch.size == BATCH_SIZE) {
                    dao.insertDeviceAudioStaging(batch.toList())
                    count += batch.size
                    batch.clear()
                }
            }
        }
        if (batch.isNotEmpty()) {
            dao.insertDeviceAudioStaging(batch)
            count += batch.size
        }
        return count
    }

    private fun android.database.Cursor.stringOrEmpty(index: Int): String = stringOrNull(index)
        ?.trim()
        ?.takeUnless { it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true) }
        .orEmpty()
    private fun android.database.Cursor.stringOrNull(index: Int): String? =
        if (index >= 0 && !isNull(index)) getString(index) else null
    private fun android.database.Cursor.longOrZero(index: Int): Long =
        if (index >= 0 && !isNull(index)) getLong(index) else 0L
}

internal suspend fun matchingDeviceAudio(
    dao: LibraryDao,
    query: String,
    pageSize: Int,
): List<DeviceAudioEntity> {
    require(pageSize in 1..250)
    val matches = mutableListOf<DeviceAudioEntity>()
    var offset = 0
    while (true) {
        coroutineContext.ensureActive()
        val page = dao.getDeviceAudioPage(pageSize, offset)
        matches += page.filter {
            matchesDeviceAudioText(it.title, it.artist, query)
        }
        if (page.size < pageSize) break
        offset += page.size
    }
    return matches
}

/** Match the same display text as toTrackUiModel without constructing a UI model. */
internal fun matchesDeviceAudioText(title: String, artist: String, query: String): Boolean {
    if (query.isBlank()) return true
    val displayTitle = normalizedDeviceAudioTitle(title)
    val displayArtist = normalizedDeviceAudioArtist(artist)
    return displayTitle.contains(query, ignoreCase = true) || displayArtist.contains(query, ignoreCase = true)
}
