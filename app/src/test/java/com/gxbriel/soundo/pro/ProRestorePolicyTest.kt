package com.gxbriel.soundo.pro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProRestorePolicyTest {
    @Test
    fun `recovery code is saved only for verified matching successful license`() {
        assertTrue(restoreDecision("succeeded", true, "order-a", "order-a"))
        assertFalse(restoreDecision("succeeded", false, "order-a", "order-a"))
        assertFalse(restoreDecision("succeeded", true, "order-a", "order-b"))
        assertFalse(restoreDecision("succeeded", true, null, "order-a"))
        assertFalse(restoreDecision("pending", true, "order-a", "order-a"))
        assertFalse(restoreDecision("refunded", true, "order-a", "order-a"))
        assertFalse(restoreDecision("succeeded", true, "order-b", "order-b", currentProOrderId = "order-a"))
        assertFalse(
            restoreDecision("succeeded", true, "order-a", "order-a", currentProOrderId = null, hasCurrentPro = true),
        )
    }

    @Test
    fun `refund can revoke only the matching verified local entitlement`() {
        assertTrue(ProRestorePolicy.mayRevokeCurrentLicense("refunded", "order-a", "order-a"))
        assertFalse(ProRestorePolicy.mayRevokeCurrentLicense("refunded", "order-b", "order-a"))
        assertFalse(ProRestorePolicy.mayRevokeCurrentLicense("refunded", null, "order-a"))
        assertFalse(ProRestorePolicy.mayRevokeCurrentLicense("pending", "order-a", "order-a"))
    }

    private fun restoreDecision(
        status: String,
        verified: Boolean,
        responseOrderId: String?,
        licenseOrderId: String?,
        currentProOrderId: String? = null,
        hasCurrentPro: Boolean = currentProOrderId != null,
    ): Boolean = ProRestorePolicy.mayPersistRecoveryCode(
        status,
        verified,
        responseOrderId,
        licenseOrderId,
        currentProOrderId,
        hasCurrentPro,
    )
}
