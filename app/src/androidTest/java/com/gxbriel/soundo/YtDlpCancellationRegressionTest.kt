package com.gxbriel.soundo

import com.gxbriel.soundo.backend.SoundCloudError
import com.gxbriel.soundo.backend.SoundCloudException
import com.gxbriel.soundo.backend.withSafeYtDlpProgress
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

class YtDlpCancellationRegressionTest {
    @Test fun cancelFromActualYtDlpReaderDoesNotBecomeAnUncaughtException() {
        val cancellation = SoundCloudException(SoundCloudError.DownloadCancelled())
        val escaped = AtomicReference<Throwable?>()
        var aborted = false
        val result = runCatching {
            withSafeYtDlpProgress<Unit>(callback = { _, _, _ -> throw cancellation }, abortProcess = { aborted = true }) { progress ->
                PipedInputStream().use { input ->
                    PipedOutputStream(input).use { output ->
                        // Exercise the dependency's real worker that appears in the AppMetrica stack.
                        val constructor = Class.forName("com.yausername.youtubedl_android.StreamProcessExtractor")
                            .getDeclaredConstructor(StringBuffer::class.java, InputStream::class.java, Function3::class.java)
                            .apply { isAccessible = true }
                        val reader = constructor.newInstance(StringBuffer(), input, progress) as Thread
                        reader.uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, failure -> escaped.set(failure) }
                        output.write("[download] 10.0% of 1MiB at 1MiB/s ETA 00:01\n".toByteArray())
                        output.close()
                        reader.join(5000)
                        assertFalse("yt-dlp reader did not finish", reader.isAlive)
                    }
                }
            }
        }
        assertSame(cancellation, result.exceptionOrNull())
        assertTrue(aborted)
        assertNull("Cancellation escaped the dependency's reader thread", escaped.get())
    }
}
