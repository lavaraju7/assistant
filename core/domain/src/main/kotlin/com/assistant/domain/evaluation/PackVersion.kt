package com.assistant.domain.evaluation

/**
 * Orders pack versions as semantic versions, so "1.10.0" is newer than "1.9.0"
 * (PRAGMA_FINDINGS F21). A release is newer than its pre-releases; pre-release labels and
 * versions that are not semver fall back to text order.
 */
object PackVersion : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        val left = parse(a)
        val right = parse(b)
        if (left == null || right == null) return a.compareTo(b)

        for (i in 0 until 3) {
            val byPart = left.core[i].compareTo(right.core[i])
            if (byPart != 0) return byPart
        }
        return when {
            left.preRelease == right.preRelease -> 0
            left.preRelease == null -> 1
            right.preRelease == null -> -1
            else -> left.preRelease.compareTo(right.preRelease)
        }
    }

    private class Parsed(val core: List<Int>, val preRelease: String?)

    private fun parse(version: String): Parsed? {
        val withoutBuild = version.substringBefore('+')
        val core = withoutBuild.substringBefore('-').split('.')
        if (core.size != 3) return null
        val numbers = core.map { it.toIntOrNull() ?: return null }
        val preRelease = withoutBuild.substringAfter('-', missingDelimiterValue = "").ifEmpty { null }
        return Parsed(numbers, preRelease)
    }
}
