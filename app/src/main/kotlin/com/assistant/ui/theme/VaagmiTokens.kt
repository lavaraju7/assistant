package com.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Colours Material 3 has no slot for (DESIGN-SPEC.md 2.1). Screens read them through
 * [VaagmiTokens.colors], never as literals.
 */
@Immutable
data class VaagmiColors(
    /** Border of a secondary (outlined) button; decorative, the label identifies the button. */
    val buttonOutline: Color,
    /** The primary button while pressed. */
    val primaryPressed: Color,
    /** The overline on the charcoal takeaway panel. */
    val onInverseLabel: Color,
    /** The navigation rail and bottom bar. */
    val rail: Color,
    /** Disabled labels: held to 3:1 although WCAG exempts them. */
    val disabledText: Color,
)

internal val LightVaagmiColors = VaagmiColors(
    buttonOutline = Color(0xFFD9D0C4),
    primaryPressed = Color(0xFF8F3220),
    onInverseLabel = Color(0xFFF4B6A6),
    rail = Color(0xFFF4EFE7),
    disabledText = Color(0xFF8C8479),
)

internal val DarkVaagmiColors = VaagmiColors(
    buttonOutline = Color(0xFF4A443E),
    primaryPressed = Color(0xFFE07A61),
    onInverseLabel = Color(0xFF8F3220),
    rail = Color(0xFF201D1A),
    disabledText = Color(0xFF7D756C),
)

internal val LocalVaagmiColors = staticCompositionLocalOf { LightVaagmiColors }

/** Sizes from DESIGN-SPEC.md 2.4: one place for every spacing, radius and control size. */
object VaagmiTokens {
    val colors: VaagmiColors
        @Composable @ReadOnlyComposable get() = LocalVaagmiColors.current

    // Spacing scale (4 dp base).
    val Space1 = 4.dp
    val Space2 = 8.dp
    val Space3 = 12.dp
    val Space4 = 16.dp
    val Space5 = 20.dp
    val Space6 = 24.dp
    val Space8 = 32.dp
    val Space10 = 40.dp

    // Shapes.
    val CardRadius = 20.dp
    val ControlRadius = 12.dp
    val TagRadius = 8.dp
    val BorderWidth = 1.dp
    val FocusBorderWidth = 2.dp

    // Controls.
    val ButtonHeight = 48.dp
    val CompactButtonHeight = 40.dp
    val MinTouchTarget = 48.dp
    val RecordButton = 72.dp
    val SecondaryRoundButton = 56.dp

    // Icons and marks.
    val IconNav = 24.dp
    val IconInline = 20.dp
    val IconSmall = 16.dp
    val StatusDot = 8.dp
    val StepTrack = 6.dp
    val TargetTrack = 8.dp
    val MarkerWidth = 4.dp
    val MarkerHeight = 16.dp

    // Navigation.
    val HeaderHeight = 56.dp
    val RailWidth = 96.dp
    val BottomBarHeight = 72.dp
    val NavPillWidth = 56.dp
    val NavPillHeight = 32.dp
    val ProfileControl = 40.dp

    /** Card padding by window class: expanded 24 dp, compact 16 dp. */
    fun cardPadding(compact: Boolean) = if (compact) Space4 else Space6
}

/** Shorthand for the measured accent (teal) and the AI accent (coral), so call sites read as meaning. */
object EvidenceColors {
    val measured: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.secondary
    val measuredContainer: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.secondaryContainer
    val onMeasuredContainer: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSecondaryContainer
    val ai: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
    val aiContainer: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primaryContainer
    val onAiContainer: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onPrimaryContainer
}
