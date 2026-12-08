package com.assistant.engine.speech

import com.assistant.engine.speech.audio.AudioKeySource
import com.assistant.engine.speech.audio.AudioKeyUnavailableException
import com.assistant.engine.speech.audio.AudioStorageCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioStorageCipherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var cipher: AudioStorageCipher

    @Before
    fun setUp() {
        cipher = AudioStorageCipher(TestAudioKeySource())
    }

    @Test
    fun testEncryptionAndDecryptionRoundTrip() {
        val encryptedFile = tempFolder.newFile("test_audio.enc")
        val originalSamples = ShortArray(3200) { i -> (i % 500).toShort() }

        // Encrypt in 2 chunks
        val writer = cipher.createEncryptedWriter(encryptedFile, sampleRate = 16000, channels = 1)
        writer.writeChunk(originalSamples.copyOfRange(0, 1600))
        writer.writeChunk(originalSamples.copyOfRange(1600, 3200))
        writer.close()

        // Verify disk content is encrypted and starts with ENCWAV01
        val rawBytes = encryptedFile.readBytes()
        assertTrue(rawBytes.size > originalSamples.size * 2)

        val magic = rawBytes.copyOfRange(0, 8)
        assertArrayEquals(AudioStorageCipher.MAGIC, magic)

        // Verify it is NOT plaintext WAV
        val headerString = String(rawBytes.copyOfRange(0, 16))
        assertFalse("Encrypted file must not contain RIFF header", headerString.contains("RIFF"))
        assertFalse("Encrypted file must not contain WAVE marker", headerString.contains("WAVE"))

        // Decrypt back to samples
        val decryptedSamples = cipher.decryptToShortArray(encryptedFile)
        assertEquals(originalSamples.size, decryptedSamples.size)
        assertArrayEquals(originalSamples, decryptedSamples)
    }

    @Test
    fun testDecryptToWavFileProducesValidRiffWavHeader() {
        val encryptedFile = tempFolder.newFile("test_speech.enc")
        val outputWavFile = tempFolder.newFile("decrypted_speech.wav")
        val originalSamples = ShortArray(1600) { 100 }

        val writer = cipher.createEncryptedWriter(encryptedFile, sampleRate = 16000, channels = 1)
        writer.writeChunk(originalSamples)
        writer.close()

        cipher.decryptToWavFile(encryptedFile, outputWavFile, sampleRate = 16000, channels = 1)

        val wavBytes = outputWavFile.readBytes()
        assertTrue(wavBytes.size == 44 + originalSamples.size * 2)

        val riff = String(wavBytes.copyOfRange(0, 4))
        val wave = String(wavBytes.copyOfRange(8, 12))
        val fmt = String(wavBytes.copyOfRange(12, 16))
        val data = String(wavBytes.copyOfRange(36, 40))

        assertEquals("RIFF", riff)
        assertEquals("WAVE", wave)
        assertEquals("fmt ", fmt)
        assertEquals("data", data)

        val buf = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(24)
        val sampleRate = buf.int
        assertEquals(16000, sampleRate)
    }

    @Test
    fun decryptToWavBytesMatchesTheWavFileWithoutWritingOne() {
        val encryptedFile = tempFolder.newFile("bytes_speech.enc")
        val outputWavFile = tempFolder.newFile("bytes_speech.wav")
        val originalSamples = ShortArray(2400) { i -> (i % 300 - 150).toShort() }
        cipher.createEncryptedWriter(encryptedFile, sampleRate = 16000, channels = 1).use { it.writeChunk(originalSamples) }

        cipher.decryptToWavFile(encryptedFile, outputWavFile, sampleRate = 16000, channels = 1)
        val inMemory = cipher.decryptToWavBytes(encryptedFile, sampleRate = 16000, channels = 1)

        assertEquals(AudioStorageCipher.WAV_HEADER_BYTES + originalSamples.size * 2, inMemory.size)
        assertArrayEquals(outputWavFile.readBytes(), inMemory)
    }

    @Test
    fun testCorruptHeaderThrowsIllegalArgumentException() {
        val corruptFile = tempFolder.newFile("corrupt.enc")
        corruptFile.writeBytes("NOT_AN_ENCRYPTED_FILE_HEADER_XYZ".toByteArray())

        assertThrows(IllegalArgumentException::class.java) {
            cipher.decryptToShortArray(corruptFile)
        }
    }

    @Test
    fun truncatedFinalChunkKeepsEarlierAudio() {
        val encryptedFile = tempFolder.newFile("truncated.enc")
        val samples = ShortArray(3200) { (it % 300).toShort() }
        cipher.createEncryptedWriter(encryptedFile).use { writer ->
            writer.writeChunk(samples.copyOfRange(0, 1600))
            writer.writeChunk(samples.copyOfRange(1600, 3200))
        }
        val bytes = encryptedFile.readBytes()
        encryptedFile.writeBytes(bytes.copyOf(bytes.size - 100)) // the app died mid-write

        val decrypted = cipher.decryptToShortArray(encryptedFile)
        assertArrayEquals(samples.copyOfRange(0, 1600), decrypted)
    }

    @Test
    fun oversizedChunkLengthIsRejectedBeforeAllocating() {
        val encryptedFile = tempFolder.newFile("huge.enc")
        cipher.createEncryptedWriter(encryptedFile).close()
        val length = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(Int.MAX_VALUE).array()
        encryptedFile.appendBytes(length + ByteArray(12))

        assertThrows(IllegalArgumentException::class.java) {
            cipher.decryptToShortArray(encryptedFile)
        }
    }

    @Test
    fun largeChunkIsSplitAndRoundTrips() {
        val encryptedFile = tempFolder.newFile("large.enc")
        val samples = ShortArray(AudioStorageCipher.MAX_CHUNK_PLAINTEXT_BYTES / 2 + 10) { (it % 1000).toShort() }
        cipher.createEncryptedWriter(encryptedFile).use { it.writeChunk(samples) }

        assertArrayEquals(samples, cipher.decryptToShortArray(encryptedFile))
    }

    @Test
    fun writerCreatesMissingFolder() {
        val folder = File(tempFolder.root, "recordings")
        folder.deleteRecursively()
        val target = File(folder, "new.enc")

        cipher.createEncryptedWriter(target).use { it.writeChunk(ShortArray(10) { 1 }) }

        assertTrue(target.isFile)
    }

    @Test
    fun unavailableKeyFailsTheRecordingInsteadOfUsingATemporaryKey() {
        val broken = AudioStorageCipher(object : AudioKeySource {
            override fun getOrCreateKey() = throw AudioKeyUnavailableException(IllegalStateException("no keystore"))
            override fun deleteKey() = Unit
        })

        assertThrows(AudioKeyUnavailableException::class.java) {
            broken.createEncryptedWriter(tempFolder.newFile("x.enc"))
        }
    }
}
