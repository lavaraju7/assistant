package com.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Colours for good, cautious and bad states that read well on the plain surface in both themes
 * (PLAN.md U5e). Colour is never the only signal: each is used beside words or an icon with a
 * description. [good], [caution] and [bad] are for text and icons on the surface; the containers
 * are for chip backgrounds, with [ink] drawn on them.
 */
data class StatusPalette(
    val good: Color,
    val caution: Color,
    val bad: Color,
    val goodContainer: Color,
    val cautionContainer: Color,
    val badContainer: Color,
    val ink: Color
)

internal val LightStatus = StatusPalette(
    good = Color(0xFF1B5E20),
    caution = Color(0xFF8A4B00),
    bad = Color(0xFFB3261F),
    goodContainer = Color(0xFFD4EDDA),
    cautionContainer = Color(0xFFFFF3CD),
    badContainer = Color(0xFFF8D7DA),
    ink = Color(0xFF1F1A1F)
)

internal val DarkStatus = StatusPalette(
    good = Color(0xFF81C784),
    caution = Color(0xFFFFB74D),
    bad = Color(0xFFFFB4AB),
    goodContainer = Color(0xFF1E3D24),
    cautionContainer = Color(0xFF4A3A12),
    badContainer = Color(0xFF5C1F24),
    ink = Color(0xFFF5EBF0)
)

/** The palette for the theme in use, found from the surface so a forced light or dark theme is followed. */
@Composable
fun statusColors(): StatusPalette =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) DarkStatus else LightStatus

/** Dark or light ink for text drawn on [container]. */
fun inkOn(container: Color): Color = if (container.luminance() > 0.4f) LightStatus.ink else DarkStatus.ink
