package com.gxbriel.soundo.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ─────────────────────────────────────────────────────────────────────────────
// Motion
// ─────────────────────────────────────────────────────────────────────────────
object SoundoMotion {
    const val FastMillis: Int = 120
    const val NormalMillis: Int = 200
    const val EmphasisMillis: Int = 280
    const val PressScale: Float = 0.97f

    val FastFloatSpec: androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        tween(durationMillis = FastMillis, easing = FastOutSlowInEasing)
    val NormalFloatSpec: androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        tween(durationMillis = NormalMillis, easing = FastOutSlowInEasing)
    val NormalIntOffsetSpec: androidx.compose.animation.core.FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        tween(durationMillis = NormalMillis, easing = FastOutSlowInEasing)
    val DpNormalSpec: AnimationSpec<Dp> = tween(durationMillis = NormalMillis, easing = FastOutSlowInEasing)
    val ColorNormalSpec: AnimationSpec<Color> = tween(durationMillis = NormalMillis, easing = FastOutSlowInEasing)
    val SpringLow: AnimationSpec<Float> = spring(stiffness = Spring.StiffnessMediumLow)
    val PlayerSpring: AnimationSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 400f)
    val FluidPillSpring: AnimationSpec<Dp> = spring(dampingRatio = 0.78f, stiffness = 480f)
}

// ─────────────────────────────────────────────────────────────────────────────
// Spacing (identical scale to ЮтуДо)
// ─────────────────────────────────────────────────────────────────────────────
object SoundoSpacing {
    val xs: Dp = 4.dp
    val s: Dp = 8.dp
    val m: Dp = 10.dp
    val l: Dp = 14.dp
    val xl: Dp = 18.dp
    val xxl: Dp = 22.dp
    val huge: Dp = 30.dp

    val outerHorizontal: Dp = 18.dp
    val headerTopGap: Dp = 12.dp
    val headerToSegmentGap: Dp = 14.dp
    val sectionGap: Dp = 14.dp
}

// ─────────────────────────────────────────────────────────────────────────────
// Radius
// ─────────────────────────────────────────────────────────────────────────────
object SoundoRadius {
    val small: Dp = 12.dp
    val medium: Dp = 18.dp
    val large: Dp = 24.dp
    val artwork: Dp = 20.dp
}

// ─────────────────────────────────────────────────────────────────────────────
// Heights
// ─────────────────────────────────────────────────────────────────────────────
object SoundoHeight {
    val segmentedControl: Dp = 48.dp
    val textField: Dp = 56.dp
    val primaryButton: Dp = 56.dp
    val settingsButton: Dp = 44.dp
    val listItem: Dp = 72.dp
    val bottomBar: Dp = 64.dp
}

// ─────────────────────────────────────────────────────────────────────────────
// Color Schemes  (orange accent instead of ЮтуДо red)
// ─────────────────────────────────────────────────────────────────────────────
val SoundoLightColorScheme = lightColorScheme(
    background = Color(0xFFF6F2ED),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF0ECE7),
    surfaceDim = Color(0xFFE7E1DA),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2ED),
    surfaceContainer = Color(0xFFF0ECE7),
    surfaceContainerHigh = Color(0xFFE7E1DA),
    surfaceContainerHighest = Color(0xFFDED7D0),
    surfaceTint = Color(0xFFFF6B2C),

    primary = Color(0xFFFF6B2C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE3D7),
    onPrimaryContainer = Color(0xFF7C2200),

    onBackground = Color(0xFF17181B),
    onSurface = Color(0xFF17181B),
    onSurfaceVariant = Color(0xFF65615D),

    outline = Color(0xFFD7CFC8),
    outlineVariant = Color(0xFFE7E1DA),

    error = Color(0xFFD92D3A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDE8E9),
    onErrorContainer = Color(0xFF801018),
)

val SoundoMintColorScheme = lightColorScheme(
    background = Color(0xFFF4FAF8),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE7F4EF),
    surfaceDim = Color(0xFFD8EEE6),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4FAF8),
    surfaceContainer = Color(0xFFE7F4EF),
    surfaceContainerHigh = Color(0xFFD8EEE6),
    surfaceContainerHighest = Color(0xFFCBE2D9),
    surfaceTint = Color(0xFF00C896),

    primary = Color(0xFF00C896),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFF7EA),
    onPrimaryContainer = Color(0xFF004D39),

    onBackground = Color(0xFF101820),
    onSurface = Color(0xFF101820),
    onSurfaceVariant = Color(0xFF5E6B69),

    outline = Color(0xFFCDE2DB),
    outlineVariant = Color(0xFFD8EEE6),

    error = Color(0xFFD92D3A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDE8E9),
    onErrorContainer = Color(0xFF801018),
)

