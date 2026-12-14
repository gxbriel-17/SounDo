package com.gxbriel.soundo.permissions

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionCoordinatorTest {
    @Test
    fun capabilitiesRequestOnlyTheirRelevantPermissionsAcrossApi24To38() {
        for (sdk in 24..38) {
            val expectedAudio = if (sdk >= 33) {
                listOf(Manifest.permission.READ_MEDIA_AUDIO)
            } else {
                listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            val expectedStorage = if (sdk < 29) {
                listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                emptyList()
            }
            val expectedNotif = if (sdk >= 33) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                emptyList()
            }

            assertEquals("AUDIO_LIBRARY mismatch at API $sdk", expectedAudio, PermissionCoordinator.permissionsFor(PermissionCapability.AUDIO_LIBRARY, sdk))
            assertEquals("DOWNLOAD_STORAGE mismatch at API $sdk", expectedStorage, PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, sdk))
            assertEquals("DOWNLOAD_NOTIFICATIONS mismatch at API $sdk", expectedNotif, PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_NOTIFICATIONS, sdk))

            val allForSdk = PermissionCapability.values().flatMap { PermissionCoordinator.permissionsFor(it, sdk) }
            assertFalse("Must never request CAMERA at API $sdk", Manifest.permission.CAMERA in allForSdk)
            assertFalse("Must never request RECORD_AUDIO at API $sdk", Manifest.permission.RECORD_AUDIO in allForSdk)
            assertFalse("Must never request ACCESS_COARSE_LOCATION at API $sdk", Manifest.permission.ACCESS_COARSE_LOCATION in allForSdk)
            assertFalse("Must never request ACCESS_FINE_LOCATION at API $sdk", Manifest.permission.ACCESS_FINE_LOCATION in allForSdk)
            assertFalse("Must never request MANAGE_EXTERNAL_STORAGE at API $sdk", "android.permission.MANAGE_EXTERNAL_STORAGE" in allForSdk)
            assertFalse("Must never request READ_MEDIA_VISUAL_USER_SELECTED at API $sdk", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED" in allForSdk)
        }
    }

    @Test
    fun stateTransitionsCoverRequestDenialRationaleOpenSettingsGrantAndNotRequired() {
        assertEquals(PermissionDecision.NOT_REQUIRED, PermissionCoordinator.requestDecision(granted = false, confirmedDenials = 0, shouldShowRationale = false, required = false))
        assertEquals(PermissionDecision.GRANTED, PermissionCoordinator.requestDecision(granted = true, confirmedDenials = 3, shouldShowRationale = false))
        assertEquals(PermissionDecision.REQUEST, PermissionCoordinator.requestDecision(granted = false, confirmedDenials = 0, shouldShowRationale = false))
        assertEquals(PermissionDecision.SHOW_RATIONALE, PermissionCoordinator.requestDecision(granted = false, confirmedDenials = 1, shouldShowRationale = true))
        assertEquals(PermissionDecision.DENIED, PermissionCoordinator.requestDecision(granted = false, confirmedDenials = 1, shouldShowRationale = false))
        assertEquals(PermissionDecision.SHOW_RATIONALE, PermissionCoordinator.requestDecision(granted = false, confirmedDenials = 2, shouldShowRationale = true))
        assertEquals(PermissionDecision.OPEN_SETTINGS, PermissionCoordinator.requestDecision(granted = false, confirmedDenials = 2, shouldShowRationale = false))
    }

    @Test
    fun notificationStateDistinguishesRuntimeGrantFromAppAndChannelSettings() {
        val allEnabled = NotificationPermissionState(runtimeGranted = true, appNotificationsEnabled = true, downloadChannelEnabled = true)
        val channelOff = NotificationPermissionState(runtimeGranted = true, appNotificationsEnabled = true, downloadChannelEnabled = false)
        val appOff = NotificationPermissionState(runtimeGranted = true, appNotificationsEnabled = false, downloadChannelEnabled = true)
        val runtimeDenied = NotificationPermissionState(runtimeGranted = false, appNotificationsEnabled = true, downloadChannelEnabled = true)

        assertTrue(allEnabled.fullyEnabled)
        assertFalse(channelOff.fullyEnabled)
        assertTrue(channelOff.runtimeGranted)
        assertFalse(appOff.fullyEnabled)
        assertFalse(runtimeDenied.fullyEnabled)

        assertTrue(PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = true, notificationsEnabled = false))
        assertFalse(PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = true, notificationsEnabled = true))
        assertFalse(PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = false, notificationsEnabled = false))
    }
}
