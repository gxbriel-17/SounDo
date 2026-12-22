package com.gxbriel.soundo.waveform

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test

class FfmpegProcessCleanupTest {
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
