package com.gxbriel.soundo.pro

import org.junit.Assert.assertEquals
import org.junit.Test

class YooKassaBackendClientTest {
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
}
