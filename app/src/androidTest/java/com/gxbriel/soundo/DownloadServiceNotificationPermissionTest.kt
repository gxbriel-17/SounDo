package com.gxbriel.soundo

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.DownloadService
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadServiceNotificationPermissionTest {
    @Test
    fun downloadForegroundServiceRunsWhenNotificationPermissionIsDenied() {
        assumeTrue("POST_NOTIFICATIONS applies on API 33+", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertNotEquals(
            PackageManager.PERMISSION_GRANTED,
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS),
        )

        DownloadService.beginWork(context, "Permission verification")
        try {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            var service: ActivityManager.RunningServiceInfo? = null
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (SystemClock.elapsedRealtime() < deadline) {
                instrumentation.waitForIdleSync()
                service = activityManager.getRunningServices(100)
                    .firstOrNull { it.service.className == DownloadService::class.java.name }
                if (service?.foreground == true) break
                SystemClock.sleep(100L)
            }
            assertTrue("DownloadService did not enter foreground with notifications denied", service?.foreground == true)
        } finally {
            DownloadService.endWork(context)
        }
    }
}
