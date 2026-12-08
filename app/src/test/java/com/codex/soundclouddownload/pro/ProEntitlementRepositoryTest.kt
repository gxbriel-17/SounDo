package com.gxbriel.soundo.pro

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
    fun `price is 99 RUB`() {
        assertEquals(99, ProEntitlementRepository.PRICE_RUB)
        assertEquals("soundo_pro_lifetime", ProEntitlementRepository.PRODUCT_ID)
    }

    @Test
    fun `initial state is Free and not Pro`() {
        ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Free)
        assertEquals(ProLicenseStatus.Free, ProEntitlementRepository.status.value)
        assertFalse(ProEntitlementRepository.isProActive)
    }

    @Test
    fun `requestPurchase before YooKassa integration reports gateway unavailable without activating PRO`() {
        if (!ProEntitlementRepository.isSdkConfigured()) {
            assertFalse(ProEntitlementRepository.requestPurchase())
            assertEquals(
                ProLicenseStatus.Error(ProPaymentNotice.GATEWAY_NOT_CONNECTED),
                ProEntitlementRepository.status.value,
            )
            assertFalse(ProEntitlementRepository.isProActive)
        }
    }

    @Test
    fun `requestRestore without context reports restore unavailable`() {
        ProEntitlementRepository.requestRestore()
        assertEquals(
            ProLicenseStatus.Error(ProPaymentNotice.RESTORE_NOT_CONNECTED),
            ProEntitlementRepository.status.value,
        )
        assertFalse(ProEntitlementRepository.isProActive)
    }

    @Test
    fun `activatePro enables Pro state and disables AdManager`() {
        ProEntitlementRepository.activatePro(context = null, activatedAtMs = 999L, paymentId = "pay_test_1")
        assertTrue(ProEntitlementRepository.isProActive)
        assertFalse(AdManager.enabled)
        assertEquals(ProLicenseStatus.Pro(activatedAtMs = 999L, paymentId = "pay_test_1"), ProEntitlementRepository.status.value)
    }

    @Test
    fun `active Pro ignores duplicate purchase or restore requests`() {
        val active = ProLicenseStatus.Pro(activatedAtMs = 123456L, paymentId = "pay_1")
        ProEntitlementRepository.setStatusForTest(active)

        assertFalse(ProEntitlementRepository.requestPurchase())
        ProEntitlementRepository.requestRestore()

        assertTrue(ProEntitlementRepository.isProActive)
        assertFalse(AdManager.enabled)
        assertEquals(active, ProEntitlementRepository.status.value)
    }

    @Test
    fun `tokenization canceled and failed set expected notices and clearNotice resets to Free`() {
        ProEntitlementRepository.onTokenizationCanceled()
        assertEquals(ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_CANCELED), ProEntitlementRepository.status.value)

        ProEntitlementRepository.onTokenizationFailed()
        assertEquals(ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED), ProEntitlementRepository.status.value)

        ProEntitlementRepository.clearNotice()
        assertEquals(ProLicenseStatus.Free, ProEntitlementRepository.status.value)
    }
}
