package com.gxbriel.soundo.benchmark

import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice

private const val BENCHMARK_PACKAGE = "com.gxbriel.soundo.benchmark"
private const val READ_AUDIO_PERMISSION = "android.permission.READ_MEDIA_AUDIO"

/** Deny access only for the isolated benchmark app so no personal audio library is read. */
internal fun UiDevice.denyPersonalAudioAccess() {
    executeShellCommand("pm revoke $BENCHMARK_PACKAGE $READ_AUDIO_PERMISSION")
    executeShellCommand("pm set-permission-flags $BENCHMARK_PACKAGE $READ_AUDIO_PERMISSION user-set user-fixed")
}

/** Dismiss a first-run permission dialog without granting access if the platform still shows one. */
internal fun UiDevice.denyAudioPermissionDialogIfShown() {
    val deny = findObject(By.res("com.android.permissioncontroller", "permission_deny_button"))
        ?: findObject(By.res("com.google.android.permissioncontroller", "permission_deny_button"))
        ?: findObject(By.text("Не разрешать"))
        ?: findObject(By.text("Don't allow"))
    deny?.click()
    waitForIdle()
}
