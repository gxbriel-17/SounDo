package com.gxbriel.soundo.backend

import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRetryExecutorTest {
    @Test
    fun `transient transport failures retry at most three times with bounded backoff`() = runBlocking {
        var calls = 0
        val delays = mutableListOf<Long>()

        val result = DownloadRetryExecutor.execute(
            wait = { delays += it },
        ) {
            calls++
            if (calls < 3) throw SocketTimeoutException("read timed out")
            "saved"
        }

        assertEquals("saved", result)
        assertEquals(3, calls)
        assertEquals(listOf(750L, 1_500L), delays)
    }

    @Test
    fun `content errors fail immediately without retry`() = runBlocking {
        var calls = 0

        val failure = try {
            DownloadRetryExecutor.execute(wait = { _ -> }) {
                calls++
                throw IllegalStateException("HTTP 403 Forbidden")
            }
            null
        } catch (failure: Throwable) {
            failure
        }

        assertTrue(failure is IllegalStateException)
        assertEquals(1, calls)
    }

    @Test
    fun `cancellation propagates without retry`() = runBlocking {
        var calls = 0

        val failure = try {
            DownloadRetryExecutor.execute(wait = { _ -> }) {
                calls++
                throw CancellationException("user cancelled")
            }
            null
        } catch (failure: Throwable) {
            failure
        }

        assertTrue(failure is CancellationException)
        assertEquals(1, calls)
    }

    @Test
    fun `wrapped cancellation propagates its cancellation cause without retry`() = runBlocking {
        var calls = 0
        val cancellation = CancellationException("user cancelled")

        val failure = try {
            DownloadRetryExecutor.execute(wait = { _ -> }) {
                calls++
                throw IllegalStateException("provider failed", cancellation)
            }
            null
        } catch (failure: Throwable) {
            failure
        }

        assertTrue(failure is CancellationException)
        assertEquals(cancellation, failure)
        assertEquals(1, calls)
    }

    @Test
    fun `wrapped interruption propagates without retry`() = runBlocking {
        var calls = 0
        val interruption = InterruptedException("thread interrupted")

        val failure = try {
            DownloadRetryExecutor.execute(wait = { _ -> }) {
                calls++
                throw IllegalStateException("provider failed", interruption)
            }
            null
        } catch (failure: Throwable) {
            failure
        }

        assertEquals(interruption, failure)
        assertEquals(1, calls)
    }

    @Test
    fun `cancellation during backoff prevents a new provider attempt`() = runBlocking {
        var calls = 0
        val delays = mutableListOf<Long>()

        val failure = try {
            DownloadRetryExecutor.execute(
                beforeAttempt = {
                    if (calls > 0) throw CancellationException("user cancelled during backoff")
                },
                wait = { delays += it },
            ) {
                calls++
                throw SocketTimeoutException("read timed out")
            }
            null
        } catch (failure: Throwable) {
            failure
        }

        assertTrue(failure is CancellationException)
        assertEquals(1, calls)
        assertEquals(listOf(750L), delays)
    }
}
