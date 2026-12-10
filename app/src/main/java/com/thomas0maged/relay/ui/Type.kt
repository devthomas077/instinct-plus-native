package com.thomas0maged.relay.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.R

/**
 * The app's own Arabic type.
 *
 * IBM Plex Sans Arabic, bundled rather than fetched: a font downloaded at runtime is a font that
 * is missing on a plane. The Latin side comes from the same family, which is the point of it being
 * a paired family: «Instinct» and «المقر» on one line sit on the same baseline at the same weight.
 *
 * Arabic is taller than Latin at the same size and its dots and marks need air above and below, so
 * every style carries a line height near 1.6x its size. Latin-tuned defaults (1.2-1.3x) are what
 * make Arabic read as cramped, and that is the single most visible thing in a screen full of text.
 */
val Arabic = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_semibold, FontWeight.SemiBold)
)

private fun style(size: Int, weight: FontWeight, lineHeight: Int, spacing: Double = 0.0) = TextStyle(
    fontFamily = Arabic,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = spacing.sp
)

/**
 * One scale, used everywhere. The sizes are the ones the screens already draw at, so this changes
 * the face and the breathing room rather than the layout.
 */
val AppTypography = Typography(
    displaySmall = style(30, FontWeight.SemiBold, 44),
    headlineMedium = style(24, FontWeight.SemiBold, 36),
    headlineSmall = style(20, FontWeight.SemiBold, 32),
    titleLarge = style(18, FontWeight.SemiBold, 30),
    titleMedium = style(16, FontWeight.Medium, 26),
    titleSmall = style(14, FontWeight.Medium, 24),
    bodyLarge = style(16, FontWeight.Normal, 26),
    bodyMedium = style(14, FontWeight.Normal, 24),
    bodySmall = style(12, FontWeight.Normal, 20),
    labelLarge = style(14, FontWeight.Medium, 22),
    labelMedium = style(12, FontWeight.Medium, 20),
    labelSmall = style(11, FontWeight.Medium, 18)
)
