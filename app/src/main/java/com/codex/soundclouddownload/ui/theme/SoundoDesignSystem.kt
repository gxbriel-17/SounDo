package com.gxbriel.soundo.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gxbriel.soundo.R

// ─────────────────────────────────────────────────────────────────────────────
// Motion
// ─────────────────────────────────────────────────────────────────────────────
object SoundoMotion {
    const val FastMillis: Int = 120
    const val NormalMillis: Int = 200
    const val EmphasisMillis: Int = 280
    const val AtmosphericMillis: Int = 450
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
    val PlayerSpring: AnimationSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 420f)
    val FluidPillSpring: AnimationSpec<Dp> = spring(dampingRatio = 0.78f, stiffness = 480f)
    val FluidPillFloatSpring: AnimationSpec<Float> = spring(dampingRatio = 0.78f, stiffness = 480f)
}

// ─────────────────────────────────────────────────────────────────────────────
// Spacing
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
    val button: Dp = 14.dp
    val card: Dp = 16.dp
    val medium: Dp = 18.dp
    val artwork: Dp = 20.dp
    val large: Dp = 24.dp
    val sheet: Dp = 28.dp
    val pill: Dp = 999.dp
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
    val miniPlayer: Dp = 64.dp
}

// ─────────────────────────────────────────────────────────────────────────────
// Central Accent Tokens (swap here to re-theme accents globally)
// ─────────────────────────────────────────────────────────────────────────────
private object SoundoAccentTokens {
    val darkPrimary = Color(0xFFFF6B2C)
    val darkOnPrimary = Color(0xFF111115) // 6.63:1 WCAG AA
    val darkPrimaryContainer = Color(0xFF4A1B00)
    val darkOnPrimaryContainer = Color(0xFFFFDDCF)

    val lightPrimary = Color(0xFFC8400C)
    val lightOnPrimary = Color(0xFFFFFFFF) // 5.01:1 WCAG AA
    val lightPrimaryContainer = Color(0xFFFFE3D7)
    val lightOnPrimaryContainer = Color(0xFF7C2200)

    val mintPrimary = Color(0xFF007A58)
    val mintOnPrimary = Color(0xFFFFFFFF) // 5.35:1 WCAG AA
    val mintPrimaryContainer = Color(0xFFCFF7EA)
    val mintOnPrimaryContainer = Color(0xFF004D39)
}

// ─────────────────────────────────────────────────────────────────────────────
// Color Schemes
// ─────────────────────────────────────────────────────────────────────────────
val SoundoLightColorScheme = lightColorScheme(
    background = Color(0xFFF7F7FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF0F0F5),
    surfaceDim = Color(0xFFE5E5EC),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7FA),
    surfaceContainer = Color(0xFFF0F0F5),
    surfaceContainerHigh = Color(0xFFE5E5EC),
    surfaceContainerHighest = Color(0xFFDADAE3),
    surfaceTint = SoundoAccentTokens.lightPrimary,

    primary = SoundoAccentTokens.lightPrimary,
    onPrimary = SoundoAccentTokens.lightOnPrimary,
    primaryContainer = SoundoAccentTokens.lightPrimaryContainer,
    onPrimaryContainer = SoundoAccentTokens.lightOnPrimaryContainer,

    onBackground = Color(0xFF121216),
    onSurface = Color(0xFF121216),
    onSurfaceVariant = Color(0xFF5E5E6B),

    outline = Color(0xFFD7D7E0),
    outlineVariant = Color(0xFFE8E8EF),

    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDE8E9),
    onErrorContainer = Color(0xFF801018),
)

val SoundoMintColorScheme = lightColorScheme(
    background = Color(0xFFF2FBF8),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE7F4EF),
    surfaceDim = Color(0xFFD8EEE6),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2FBF8),
    surfaceContainer = Color(0xFFE7F4EF),
    surfaceContainerHigh = Color(0xFFD8EEE6),
    surfaceContainerHighest = Color(0xFFCBE2D9),
    surfaceTint = SoundoAccentTokens.mintPrimary,

    primary = SoundoAccentTokens.mintPrimary,
    onPrimary = SoundoAccentTokens.mintOnPrimary,
    primaryContainer = SoundoAccentTokens.mintPrimaryContainer,
    onPrimaryContainer = SoundoAccentTokens.mintOnPrimaryContainer,

    onBackground = Color(0xFF0F1F1A),
    onSurface = Color(0xFF0F1F1A),
    onSurfaceVariant = Color(0xFF4A665E),

    outline = Color(0xFFCDE2DB),
    outlineVariant = Color(0xFFD8EEE6),

    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDE8E9),
    onErrorContainer = Color(0xFF801018),
)

