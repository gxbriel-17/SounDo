package com.gxbriel.soundo.pro

import com.gxbriel.soundo.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

internal data class YooKassaOrder(
    val id: String,
    val accessToken: String,
)

internal data class YooKassaResult(
    val status: String,
    val orderId: String? = null,
    val license: String? = null,
    val confirmationUrl: String? = null,
    val paymentMethodType: String? = null,
    val checkoutFlow: String? = null,
)

/** App-facing API only. YooKassa credentials are never sent from the APK. */
internal class YooKassaBackendClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun createOrder(recoveryCode: String): Pair<YooKassaOrder?, YooKassaResult?> =
        request("POST", "/v1/orders", JSONObject().put("recoveryCode", recoveryCode)) { body ->
            val status = body.optString("status")
            val order = if (body.has("orderId") && body.has("accessToken")) {
                YooKassaOrder(body.getString("orderId"), body.getString("accessToken"))
            } else null
            order to YooKassaResult(
                status = status,
                orderId = body.nullableString("orderId"),
                license = body.nullableString("license"),
                confirmationUrl = body.confirmationUrl(),
                paymentMethodType = body.nullableString("paymentMethodType"),
                checkoutFlow = body.nullableString("checkoutFlow"),
            )
        }

    suspend fun createPayment(order: YooKassaOrder, token: String): YooKassaResult =
        request("POST", "/v1/orders/${order.id}/payment", JSONObject().put("paymentToken", token), order.accessToken, ::parseResult)

    suspend fun createSmartPayment(order: YooKassaOrder): YooKassaResult =
        request("POST", "/v1/orders/${order.id}/payment", JSONObject().put("smartPayment", true), order.accessToken, ::parseResult)

    suspend fun status(order: YooKassaOrder): YooKassaResult =
        request("GET", "/v1/orders/${order.id}", null, order.accessToken, ::parseResult)

    suspend fun restore(recoveryCode: String): YooKassaResult =
        request("POST", "/v1/restore", JSONObject().put("recoveryCode", recoveryCode), transform = ::parseResult)

    private suspend fun <T> request(
        method: String,
        path: String,
        json: JSONObject?,
        accessToken: String? = null,
        transform: (JSONObject) -> T,
    ): T {
        val base = BuildConfig.PRO_BACKEND_URL.trimEnd('/')
        require(base.startsWith("https://", ignoreCase = true)) { "backend_not_configured" }
        val body = json?.toString()?.toRequestBody(JSON_MEDIA_TYPE)
        val builder = Request.Builder().url(resolveBackendUrl(base, path)).header("Accept", "application/json")
        if (json != null) builder.header("Content-Type", "application/json")
        if (accessToken != null) builder.header("X-Order-Access", accessToken)
        if (path.endsWith("/payment") && BuildConfig.DEBUG && BuildConfig.PRO_STAGING_CHECKOUT_TOKEN.isNotBlank()) {
            builder.header("X-Staging-Checkout-Key", BuildConfig.PRO_STAGING_CHECKOUT_TOKEN)
        }
        when (method) {
            "POST" -> builder.post(body ?: ByteArray(0).toRequestBody(JSON_MEDIA_TYPE))
            "GET" -> builder.get()
            else -> error("unsupported_method")
        }
        val request = builder.build()
        val response = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            http.newCall(request).execute().use { result ->
                val responseText = result.body?.string().orEmpty()
                if (!result.isSuccessful) {
                    throw parseYooKassaBackendException(result.code, responseText)
                }
                JSONObject(responseText)
            }
        }
        return transform(response)
    }

    internal fun parseResult(body: JSONObject) = YooKassaResult(
        status = body.optString("status", "unknown"),
        orderId = body.nullableString("orderId"),
        license = body.nullableString("license"),
        confirmationUrl = body.confirmationUrl(),
        paymentMethodType = body.nullableString("paymentMethodType"),
        checkoutFlow = body.nullableString("checkoutFlow"),
    )

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

internal fun JSONObject.nullableString(key: String): String? =
    (opt(key) as? String)?.trim()?.takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }

internal fun JSONObject.confirmationUrl(): String? = nullableString("confirmationUrl")?.takeIf { value ->
    runCatching { URI(value) }.getOrNull()?.let { uri ->
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null
    } == true
}

internal fun resolveBackendUrl(base: String, path: String): String {
    val normalizedBase = base.trimEnd('/')
    val host = runCatching { URI(normalizedBase).host }.getOrNull()
    if (host.equals("functions.yandexcloud.net", ignoreCase = true)) {
        val separator = if ('?' in normalizedBase) '&' else '?'
        val encodedRoute = URLEncoder.encode(path, StandardCharsets.UTF_8.name())
        return "$normalizedBase${separator}route=$encodedRoute"
    }
    return "$normalizedBase$path"
}

internal class YooKassaBackendException(
    val statusCode: Int,
    val code: String,
    val providerCode: String? = null,
    val providerParameter: String? = null,
    val diagnosticId: String? = null,
    val retrySameTokenOnly: Boolean = false,
    val newTokenRequired: Boolean = false,
) : Exception("yookassa_backend_$statusCode")

internal fun parseYooKassaBackendException(statusCode: Int, responseText: String): YooKassaBackendException {
    val body = runCatching { JSONObject(responseText) }.getOrNull()
    return YooKassaBackendException(
        statusCode = statusCode,
        code = body?.nullableString("error").orEmpty(),
        providerCode = body?.nullableString("providerCode"),
        providerParameter = body?.nullableString("providerParameter"),
        diagnosticId = body?.nullableString("diagnosticId"),
        retrySameTokenOnly = body?.optBoolean("retrySameTokenOnly") == true,
        newTokenRequired = body?.optBoolean("newTokenRequired") == true,
    )
}
