package com.assistant.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/**
 * The Vaagmi palette: warm, quiet, and honest about evidence (docs/ux/DESIGN-SPEC.md section 2,
 * decision 122). Coral is the primary action and the AI-opinion accent; teal is measured values
 * and progress. Every text pair is pinned in ContrastTest.
 */
internal val LightColors = lightColorScheme(
    primary = Color(0xFFB8432C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE6DF),
    onPrimaryContainer = Color(0xFF8F3220),
    secondary = Color(0xFF2B7570),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0EFEC),
    onSecondaryContainer = Color(0xFF1E5753),
    tertiary = Color(0xFF1E5753),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0EFEC),
    onTertiaryContainer = Color(0xFF1E5753),
    background = Color(0xFFFAF7F2),
    onBackground = Color(0xFF1F1D1B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F1D1B),
    surfaceVariant = Color(0xFFF1ECE4),
    onSurfaceVariant = Color(0xFF5E5850),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4EFE7),
    surfaceContainer = Color(0xFFF1ECE4),
    surfaceContainerHigh = Color(0xFFEBE5DC),
    surfaceContainerHighest = Color(0xFFE5DED3),
    inverseSurface = Color(0xFF1F1D1B),
    inverseOnSurface = Color(0xFFFAF7F2),
    inversePrimary = Color(0xFFF0957E),
    outline = Color(0xFF8C8479),
    outlineVariant = Color(0xFFE8E1D7),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFF0957E),
    onPrimary = Color(0xFF2A0E06),
    primaryContainer = Color(0xFF4A241B),
    onPrimaryContainer = Color(0xFFFFC9BA),
    secondary = Color(0xFF7FC7BF),
    onSecondary = Color(0xFF0E2E2B),
    secondaryContainer = Color(0xFF173C39),
    onSecondaryContainer = Color(0xFFB5E3DD),
    tertiary = Color(0xFFB5E3DD),
    onTertiary = Color(0xFF0E2E2B),
    tertiaryContainer = Color(0xFF173C39),
    onTertiaryContainer = Color(0xFFB5E3DD),
    background = Color(0xFF1A1816),
    onBackground = Color(0xFFF3EEE7),
    surface = Color(0xFF23201D),
    onSurface = Color(0xFFF3EEE7),
    surfaceVariant = Color(0xFF2E2A26),
    onSurfaceVariant = Color(0xFFBDB4A9),
    surfaceContainerLowest = Color(0xFF151311),
    surfaceContainerLow = Color(0xFF201D1A),
    surfaceContainer = Color(0xFF2E2A26),
    surfaceContainerHigh = Color(0xFF36312C),
    surfaceContainerHighest = Color(0xFF3F3934),
    inverseSurface = Color(0xFFF3EEE7),
    inverseOnSurface = Color(0xFF1A1816),
    inversePrimary = Color(0xFFB8432C),
    outline = Color(0xFF8A8177),
    outlineVariant = Color(0xFF3A3530),
)

/** Card 20 dp, inner panel and button 12 dp, small tag 8 dp (DESIGN-SPEC.md 2.4). */
private val AssistantShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(VaagmiTokens.CardRadius),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AssistantTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    SystemWindow(darkTheme, colors.background)
    CompositionLocalProvider(LocalVaagmiColors provides if (darkTheme) DarkVaagmiColors else LightVaagmiColors) {
        MaterialTheme(colorScheme = colors, typography = VaagmiTypography, shapes = AssistantShapes, content = content)
    }
}

/**
 * The window follows the app's own theme, not the device's. The status and navigation bar icons would
 * otherwise stay white on paper for a light app on a dark device, and the window background, which shows
 * behind a screen while it animates in or out, would keep the colour the manifest theme gave it.
 */
@Composable
private fun SystemWindow(darkTheme: Boolean, background: Color) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
        val controls = WindowCompat.getInsetsController(window, view)
        controls.isAppearanceLightStatusBars = !darkTheme
        controls.isAppearanceLightNavigationBars = !darkTheme
    }
}
