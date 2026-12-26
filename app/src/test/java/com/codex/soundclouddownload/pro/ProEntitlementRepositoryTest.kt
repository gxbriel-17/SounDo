package com.gxbriel.soundo.pro

import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.ads.AdManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.PaymentMethodType
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.SavePaymentMethod
import java.math.BigDecimal
import java.util.Currency

class ProEntitlementRepositoryTest {

    @Test
    fun `invalid license copy does not hide a valid legacy license`() {
        val pro = ProLicenseStatus.Pro(123L)
        assertEquals("legacy" to pro, selectVerifiedLicense(listOf("invalid", "legacy")) {
            if (it == "legacy") pro else null
        })
        assertNull(selectVerifiedLicense(listOf("invalid")) { null })
    }

    @Test
    fun `reconciliation can recover a missing license without a complete local order`() {
        assertTrue(shouldReconcileLicense(false, "recovery", null, null))
        assertTrue(shouldReconcileLicense(false, null, "order", "access"))
        assertTrue(shouldReconcileLicense(true, null, null, null))
        assertFalse(shouldReconcileLicense(false, null, "order", null))
        assertFalse(shouldReconcileLicense(false, null, null, null))
    }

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

    @Test
    fun `new tokenization requires a confirmed terminal or ready state`() {
        for (status in listOf("ready", "rejected", "canceled")) assertTrue(canStartNewTokenization(status))
        for (status in listOf(null, "pending", "succeeded", "refunded", "unknown")) assertFalse(canStartNewTokenization(status))
    }

    @Test
    fun `checkout failure preserves a specific provider notice`() {
        val notice = ProLicenseStatus.Error(ProPaymentNotice.MOBILE_PAYMENT_TOKEN_REJECTED)
        ProEntitlementRepository.setStatusForTest(notice)
        ProEntitlementRepository.reportCheckoutFailure()
        assertEquals(notice, ProEntitlementRepository.status.value)
    }

    @Test
    fun `uncertain payment is retried only after explicit action with saved token`() {
        assertFalse(shouldRetryUncertainPayment(explicitRetry = false, paymentToken = "saved-token"))
        assertFalse(shouldRetryUncertainPayment(explicitRetry = true, paymentToken = null))
        assertFalse(shouldRetryUncertainPayment(explicitRetry = true, paymentToken = " "))
        assertTrue(shouldRetryUncertainPayment(explicitRetry = true, paymentToken = "saved-token"))
    }

    @Test
    fun `buildPaymentParameters excludes YOO_MONEY when authCenterClientId is absent`() {
        val params = ProEntitlementRepository.buildPaymentParameters(
            title = "СаунДо PRO",
            subtitle = "Разовая покупка",
            clientApplicationKey = "test_client_key",
            shopId = "1536972",
        )
        assertEquals(BigDecimal("99.00"), params.amount.value)
        assertEquals(Currency.getInstance("RUB"), params.amount.currency)
        assertEquals(SavePaymentMethod.OFF, params.savePaymentMethod)
        assertNull(params.authCenterClientId)
        assertFalse(params.paymentMethodTypes.contains(PaymentMethodType.YOO_MONEY))
        assertTrue(params.paymentMethodTypes.contains(PaymentMethodType.BANK_CARD))
        assertTrue(params.paymentMethodTypes.contains(PaymentMethodType.SBP))
        assertTrue(params.paymentMethodTypes.contains(PaymentMethodType.SBERBANK))
    }

    @Test
    fun `smart payment is selected via configuration or server capability instead of YC hostname`() {
        assertTrue(ProEntitlementRepository.usesSmartPaymentFor("smart", null))
        assertTrue(ProEntitlementRepository.usesSmartPaymentFor("auto", "smart"))
        assertTrue(ProEntitlementRepository.usesSmartPaymentFor("auto", null))
        assertFalse(ProEntitlementRepository.usesSmartPaymentFor("auto", "sdk"))
        assertFalse(ProEntitlementRepository.usesSmartPaymentFor("sdk", "smart"))
        assertTrue(ProEntitlementRepository.usesSmartPayment)
    }
}
