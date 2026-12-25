package com.gxbriel.soundo.backend

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException

/** Cancelling a search also cancels its in-flight HTTP call. */
internal suspend fun Call.awaitSearchResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWith(Result.failure(e))
        }
        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resumeWith(Result.success(response))
            else response.close()
        }
    })
}
