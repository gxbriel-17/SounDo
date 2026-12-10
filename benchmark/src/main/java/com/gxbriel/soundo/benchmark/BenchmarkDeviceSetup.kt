package com.gxbriel.soundo.benchmark

import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

private const val BENCHMARK_PACKAGE = "com.gxbriel.soundo.benchmark"
private const val READ_AUDIO_PERMISSION = "android.permission.READ_MEDIA_AUDIO"

/** Deny access only for the isolated benchmark app so no personal audio library is read. */
internal fun UiDevice.denyPersonalAudioAccess() {
    executeShellCommand("pm revoke $BENCHMARK_PACKAGE $READ_AUDIO_PERMISSION")
    executeShellCommand("pm set-permission-flags $BENCHMARK_PACKAGE $READ_AUDIO_PERMISSION user-set user-fixed")
}

/** Deny sequential first-run runtime permission prompts in the isolated benchmark app. */
internal fun UiDevice.denyRuntimePermissionDialogsIfShown() {
    val denyButton = By.res("com.android.permissioncontroller", "permission_deny_button")
    val googleDenyButton = By.res("com.google.android.permissioncontroller", "permission_deny_button")
    repeat(3) {
        val deny = findObject(denyButton)
            ?: findObject(googleDenyButton)
            ?: findObject(By.text("Не разрешать"))
            ?: findObject(By.text("Don't allow"))
            ?: wait(Until.findObject(denyButton), 1_000)
            ?: wait(Until.findObject(googleDenyButton), 1_000)
        if (deny == null) return
        deny.click()
        waitForIdle()
        wait(Until.gone(denyButton), 1_000)
        wait(Until.gone(googleDenyButton), 1_000)
    }
}

/** Close the app's audio-library rationale without granting access to personal media. */
internal fun UiDevice.dismissAudioLibraryRationaleIfShown() {
    val later = wait(Until.findObject(By.text("Позже")), 1_000)
        ?: wait(Until.findObject(By.text("Later")), 250)
    later?.click()
}
