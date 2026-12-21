package com.assistant.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keeps the look in one place (owner's design review, decision 136): a screen takes its colours, buttons
 * and cards from the theme and the design components, never from its own literals. Each rule lists the
 * few files that are allowed to define the thing.
 */
class DesignSystemGuardTest {

    private val projectRoot: File by lazy {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
        requireNotNull(dir) { "settings.gradle.kts not found above ${System.getProperty("user.dir")}" }
    }

    private val sources: List<Pair<String, String>> by lazy {
        File(projectRoot, "app/src/main/kotlin").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(projectRoot).invariantSeparatorsPath to it.readText() }
            .toList()
    }

    /** Lines of code, with comments removed, so a mention in a doc comment is not a use. */
    private fun code(text: String): List<Pair<Int, String>> =
        text.lines().mapIndexed { i, line -> (i + 1) to line.substringBefore("//") }
            .filter { (_, line) -> !line.trimStart().startsWith("*") && !line.trimStart().startsWith("/*") }

    private fun violations(pattern: Regex, allowedPaths: Set<String>): List<String> =
        sources.filter { (path, _) -> path !in allowedPaths && !path.contains("/ui/theme/") }
            .flatMap { (path, text) ->
                code(text).filter { (_, line) -> pattern.containsMatchIn(line) }.map { (n, line) -> "$path:$n  ${line.trim()}" }
            }

    private fun assertNone(rule: String, found: List<String>) =
        assertTrue("$rule\n" + found.joinToString("\n"), found.isEmpty())

    @Test
    fun noScreenDefinesItsOwnColours() {
        assertNone(
            "Colours come from the colour scheme or VaagmiTokens.colors, not from a literal:",
            violations(Regex("""Color\(0x|Color\.(Red|Green|Blue|Yellow|Gray|Black|White|Cyan|Magenta)\b"""), emptySet())
        )
    }

    @Test
    fun noScreenUsesMaterialsButtonsDirectly() {
        assertNone(
            "Use PrimaryButton, SecondaryButton, VButton or VOutlinedButton, which carry the design's radius and height:",
            violations(Regex("""(?<![A-Za-z.])(Button|OutlinedButton)\("""), setOf("app/src/main/kotlin/com/assistant/ui/components/Buttons.kt"))
        )
    }

    @Test
    fun noScreenUsesMaterialsCardsDirectly() {
        assertNone(
            "Use VCard or FlatCard, which carry the border, radius and tint:",
            violations(
                Regex("""(?<![A-Za-z.])(Card|ElevatedCard|OutlinedCard)\("""),
                setOf("app/src/main/kotlin/com/assistant/ui/components/FlatCard.kt", "app/src/main/kotlin/com/assistant/ui/components/DesignComponents.kt")
            )
        )
    }
}
