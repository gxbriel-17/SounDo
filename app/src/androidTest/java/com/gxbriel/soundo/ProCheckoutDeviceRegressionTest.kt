package com.gxbriel.soundo

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.ads.AdManager
import com.gxbriel.soundo.pro.ProEntitlementRepository
import com.gxbriel.soundo.pro.ProLicenseStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.yoomoney.sdk.kassa.payments.Checkout
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.MockConfiguration
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.TestParameters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class ProCheckoutDeviceRegressionTest {

    private fun testParams() = TestParameters(
        showLogs = true,
        googlePayTestEnvironment = true,
        mockConfiguration = MockConfiguration(
            completeWithError = false,
            paymentAuthPassed = true,
            linkedCardsCount = 1,
        ),
    )

    private fun findNodes(
        root: AccessibilityNodeInfo?,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): List<AccessibilityNodeInfo> {
        if (root == null) return emptyList()
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo) {
            if (predicate(node)) out.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(::walk)
            }
        }
        walk(root)
        return out
    }

    private fun waitForCheckout(timeoutMs: Long = 8_000L): AccessibilityNodeInfo? {
        val uiAuto = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val root = uiAuto.rootInActiveWindow
            if (root != null) {
                val hasCheckout = findNodes(root) { n ->
                    val t = n.text?.toString().orEmpty()
                    t.contains("99") || t.contains("Банковская", ignoreCase = true) || t.contains("Способ оплаты", ignoreCase = true)
                }.isNotEmpty()
                if (hasCheckout) return root
            }
            Thread.sleep(250L)
        }
        return null
    }

    private fun clickFirstButton(root: AccessibilityNodeInfo?, vararg labels: String): Boolean {
        if (root == null) return false
        for (label in labels) {
            val matches = findNodes(root) { n ->
                val t = n.text?.toString().orEmpty()
                val d = n.contentDescription?.toString().orEmpty()
                t.contains(label, ignoreCase = true) || d.contains(label, ignoreCase = true)
            }
            for (node in matches) {
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) {
                    target = target.parent
                }
                if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
        }
        return false
    }

    @Test
    fun repositoryPaymentParametersLaunchCheckoutAndHandleCancel() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val params = ProEntitlementRepository.buildPaymentParameters(
            title = "СаунДо PRO",
            subtitle = "Разовая покупка",
            clientApplicationKey = BuildConfig.YOOKASSA_CLIENT_KEY.ifBlank { "test_key_placeholder" },
            shopId = BuildConfig.YOOKASSA_SHOP_ID.ifBlank { "1536972" },
        )
        val latch = CountDownLatch(1)
        val resultCodeRef = AtomicInteger(Int.MIN_VALUE)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val launcher = activity.activityResultRegistry.register(
                    "pro_checkout_cancel_regression",
                    ActivityResultContracts.StartActivityForResult(),
                ) { res ->
                    resultCodeRef.set(res.resultCode)
                    latch.countDown()
                }
                launcher.launch(Checkout.createTokenizeIntent(activity, params, testParams()))
            }

            assertNotNull("YooKassa Checkout UI should open", waitForCheckout())
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            Thread.sleep(500L)
            if (latch.count > 0) {
                instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }
            assertTrue("Checkout should return after cancel", latch.await(10, TimeUnit.SECONDS))
            assertEquals(Activity.RESULT_CANCELED, resultCodeRef.get())
            assertFalse("Cancelled checkout must not activate PRO", ProEntitlementRepository.isProActive)
        } finally {
            scenario.close()
        }
    }

    @Test
    fun repositoryPaymentParametersCompleteMockTokenizationWithoutCrash() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val params = ProEntitlementRepository.buildPaymentParameters(
            title = "СаунДо PRO",
            subtitle = "Разовая покупка",
            clientApplicationKey = BuildConfig.YOOKASSA_CLIENT_KEY.ifBlank { "test_key_placeholder" },
            shopId = BuildConfig.YOOKASSA_SHOP_ID.ifBlank { "1536972" },
        )
        val latch = CountDownLatch(1)
        val resultCodeRef = AtomicInteger(Int.MIN_VALUE)
        val resultDataRef = AtomicReference<Intent?>(null)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val launcher = activity.activityResultRegistry.register(
                    "pro_checkout_mock_success_regression",
                    ActivityResultContracts.StartActivityForResult(),
                ) { res ->
                    resultCodeRef.set(res.resultCode)
                    resultDataRef.set(res.data)
                    latch.countDown()
                }
                launcher.launch(Checkout.createTokenizeIntent(activity, params, testParams()))
            }

            var root = waitForCheckout()
            assertNotNull("YooKassa Checkout UI should open", root)

            var edits = findNodes(root) { it.className?.toString() == "android.widget.EditText" || it.isEditable }
            if (edits.isEmpty()) {
                clickFirstButton(root, "Банковская карта", "Банковская")
                Thread.sleep(1_200L)
                root = instrumentation.uiAutomation.rootInActiveWindow
                edits = findNodes(root) { it.className?.toString() == "android.widget.EditText" || it.isEditable }
            }
            if (edits.isNotEmpty()) {
                edits[0].performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT,
                    Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "4444444444444448") },
                )
                Thread.sleep(600L)
            }
            val root2 = instrumentation.uiAutomation.rootInActiveWindow
            val edits2 = findNodes(root2) { it.className?.toString() == "android.widget.EditText" || it.isEditable }
            if (edits2.size >= 3) {
                edits2[1].performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT,
                    Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "1228") },
                )
                edits2[2].performAction(
                    AccessibilityNodeInfo.ACTION_SET_TEXT,
                    Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "123") },
                )
                Thread.sleep(600L)
            }
            val rootReady = instrumentation.uiAutomation.rootInActiveWindow
            assertTrue(
                "Checkout action button should be clickable",
                clickFirstButton(rootReady, "Заплатить", "Оплатить", "Продолжить", "Далее", "Pay"),
            )
            Thread.sleep(1_500L)
            if (latch.count > 0) {
                clickFirstButton(instrumentation.uiAutomation.rootInActiveWindow, "Заплатить", "Оплатить", "Продолжить", "Pay")
            }

            assertTrue("Checkout should return tokenization result", latch.await(15, TimeUnit.SECONDS))
            assertEquals(Activity.RESULT_OK, resultCodeRef.get())
            val data = resultDataRef.get()
            assertNotNull("Tokenization intent data must not be null", data)
            assertTrue("Payment token must be non-blank", Checkout.createTokenizationResult(data!!).paymentToken.isNotBlank())
        } finally {
            ProEntitlementRepository.setStatusForTest(ProLicenseStatus.Free)
            assertEquals(BuildConfig.ENABLE_ADS, AdManager.enabled)
            scenario.close()
        }
    }
}
