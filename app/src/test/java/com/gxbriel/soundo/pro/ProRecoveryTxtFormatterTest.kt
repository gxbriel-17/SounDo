package com.gxbriel.soundo.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProRecoveryTxtFormatterTest {
    private val sampleKey = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    @Test
    fun `formatRecoveryTxt includes key and privacy warning`() {
        val txt = ProRecoveryTxtFormatter.formatRecoveryTxt(sampleKey, activatedAtMs = 1_700_000_000_000L)
        assertTrue(txt.contains("RECOVERY_KEY=$sampleKey"))
        assertTrue(txt.contains("ACTIVATED_AT="))
        assertTrue(txt.contains("Не передавайте ключ другим людям"))
    }

    @Test
    fun `extractRecoveryCode extracts key from full txt backup`() {
        val txt = ProRecoveryTxtFormatter.formatRecoveryTxt(sampleKey)
        assertEquals(sampleKey, ProRecoveryTxtFormatter.extractRecoveryCode(txt))
    }

    @Test
    fun `extractRecoveryCode handles lowercase and whitespace`() {
        assertEquals(sampleKey, ProRecoveryTxtFormatter.extractRecoveryCode("  ${sampleKey.lowercase()} \n"))
    }

    @Test
    fun `extractRecoveryCode extracts standalone base32 token from arbitrary prose`() {
        val prose = "My SounDo PRO key is $sampleKey please keep it safe"
        assertEquals(sampleKey, ProRecoveryTxtFormatter.extractRecoveryCode(prose))
    }
}
