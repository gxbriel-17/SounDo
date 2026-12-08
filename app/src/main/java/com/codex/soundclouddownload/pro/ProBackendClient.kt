package com.gxbriel.soundo.pro

import com.gxbriel.soundo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class ProPaymentResponse(
    val status: String,
    val paymentId: String?,
    val confirmationUrl: String?,
    val proActive: Boolean,
    val activatedAtMs: Long?,
    val errorMessage: String? = null,
)

internal object ProBackendClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean = BuildConfig.PRO_BACKEND_URL.isNotBlank()

    suspend fun createPayment(
        paymentToken: String,
        paymentMethodType: String,
        installId: String,
        idempotenceKey: String,
    ): Result<ProPaymentResponse> = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.PRO_BACKEND_URL.trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("PRO_BACKEND_URL is not configured"))
        }
        val payload = JSONObject().apply {
            put("paymentToken", paymentToken)
            put("paymentMethodType", paymentMethodType)
            put("installId", installId)
            put("productId", ProEntitlementRepository.PRODUCT_ID)
            put("amountRub", ProEntitlementRepository.PRICE_RUB)
            put("idempotenceKey", idempotenceKey)
        }
        val request = Request.Builder()
            .url("$baseUrl/pro/payments")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        executePaymentRequest(request)
    }

    suspend fun getPaymentStatus(
        paymentId: String,
        installId: String,
    ): Result<ProPaymentResponse> = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.PRO_BACKEND_URL.trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("PRO_BACKEND_URL is not configured"))
        }
        val request = Request.Builder()
            .url("$baseUrl/pro/payments/$paymentId?installId=$installId")
            .get()
            .build()
        executePaymentRequest(request)
    }

    suspend fun restorePurchase(
        installId: String,
        paymentId: String? = null,
    ): Result<ProPaymentResponse> = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.PRO_BACKEND_URL.trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("PRO_BACKEND_URL is not configured"))
        }
        val payload = JSONObject().apply {
            put("installId", installId)
            if (!paymentId.isNullOrBlank()) put("paymentId", paymentId.trim())
        }
        val request = Request.Builder()
            .url("$baseUrl/pro/restore")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        executePaymentRequest(request)
    }

    private fun executePaymentRequest(request: Request): Result<ProPaymentResponse> = runCatching {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (!response.isSuccessful) {
                val msg = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: "HTTP ${response.code}"
                throw IllegalStateException(msg)
            }
            val obj = json ?: throw IllegalStateException("Empty backend response")
            ProPaymentResponse(
                status = obj.optString("status", "error"),
                paymentId = obj.optString("paymentId").takeIf { it.isNotBlank() },
                confirmationUrl = obj.optString("confirmationUrl").takeIf { it.isNotBlank() },
                proActive = obj.optBoolean("proActive", false),
                activatedAtMs = if (obj.has("activatedAtMs") && !obj.isNull("activatedAtMs")) {
                    obj.optLong("activatedAtMs")
                } else {
                    null
                },
                errorMessage = obj.optString("error").takeIf { it.isNotBlank() },
            )
        }
    }
}
