package com.gxbriel.soundo.backend

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns

/** Fast path for files already validated before their successful save. */
internal object SavedAudioMetadata {
    fun unchanged(context: Context, uri: Uri, expectedBytes: Long?, savedAtMs: Long): Boolean {
        if (uri.scheme != "content" || expectedBytes == null || expectedBytes <= 0 || savedAtMs <= 0) return false
        return runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED), null, null, null,
            )?.use { cursor ->
                if (!cursor.moveToFirst() || cursor.isNull(0) || cursor.isNull(1)) false
                else matches(expectedBytes, savedAtMs, cursor.getLong(0), cursor.getLong(1))
            } ?: false
        }.getOrDefault(false)
    }

    internal fun matches(expectedBytes: Long, savedAtMs: Long, actualBytes: Long, modifiedSeconds: Long): Boolean =
        expectedBytes > 0 && actualBytes == expectedBytes && savedAtMs > 0 && modifiedSeconds > 0 &&
            modifiedSeconds <= savedAtMs / 1000 + 2
}
