package com.gxbriel.soundo.pro

/** Decisions for applying a restore response without displacing another entitlement. */
internal object ProRestorePolicy {
    fun mayPersistRecoveryCode(
        status: String,
        licenseVerified: Boolean,
        responseOrderId: String?,
        licenseOrderId: String?,
        currentProOrderId: String?,
        hasCurrentPro: Boolean,
    ): Boolean = status == "succeeded" && licenseVerified && !responseOrderId.isNullOrBlank() &&
        responseOrderId == licenseOrderId && (!hasCurrentPro || responseOrderId == currentProOrderId)

    fun mayRevokeCurrentLicense(status: String, responseOrderId: String?, activeOrderId: String?): Boolean =
        status == "refunded" && !responseOrderId.isNullOrBlank() && responseOrderId == activeOrderId
}
