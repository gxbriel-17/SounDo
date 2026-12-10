package com.gxbriel.soundo.permissions

import android.Manifest
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class PermissionCoordinatorTest {
    @Test
    fun firstLaunchRequestsOnlyRuntimePermissionsRequiredByApi() {
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
            PermissionCoordinator.firstLaunchPermissions(Build.VERSION_CODES.P),
        )
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            PermissionCoordinator.firstLaunchPermissions(Build.VERSION_CODES.TIRAMISU - 1),
        )
        assertEquals(
            listOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS),
            PermissionCoordinator.firstLaunchPermissions(Build.VERSION_CODES.TIRAMISU),
        )
    }

    @Test
    fun appOwnedMediaStoreDownloadsDoNotRequireBroadStoragePermission() {
        assertTrue(PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION_CODES.Q).isEmpty())
        assertEquals(
            listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION_CODES.P),
        )
    }

    @Test
    fun denialPolicyRequestsOnceThenExplainsOrDirectsToSettings() {
        assertEquals(PermissionDecision.REQUEST, PermissionCoordinator.requestDecision(false, 0, false))
        assertEquals(PermissionDecision.SHOW_RATIONALE, PermissionCoordinator.requestDecision(false, 1, true))
        assertEquals(PermissionDecision.OPEN_SETTINGS, PermissionCoordinator.requestDecision(false, 1, false))
        assertEquals(PermissionDecision.GRANTED, PermissionCoordinator.requestDecision(true, 4, false))
    }
    @Test
    fun opensNotificationSettingsWhenRuntimeGrantExistsButNotificationsAreDisabled() {
        assertTrue(PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = true, notificationsEnabled = false))
        assertTrue(!PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = true, notificationsEnabled = true))
        assertTrue(!PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = false, notificationsEnabled = false))
    }

    @Test
    fun pendingDownloadActionResumesOnceAndRejectsConcurrentActions() = runBlocking {
        val gate = PermissionActionGate()
        val pending = gate.begin()

        assertNotNull(pending)
        assertTrue(pending!!.first > 0L)
        assertEquals(null, gate.begin())
        assertTrue(gate.complete(granted = true))
        assertTrue(pending.second.await())
        assertFalse(gate.complete(granted = true))

        val next = gate.begin()
        assertNotNull(next)
        assertTrue(next!!.first > pending.first)
        gate.cancel()
        assertFalse(next.second.await())
    }
}
