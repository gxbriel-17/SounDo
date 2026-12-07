package com.gxbriel.soundo.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gxbriel.soundo.R
import com.gxbriel.soundo.ui.theme.SoundoColors
import com.gxbriel.soundo.ui.theme.SoundoHaptics
import com.gxbriel.soundo.ui.theme.SoundoMotion
import com.gxbriel.soundo.ui.theme.SoundoSpacing
import com.gxbriel.soundo.ui.theme.SoundoTypography

/**
 * Lightweight GPU-cached atmospheric glow rising from the bottom edge.
 * Zero per-frame blur: uses a cached radial/vertical gradient brush.
 */
@Composable
fun SoundoAtmosphericBackdrop(
    glowIntensity: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val accent = SoundoColors.primary
    val bg = SoundoColors.appBackground
    val isDark = bg.luminance() < 0.25f
    val baseAlpha = (if (isDark) 0.34f else 0.14f) * glowIntensity.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val center = Offset(size.width * 0.5f, size.height * 1.04f)
                val radius = maxOf(size.width, size.height) * 0.72f
                val radial = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = baseAlpha),
                        accent.copy(alpha = baseAlpha * 0.42f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius.coerceAtLeast(1f),
                )
                onDrawBehind {
                    drawRect(color = bg)
                    if (baseAlpha > 0.005f) {
                        drawRect(brush = radial)
                    }
                }
            },
    )
}

@Composable
fun SoundoHeroHeader(
    onSettingsClick: () -> Unit,
    onProClick: () -> Unit,
    isPro: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val proDescription = stringResource(if (isPro) R.string.pro_active else R.string.pro_title)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) SoundoMotion.PressScale else 1f,
        animationSpec = SoundoMotion.NormalFloatSpec,
        label = "heroSettingsScale",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SoundoSpacing.outerHorizontal, vertical = SoundoSpacing.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SoundoBrandEqualizerMark(modifier = Modifier.size(24.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = SoundoTypography.sectionTitle.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = SoundoColors.textPrimary,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable {
                        SoundoHaptics.tap(view)
                        onProClick()
                    }
                    .semantics { contentDescription = proDescription }
                    .testTag("pro_header_button"),
                shape = RoundedCornerShape(22.dp),
                color = SoundoColors.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = if (isPro) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = SoundoColors.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text("PRO", style = SoundoTypography.meta.copy(fontWeight = FontWeight.Bold), color = SoundoColors.primary)
                }
            }
            IconButton(
                onClick = {
                    SoundoHaptics.tap(view)
                    onSettingsClick()
                },
                interactionSource = interactionSource,
                modifier = Modifier
                    .size(44.dp)
                    .scale(scale)
                    .testTag("settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.settings),
                    tint = SoundoColors.textSecondary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun SoundoBrandEqualizerMark(modifier: Modifier = Modifier) {
    val accent = SoundoColors.primary
    val secondary = accent.copy(alpha = 0.72f)
    Canvas(modifier = modifier) {
        val fractions = floatArrayOf(0.36f, 0.72f, 1.0f, 0.62f, 0.34f)
        val count = fractions.size
        val gap = size.width * 0.11f
        val barWidth = (size.width - gap * (count - 1)) / count
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
        for (i in 0 until count) {
            val h = size.height * fractions[i]
            val x = i * (barWidth + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(
                color = if (i == 2) accent else secondary,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = corner,
            )
        }
    }
}

@Composable
fun SoundoHeroIntro(modifier: Modifier = Modifier) {
    val prefix = stringResource(R.string.hero_title_prefix)
    val accent = stringResource(R.string.hero_title_accent)
    val primary = SoundoColors.primary
    val textPrimary = SoundoColors.textPrimary

    val titleAnnotated = remember(prefix, accent, primary, textPrimary) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = textPrimary)) { append(prefix) }
            withStyle(SpanStyle(color = primary)) { append(accent) }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = titleAnnotated,
            style = SoundoTypography.screenTitle.copy(
                fontSize = 36.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
            ),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.hero_subtitle),
            style = SoundoTypography.bodySmall.copy(fontSize = 15.sp),
            color = SoundoColors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SoundoHeroSearchCapsule(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val placeholder = stringResource(R.string.hero_search_placeholder)
    val searchLabel = stringResource(R.string.search_action)

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) SoundoColors.primary.copy(alpha = 0.72f) else SoundoColors.outlineSubtle,
        animationSpec = SoundoMotion.ColorNormalSpec,
        label = "heroCapsuleBorder",
    )

    val shape = remember { RoundedCornerShape(999.dp) }
    val primaryColor = SoundoColors.primary

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .border(BorderStroke(1.dp, borderColor), shape)
                .semantics { contentDescription = placeholder }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { focusRequester.requestFocus() },
                ),
            shape = shape,
            color = SoundoColors.surface.copy(alpha = 0.94f),
            shadowElevation = if (isFocused) 10.dp else 4.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (isFocused) primaryColor else SoundoColors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = SoundoTypography.body.copy(fontSize = 15.sp),
                            color = SoundoColors.inputPlaceholder,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("soundo_input_field")
                            .semantics(mergeDescendants = true) {
                                contentDescription = placeholder
                            },
                        textStyle = SoundoTypography.body.copy(
                            color = SoundoColors.inputText,
                            fontSize = 15.sp,
                        ),
                        cursorBrush = SolidColor(primaryColor),
                        keyboardOptions = KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = { onSubmit() },
                            onDone = { onSubmit() },
                            onGo = { onSubmit() },
                        ),
                        singleLine = true,
                        interactionSource = interactionSource,
                    )
                }
                if (value.isNotEmpty() && !loading) {
                    IconButton(
                        onClick = {
                            SoundoHaptics.tap(view)
                            onClear()
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.clear),
                            tint = SoundoColors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Surface(
                    onClick = {
                        if (!loading) {
                            SoundoHaptics.tap(view)
                            onSubmit()
                        }
                    },
                    shape = CircleShape,
                    color = primaryColor,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = searchLabel }
                        .testTag("btn_найти_трек"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = searchLabel,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SoundoPasteLinkChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable {
                SoundoHaptics.tap(view)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Link,
            contentDescription = null,
            tint = SoundoColors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(R.string.hero_paste_link),
            style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = SoundoColors.textSecondary,
        )
    }
}
