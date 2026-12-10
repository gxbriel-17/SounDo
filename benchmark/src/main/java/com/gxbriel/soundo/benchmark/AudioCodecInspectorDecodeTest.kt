package com.gxbriel.soundo.benchmark

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.lang.reflect.Proxy
import java.io.RandomAccessFile
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioCodecInspectorDecodeTest {
    @Test
    fun decodedDurationRejectsAnMp3CutWithAFullLengthXingHeader() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.context.createPackageContext(
            "com.gxbriel.soundo.benchmark",
            Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY,
        )
        val full = copyFixture(instrumentation.context, instrumentation.context.cacheDir, "full.mp3")
        val truncated = copyFixture(instrumentation.context, instrumentation.context.cacheDir, "truncated.mp3")
        RandomAccessFile(truncated, "rw").use { it.setLength(truncated.length() / 2L) }
        try {
            val fullDuration = inspectDuration(target, full)
            val truncatedDuration = inspectDuration(target, truncated)

            assertTrue("full fixture should decode close to 10 seconds: $fullDuration", fullDuration in 9_700L..10_300L)
            assertTrue("truncated fixture decoded too much audio: $truncatedDuration", truncatedDuration in 4_000L..6_500L)
            assertTrue("truncated output must not satisfy the 10-second source duration", truncatedDuration < 9_500L)
        } finally {
            full.delete()
            truncated.delete()
        }
    }

    private fun inspectDuration(context: Context, file: File): Long {
        val inspectorClass = Class.forName("com.gxbriel.soundo.backend.AudioCodecInspector", true, context.classLoader)
        val inspector = inspectorClass.getField("INSTANCE").get(null)
        val inspectMethod = inspectorClass.declaredMethods.first {
            it.name == "inspectAudioFile" && it.parameterCount == 3
        }
        val noCancellation = Proxy.newProxyInstance(
            inspectMethod.parameterTypes[2].classLoader,
            arrayOf(inspectMethod.parameterTypes[2]),
        ) { _, _, _ -> false }
        val result = inspectMethod.invoke(inspector, context, file, noCancellation)
        return result.javaClass.getMethod("getDurationMs").invoke(result) as Long
    }

    private fun copyFixture(instrumentationContext: Context, directory: File, name: String): File =
        File(directory, "audio-integrity-$name").also { target ->
            instrumentationContext.assets.open("audio-integrity-10s.mp3").use { input ->
                target.outputStream().use(input::copyTo)
            }
        }
}
