package com.gxbriel.soundo

import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.permissions.PermissionCapability
import com.gxbriel.soundo.permissions.PermissionCoordinator
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PermissionContextInstrumentationTest {
    @Test
    fun freshLaunchDoesNotRequestCapabilitiesBeforeUserAction() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val runtimePermissions = PermissionCapability.values()
            .flatMap { capability -> PermissionCoordinator.permissionsFor(capability, Build.VERSION.SDK_INT) }
            .distinct()

        assertEquals(runtimePermissions, PermissionCoordinator.missing(context, runtimePermissions))
        assertEquals(
            "The target package must start without prior permission requests for this fresh-install test",
            true,
            runtimePermissions.all { permission -> PermissionCoordinator.attempts(context, permission) == 0 },
        )

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            instrumentation.waitForIdleSync()
            Thread.sleep(1_000L)
            runtimePermissions.forEach { permission ->
                assertEquals(
                    "Launching SounDo must not request $permission before a related user action",
                    0,
                    PermissionCoordinator.attempts(context, permission),
                )
            }
            // Activity recreation is the configuration-change boundary for the permission UI.
            // It must not turn a restored screen into an implicit second permission request.
            scenario.recreate()
            instrumentation.waitForIdleSync()
            Thread.sleep(500L)
            runtimePermissions.forEach { permission ->
                assertEquals(
                    "Recreating MainActivity must not request $permission without a user action",
                    0,
                    PermissionCoordinator.attempts(context, permission),
                )
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun confirmedDenialsPersistMigrateAndResetWhenGranted() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val permission = PermissionCoordinator.permissionsFor(PermissionCapability.AUDIO_LIBRARY, Build.VERSION.SDK_INT).first()
        PermissionCoordinator.clearDenials(context, permission)
        try {
            assertEquals(0, PermissionCoordinator.confirmedDenials(context, permission))
            PermissionCoordinator.recordConfirmedDenials(context, listOf(permission))
            assertEquals(1, PermissionCoordinator.confirmedDenials(context, permission))
            PermissionCoordinator.recordConfirmedDenials(context, listOf(permission))
            assertEquals(2, PermissionCoordinator.confirmedDenials(context, permission))

            // Legacy migration from attempts:<permission>
            PermissionCoordinator.clearDenials(context, permission)
            context.getSharedPreferences("permission_center", android.content.Context.MODE_PRIVATE)
                .edit().putInt("attempts:$permission", 1).commit()
            assertEquals(1, PermissionCoordinator.confirmedDenials(context, permission))
        } finally {
            PermissionCoordinator.clearDenials(context, permission)
        }
    }
}
