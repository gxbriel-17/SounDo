package com.gxbriel.soundo.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ProRecoveryTxtFormatterTest {
    private val sampleKey = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    @Test
    fun `formatRecoveryTxt includes key and privacy warning`() {
        val txt = ProRecoveryTxtFormatter.formatRecoveryTxt(sampleKey, activatedAtMs = 1_700_000_000_000L)
        assertTrue(txt.contains("FORMAT_VERSION=1"))
        assertTrue(txt.contains("LICENSE_TYPE=PERPETUAL_PRO"))
        assertTrue(txt.contains("RECOVERY_KEY=$sampleKey"))
        assertTrue(txt.contains("ACTIVATED_AT="))
        assertTrue(txt.contains("Не передавайте ключ другим людям"))
        assertEquals(sampleKey, ProRecoveryTxtFormatter.parseRecoveryTxt(txt))
    }

    @Test
    fun `extractRecoveryCode extracts key from full txt backup`() {
        val txt = ProRecoveryTxtFormatter.formatRecoveryTxt(sampleKey)
        assertEquals(sampleKey, ProRecoveryTxtFormatter.extractRecoveryCode(txt))
    }

    @Test
    fun `parseRecoveryTxt accepts versioned export with BOM and CRLF`() {
        val txt = "\uFEFFFORMAT_VERSION=1\r\nLICENSE_TYPE=PERPETUAL_PRO\r\nRECOVERY_KEY=$sampleKey\r\n"
        assertEquals(sampleKey, ProRecoveryTxtFormatter.parseRecoveryTxt(txt))
    }

    @Test
    fun `parseRecoveryTxt keeps legacy exports compatible`() {
        val txt = "СаунДо PRO — Ключ восстановления\r\nRECOVERY_KEY=$sampleKey\r\nACTIVATED_AT=2026-12-26 18:00 UTC\r\n"
        assertEquals(sampleKey, ProRecoveryTxtFormatter.parseRecoveryTxt(txt))
    }

    @Test
    fun `parseRecoveryTxt rejects malformed duplicate or unsupported fields`() {
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("FORMAT_VERSION=2\nLICENSE_TYPE=PERPETUAL_PRO\nRECOVERY_KEY=$sampleKey"))
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("FORMAT_VERSION=1\nRECOVERY_KEY=$sampleKey"))
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("LICENSE_TYPE=PERPETUAL_PRO\nRECOVERY_KEY=$sampleKey"))
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("FORMAT_VERSION=1\nLICENSE_TYPE=PERPETUAL_PRO\nRECOVERY_KEY=$sampleKey\nRECOVERY_KEY=$sampleKey"))
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("FORMAT_VERSION=1\nLICENSE_TYPE=PERPETUAL_PRO\nRECOVERY_KEY=$sampleKey trailing"))
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("FORMAT_VERSION=1\nLICENSE_TYPE=PERPETUAL_PRO\nUNEXPECTED_FIELD=active\nRECOVERY_KEY=$sampleKey"))
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("FORMAT_VERSION=1\nLICENSE_TYPE=PERPETUAL_PRO\nunknown=active\nRECOVERY_KEY=$sampleKey"))
        assertNull(ProRecoveryTxtFormatter.parseRecoveryTxt("RECOVERY_KEY=$sampleKey\nACTIVATED_AT=invalid"))
    }

    @Test
    fun `readRecoveryTxt accepts bounded UTF8 and rejects oversized or malformed input`() {
        val maxSizeText = " ".repeat(ProRecoveryTxtFormatter.MAX_IMPORT_BYTES)
        assertEquals(maxSizeText, ProRecoveryTxtFormatter.readRecoveryTxt(ByteArrayInputStream(maxSizeText.toByteArray(Charsets.UTF_8))))
        val oversized = ByteArray(ProRecoveryTxtFormatter.MAX_IMPORT_BYTES + 1) { ' '.code.toByte() }
        assertNull(ProRecoveryTxtFormatter.readRecoveryTxt(ByteArrayInputStream(oversized)))
        assertNull(ProRecoveryTxtFormatter.readRecoveryTxt(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28))))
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
