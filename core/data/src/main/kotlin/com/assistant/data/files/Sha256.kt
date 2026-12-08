package com.assistant.data.files

import java.io.File
import java.security.MessageDigest

/** The one SHA-256 helper for model files (PRAGMA_FINDINGS S6). Hex is lowercase. */
object Sha256 {

    private const val BUFFER_BYTES = 64 * 1024
    private val HEX_DIGITS = "0123456789abcdef".toCharArray()

    /** A fresh digest, for callers that hash while they copy. */
    fun newDigest(): MessageDigest = MessageDigest.getInstance("SHA-256")

    /** The finished [digest] as lowercase hex. */
    fun hex(digest: MessageDigest): String {
        val bytes = digest.digest()
        val out = CharArray(bytes.size * 2)
        bytes.forEachIndexed { i, byte ->
            val v = byte.toInt() and 0xFF
            out[i * 2] = HEX_DIGITS[v ushr 4]
            out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
        }
        return String(out)
    }

    /** The SHA-256 of a whole file, read in 64 KiB blocks. */
    fun hex(file: File): String {
        val digest = newDigest()
        val buffer = ByteArray(BUFFER_BYTES)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest)
    }

    /** Whether [actual] and [expected] name the same hash, ignoring case and surrounding space. */
    fun matches(actual: String, expected: String): Boolean = actual.equals(expected.trim(), ignoreCase = true)
}
