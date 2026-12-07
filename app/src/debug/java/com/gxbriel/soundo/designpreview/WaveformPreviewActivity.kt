package com.gxbriel.soundo.designpreview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gxbriel.soundo.ui.theme.SoundoDarkColorScheme
import com.gxbriel.soundo.ui.components.SoundoWaveform
import com.gxbriel.soundo.ui.components.WaveformPeaks
import com.gxbriel.soundo.waveform.WaveformData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PreviewProgress = 0.48f

class WaveformPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = SoundoDarkColorScheme) {
                WaveformPreviewScreen()
            }
        }
    }
}
@Composable
private fun WaveformPreviewScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var peaks by remember { mutableStateOf<WaveformPeaks?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    val progressState = rememberUpdatedState(PreviewProgress)

    LaunchedEffect(Unit) {
        peaks = withContext(Dispatchers.IO) {
            val parsed = context.assets.open("waveform_flume_say_it.json").bufferedReader().use { reader ->
                WaveformData.parse(reader.readText())
            }
            parsed?.let(WaveformPeaks::copyOf)
        }
        loadFailed = peaks == null
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {}) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.4.sp)
                    Text("SOUNDCLOUD", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.1.sp)
                }
                IconButton(onClick = {}) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue") }
            }

            Box(
                Modifier.fillMaxWidth().weight(1f).padding(vertical = 28.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3B1832), Color(0xFFEC6B3B), Color(0xFF101A29)))),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color(0x33FFB17C), radius = size.minDimension * 0.33f, center = Offset(size.width * 0.72f, size.height * 0.26f))
                    drawCircle(Color(0x44331D4B), radius = size.minDimension * 0.40f, center = Offset(size.width * 0.22f, size.height * 0.78f))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("FLUME", fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 5.sp, color = Color.White)
                    Text("SAY IT", fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 3.sp, color = Color.White.copy(alpha = 0.82f))
                }
                Text("REAL TRACK", Modifier.align(Alignment.BottomEnd).padding(14.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.76f), letterSpacing = 1.sp)
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Say It", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("Flume · Tove Lo", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {}) { Icon(Icons.Rounded.FavoriteBorder, contentDescription = "Favorite", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                IconButton(onClick = {}) { Icon(Icons.Rounded.MoreHoriz, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }

            Spacer(Modifier.height(18.dp))
            if (peaks != null) {
                SoundoWaveform(peaks!!, progressState, Modifier.fillMaxWidth().height(54.dp))
            } else {
                Text(
                    if (loadFailed) "Не удалось загрузить реальные peaks" else "Загружаем waveform…",
                    Modifier.fillMaxWidth().height(54.dp).padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("2:06", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("4:22", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onSurface)
                Box(Modifier.size(68.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Pause, contentDescription = "Pause", modifier = Modifier.size(34.dp), tint = Color.White)
                }
                Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(12.dp))
            Text("01 · ОТДЕЛЬНЫЕ BARS", Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, letterSpacing = 1.2.sp)
        }
    }
}
