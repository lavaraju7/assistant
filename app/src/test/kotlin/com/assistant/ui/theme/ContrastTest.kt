package com.assistant.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Text and its background must reach WCAG AA (4.5 to 1) in both themes (PLAN.md U5e). The pairs
 * are the ones the app draws text on: body and secondary text on each surface, text on each
 * accent, and accent-coloured headings on the plain surface.
 */
class ContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun pairs(c: ColorScheme): Map<String, Pair<Color, Color>> = mapOf(
        "text on background" to (c.onBackground to c.background),
        "text on surface" to (c.onSurface to c.surface),
        "secondary text on surface" to (c.onSurfaceVariant to c.surface),
        "secondary text on surface variant" to (c.onSurfaceVariant to c.surfaceVariant),
        "secondary text on background" to (c.onSurfaceVariant to c.background),
        "text on a raised surface" to (c.onSurface to c.surfaceContainerHigh),
        "secondary text on a raised surface" to (c.onSurfaceVariant to c.surfaceContainerHigh),
        "text on primary" to (c.onPrimary to c.primary),
        "text on primary container" to (c.onPrimaryContainer to c.primaryContainer),
        "text on secondary" to (c.onSecondary to c.secondary),
        "text on secondary container" to (c.onSecondaryContainer to c.secondaryContainer),
        "text on tertiary" to (c.onTertiary to c.tertiary),
        "primary heading on surface" to (c.primary to c.surface),
        "primary heading on background" to (c.primary to c.background),
        "secondary accent on surface" to (c.secondary to c.surface),
        "error text on surface" to (c.error to c.surface),
        "text on error" to (c.onError to c.error)
    )

    private fun failures(name: String, c: ColorScheme) =
        pairs(c).filter { (_, p) -> ratio(p.first, p.second) < 4.5 }
            .map { (label, p) -> "$name: $label is %.2f to 1".format(ratio(p.first, p.second)) }

    @Test
    fun lightThemeTextIsReadable() {
        val bad = failures("light", LightColors)
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun darkThemeTextIsReadable() {
        val bad = failures("dark", DarkColors)
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    private fun statusFailures(name: String, status: StatusPalette, surface: Color): List<String> {
        val pairs = mapOf(
            "good on surface" to (status.good to surface),
            "caution on surface" to (status.caution to surface),
            "bad on surface" to (status.bad to surface),
            "ink on good" to (inkOn(status.goodContainer) to status.goodContainer),
            "ink on caution" to (inkOn(status.cautionContainer) to status.cautionContainer),
            "ink on bad" to (inkOn(status.badContainer) to status.badContainer),
            "caution on its container" to (status.caution to status.cautionContainer)
        )
        return pairs.filter { (_, p) -> ratio(p.first, p.second) < 4.5 }
            .map { (label, p) -> "$name: $label is %.2f to 1".format(ratio(p.first, p.second)) }
    }

    @Test
    fun statusColoursAreReadableOnTheirThemesSurfaces() {
        val bad = statusFailures("light", LightStatus, LightColors.surface) +
            statusFailures("dark", DarkStatus, DarkColors.surface) +
            statusFailures("light on surface variant", LightStatus, LightColors.surfaceVariant) +
            statusFailures("dark on surface variant", DarkStatus, DarkColors.surfaceVariant)
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
