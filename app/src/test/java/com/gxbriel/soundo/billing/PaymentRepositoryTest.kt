package com.gxbriel.soundo.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentRepositoryTest {

    @Test
    fun `beginCheckout transitions to Loading and blocks double tap`() {
        val repo = PaymentRepository()
        val first = repo.beginCheckout(orderId = "order-1")
        assertNotNull(first)
        assertEquals(CheckoutState.Loading("order-1"), repo.checkoutState.value)

        // Double tap while Loading must be ignored
        val second = repo.beginCheckout(orderId = "order-2")
        assertNull(second)
        assertEquals(CheckoutState.Loading("order-1"), repo.checkoutState.value)
    }

    @Test
    fun `onPaymentSucceeded validates exact 99 RUB amount and currency`() {
        val repo = PaymentRepository()
        repo.beginCheckout(orderId = "order-99")

        val wrongAmount = repo.onPaymentSucceeded("order-99", "100.00", "RUB")
        assertFalse(wrongAmount)
        assertTrue(repo.checkoutState.value is CheckoutState.Error)

        val valid = repo.onPaymentSucceeded("order-99", "99.00", "RUB")
        assertTrue(valid)
        assertEquals(CheckoutState.Success("order-99"), repo.checkoutState.value)
    }

    @Test
    fun `onPaymentCanceled and reset transition cleanly`() {
        val repo = PaymentRepository()
        repo.beginCheckout(orderId = "order-cancel")
        repo.onPaymentCanceled()
        assertEquals(CheckoutState.Canceled, repo.checkoutState.value)

        repo.reset()
        assertEquals(CheckoutState.Idle, repo.checkoutState.value)
    }
}
