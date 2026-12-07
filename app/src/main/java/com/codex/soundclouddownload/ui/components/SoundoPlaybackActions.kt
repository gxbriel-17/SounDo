package com.gxbriel.soundo.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.gxbriel.soundo.R
import com.gxbriel.soundo.ui.theme.*

/** Keep full action labels readable, including at increased system font sizes. */
@Composable
fun SoundoPlaybackActions(
    enabled: Boolean,
    onPlayAll: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playLabel = stringResource(R.string.play_all)
    val shuffleLabel = stringResource(R.string.shuffle)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val playWidth = measurer.measure(playLabel, SoundoTypography.body.copy(fontWeight = FontWeight.Bold), softWrap = false).size.width
    val shuffleWidth = measurer.measure(shuffleLabel, SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold), softWrap = false).size.width
    val requiredButtonWidth = with(density) {
        maxOf(
            playWidth.toDp() + SoundoSpacing.xl * 2 + 20.dp + SoundoSpacing.s,
            shuffleWidth.toDp() + SoundoSpacing.l * 2 + 18.dp + SoundoSpacing.s,
        ) + 2.dp
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= requiredButtonWidth * 2 + SoundoSpacing.m
        val actions: @Composable (Modifier) -> Unit = { buttonModifier ->
            SoundoPrimaryButton(
                text = playLabel,
                onClick = { onPlayAll(false) },
                modifier = buttonModifier,
                icon = Icons.Rounded.PlayArrow,
                enabled = enabled,
            )
            SoundoSecondaryButton(
                text = shuffleLabel,
                onClick = { onPlayAll(true) },
                modifier = buttonModifier.heightIn(min = SoundoHeight.primaryButton),
                icon = Icons.Rounded.Shuffle,
                enabled = enabled,
            )
        }
        if (sideBySide) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            ) {
                actions(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m)) {
                actions(Modifier.fillMaxWidth())
            }
        }
    }
}
