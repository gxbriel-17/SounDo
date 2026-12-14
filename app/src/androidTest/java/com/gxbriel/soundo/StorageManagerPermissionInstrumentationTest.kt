package com.gxbriel.soundo

import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.StorageManager
import com.gxbriel.soundo.permissions.PermissionCapability
import com.gxbriel.soundo.permissions.PermissionCoordinator
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StorageManagerPermissionInstrumentationTest {
    @Test
    fun appOwnedDownloadScanDoesNotRequireBroadAudioPermission() {
        assumeTrue("App-owned MediaStore rows are supported on API 29+", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(
            "App-owned downloads must not request broad storage permission",
            PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION.SDK_INT).isEmpty(),
        )

        val displayName = "soundo_permission_scan_${System.currentTimeMillis()}.mp3"
        val uri = context.contentResolver.insert(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/SounDo/")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            },
        ) ?: throw AssertionError("Could not insert isolated MediaStore test fixture")

        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(byteArrayOf(0x49, 0x44, 0x33, 0x04, 0x00)) }
                ?: throw AssertionError("Could not write isolated MediaStore test fixture")
            context.contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
            }, null, null)

            val scan = StorageManager.scanSavedAudioFilesForLibrary(context)
            assertTrue("The app-owned download should remain discoverable: ${scan.failureReason}", scan.isComplete)
            assertTrue("The app-owned download should appear in the scan", scan.files.any { it.displayName == displayName })
        } finally {
            context.contentResolver.delete(uri, null, null)
        }
    }
}
