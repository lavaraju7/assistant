package com.assistant.ui.text

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownTest {

    @Test
    fun boldMarkersAreRemovedAndTheTextIsBold() {
        val result = ChatMarkdown.format("Use **STAR** here")
        assertEquals("Use STAR here", result.text)
        val bold = result.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("STAR", result.text.substring(bold.start, bold.end))
    }

    @Test
    fun italicAndCodeAreFormatted() {
        val result = ChatMarkdown.format("an *idea* and `code`")
        assertEquals("an idea and code", result.text)
        assertTrue(result.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test
    fun bulletsAndHeadingsLoseTheirMarkers() {
        val result = ChatMarkdown.format("## Steps\n- first\n* second")
        assertEquals("Steps\n• first\n• second", result.text)
    }

    @Test
    fun inlineMathBecomesSymbols() {
        // Seen on device: "Situation $\rightarrow$ Task".
        assertEquals("Situation → Task", ChatMarkdown.format("Situation \$\\rightarrow\$ Task").text)
        assertEquals("x ≤ 5", ChatMarkdown.format("\$x \\le 5\$").text)
    }

    @Test
    fun plainArithmeticAndSnakeCaseAreLeftAlone() {
        assertEquals("2 * 3 * 4", ChatMarkdown.format("2 * 3 * 4").text)
        assertEquals("my_var_name", ChatMarkdown.format("my_var_name").text)
        assertEquals("costs \$5 or \$6", ChatMarkdown.format("costs \$5 or \$6").text)
    }

    @Test
    fun unclosedMarkersAreShownAsWritten() {
        assertEquals("a **b", ChatMarkdown.format("a **b").text)
    }
}