val SoundoDarkColorScheme = darkColorScheme(
    background = Color(0xFF0B0B0F),
    surface = Color(0xFF15151B),
    surfaceVariant = Color(0xFF1B1B22),
    surfaceDim = Color(0xFF15151B),
    surfaceBright = Color(0xFF33333E),
    surfaceContainerLowest = Color(0xFF0B0B0F),
    surfaceContainerLow = Color(0xFF15151B),
    surfaceContainer = Color(0xFF1B1B22),
    surfaceContainerHigh = Color(0xFF22222B),
    surfaceContainerHighest = Color(0xFF2C2C36),
    surfaceTint = Color(0xFFFF6B2C),

    primary = Color(0xFFFF6B2C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF4A1B00),
    onPrimaryContainer = Color(0xFFFFDDCF),

    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFB0B0BB),

    outline = Color(0xFF2F2F38),
    outlineVariant = Color(0xFF22222B),

    error = Color(0xFFFF6874),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF421519),
    onErrorContainer = Color(0xFFFFDADD),
)

@Composable
fun animateSoundoColorScheme(targetColorScheme: androidx.compose.material3.ColorScheme): androidx.compose.material3.ColorScheme {
    // Atomic theme changes avoid many simultaneous color animations and the
    // resulting jank on the library screen.
    return targetColorScheme
}

@Composable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background == SoundoDarkColorScheme.background

// ─────────────────────────────────────────────────────────────────────────────
// Color tokens (composable getters)
// ─────────────────────────────────────────────────────────────────────────────
object SoundoColors {
    // Backgrounds & surfaces
    val appBackground: Color @Composable get() = MaterialTheme.colorScheme.background
    val surface: Color @Composable get() = MaterialTheme.colorScheme.surface
    val surfaceElevated: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
    val surfaceStrong: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
    val sheetBackground: Color @Composable get() = MaterialTheme.colorScheme.surface

    // Accent
    val primary: Color @Composable get() = MaterialTheme.colorScheme.primary
    val primaryBright: Color @Composable get() = MaterialTheme.colorScheme.primary
    val primaryPressed: Color @Composable get() =
        if (isDarkTheme()) Color(0xFFE05C24) else Color(0xFFE05818)
    val primaryContainer: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val onPrimary: Color @Composable get() = MaterialTheme.colorScheme.onPrimary

    // Selected format row
    val selectedFormatBackground: Color @Composable get() =
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDarkTheme()) 0.5f else 0.35f)
    val selectedFormatBorder: Color @Composable get() =
        MaterialTheme.colorScheme.primary

    // Text
    val textPrimary: Color @Composable get() = MaterialTheme.colorScheme.onSurface
    val textSecondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val textMuted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    val textDisabled: Color @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)

    // Borders
    val outline: Color @Composable get() = MaterialTheme.colorScheme.outline
    val outlineFocused: Color @Composable get() = MaterialTheme.colorScheme.primary
    val outlineSubtle: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant

    // Semantic
    val success: Color @Composable get() = if (isDarkTheme()) Color(0xFF43C47A) else Color(0xFF168A4B)
    val successContainer: Color @Composable get() = if (isDarkTheme()) Color(0xFF163328) else Color(0xFFE2F7EB)
    val error: Color @Composable get() = MaterialTheme.colorScheme.error
    val errorContainer: Color @Composable get() = MaterialTheme.colorScheme.errorContainer

    // Segmented control
    val segmentedContainer: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
    val segmentedSelectedPill: Color @Composable get() = MaterialTheme.colorScheme.surface
    val segmentedSelectedText: Color @Composable get() = MaterialTheme.colorScheme.onSurface
    val segmentedUnselectedText: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

    // Bottom nav
    val bottomNavContainer: Color @Composable get() = MaterialTheme.colorScheme.surface
    val bottomNavSelectedPill: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val bottomNavSelectedText: Color @Composable get() = MaterialTheme.colorScheme.primary
    val bottomNavInactiveText: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

    // Settings button
    val settingsButtonContainer: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
    val settingsButtonIcon: Color @Composable get() = MaterialTheme.colorScheme.onSurface
    val settingsButtonPressed: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh

    // Input
    val inputBackground: Color @Composable get() = MaterialTheme.colorScheme.surface
    val inputPlaceholder: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val inputText: Color @Composable get() = MaterialTheme.colorScheme.onSurface
    val inputIconInactive: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val inputFocusedBorder: Color @Composable get() = MaterialTheme.colorScheme.primary
}

// ─────────────────────────────────────────────────────────────────────────────
// Typography (same scale as ЮтуДо)
// ─────────────────────────────────────────────────────────────────────────────
object SoundoTypography {
    val screenTitle = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    )
    val playerTitle = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        lineHeight = 26.sp,
    )
    val playerArtist = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.1).sp,
        lineHeight = 20.sp,
    )
    val sectionTitle = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    )
    val cardTitle = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp,
    )
    val body = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 18.sp,
    )
    val bodySmall = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp,
    )
    val caption = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
    )
    val meta = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 15.sp,
    )
}

