package com.gxbriel.soundo.pro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProLicenseIssueTimeTest {
    @Test
    fun `lifetime license timestamp does not depend on device clock`() {
        assertTrue(ProLicenseVerifier.isValidLicenseIssueTime(1_900_000_000L))
        assertFalse(ProLicenseVerifier.isValidLicenseIssueTime(0L))
        assertFalse(ProLicenseVerifier.isValidLicenseIssueTime(-1L))
        assertFalse(ProLicenseVerifier.isValidLicenseIssueTime(Long.MAX_VALUE))
        assertTrue(ProLicenseVerifier.isValidLicenseIssueTime(Long.MAX_VALUE / 1000L))
    }
}
