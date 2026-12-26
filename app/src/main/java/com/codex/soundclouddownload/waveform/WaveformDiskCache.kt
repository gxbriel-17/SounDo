package com.gxbriel.soundo.waveform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.CRC32

/**
 * Persistent binary disk cache (SWF2) using [AtomicFile] per key and a 32 MiB LRU budget.
 * Never persists raw file paths or CDN URLs.
 */
internal object WaveformDiskCache {
    private const val DIR_NAME = "waveforms_v2"
    private const val MAGIC = 0x53574632 // "SWF2"
    private const val SCHEMA_VERSION: Short = 2
    private const val ALGO_VERSION: Short = 2
    private const val DIGEST_BYTES = 32
    private const val HEADER_BYTES = 4 + 2 + 2 + DIGEST_BYTES + 8 + 4 + 4 + 4 // 56 bytes
    private const val BYTES_PER_BUCKET = 4 + 8 + 8 // Float + Double + Long = 20 bytes
    private const val MAX_CACHE_BYTES = 32L * 1024L * 1024L

    // A fixed stripe set bounds lock memory for long-lived sessions that profile many files.
    private val keyMutexes = Array(32) { Mutex() }
    private val trimLock = Any()
    private val trimBudget = WaveformCacheTrimBudget(1024L * 1024L)

    private fun mutexFor(key: String): Mutex = keyMutexes[(key.hashCode() and Int.MAX_VALUE) % keyMutexes.size]

