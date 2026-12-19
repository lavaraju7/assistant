package com.assistant.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * The two header brushes that screens not yet restyled still draw (decision 122). The redesign is
 * flat, so both are close to solid: [brand] is the charcoal of the takeaway panel and [accent] is
 * coral for AI-specific emphasis. Screens drop them as they move to the new components (PLAN.md V2).
 */
object AssistantGradients {
    val brand = Brush.linearGradient(listOf(Color(0xFF1F1D1B), Color(0xFF2E2A26)))
    val accent = Brush.linearGradient(listOf(Color(0xFF8F3220), Color(0xFFB8432C)))
}
