package com.gxbriel.soundo.backend

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadDiagnosticsTest {
    @Test
    fun urlDiagnosticsExposeHostOnly() {
        assertEquals("media.example", DownloadDiagnostics.safeHost("https://user:secret@Media.Example/audio?id=private-token"))
        assertEquals("proxy.example", DownloadDiagnostics.safeHost("socks5://user:secret@proxy.example:1080"))
        assertEquals("unknown", DownloadDiagnostics.safeHost("not a url?token=private"))
    }

    @Test
    fun labelsCannotCarryUrlsOrControlCharacters() {
        val safe = DownloadDiagnostics.safeLabel("route\nhttps://user:secret@example.test/token")
        assertFalse(safe.contains("https"))
        assertFalse(safe.contains("secret"))
        assertFalse(safe.contains('\n'))
        assertTrue(safe.matches(Regex("[A-Za-z0-9._-]+")))
    }

    @Test
    fun parsesOnlyHttpStatusCodesFromExtractorOutput() {
        assertEquals(listOf(403, 416), DownloadDiagnostics.httpStatuses("HTTP Error 403: Forbidden; HTTP/1.1 416 Range Not Satisfiable"))
        assertEquals(emptyList<Int>(), DownloadDiagnostics.httpStatuses("HTTP Error token=403"))
    }

    @Test
    fun parsesHttpStatusesFromWrappedFailures() {
        val error = IllegalStateException("download failed", IOException("HTTP Error 429: https://media.example/private"))
        assertEquals(listOf(429), DownloadDiagnostics.httpStatuses(error))
    }

    @Test
    fun failureSummaryPreservesStatusWithoutUrlOrMessage() {
        val error = IllegalStateException("HTTP Error 403: https://user:secret@example.test/audio?token=private")
        val summary = DownloadDiagnostics.failureSummary(error)
        assertTrue(summary.contains("httpStatuses=403"))
        assertFalse(summary.contains("secret"))
        assertFalse(summary.contains("private"))
    }

    @Test
    fun hashesRuntimeFile() {
        val file = File.createTempFile("soundo-ytdlp-test", ".bin")
        try {
            file.writeText("abc")
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", DownloadDiagnostics.sha256(file))
        } finally {
            file.delete()
        }
    }
}
