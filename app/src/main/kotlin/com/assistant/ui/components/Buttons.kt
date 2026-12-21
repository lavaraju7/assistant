package com.assistant.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.assistant.ui.theme.VaagmiTokens

/*
 * The one definition of how a button looks (DESIGN-SPEC.md 2.4): the control radius, the 48 dp minimum
 * height that is also the touch target, and the filled and outlined colours. [PrimaryButton] and
 * [SecondaryButton] are built on these; a screen that needs a button with its own content, such as a
 * dialog action or a destructive one, uses these directly instead of Material's Button, which would
 * draw a pill 40 dp tall. Text buttons are left as Material draws them.
 */

/** A filled button. Pass [colors] only for a deliberate exception such as a destructive action. */
@Composable
fun VButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(VaagmiTokens.ControlRadius),
    colors: ButtonColors = vButtonColors(),
    content: @Composable RowScope.() -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = VaagmiTokens.ButtonHeight),
        enabled = enabled,
        shape = shape,
        colors = colors,
        content = content
    )
}

/** An outlined button: a surface fill and the design's button outline. */
@Composable
fun VOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(VaagmiTokens.ControlRadius),
    colors: ButtonColors = vOutlinedButtonColors(),
    border: BorderStroke? = vOutlinedButtonBorder(),
    content: @Composable RowScope.() -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = VaagmiTokens.ButtonHeight),
        enabled = enabled,
        shape = shape,
        colors = colors,
        border = border,
        content = content
    )
}

@Composable
fun vButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContentColor = VaagmiTokens.colors.disabledText
)

@Composable
fun vOutlinedButtonColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    disabledContentColor = VaagmiTokens.colors.disabledText
)

@Composable
fun vOutlinedButtonBorder(): BorderStroke = BorderStroke(VaagmiTokens.BorderWidth, VaagmiTokens.colors.buttonOutline)
