package com.assistant.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Exactly two fixed accent gradients, independent of light/dark mode — deliberately few so
 * the palette stays rich rather than scattered. [brand] is the dominant plum gradient, used
 * for most headers and badges. [accent] (plum into pink) is reserved for AI/interview-specific
 * emphasis only.
 */
object AssistantGradients {
    val brand = Brush.linearGradient(listOf(Color(0xFF3B1740), Color(0xFF6B2460)))
    val accent = Brush.linearGradient(listOf(Color(0xFF5A1E4F), Color(0xFFC2427F)))
}
