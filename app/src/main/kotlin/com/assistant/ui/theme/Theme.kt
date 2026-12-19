package com.assistant.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Plum brand: deep plum ground, pink as the action colour, peach as the warm second accent.
 * Primaries are darkened in light mode and lightened in dark mode so text on them stays legible.
 */
private val Plum = Color(0xFF3B1740)
private val Pink = Color(0xFFE0569B)
private val Peach = Color(0xFFFFB49A)

internal val LightColors = lightColorScheme(
    primary = Color(0xFF9C2F6B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9E6),
    onPrimaryContainer = Color(0xFF3E0025),
    secondary = Color(0xFFA4482F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBCF),
    onSecondaryContainer = Color(0xFF3A0B00),
    tertiary = Plum,
    onTertiary = Color.White,
    background = Color(0xFFFBF1EF),
    onBackground = Color(0xFF221822),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF221822),
    surfaceVariant = Color(0xFFF2E2E6),
    onSurfaceVariant = Color(0xFF574350),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFDF5F3),
    surfaceContainer = Color(0xFFF8EBEC),
    surfaceContainerHigh = Color(0xFFF3E4E7),
    surfaceContainerHighest = Color(0xFFEEDDE2),
    outline = Color(0xFF8A7282),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB0CF),
    onPrimary = Color(0xFF4A0E2E),
    primaryContainer = Color(0xFF6E1F4C),
    onPrimaryContainer = Color(0xFFFFD9E6),
    secondary = Peach,
    onSecondary = Color(0xFF4A1B0C),
    secondaryContainer = Color(0xFF6B2D1A),
    onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Pink,
    // White on this pink is 3.5 to 1; dark plum is above 5 to 1 (ContrastTest).
    onTertiary = Color(0xFF3E0025),
    background = Color(0xFF1A0F1C),
    onBackground = Color(0xFFF1DEE6),
    surface = Color(0xFF1F1321),
    onSurface = Color(0xFFF1DEE6),
    surfaceVariant = Color(0xFF3A2A3D),
    onSurfaceVariant = Color(0xFFD8C0CD),
    surfaceContainerLowest = Color(0xFF150B17),
    surfaceContainerLow = Color(0xFF221525),
    surfaceContainer = Color(0xFF28192B),
    surfaceContainerHigh = Color(0xFF312234),
    surfaceContainerHighest = Color(0xFF3C2C3F),
    outline = Color(0xFFA08A98),
)

private val AssistantShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun AssistantTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(colorScheme = colors, shapes = AssistantShapes, content = content)
}
