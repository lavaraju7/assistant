package com.assistant.data.knowledge

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class DocumentFileCipherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FixedKeySource(private val key: SecretKey) : DocumentKeySource {
        override fun getOrCreateKey() = key
    }

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val cipher = DocumentFileCipher(FixedKeySource(newKey()))
    private val secret = "Salary expectations: confidential notes about my manager".toByteArray()

    @Test
    fun storedFileDoesNotContainThePlaintext() {
        val file = File(tempFolder.root, "doc.md")
        cipher.write(secret, file)

        val onDisk = file.readBytes()
        assertTrue(cipher.isEncrypted(file))
        assertFalse(String(onDisk, Charsets.ISO_8859_1).contains("confidential"))
        assertFalse(File(tempFolder.root, "doc.md.tmp").exists())
    }

    @Test
    fun roundTripReturnsTheOriginalBytes() {
        val file = File(tempFolder.root, "doc.md")
        cipher.write(secret, file)
        assertArrayEquals(secret, cipher.read(file))
    }

    @Test
    fun emptyDocumentRoundTrips() {
        val file = File(tempFolder.root, "empty.txt")
        cipher.write(ByteArray(0), file)
        assertArrayEquals(ByteArray(0), cipher.read(file))
    }

    @Test
    fun legacyPlaintextIsReadAndThenEncryptedInPlace() {
        val file = File(tempFolder.root, "old.txt").apply { writeBytes(secret) }
        assertFalse(cipher.isEncrypted(file))
        assertArrayEquals(secret, cipher.read(file))

        assertTrue(cipher.encryptInPlace(file))
        assertTrue(cipher.isEncrypted(file))
        assertArrayEquals(secret, cipher.read(file))
        assertFalse("a second pass changes nothing", cipher.encryptInPlace(file))
    }

    @Test
    fun tamperedCiphertextIsRejected() {
        val file = File(tempFolder.root, "doc.md")
        cipher.write(secret, file)
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        file.writeBytes(bytes)

        assertThrows(AEADBadTagException::class.java) { cipher.read(file) }
    }

    @Test
    fun anotherKeyCannotRead() {
        val file = File(tempFolder.root, "doc.md")
        cipher.write(secret, file)
        val other = DocumentFileCipher(FixedKeySource(newKey()))
        assertThrows(AEADBadTagException::class.java) { other.read(file) }
    }

    @Test
    fun truncatedEncryptedFileIsRejected() {
        val file = File(tempFolder.root, "doc.md")
        file.writeBytes(DocumentFileCipher.MAGIC + ByteArray(4))
        assertThrows(IllegalArgumentException::class.java) { cipher.read(file) }
    }

    @Test
    fun keyFailureStopsTheWriteAndLeavesNoFile() {
        val failing = DocumentFileCipher(object : DocumentKeySource {
            override fun getOrCreateKey(): SecretKey = throw DocumentKeyUnavailableException(RuntimeException("no keystore"))
        })
        val file = File(tempFolder.root, "doc.md")
        assertThrows(DocumentKeyUnavailableException::class.java) { failing.write(secret, file) }
        assertFalse(file.exists())
    }
}
