package com.gxbriel.soundo

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.SoundCloudError
import com.gxbriel.soundo.backend.SoundCloudException
import com.gxbriel.soundo.ui.userMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Locale

class ReleasePolishTest {
    @Test fun countsAndBackendErrorsUseTheSelectedLanguage() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        listOf("ru", "en").forEach { language ->
            val configuration = Configuration(base.resources.configuration).apply { setLocale(Locale(language)) }
            val context = base.createConfigurationContext(configuration)
            val expected = if (language == "ru") {
                listOf("1 трек", "2 трека", "5 треков", "21 трек")
            } else listOf("1 track", "2 tracks", "5 tracks", "21 tracks")
            listOf(1, 2, 5, 21).zip(expected).forEach { (count, text) ->
                assertEquals(text, context.resources.getQuantityString(R.plurals.track_count, count, count))
            }
            val raw = "Internal diagnostic — Внутренняя ошибка"
            listOf(
                SoundCloudError.NetworkUnavailable(raw) to R.string.no_network_message,
                SoundCloudError.Http429(raw) to R.string.rate_limited_message,
                SoundCloudError.TrackRegionRestricted(raw) to R.string.region_restricted_error_message,
                SoundCloudError.StorageError("Недостаточно места") to R.string.insufficient_space_message,
                SoundCloudError.Extraction(raw) to R.string.extractor_failure_message,
                SoundCloudError.Download(raw) to R.string.download_error_message,
            ).forEach { (error, resource) ->
                val message = SoundCloudException(error).userMessage(context)
                assertEquals(context.getString(resource), message)
                assertFalse(message.contains(raw))
            }
        }
    }
}
