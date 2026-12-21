package com.assistant.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.assistant.ui.theme.VaagmiTokens

/**
 * The redesign's card (DESIGN-SPEC.md 2.4: flat, bordered, no shadow) with Material's own card
 * parameters, so a screen's existing content goes inside unchanged. New screens use [VCard], which
 * also pads and spaces its content.
 */
@Composable
fun FlatCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    colors: CardColors = flatCardColors(),
    content: @Composable ColumnScope.() -> Unit
) = Card(modifier = modifier, shape = shape, colors = colors, border = flatCardBorder(), content = content)

/** The same card as one tap target. */
@Composable
fun FlatCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    colors: CardColors = flatCardColors(),
    content: @Composable ColumnScope.() -> Unit
) = Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, border = flatCardBorder(), content = content)

@Composable
private fun flatCardColors(): CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)

/** Decorative: a card is told apart by its content, never by this line alone (DESIGN-SPEC.md 2.2). */
@Composable
private fun flatCardBorder() = BorderStroke(VaagmiTokens.BorderWidth, MaterialTheme.colorScheme.outlineVariant)