val SoundoDarkColorScheme = darkColorScheme(
    background = Color(0xFF0B0B0F),
    surface = Color(0xFF14141A),
    surfaceVariant = Color(0xFF1C1C24),
    surfaceDim = Color(0xFF14141A),
    surfaceBright = Color(0xFF33333E),
    surfaceContainerLowest = Color(0xFF0B0B0F),
    surfaceContainerLow = Color(0xFF14141A),
    surfaceContainer = Color(0xFF1C1C24),
    surfaceContainerHigh = Color(0xFF24242E),
    surfaceContainerHighest = Color(0xFF2E2E3A),
    surfaceTint = SoundoAccentTokens.darkPrimary,

    primary = SoundoAccentTokens.darkPrimary,
    onPrimary = SoundoAccentTokens.darkOnPrimary,
    primaryContainer = SoundoAccentTokens.darkPrimaryContainer,
    onPrimaryContainer = SoundoAccentTokens.darkOnPrimaryContainer,

    onBackground = Color(0xFFF5F5F7),
    onSurface = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFFA0A0AC),

    outline = Color(0xFF2D2D38),
    outlineVariant = Color(0xFF22222C),

    error = Color(0xFFFF5A65),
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
    val surfaceFloating: Color @Composable get() =
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (isDarkTheme()) 0.92f else 0.94f)
    val sheetBackground: Color @Composable get() = MaterialTheme.colorScheme.surface
    val scrimOverlay: Color @Composable get() =
        if (isDarkTheme()) Color(0x9E000000) else Color(0x73000000)

    // Accent (all derived from MaterialTheme.colorScheme.primary for 1-point swap)
    val primary: Color @Composable get() = MaterialTheme.colorScheme.primary
    val primaryBright: Color @Composable get() = MaterialTheme.colorScheme.primary
    val primaryPressed: Color @Composable get() =
        lerp(MaterialTheme.colorScheme.primary, Color.Black, 0.14f)
    val primaryContainer: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val onPrimary: Color @Composable get() = MaterialTheme.colorScheme.onPrimary

    // Selected / Disabled / Focus
    val selectedFormatBackground: Color @Composable get() =
        MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkTheme()) 0.16f else 0.12f)
    val selectedFormatBorder: Color @Composable get() =
        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val disabledContainer: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
    val disabledContent: Color @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val focusRing: Color @Composable get() = MaterialTheme.colorScheme.primary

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
    val success: Color @Composable get() = if (isDarkTheme()) Color(0xFF2BD97F) else Color(0xFF1B873F)
    val successContainer: Color @Composable get() = if (isDarkTheme()) Color(0xFF163328) else Color(0xFFE2F7EB)
    val error: Color @Composable get() = MaterialTheme.colorScheme.error
    val errorContainer: Color @Composable get() = MaterialTheme.colorScheme.errorContainer

    // Segmented control
    val segmentedContainer: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
    val segmentedSelectedPill: Color @Composable get() = MaterialTheme.colorScheme.surface
    val segmentedSelectedText: Color @Composable get() = MaterialTheme.colorScheme.onSurface
    val segmentedUnselectedText: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

    // Bottom nav
    val bottomNavContainer: Color @Composable get() = surfaceFloating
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
// Typography (change headingFontFamily in one place to swap heading typeface)
// ─────────────────────────────────────────────────────────────────────────────
val GeologicaFontFamily: FontFamily = FontFamily(
    Font(R.font.geologica_medium, FontWeight.Medium),
    Font(R.font.geologica_semibold, FontWeight.SemiBold),
    Font(R.font.geologica_bold, FontWeight.Bold),
    Font(R.font.geologica_extrabold, FontWeight.ExtraBold),
)

object SoundoTypography {
    val headingFontFamily: FontFamily = GeologicaFontFamily
    val bodyFontFamily: FontFamily = FontFamily.SansSerif

    val screenTitle = TextStyle(
        fontFamily = headingFontFamily,
        fontSize = 26.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp,
        lineHeight = 32.sp,
    )
    val playerTitle = TextStyle(
        fontFamily = headingFontFamily,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        lineHeight = 28.sp,
    )
    val playerArtist = TextStyle(
        fontFamily = bodyFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.1).sp,
        lineHeight = 20.sp,
    )
    val sectionTitle = TextStyle(
        fontFamily = headingFontFamily,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    )
    val cardTitle = TextStyle(
        fontFamily = headingFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp,
    )
    val body = TextStyle(
        fontFamily = bodyFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 19.sp,
    )
    val bodySmall = TextStyle(
        fontFamily = bodyFontFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 17.sp,
    )
    val caption = TextStyle(
        fontFamily = bodyFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
    )
    val meta = TextStyle(
        fontFamily = bodyFontFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 15.sp,
    )
}
