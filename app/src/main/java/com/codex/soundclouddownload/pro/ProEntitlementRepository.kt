package com.gxbriel.soundo.pro

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for SounDo PRO entitlement state (#42).
 *
 * Stage A keeps payments explicitly unavailable until YooKassa server verification
 * is connected in Stage B — never simulates a successful purchase on the client.
 */
sealed interface ProLicenseStatus {
    data object Free : ProLicenseStatus
    data object Pending : ProLicenseStatus
    data class Pro(val activatedAtMs: Long? = null) : ProLicenseStatus
    data class Error(val reason: ProPaymentNotice) : ProLicenseStatus
}

enum class ProPaymentNotice {
    GATEWAY_NOT_CONNECTED,
    RESTORE_NOT_CONNECTED,
}

object ProEntitlementRepository {

    const val PRICE_RUB = 100

    private val _status = MutableStateFlow<ProLicenseStatus>(ProLicenseStatus.Free)
    val status: StateFlow<ProLicenseStatus> = _status.asStateFlow()

    val isProActive: Boolean
        get() = _status.value is ProLicenseStatus.Pro

    fun requestPurchase() {
        val current = _status.value
        if (current is ProLicenseStatus.Pro || current is ProLicenseStatus.Pending) return
        _status.value = ProLicenseStatus.Error(ProPaymentNotice.GATEWAY_NOT_CONNECTED)
    }

    fun requestRestore() {
        val current = _status.value
        if (current is ProLicenseStatus.Pro || current is ProLicenseStatus.Pending) return
        _status.value = ProLicenseStatus.Error(ProPaymentNotice.RESTORE_NOT_CONNECTED)
    }

    fun clearNotice() {
        if (_status.value is ProLicenseStatus.Error) {
            _status.value = ProLicenseStatus.Free
        }
    }

    internal fun setStatusForTest(newStatus: ProLicenseStatus) {
        _status.value = newStatus
    }
}
