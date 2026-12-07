package com.gxbriel.soundo.backend

import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

class YtDlpProgressCallbackTest {
    @Test fun cancellationReturnsToCallerWithoutEscapingReaderThread() {
        val cancellation = SoundCloudException(SoundCloudError.DownloadCancelled())
        val escaped = AtomicReference<Throwable?>()
        var aborts = 0
        var calls = 0
        val result = runCatching {
            withSafeYtDlpProgress<Unit>(
                callback = { _, _, _ -> calls++; throw cancellation },
                abortProcess = { aborts++ },
            ) { progress ->
                val reader = Thread {
                    progress!!(10f, 2L, "first")
                    progress(20f, 1L, "late output")
                }.apply { uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, error -> escaped.set(error) } }
                reader.start()
                reader.join(5000)
                assertFalse(reader.isAlive)
                // The library can throw a different error after the subprocess is destroyed.
                throw IllegalStateException("process terminated")
            }
        }
        assertSame(cancellation, result.exceptionOrNull())
        assertNull(escaped.get())
        assertEquals(1, aborts)
        assertEquals(1, calls)
    }

    @Test fun callbackFailureWinsEvenIfProcessReturnsSuccessfullyOrCleanupFails() {
        val failure = IllegalArgumentException("progress failed")
        val result = runCatching {
            withSafeYtDlpProgress(callback = { _, _, _ -> throw failure }, abortProcess = { error("cleanup failed") }) { progress ->
                progress!!(0f, 0L, "output")
                "success"
            }
        }
        assertSame(failure, result.exceptionOrNull())
    }

    @Test fun successfulProgressAndResponseAreUnchanged() {
        val lines = mutableListOf<String>()
        val result = withSafeYtDlpProgress(callback = { p, eta, line ->
            assertEquals(50f, p, 0f)
            assertEquals(4L, eta)
            lines.add(line)
        }, abortProcess = { fail("Healthy process must not be stopped") }) { progress ->
            progress!!(50f, 4L, "download output")
            "response"
        }
        assertEquals("response", result)
        assertEquals(listOf("download output"), lines)
    }

    @Test fun processFailureIsPreservedWhenCallbackDidNotFail() {
        val failure = IllegalStateException("network error")
        val result = runCatching {
            withSafeYtDlpProgress<Unit>(callback = null, abortProcess = { fail() }) { progress ->
                assertNull(progress)
                throw failure
            }
        }
        assertSame(failure, result.exceptionOrNull())
    }
}
