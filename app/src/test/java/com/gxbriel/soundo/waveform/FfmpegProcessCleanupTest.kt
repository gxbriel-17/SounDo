package com.gxbriel.soundo.waveform

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FfmpegProcessCleanupTest {
    @Test fun drainsFloodedStderrAndStopsStalledStdoutOnCancellation() = runBlocking {
        val java = File(System.getProperty("java.home"), "bin/java").let {
            if (it.exists()) it else File(it.path + ".exe")
        }
        val domain = checkNotNull(FfmpegPipeFixture::class.java.protectionDomain)
        val classes = File(domain.codeSource.location.toURI())
        val process = ProcessBuilder(java.absolutePath, "-cp", classes.absolutePath, FfmpegPipeFixture::class.java.name).start()
        val executor = ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS, SynchronousQueue())
        val drain = FfmpegWaveformDecoder.drainErrorStream(process)
        val ready = CountDownLatch(1)
        try {
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                BoundedDecodeRunner(executor).run(onCancel = { FfmpegWaveformDecoder.stopProcess(process) }) {
                    assertEquals(42, process.inputStream.read())
                    ready.countDown()
                    process.inputStream.read() // The fixture keeps stdout open.
                    Unit
                }
            }
            assertTrue("stderr backpressure blocked the child", ready.await(10, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertTrue("child survived cancellation", process.waitFor(5, TimeUnit.SECONDS))
            drain.join(5_000)
            assertTrue("stderr drain survived cancellation", !drain.isAlive)
        } finally {
            process.destroyForcibly()
            executor.shutdownNow()
        }
    }

    @Test fun cleanupStopsProcessAndClosesAllPipes() {
        var stopped = false
        var stdoutClosed = false
        var stderrClosed = false
        var stdinClosed = false
        val process = object : Process() {
            override fun getInputStream() = object : ByteArrayInputStream(byteArrayOf()) {
                override fun close() { stdoutClosed = true }
            }
            override fun getErrorStream() = object : ByteArrayInputStream(byteArrayOf()) {
                override fun close() { stderrClosed = true }
            }
            override fun getOutputStream() = object : ByteArrayOutputStream() {
                override fun close() { stdinClosed = true }
            }
            override fun waitFor() = 0
            override fun exitValue() = 0
            override fun destroy() { stopped = true }
        }
        FfmpegWaveformDecoder.stopProcess(process)
        assertTrue(stopped && stdoutClosed && stderrClosed && stdinClosed)
    }
}
