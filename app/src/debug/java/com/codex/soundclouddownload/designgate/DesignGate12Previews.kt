package com.codex.soundclouddownload.designgate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Isolated Design Gate 1.2 previews (debug-only, does not affect production UI).
 * All accent colors flow through [DesignGatePalette.accentPrimary] / [DesignGatePalette.onAccent]
 * so the accent palette can be swapped in one place.
 */
data class DesignGatePalette(
    val bgPrimary: Color,
    val surfaceElevated: Color,
    val surfaceFloating: Color,
    val accentPrimary: Color,
    val onAccent: Color,
    val accentMuted: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val error: Color,
    val success: Color,
    val scrimOverlay: Color,
)

private val DarkGatePalette = DesignGatePalette(
    bgPrimary = Color(0xFF0B0B0F),
    surfaceElevated = Color(0xFF15151C),
    surfaceFloating = Color(0xEB1C1C26),
    accentPrimary = Color(0xFFFF6B2C),
    onAccent = Color(0xFF111115),
    accentMuted = Color(0x29FF6B2C),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFFA0A0AC),
    error = Color(0xFFFF5A65),
    success = Color(0xFF2BD97F),
    scrimOverlay = Color(0x9E000000),
)

private val LightGatePalette = DesignGatePalette(
    bgPrimary = Color(0xFFF7F7FA),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceFloating = Color(0xF0FFFFFF),
    accentPrimary = Color(0xFFE55317),
    onAccent = Color(0xFFFFFFFF),
    accentMuted = Color(0x1FE55317),
    textPrimary = Color(0xFF121216),
    textSecondary = Color(0xFF5E5E6B),
    error = Color(0xFFC62828),
    success = Color(0xFF1B873F),
    scrimOverlay = Color(0x73000000),
)

private val MintGatePalette = DesignGatePalette(
    bgPrimary = Color(0xFFF2FBF8),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceFloating = Color(0xF0F4FFFB),
    accentPrimary = Color(0xFF009E73),
    onAccent = Color(0xFFFFFFFF),
    accentMuted = Color(0x24009E73),
    textPrimary = Color(0xFF0F1F1A),
    textSecondary = Color(0xFF4A665E),
    error = Color(0xFFC62828),
    success = Color(0xFF009E73),
    scrimOverlay = Color(0x7A0A1A15),
)

@Composable
private fun HomeSearchGateMock(palette: DesignGatePalette, isRu: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgPrimary)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = if (isRu) "СаунДо" else "SounDo",
                color = palette.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceElevated),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillChip(if (isRu) "Поиск" else "Search", selected = true, palette = palette)
            PillChip(if (isRu) "Ссылка" else "Link", selected = false, palette = palette)
        }

        Surface(
            color = palette.surfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isRu) "Трек, исполнитель или ссылка…" else "Track, artist, or link…",
                    color = palette.textSecondary,
                    fontSize = 14.sp,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentPrimary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isRu) "Найти трек" else "Find track",
                        color = palette.onAccent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Download state card
        Surface(
            color = palette.surfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isRu) "Скачивание плейлиста (4/12)" else "Downloading playlist (4/12)",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Medium,
                )
                LinearProgressIndicator(
                    progress = { 0.35f },
                    color = palette.accentPrimary,
                    trackColor = palette.accentMuted,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                )
            }
        }

        Spacer(Modifier.weight(1f))
        FloatingNavMock(palette, isRu)
    }
}

@Composable
private fun FullPlayerGateMock(palette: DesignGatePalette, useWaveform: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(palette.accentMuted, palette.bgPrimary, palette.bgPrimary),
                ),
            )
            .padding(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.textSecondary.copy(alpha = 0.4f)),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.accentPrimary.copy(alpha = 0.35f), RoundedCornerShape(20.dp)),
            )

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Midnight Echoes", color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Artist Name", color = palette.textSecondary, fontSize = 14.sp)
            }

            if (useWaveform) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val peaks = listOf(0.3f, 0.6f, 0.9f, 0.5f, 0.8f, 0.4f, 0.7f, 0.95f, 0.6f, 0.3f, 0.5f, 0.8f)
                    peaks.forEachIndexed { idx, p ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(p)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (idx < 6) palette.accentPrimary else palette.textSecondary.copy(alpha = 0.28f)),
                        )
                    }
                }
            } else {
                LinearProgressIndicator(
                    progress = { 0.5f },
                    color = palette.accentPrimary,
                    trackColor = palette.textSecondary.copy(alpha = 0.25f),
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(palette.surfaceElevated))
                Box(Modifier.size(56.dp).clip(CircleShape).background(palette.accentPrimary))
                Box(Modifier.size(40.dp).clip(CircleShape).background(palette.surfaceElevated))
            }
        }
    }
}

@Composable
private fun PillChip(label: String, selected: Boolean, palette: DesignGatePalette) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) palette.accentPrimary else palette.surfaceElevated)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = if (selected) palette.onAccent else palette.textSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FloatingNavMock(palette: DesignGatePalette, isRu: Boolean) {
    Surface(
        color = palette.surfaceFloating,
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier.fillMaxWidth().height(58.dp),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (isRu) "Скачать" else "Download", color = palette.accentPrimary, fontWeight = FontWeight.SemiBold)
            Text(if (isRu) "Файлы" else "Files", color = palette.textSecondary)
        }
    }
}

@Preview(name = "Home Dark RU", widthDp = 360, heightDp = 720, showBackground = true)
@Composable
private fun PreviewHomeDarkRu() = HomeSearchGateMock(DarkGatePalette, isRu = true)

@Preview(name = "Home Light EN", widthDp = 360, heightDp = 720, showBackground = true)
@Composable
private fun PreviewHomeLightEn() = HomeSearchGateMock(LightGatePalette, isRu = false)

@Preview(name = "Home Mint RU", widthDp = 360, heightDp = 720, showBackground = true)
@Composable
private fun PreviewHomeMintRu() = HomeSearchGateMock(MintGatePalette, isRu = true)

@Preview(name = "Full Player Waveform", widthDp = 360, heightDp = 720, showBackground = true)
@Composable
private fun PreviewFullPlayerWaveform() = FullPlayerGateMock(DarkGatePalette, useWaveform = true)

@Preview(name = "Full Player SeekBar Fallback", widthDp = 360, heightDp = 720, showBackground = true)
@Composable
private fun PreviewFullPlayerFallback() = FullPlayerGateMock(DarkGatePalette, useWaveform = false)
