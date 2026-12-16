package com.gxbriel.soundo.permissions

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

enum class PermissionCapability {
    AUDIO_LIBRARY,
    DOWNLOAD_STORAGE,
    DOWNLOAD_NOTIFICATIONS,
}

enum class PermissionDecision {
    GRANTED,
    REQUEST,
    DENIED,
    SHOW_RATIONALE,
    OPEN_SETTINGS,
    NOT_REQUIRED,
}

data class NotificationPermissionState(
    val runtimeGranted: Boolean,
    val appNotificationsEnabled: Boolean,
    val downloadChannelEnabled: Boolean,
) {
    val fullyEnabled: Boolean
        get() = runtimeGranted && appNotificationsEnabled && downloadChannelEnabled
}

/**
 * One source of truth for runtime permission requirements and denial policy.
 * Android-owned MediaStore writes need no broad storage grant on API 29+.
 */
object PermissionCoordinator {
    private const val PREFS = "permission_center"
    const val DOWNLOAD_CHANNEL_ID = "soundcloud_download_channel"

    fun permissionsFor(capability: PermissionCapability, sdk: Int): List<String> = when (capability) {
        PermissionCapability.AUDIO_LIBRARY -> listOf(
            if (sdk >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        PermissionCapability.DOWNLOAD_STORAGE -> if (sdk < Build.VERSION_CODES.Q) {
            listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else emptyList()
        PermissionCapability.DOWNLOAD_NOTIFICATIONS -> if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else emptyList()
    }

    fun isRuntimePermissionGranted(
        context: Context,
        capability: PermissionCapability,
        sdk: Int = Build.VERSION.SDK_INT,
    ): Boolean = permissionsFor(capability, sdk).all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun areAppNotificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun isDownloadChannelEnabled(context: Context, sdk: Int = Build.VERSION.SDK_INT): Boolean {
        if (sdk < Build.VERSION_CODES.O || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return true
        return manager.getNotificationChannel(DOWNLOAD_CHANNEL_ID)?.importance
            ?.let { it != NotificationManager.IMPORTANCE_NONE }
            ?: true
    }

    fun notificationState(
        context: Context,
        sdk: Int = Build.VERSION.SDK_INT,
    ): NotificationPermissionState = NotificationPermissionState(
        runtimeGranted = isRuntimePermissionGranted(context, PermissionCapability.DOWNLOAD_NOTIFICATIONS, sdk),
        appNotificationsEnabled = areAppNotificationsEnabled(context),
        downloadChannelEnabled = isDownloadChannelEnabled(context, sdk),
    )

    fun isGranted(context: Context, capability: PermissionCapability, sdk: Int = Build.VERSION.SDK_INT): Boolean {
        if (!isRuntimePermissionGranted(context, capability, sdk)) return false
        if (capability != PermissionCapability.DOWNLOAD_NOTIFICATIONS) return true
        return areAppNotificationsEnabled(context) && isDownloadChannelEnabled(context, sdk)
    }

    fun missing(context: Context, permissions: Collection<String>): List<String> =
        permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }

    fun shouldOpenNotificationSettings(runtimePermissionSatisfied: Boolean, notificationsEnabled: Boolean): Boolean =
        runtimePermissionSatisfied && !notificationsEnabled

    fun requestDecision(
        granted: Boolean,
        confirmedDenials: Int,
        shouldShowRationale: Boolean,
        required: Boolean = true,
    ): PermissionDecision = when {
        !required -> PermissionDecision.NOT_REQUIRED
        granted -> PermissionDecision.GRANTED
        shouldShowRationale -> PermissionDecision.SHOW_RATIONALE
        confirmedDenials <= 0 -> PermissionDecision.REQUEST
        confirmedDenials == 1 -> PermissionDecision.DENIED
        else -> PermissionDecision.OPEN_SETTINGS
    }

    fun confirmedDenials(context: Context, permission: String): Int {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            clearDenials(context, permission)
            return 0
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(denialKey(permission))) {
            return prefs.getInt(denialKey(permission), 0).coerceAtLeast(0)
        }
        val migratedLegacy = migrateLegacyDenials(context, permission)
        if (migratedLegacy > 0) {
            prefs.edit().putInt(denialKey(permission), migratedLegacy).apply()
        }
        return migratedLegacy
    }

    fun attempts(context: Context, permission: String): Int = confirmedDenials(context, permission)

    fun capabilityForPermission(permission: String, sdk: Int): PermissionCapability? =
        PermissionCapability.values().firstOrNull { permission in permissionsFor(it, sdk) }

    fun recordConfirmedDenials(context: Context, deniedPermissions: Collection<String>) {
        if (deniedPermissions.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        deniedPermissions.distinct().forEach { permission ->
            if (ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) {
                editor.putInt(denialKey(permission), confirmedDenials(context, permission) + 1)
            }
        }
        editor.apply()
    }

    fun syncGrantedPermissions(context: Context, sdk: Int = Build.VERSION.SDK_INT) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var changed = false
        PermissionCapability.values()
            .flatMap { permissionsFor(it, sdk) }
            .distinct()
            .forEach { permission ->
                if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED &&
                    prefs.getInt(denialKey(permission), 0) != 0
                ) {
                    editor.remove(denialKey(permission))
                    changed = true
                }
            }
        if (changed) editor.apply()
    }

    fun clearDenials(context: Context, permission: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(denialKey(permission))
            .remove(legacyAttemptKey(permission))
            .apply()
    }

    fun appSettingsIntent(context: Context): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }

    fun notificationSettingsIntent(context: Context): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    fun channelSettingsIntent(context: Context, channelId: String = DOWNLOAD_CHANNEL_ID): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
        } else {
            notificationSettingsIntent(context)
        }

    private fun migrateLegacyDenials(context: Context, permission: String): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(legacyAttemptKey(permission))) {
            return prefs.getInt(legacyAttemptKey(permission), 0).coerceAtLeast(0)
        }
        if (permission == Manifest.permission.POST_NOTIFICATIONS &&
            context.getSharedPreferences("soundo_permissions", Context.MODE_PRIVATE)
                .getBoolean("asked_post_notifications", false)
        ) {
            return 1
        }
        val legacyKeys = listOf("runtime_permission_history", "soundo_permissions")
        return legacyKeys.asSequence()
            .mapNotNull { name -> context.getSharedPreferences(name, Context.MODE_PRIVATE).all[permission] }
            .mapNotNull { value -> (value as? Number)?.toInt() ?: (value as? Boolean)?.let { if (it) 1 else 0 } }
            .maxOrNull()
            ?.coerceAtLeast(0)
            ?: 0
    }

    private fun denialKey(permission: String): String = "confirmed_denials:$permission"
    private fun legacyAttemptKey(permission: String): String = "attempts:$permission"
}

