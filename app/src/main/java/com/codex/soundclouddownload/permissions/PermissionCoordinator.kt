package com.gxbriel.soundo.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.app.NotificationManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import android.provider.Settings

enum class PermissionCapability {
    AUDIO_LIBRARY,
    DOWNLOAD_STORAGE,
    DOWNLOAD_NOTIFICATIONS,
}

enum class PermissionDecision {
    GRANTED,
    REQUEST,
    SHOW_RATIONALE,
    OPEN_SETTINGS,
    NOT_REQUIRED,
}

/**
 * One source of truth for runtime permission requirements and denial policy.
 * Android-owned MediaStore writes need no broad storage grant on API 29+.
 */
object PermissionCoordinator {
    private const val PREFS = "permission_center"
    val pendingDownloadAction = PermissionActionGate()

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

    fun firstLaunchPermissions(sdk: Int): List<String> = PermissionCapability.values()
        .flatMap { permissionsFor(it, sdk) }
        .distinct()

    fun isGranted(context: Context, capability: PermissionCapability, sdk: Int = Build.VERSION.SDK_INT): Boolean {
        val runtimeGranted = permissionsFor(capability, sdk).all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }
        if (!runtimeGranted) return false
        if (capability != PermissionCapability.DOWNLOAD_NOTIFICATIONS) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!manager.areNotificationsEnabled()) return false
        return if (sdk >= Build.VERSION_CODES.O) {
            manager.getNotificationChannel("soundcloud_download_channel")?.importance?.let { it != NotificationManager.IMPORTANCE_NONE } ?: true
        } else true
    }

    fun missing(context: Context, permissions: Collection<String>): List<String> =
        permissions.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    fun shouldOpenNotificationSettings(runtimePermissionSatisfied: Boolean, notificationsEnabled: Boolean): Boolean =
        runtimePermissionSatisfied && !notificationsEnabled

    fun requestDecision(granted: Boolean, attempts: Int, shouldShowRationale: Boolean): PermissionDecision = when {
        granted -> PermissionDecision.GRANTED
        attempts <= 0 -> PermissionDecision.REQUEST
        shouldShowRationale -> PermissionDecision.SHOW_RATIONALE
        else -> PermissionDecision.OPEN_SETTINGS
    }

    fun attempts(context: Context, permission: String): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).let { prefs ->
            if (prefs.contains(key(permission))) return@let prefs.getInt(key(permission), 0)
            if (permission == Manifest.permission.POST_NOTIFICATIONS &&
                context.getSharedPreferences("soundo_permissions", Context.MODE_PRIVATE)
                    .getBoolean("asked_post_notifications", false)
            ) {
                prefs.edit().putInt(key(permission), 1).apply()
                return@let 1
            }
            val legacyKeys = listOf("runtime_permission_history", "soundo_permissions")
            val legacy = legacyKeys.asSequence()
                .mapNotNull { name -> context.getSharedPreferences(name, Context.MODE_PRIVATE).all[permission] }
                .mapNotNull { value -> (value as? Number)?.toInt() ?: (value as? Boolean)?.let { if (it) 1 else 0 } }
                .maxOrNull() ?: 0
            if (legacy > 0) prefs.edit().putInt(key(permission), legacy).apply()
            legacy
        }

    fun capabilityForPermission(permission: String, sdk: Int): PermissionCapability? =
        PermissionCapability.values().firstOrNull { permission in permissionsFor(it, sdk) }

    fun recordRequest(context: Context, permissions: Collection<String>) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        permissions.forEach { permission -> editor.putInt(key(permission), attempts(context, permission) + 1) }
        editor.apply()
    }

    fun appSettingsIntent(context: Context): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }

    fun notificationSettingsIntent(context: Context): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    private fun key(permission: String): String = "attempts:$permission"
}

/**
 * Holds one user-initiated action while Android shows a runtime permission or
 * Settings screen. Completion is consumed once; a second action cannot join
 * the first request and accidentally run alongside it.
 */
class PermissionActionGate {
    private var nextId = 0L
    private var pending: Pair<Long, CompletableDeferred<Boolean>>? = null

    @Synchronized
    fun begin(): Pair<Long, Deferred<Boolean>>? {
        if (pending != null) return null
        val request = ++nextId
        val completion = CompletableDeferred<Boolean>()
        pending = request to completion
        return request to completion
    }

    @Synchronized
    fun complete(granted: Boolean): Boolean {
        val request = pending ?: return false
        pending = null
        return request.second.complete(granted)
    }

    @Synchronized
    fun cancel() {
        complete(granted = false)
    }
}
