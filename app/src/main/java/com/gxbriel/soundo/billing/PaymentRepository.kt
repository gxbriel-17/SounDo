package com.gxbriel.soundo.billing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Canonical product constants for SounDo PRO lifetime purchase (#42).
 */
object SoundoProProduct {
    const val PRODUCT_ID = "soundo_pro_lifetime"
    const val PRICE_RUB = "99.00"
    const val CURRENCY = "RUB"
}

/**
 * Checkout state machine for YooKassa PRO purchase flow (#42).
 */
sealed interface CheckoutState {
    data object Idle : CheckoutState
    data class Loading(val orderId: String) : CheckoutState
    data class AwaitingConfirmation(val orderId: String, val confirmationUrl: String?) : CheckoutState
    data class Pending(val orderId: String) : CheckoutState
    data class Success(val orderId: String) : CheckoutState
    data object Canceled : CheckoutState
    data class Error(val message: String, val retryable: Boolean = true) : CheckoutState
}

/**
 * Validated payment request parameters.
 */
data class PaymentRequest(
    val orderId: String,
    val idempotencyKey: String,
    val productId: String,
    val amountValue: String,
    val currency: String,
)

/**
 * Single source of truth for SounDo PRO checkout state and parameter validation.
 */
class PaymentRepository {

    private val _checkoutState = MutableStateFlow<CheckoutState>(CheckoutState.Idle)
    val checkoutState: StateFlow<CheckoutState> = _checkoutState.asStateFlow()

    private val processedOrders = mutableSetOf<String>()

    fun beginCheckout(orderId: String = UUID.randomUUID().toString()): PaymentRequest? {
        val current = _checkoutState.value
        if (current is CheckoutState.Loading ||
            current is CheckoutState.AwaitingConfirmation ||
            current is CheckoutState.Pending
        ) {
            return null
        }
        val request = PaymentRequest(
            orderId = orderId,
            idempotencyKey = UUID.randomUUID().toString(),
            productId = SoundoProProduct.PRODUCT_ID,
            amountValue = SoundoProProduct.PRICE_RUB,
            currency = SoundoProProduct.CURRENCY,
        )
        if (!validatePaymentParameters(request)) {
            _checkoutState.value = CheckoutState.Error("Invalid payment parameters", retryable = false)
            return null
        }
        _checkoutState.value = CheckoutState.Loading(orderId)
        return request
    }

    fun onAwaitingConfirmation(orderId: String, confirmationUrl: String?) {
        _checkoutState.value = CheckoutState.AwaitingConfirmation(orderId, confirmationUrl)
    }

    fun onPending(orderId: String) {
        _checkoutState.value = CheckoutState.Pending(orderId)
    }

    fun onPaymentSucceeded(orderId: String, amountValue: String, currency: String): Boolean {
        if (amountValue != SoundoProProduct.PRICE_RUB || currency != SoundoProProduct.CURRENCY) {
            _checkoutState.value = CheckoutState.Error("Amount or currency mismatch", retryable = false)
            return false
        }
        if (!processedOrders.add(orderId)) {
            return true
        }
        _checkoutState.value = CheckoutState.Success(orderId)
        return true
    }

    fun onPaymentCanceled() {
        _checkoutState.value = CheckoutState.Canceled
    }

    fun onPaymentError(message: String, retryable: Boolean = true) {
        _checkoutState.value = CheckoutState.Error(message, retryable)
    }

    fun reset() {
        _checkoutState.value = CheckoutState.Idle
    }

    companion object {
        fun validatePaymentParameters(request: PaymentRequest): Boolean {
            return request.productId == SoundoProProduct.PRODUCT_ID &&
                request.amountValue == SoundoProProduct.PRICE_RUB &&
                request.currency == SoundoProProduct.CURRENCY &&
                request.orderId.isNotBlank() &&
                request.idempotencyKey.isNotBlank()
        }
    }
}
