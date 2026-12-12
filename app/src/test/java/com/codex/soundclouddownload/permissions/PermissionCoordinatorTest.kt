package com.gxbriel.soundo.permissions

import android.Manifest
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionCoordinatorTest {
    @Test
    fun capabilitiesRequestOnlyTheirRelevantPermissionsAcrossApiLevels() {
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            PermissionCoordinator.permissionsFor(PermissionCapability.AUDIO_LIBRARY, Build.VERSION_CODES.N),
        )
        assertEquals(
            listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION_CODES.P),
        )
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            PermissionCoordinator.permissionsFor(PermissionCapability.AUDIO_LIBRARY, Build.VERSION_CODES.Q),
        )
        assertEquals(
            emptyList<String>(),
            PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION_CODES.Q),
        )
        assertEquals(
            listOf(Manifest.permission.READ_MEDIA_AUDIO),
            PermissionCoordinator.permissionsFor(PermissionCapability.AUDIO_LIBRARY, Build.VERSION_CODES.TIRAMISU),
        )
        assertEquals(
            listOf(Manifest.permission.POST_NOTIFICATIONS),
            PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_NOTIFICATIONS, Build.VERSION_CODES.TIRAMISU),
        )
    }

    @Test
    fun appOwnedMediaStoreDownloadsDoNotRequireBroadStoragePermission() {
        listOf(
            Build.VERSION_CODES.Q,
            Build.VERSION_CODES.R,
            Build.VERSION_CODES.S,
            Build.VERSION_CODES.TIRAMISU,
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            Build.VERSION_CODES.VANILLA_ICE_CREAM,
        ).forEach { sdk ->
            assertTrue(
                "App-owned MediaStore writes must not request broad storage on API $sdk",
                PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, sdk).isEmpty(),
            )
        }
        assertEquals(
            listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION_CODES.P),
        )
    }

    @Test
    fun denialPolicyDoesNotAssumeFirstDenialIsPermanent() {
        assertEquals(PermissionDecision.REQUEST, PermissionCoordinator.requestDecision(false, 0, false))
        assertEquals(PermissionDecision.SHOW_RATIONALE, PermissionCoordinator.requestDecision(false, 1, true))
        assertEquals(PermissionDecision.SHOW_RATIONALE, PermissionCoordinator.requestDecision(false, 1, false))
        assertEquals(PermissionDecision.OPEN_SETTINGS, PermissionCoordinator.requestDecision(false, 2, false))
        assertEquals(PermissionDecision.GRANTED, PermissionCoordinator.requestDecision(true, 4, false))
    }
    @Test
    fun opensNotificationSettingsWhenRuntimeGrantExistsButNotificationsAreDisabled() {
        assertTrue(PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = true, notificationsEnabled = false))
        assertTrue(!PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = true, notificationsEnabled = true))
        assertTrue(!PermissionCoordinator.shouldOpenNotificationSettings(runtimePermissionSatisfied = false, notificationsEnabled = false))
    }

}
