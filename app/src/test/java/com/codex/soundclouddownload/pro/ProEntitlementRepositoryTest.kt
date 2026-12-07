package com.gxbriel.soundo.pro

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProEntitlementRepositoryTest {

    @After
    fun tearDown() {
        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Free)
    }

    @Test
    fun `initial state is Free and not Pro`() {
        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Free)
        assertEquals(ProLicenseStatus.Free, ProEntitlementRepository.status.value)
        assertFalse(ProEntitlementRepository.isProActive)
    }

    @Test
    fun `requestPurchase before YooKassa integration reports gateway unavailable without activating PRO`() {
        ProEntitlementRepository.requestPurchase()
        assertEquals(
            ProLicenseStatus.Error(ProPaymentNotice.GATEWAY_NOT_CONNECTED),
            ProEntitlementRepository.status.value,
        )
        assertFalse(ProEntitlementRepository.isProActive)
    }

    @Test
    fun `requestRestore before YooKassa integration reports restore unavailable`() {
        ProEntitlementRepository.requestRestore()
        assertEquals(
            ProLicenseStatus.Error(ProPaymentNotice.RESTORE_NOT_CONNECTED),
            ProEntitlementRepository.status.value,
        )
        assertFalse(ProEntitlementRepository.isProActive)
    }

    @Test
    fun `active Pro ignores duplicate purchase or restore requests`() {
        val active = ProLicenseStatus.Pro(activatedAtMs = 123456L)
        ProEntitlementRepository.setStatusForTest(active)

        ProEntitlementRepository.requestPurchase()
        ProEntitlementRepository.requestRestore()

        assertTrue(ProEntitlementRepository.isProActive)
        assertEquals(active, ProEntitlementRepository.status.value)
    }

    @Test
    fun `clearNotice resets Error back to Free`() {
        ProEntitlementRepository.requestPurchase()
        ProEntitlementRepository.clearNotice()
        assertEquals(ProLicenseStatus.Free, ProEntitlementRepository.status.value)
    }
}
