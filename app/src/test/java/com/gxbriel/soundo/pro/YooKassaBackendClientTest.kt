package com.gxbriel.soundo.pro

import org.junit.Assert.assertEquals
import org.junit.Test

class YooKassaBackendClientTest {
    @Test
    fun nullableResponseFieldsDoNotBecomeConfirmationUrls() {
        val body = org.json.JSONObject("""{"confirmationUrl":null,"paymentMethodType":null}""")
        assertEquals(null, body.nullableString("confirmationUrl"))
        assertEquals(null, body.nullableString("paymentMethodType"))
        assertEquals(null, body.nullableString("missing"))
        assertEquals(null, body.confirmationUrl())
    }

    @Test
    fun restoreResponseCarriesOrderIdentityForSafeRefundMatching() {
        val body = org.json.JSONObject("""{"orderId":"order-a","status":"refunded"}""")
        val result = YooKassaBackendClient().parseResult(body)
        assertEquals("order-a", result.orderId)
        assertEquals("refunded", result.status)
    }

    @Test
    fun confirmationUrlRequiresAnHttpsAddress() {
        for (value in listOf("null", "", "http://example.test", "https://user@example.test", "not a url")) {
            assertEquals(null, org.json.JSONObject().put("confirmationUrl", value).confirmationUrl())
        }
        assertEquals(
            "https://yoomoney.ru/checkout/confirm",
            org.json.JSONObject().put("confirmationUrl", "https://yoomoney.ru/checkout/confirm").confirmationUrl(),
        )
    }

    @Test
    fun yandexFunctionUsesRouteQueryInsteadOfAppendingPathToFunctionId() {
        assertEquals(
            "https://functions.yandexcloud.net/function-id?route=%2Fv1%2Forders%2Forder-id%2Fpayment",
            resolveBackendUrl(
                "https://functions.yandexcloud.net/function-id",
                "/v1/orders/order-id/payment",
            ),
        )
    }

    @Test
    fun everyClientEndpointUsesEncodedYandexRoute() {
        val paths = listOf(
            "/v1/orders",
            "/v1/orders/order-id/payment",
            "/v1/orders/order-id",
            "/v1/restore",
        )
        paths.forEach { path ->
            assertEquals(
                "https://functions.yandexcloud.net/function-id?route=${java.net.URLEncoder.encode(path, "UTF-8")}",
                resolveBackendUrl("https://functions.yandexcloud.net/function-id", path),
            )
        }
    }

    @Test
    fun yandexFunctionPreservesExistingQueryParameters() {
        assertEquals(
            "https://functions.yandexcloud.net/function-id?key=value&route=%2Fv1%2Frestore",
            resolveBackendUrl("https://functions.yandexcloud.net/function-id?key=value", "/v1/restore"),
        )
    }

    @Test
    fun regularBackendKeepsPathRouting() {
        assertEquals(
            "https://api.example.test/v1/orders",
            resolveBackendUrl("https://api.example.test/", "/v1/orders"),
        )
    }

    @Test
    fun parsesSafeProviderRejectionFieldsForFreshTokenRecovery() {
        val error = parseYooKassaBackendException(
            422,
            """{"error":"payment_rejected","providerCode":"invalid_request","providerParameter":"payment_token","diagnosticId":"9f620dfa-40e0-4797-9b8c-010cbb621a77","newTokenRequired":true}""",
        )

        assertEquals("payment_rejected", error.code)
        assertEquals("invalid_request", error.providerCode)
        assertEquals("payment_token", error.providerParameter)
        assertEquals("9f620dfa-40e0-4797-9b8c-010cbb621a77", error.diagnosticId)
        assertEquals(true, error.newTokenRequired)
        assertEquals(false, error.retrySameTokenOnly)
    }
}
