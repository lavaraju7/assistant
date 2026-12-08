package com.assistant.ui.components

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * One shared, thread-safe date-and-time format for list rows (PRAGMA_FINDINGS O12): built once
 * instead of a new SimpleDateFormat per row per recomposition, and the same on every screen.
 * Follows the device locale.
 */
private val listDateTime: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

fun formatListDateTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    listDateTime.format(Instant.ofEpochMilli(epochMillis).atZone(zone))
