package com.assistant.ui.text

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Formats the small Markdown subset that on-device models write in chat replies, so the user sees
 * formatting instead of raw `**` and `$\rightarrow$` (found on device, M11 Task 11).
 *
 * Supported: `**bold**`, `*italic*` and `_italic_`, `` `code` ``, `#` headings (shown bold), `-`/`*`
 * bullets (shown as "•"), and inline `$…$` maths with common symbols (→, ≤, ×, …). Anything else
 * is shown as written. This only changes how text looks; it never adds or removes words.
 */
object ChatMarkdown {

    private val latexSymbols = mapOf(
        "\\rightarrow" to "→", "\\to" to "→", "\\leftarrow" to "←", "\\Rightarrow" to "⇒",
        "\\Leftarrow" to "⇐", "\\leftrightarrow" to "↔", "\\times" to "×", "\\cdot" to "·",
        "\\le" to "≤", "\\leq" to "≤", "\\ge" to "≥", "\\geq" to "≥", "\\neq" to "≠",
        "\\approx" to "≈", "\\infty" to "∞", "\\pm" to "±", "\\div" to "÷", "\\sim" to "~"
    )

    // No space just inside the dollars and no digit after: "costs $5 or $6" is money, not maths.
    private val inlineMath = Regex("""\$(?=\S)([^$\n]*?\S)\$(?!\d)""")
    private val latexCommand = Regex("""\\[A-Za-z]+""")

    fun format(text: String): AnnotatedString = buildAnnotatedString {
        val lines = text.split("\n")
        lines.forEachIndexed { index, rawLine ->
            val line = replaceMath(rawLine)
            val heading = Regex("^#{1,6}\\s+(.*)$").find(line)
            val bullet = Regex("^(\\s*)[-*]\\s+(.*)$").find(line)
            when {
                heading != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInline(heading.groupValues[1])
                }
                bullet != null -> {
                    append(bullet.groupValues[1])
                    append("• ")
                    appendInline(bullet.groupValues[2])
                }
                else -> appendInline(line)
            }
            if (index < lines.lastIndex) append("\n")
        }
    }

    /** `$a \rightarrow b$` becomes `a → b`; unknown commands lose only their backslash. */
    internal fun replaceMath(line: String): String = inlineMath.replace(line) { match ->
        latexCommand.replace(match.groupValues[1]) { cmd ->
            latexSymbols[cmd.value] ?: cmd.value.removePrefix("\\")
        }.trim()
    }

    private fun AnnotatedString.Builder.appendInline(line: String) {
        var i = 0
        while (i < line.length) {
            val rest = line.substring(i)
            val span = when {
                rest.startsWith("**") -> closed(line, i, "**", SpanStyle(fontWeight = FontWeight.Bold))
                rest.startsWith("`") -> closed(line, i, "`", SpanStyle(fontFamily = FontFamily.Monospace))
                rest.startsWith("*") || rest.startsWith("_") ->
                    closed(line, i, rest.substring(0, 1), SpanStyle(fontStyle = FontStyle.Italic))
                else -> null
            }
            if (span == null) {
                append(line[i])
                i++
            } else {
                val (inner, style, end) = span
                withStyle(style) { appendInline(inner) }
                i = end
            }
        }
    }

    /** The marked text from [start] to the matching [marker], or null if it is not closed on this line. */
    private fun closed(line: String, start: Int, marker: String, style: SpanStyle): Triple<String, SpanStyle, Int>? {
        val from = start + marker.length
        val close = line.indexOf(marker, from)
        if (close <= from) return null
        val inner = line.substring(from, close)
        // "a * b" and "snake_case" are not emphasis: the marker must hug the text.
        if (inner.first().isWhitespace() || inner.last().isWhitespace()) return null
        if (marker == "_" && start > 0 && line[start - 1].isLetterOrDigit()) return null
        return Triple(inner, style, close + marker.length)
    }
}
