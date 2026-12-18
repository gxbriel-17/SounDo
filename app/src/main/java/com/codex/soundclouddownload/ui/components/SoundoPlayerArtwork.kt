package com.gxbriel.soundo.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.gxbriel.soundo.StartupTrace

@Composable
internal fun SoundoPlayerArtwork(
    localRequest: ImageRequest?,
    candidateRequest: ImageRequest?,
    imageLoader: ImageLoader,
    coverDescription: String,
    modifier: Modifier = Modifier,
) {
    val candidate = candidateRequest?.takeUnless { it.data == localRequest?.data }
    SideEffect {
        if (localRequest != null || candidate != null) StartupTrace.beginFirstArtwork()
    }
    var localSize by remember(localRequest) { mutableIntStateOf(0) }
    var localResolved by remember(localRequest) { mutableStateOf(localRequest == null) }
    var candidateSize by remember(candidate) { mutableIntStateOf(0) }
    var candidateResolved by remember(candidate) { mutableStateOf(candidate == null) }
    // A remote URL does not imply better quality: Hitmo search covers can be only 250px.
    val candidateAlpha by animateFloatAsState(
        targetValue = if (localResolved && candidateSize > localSize) 1f else 0f,
        animationSpec = tween(350),
        label = "playerArtworkQuality",
    )
    Box(modifier.semantics { contentDescription = coverDescription }.testTag("player_artwork")) {
        if (localRequest != null) {
            AsyncImage(
                model = localRequest,
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().testTag(if (localSize > 0) "player_artwork_local_loaded" else "player_artwork_local_loading"),
                onSuccess = {
                    localSize = minOf(it.result.image.width, it.result.image.height)
                    localResolved = true
                    StartupTrace.endFirstArtwork()
                },
                onError = {
                    localSize = 0
                    localResolved = true
                    if (candidateResolved && candidateSize == 0) StartupTrace.endFirstArtwork()
                },
            )
        }
        if (candidate != null) {
            AsyncImage(
                model = candidate,
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
                    .testTag(if (candidateSize > 0) "player_artwork_candidate_loaded" else "player_artwork_candidate_loading")
                    .graphicsLayer { alpha = candidateAlpha },
                onSuccess = {
                    candidateSize = minOf(it.result.image.width, it.result.image.height)
                    candidateResolved = true
                    StartupTrace.endFirstArtwork()
                },
                onError = {
                    candidateSize = 0
                    candidateResolved = true
                    if (localResolved && localSize == 0) StartupTrace.endFirstArtwork()
                },
            )
        }
    }
}
