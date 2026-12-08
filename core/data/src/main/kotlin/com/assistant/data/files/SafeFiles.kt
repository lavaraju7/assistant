package com.assistant.data.files

import java.io.File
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

/** Thrown by [copyBounded] when the stream is longer than its limit. */
class SizeLimitExceededException(val limitBytes: Long) :
    IOException("File is larger than the limit of $limitBytes bytes")

/**
 * Copies [input] into [dest], stopping with [SizeLimitExceededException] (and deleting the
 * partial file) as soon as more than [limitBytes] arrive, so a large pick never sits in memory.
 * Returns the number of bytes copied.
 */
fun copyBounded(input: InputStream, dest: File, limitBytes: Long): Long {
    var total = 0L
    try {
        dest.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > limitBytes) throw SizeLimitExceededException(limitBytes)
                out.write(buffer, 0, read)
            }
        }
    } catch (e: Exception) {
        dest.delete()
        throw e
    }
    return total
}
