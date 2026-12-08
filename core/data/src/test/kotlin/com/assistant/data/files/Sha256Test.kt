package com.assistant.data.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Sha256Test {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun fileHashMatchesTheStandardTestVector() {
        val file = temp.newFile("abc.txt").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Sha256.hex(file))
    }

    @Test
    fun streamingDigestGivesTheSameHexAsTheFileHash() {
        val bytes = ByteArray(200_000) { (it % 251).toByte() }
        val file = temp.newFile("big.bin").apply { writeBytes(bytes) }
        val digest = Sha256.newDigest().apply { update(bytes, 0, 100_000); update(bytes, 100_000, 100_000) }
        assertEquals(Sha256.hex(file), Sha256.hex(digest))
    }

    @Test
    fun matchesIgnoresCaseAndSurroundingSpace() {
        assertTrue(Sha256.matches("abc123", "  ABC123\n"))
    }
}
