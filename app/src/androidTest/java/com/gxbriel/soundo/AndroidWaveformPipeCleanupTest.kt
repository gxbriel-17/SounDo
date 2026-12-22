package com.gxbriel.soundo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gxbriel.soundo.waveform.BoundedDecodeRunner
import com.gxbriel.soundo.waveform.FfmpegWaveformDecoder
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class AndroidWaveformPipeCleanupTest {
    @Test
    fun cancellationStopsStalledAndroidProcessAfterStderrFlood() = runBlocking {
        val process = ProcessBuilder(
            "/system/bin/sh", "-c",
            "dd if=/dev/zero bs=4096 count=512 >&2 2>/dev/null; printf x; exec sleep 30",
        ).start()
        val drain = FfmpegWaveformDecoder.drainErrorStream(process)
        val ready = CountDownLatch(1)
        val stopper = AtomicReference<Thread>()
        try {
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                BoundedDecodeRunner().run(onCancel = {
                    stopper.set(Thread { FfmpegWaveformDecoder.stopProcess(process) }.apply { start() })
                }) {
                    assertEquals(120, process.inputStream.read())
                    ready.countDown()
                    process.inputStream.read()
                    Unit
                }
            }
            check(ready.await(10, TimeUnit.SECONDS)) { "Stderr flood blocked the child" }
            withTimeout(5_000) { job.cancelAndJoin() }
            withTimeout(5_000) {
                while (runCatching { process.exitValue() }.isFailure) delay(20)
            }
            stopper.get()?.join(5_000)
            drain.join(5_000)
            assertFalse("Process cleanup thread survived", stopper.get()?.isAlive == true)
            assertFalse("Stderr drain survived", drain.isAlive)
        } finally {
            process.destroy()
        }
        Unit
    }
}
