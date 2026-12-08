package com.gxbriel.soundo.pro

import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.ads.AdManager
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
    fun `lifetime product is priced at 99 RUB`() {
        assertEquals(99, ProEntitlementRepository.PRICE_RUB)
        assertEquals("soundo_pro_lifetime", ProEntitlementRepository.PRODUCT_ID)
    }

    @Test
    fun `Free and Pending do not grant PRO`() {
        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Free)
        assertFalse(ProEntitlementRepository.isProActive)

        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Pending)
        assertFalse(ProEntitlementRepository.isProActive)
    }

    @Test
    fun `only Pro state disables ads`() {
        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Pro(activatedAtMs = 123456L))
        assertTrue(ProEntitlementRepository.isProActive)
        assertFalse(AdManager.enabled)

        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Free)
        assertFalse(ProEntitlementRepository.isProActive)
        assertEquals(BuildConfig.ENABLE_ADS, AdManager.enabled)
    }

    @Test
    fun `cancellation notice can be dismissed`() {
        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_CANCELED))
        ProEntitlementRepository.clearNotice()
        assertEquals(ProLicenseStatus.Free, ProEntitlementRepository.status.value)
    }

    @Test
    fun `uncertain payment and rejected license remain visible until status check`() {
        for (notice in listOf(ProPaymentNotice.PAYMENT_FAILED, ProPaymentNotice.LICENSE_REJECTED)) {
            val error = ProLicenseStatus.Error(notice)
            ProEntitlementRepository.setStatusForTest(error)
            ProEntitlementRepository.clearNotice()
            assertEquals(error, ProEntitlementRepository.status.value)
        }
    }
}
