package com.gxbriel.soundo.ui

import android.content.Context
import androidx.annotation.StringRes
import com.gxbriel.soundo.R
import com.gxbriel.soundo.backend.SoundCloudError
import com.gxbriel.soundo.backend.SoundCloudException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Keep backend diagnostics in logs and resolve user-facing errors in the active locale. */
fun Throwable.userMessage(context: Context, @StringRes fallback: Int = R.string.download_error_message): String {
    val error = generateSequence(this) { it.cause }.take(16).filterIsInstance<SoundCloudException>().firstOrNull()?.error
    val resource = when (error) {
        is SoundCloudError.NetworkUnavailable -> R.string.no_network_message
        is SoundCloudError.SoundCloudUnreachable -> R.string.network_failure_message
        is SoundCloudError.DnsError -> R.string.dns_error_message
        is SoundCloudError.Timeout -> R.string.timeout_error_message
        is SoundCloudError.Http401, is SoundCloudError.Http403 -> R.string.auth_required_message
        is SoundCloudError.Http404, is SoundCloudError.TrackNotFound -> R.string.video_unavailable_detail_message
        is SoundCloudError.Http429 -> R.string.rate_limited_message
        is SoundCloudError.ClientIdError -> R.string.client_id_error_message
        is SoundCloudError.TrackNotStreamable -> R.string.not_streamable_error_message
        is SoundCloudError.TrackRegionRestricted -> R.string.region_restricted_error_message
        is SoundCloudError.FormatUnavailable -> R.string.format_unavailable_error_message
        is SoundCloudError.DrmOrProtected -> R.string.drm_error_message
        is SoundCloudError.DownloadCancelled -> R.string.download_cancelled_message
        is SoundCloudError.BackendInitializationFailure -> R.string.backend_init_error_message
        is SoundCloudError.StorageError -> if (error.message.contains("мест", true) || error.message.contains("space", true)) {
            R.string.insufficient_space_message
        } else R.string.storage_error_message
        is SoundCloudError.Extraction, is SoundCloudError.YtDlpError -> R.string.extractor_failure_message
        is SoundCloudError.Download -> R.string.download_error_message
        null -> when (this) {
            is UnknownHostException -> R.string.dns_error_message
            is SocketTimeoutException -> R.string.timeout_error_message
            else -> fallback
        }
    }
    return context.getString(resource)
}
