package com.assistant.ui.components

import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

/**
 * The app's one set of number formatters (PRAGMA_FINDINGS S6); screens must not keep their own.
 */

/** A duration as "mm:ss" (minutes may exceed 59); negative values read as zero. */
fun formatClock(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    return String.format(Locale.getDefault(), "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}

/** A size in binary units with one decimal, for example "1.5 GB"; zero or less reads "0 B". */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val group = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, BYTE_UNITS.lastIndex)
    if (group == 0) return "$bytes B"
    val value = bytes / 1024.0.pow(group)
    return String.format(Locale.getDefault(), "%.1f %s", value, BYTE_UNITS[group])
}

private val BYTE_UNITS = arrayOf("B", "KB", "MB", "GB", "TB")