    fun computeMediaRevisionDigest(context: Context, audioUri: Uri, durationMs: Long): ByteArray? {
        val identity = when (audioUri.scheme) {
            "file" -> {
                val path = audioUri.path ?: return null
                val file = File(path)
                if (!file.exists() || !file.isFile) return null
                fileRevisionIdentity(file, durationMs) ?: return null
            }
            "content" -> {
                val meta = runCatching {
                    context.contentResolver.query(
                        audioUri,
                        arrayOf(OpenableColumns.SIZE, "date_modified"),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            val modIdx = cursor.getColumnIndex("date_modified")
                            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                            val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else -1L
                            size to mod
                        } else null
                    }
                }.getOrNull()
                if (meta == null || meta.first <= 0L || meta.second <= 0L) return null
                "content:${audioUri}:${meta.first}:${meta.second}:$durationMs"
            }
            else -> return null
        }
        return revisionDigest(identity)
    }

    /** Path is included in the hashed revision so same-sized files cannot share a profile. */
    internal fun fileRevisionIdentity(file: File, durationMs: Long): String? {
        if (!file.exists() || !file.isFile) return null
        val canonicalPath = runCatching { file.canonicalPath }.getOrNull() ?: return null
        if (canonicalPath.isBlank()) return null
        val size = file.length()
        val modified = file.lastModified()
        if (size <= 0L || modified <= 0L) return null
        return "file:$canonicalPath:$size:$modified:$durationMs"
    }

    internal fun revisionDigest(identity: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))

    fun cacheKeyHex(digest: ByteArray): String =
        digest.joinToString("") { "%02x".format(it) }

    suspend fun read(cacheDir: File, digest: ByteArray): WaveformRawProfile? = withContext(Dispatchers.IO) {
        val key = cacheKeyHex(digest)
        mutexFor(key).withLock {
            val file = File(File(cacheDir, DIR_NAME), "$key.swf2")
            if (!file.exists()) return@withLock null
            val maxExpectedBytes = HEADER_BYTES + WaveformPcmAccumulator.CANONICAL_BUCKETS * BYTES_PER_BUCKET
            if (file.length() <= HEADER_BYTES || file.length() > maxExpectedBytes) {
                AtomicFile(file).delete()
                return@withLock null
            }
            val profile = runCatching {
                val bytes = AtomicFile(file).readFully()
                decode(bytes, digest)
            }.getOrNull()
            if (profile == null) AtomicFile(file).delete()
            if (profile != null) runCatching { file.setLastModified(System.currentTimeMillis()) }
            return@withLock profile
        }
    }

    suspend fun write(cacheDir: File, digest: ByteArray, profile: WaveformRawProfile) = withContext(Dispatchers.IO) {
        if (profile.count != WaveformPcmAccumulator.CANONICAL_BUCKETS) return@withContext
        val key = cacheKeyHex(digest)
        val writtenBytes = mutexFor(key).withLock {
            val dir = File(cacheDir, DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "$key.swf2")
            val encoded = encode(digest, profile)
            val atomic = AtomicFile(file)
            val stream = runCatching { atomic.startWrite() }.getOrNull() ?: return@withLock 0L
            try {
                stream.write(encoded)
                atomic.finishWrite(stream)
                encoded.size.toLong()
            } catch (_: Throwable) {
                atomic.failWrite(stream)
                0L
            }
        }
        if (writtenBytes > 0L) trimIfNeeded(File(cacheDir, DIR_NAME), writtenBytes)
    }

    internal fun encode(digest: ByteArray, profile: WaveformRawProfile): ByteArray {
        require(digest.size == DIGEST_BYTES)
        val count = profile.count
        val payloadLen = count * BYTES_PER_BUCKET
        val payloadBuf = ByteBuffer.allocate(payloadLen).order(ByteOrder.BIG_ENDIAN)
        for (i in 0 until count) {
            payloadBuf.putFloat(profile.peaks[i])
            payloadBuf.putDouble(profile.sumSq[i])
            payloadBuf.putLong(profile.sampleCounts[i])
        }
        val payload = payloadBuf.array()
        val crc = CRC32().apply { update(payload) }.value.toInt()

        val out = ByteBuffer.allocate(HEADER_BYTES + payloadLen).order(ByteOrder.BIG_ENDIAN)
        out.putInt(MAGIC)
        out.putShort(SCHEMA_VERSION)
        out.putShort(ALGO_VERSION)
        out.put(digest)
        out.putLong(profile.durationMs)
        out.putInt(count)
        out.putInt(payloadLen)
        out.putInt(crc)
        out.put(payload)
        return out.array()
    }

    internal fun decode(bytes: ByteArray, expectedDigest: ByteArray): WaveformRawProfile? {
        if (bytes.size < HEADER_BYTES) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        if (buf.int != MAGIC) return null
        if (buf.short != SCHEMA_VERSION) return null
        if (buf.short != ALGO_VERSION) return null
        val digest = ByteArray(DIGEST_BYTES)
        buf.get(digest)
        if (!digest.contentEquals(expectedDigest)) return null
        val durationMs = buf.long
        val count = buf.int
        val payloadLen = buf.int
        val expectedCrc = buf.int
        if (durationMs <= 0L || count != WaveformPcmAccumulator.CANONICAL_BUCKETS) return null
        if (payloadLen != count * BYTES_PER_BUCKET || bytes.size != HEADER_BYTES + payloadLen) return null

        val payload = ByteArray(payloadLen)
        buf.get(payload)
        val actualCrc = CRC32().apply { update(payload) }.value.toInt()
        if (actualCrc != expectedCrc) return null

        val pBuf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val peaks = FloatArray(count)
        val sumSq = DoubleArray(count)
        val sampleCounts = LongArray(count)
        for (i in 0 until count) {
            val p = pBuf.float
            val sq = pBuf.double
            val n = pBuf.long
            if (!p.isFinite() || p < 0f || !sq.isFinite() || sq < 0.0 || n < 0L) return null
            peaks[i] = p.coerceIn(0f, 1f)
            sumSq[i] = sq
            sampleCounts[i] = n
        }
        return WaveformRawProfile(durationMs, peaks, sumSq, sampleCounts)
    }

    private fun trimIfNeeded(dir: File, writtenBytes: Long) = synchronized(trimLock) {
        if (!trimBudget.shouldScan(dir, writtenBytes)) return@synchronized
        // AtomicFile may have .new or .bak files while another key is being written.
        val files = dir.listFiles { file ->
            file.name.length == 69 && file.name.endsWith(".swf2")
        } ?: return@synchronized
        var total = 0L
        for (f in files) total += f.length()
        if (total <= MAX_CACHE_BYTES) return@synchronized
        files.sortBy { it.lastModified() }
        for (f in files) {
            if (total <= MAX_CACHE_BYTES * 3 / 4) break
            val lock = mutexFor(f.name.removeSuffix(".swf2"))
            if (!lock.tryLock()) continue
            try {
                val len = f.length()
                if (f.delete()) total -= len
            } finally {
                lock.unlock()
            }
        }
    }
}

/** Scan on first write and after each MiB of writes, bounding cache overshoot. */
internal class WaveformCacheTrimBudget(private val intervalBytes: Long) {
    private var directory: File? = null
    private var pendingBytes = 0L

    /** Caller serializes access with the cache trim lock. */
    fun shouldScan(dir: File, writtenBytes: Long): Boolean {
        if (directory != dir) {
            directory = dir
            pendingBytes = 0L
            return true
        }
        pendingBytes += writtenBytes.coerceAtLeast(0L)
        if (pendingBytes < intervalBytes) return false
        pendingBytes = 0L
        return true
    }
}
