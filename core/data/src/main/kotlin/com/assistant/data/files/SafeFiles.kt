package com.assistant.data.files

import java.io.IOException
import java.io.InputStream

/**
 * The last path segment of a user-supplied file name, or null when nothing usable is left.
 * A picked name such as `../../databases/app.db` must never place a file outside its folder
 * (PRAGMA_FINDINGS F9, F10).
 */
private const val BACKSLASH = 0x5C.toChar()

fun safeFileName(name: String): String? {
    val lastSegment = name.substringAfterLast('/').substringAfterLast(BACKSLASH).trim()
    return lastSegment.takeUnless { it.isEmpty() || it == "." || it == ".." || it.contains(Char(0)) }
}

/** Thrown by [readBounded] when the stream is longer than its limit. */
class SizeLimitExceededException(val limitBytes: Long) :
    IOException("File is larger than the limit of $limitBytes bytes")

/**
 * Reads [input] into memory, stopping with [SizeLimitExceededException] as soon as more than
 * [limitBytes] arrive, so an oversized pick is refused without being read whole.
 */
fun readBounded(input: InputStream, limitBytes: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read == -1) break
        total += read
        if (total > limitBytes) throw SizeLimitExceededException(limitBytes)
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
