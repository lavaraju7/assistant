package com.assistant.engine.speech.audio

import com.assistant.domain.speech.SpeechAudio
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Where the recording key lives. Production uses [AndroidKeyStoreAudioKeySource]; tests inject their own. */
interface AudioKeySource {
    fun getOrCreateKey(): SecretKey
    fun deleteKey()
}

/** Thrown when the recording key cannot be obtained, so a recording fails instead of being lost. */
class AudioKeyUnavailableException(cause: Throwable) :
    IllegalStateException("The audio encryption key is unavailable; recording cannot be stored safely", cause)

/**
 * The recording key in AndroidKeyStore. There is deliberately no in-memory fallback: audio
 * encrypted with a key that dies with the process could never be decrypted (PRAGMA_FINDINGS F4).
 */
class AndroidKeyStoreAudioKeySource : AudioKeySource {
    private val keyAlias = "com.assistant.audio_encryption_key"
    private val keyStoreProvider = "AndroidKeyStore"

    @Synchronized
    override fun getOrCreateKey(): SecretKey = try {
        val keyStore = KeyStore.getInstance(keyStoreProvider).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            val entry = keyStore.getEntry(keyAlias, null) as KeyStore.SecretKeyEntry
            entry.secretKey
        } else {
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, keyStoreProvider)
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }
    } catch (e: Exception) {
        throw AudioKeyUnavailableException(e)
    }

    @Synchronized
    override fun deleteKey() {
        val keyStore = KeyStore.getInstance(keyStoreProvider).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
    }
}

@Singleton
class AudioStorageCipher(private val keySource: AudioKeySource) {

    @Inject
    constructor() : this(AndroidKeyStoreAudioKeySource())

    private val transformation = "AES/GCM/NoPadding"
    private val gcmTagLength = 128
    private val ivLength = 12

    companion object {
        val MAGIC = byteArrayOf(
            0x45, 0x4E, 0x43, 0x57, 0x41, 0x56, 0x30, 0x31
        ) // "ENCWAV01"

        /** Size of the canonical 16-bit PCM WAV header written by the decrypt helpers. */
        const val WAV_HEADER_BYTES = 44

        /** The writer never encrypts more than this many plaintext bytes in one chunk. */
        const val MAX_CHUNK_PLAINTEXT_BYTES = 1 shl 20 // 1 MiB

        /** Ciphertext of one chunk: plaintext plus the 16-byte GCM tag. */
        const val MAX_CHUNK_CIPHERTEXT_BYTES = MAX_CHUNK_PLAINTEXT_BYTES + 16
    }

    fun getOrCreateKey(): SecretKey = keySource.getOrCreateKey()

    fun createEncryptedWriter(
        outputFile: File,
        sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
        channels: Int = 1,
        bitsPerSample: Int = 16
    ): EncryptedWavWriter {
        return EncryptedWavWriter(
            outputFile = outputFile,
            secretKey = getOrCreateKey(),
            sampleRate = sampleRate,
            channels = channels,
            bitsPerSample = bitsPerSample
        )
    }

    /**
     * Decrypts a recording. A chunk cut short at the end of the file (the app died while
     * recording) ends the data instead of failing the whole recording; a chunk length above
     * the writer's maximum is rejected before anything is allocated (PRAGMA_FINDINGS F5).
     */
    fun decryptToShortArray(encryptedFile: File): ShortArray {
        FileInputStream(encryptedFile).buffered().use { input ->
            val magic = ByteArray(MAGIC.size)
            if (input.readFully(magic) != MAGIC.size || !magic.contentEquals(MAGIC)) {
                throw IllegalArgumentException("Invalid encrypted audio file: magic header mismatch")
            }

            val meta = ByteArray(8)
            if (input.readFully(meta) != meta.size) {
                throw IllegalArgumentException("Invalid encrypted audio file: incomplete metadata")
            }

            var samples = ShortArray(SpeechAudio.SAMPLE_RATE_HZ * 60) // one minute at 16 kHz; grows as needed
            var sampleCount = 0
            val key = getOrCreateKey()
            val lenBuf = ByteArray(4)
            val iv = ByteArray(ivLength)

            while (input.readFully(lenBuf) == lenBuf.size) {
                val cipherLen = ByteBuffer.wrap(lenBuf).order(ByteOrder.LITTLE_ENDIAN).int
                if (cipherLen <= 0) break
                if (cipherLen > MAX_CHUNK_CIPHERTEXT_BYTES) {
                    throw IllegalArgumentException("Invalid encrypted audio file: chunk of $cipherLen bytes")
                }
                if (input.readFully(iv) != ivLength) break // truncated final chunk

                val ciphertext = ByteArray(cipherLen)
                if (input.readFully(ciphertext) != cipherLen) break // truncated final chunk

                val cipher = Cipher.getInstance(transformation)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(gcmTagLength, iv))
                val plaintext = cipher.doFinal(ciphertext)

                val chunkSamples = plaintext.size / 2
                if (sampleCount + chunkSamples > samples.size) {
                    samples = samples.copyOf(maxOf(samples.size * 2, sampleCount + chunkSamples))
                }
                ByteBuffer.wrap(plaintext).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    .get(samples, sampleCount, chunkSamples)
                sampleCount += chunkSamples
            }

            return samples.copyOf(sampleCount)
        }
    }

    /** Reads until [buffer] is full or the stream ends; returns the number of bytes read. */
    private fun java.io.InputStream.readFully(buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val r = read(buffer, total, buffer.size - total)
            if (r == -1) break
            total += r
        }
        return total
    }

    fun decryptToWavFile(
        encryptedFile: File,
        outputWavFile: File,
        sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
        channels: Int = 1
    ) {
        val samples = decryptToShortArray(encryptedFile)
        outputWavFile.parentFile?.mkdirs()
        FileOutputStream(outputWavFile).use { out ->
            writeStandardWavToStream(out, samples, sampleRate, channels)
        }
    }

    /**
     * The whole recording as a standard WAV image in memory, for playback through a
     * [android.media.MediaDataSource]: no plaintext copy is written to disk (PRAGMA_FINDINGS O13).
     */
    fun decryptToWavBytes(
        encryptedFile: File,
        sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
        channels: Int = 1
    ): ByteArray {
        val samples = decryptToShortArray(encryptedFile)
        val out = java.io.ByteArrayOutputStream(WAV_HEADER_BYTES + samples.size * 2)
        writeStandardWavToStream(out, samples, sampleRate, channels)
        return out.toByteArray()
    }

    fun decryptToWavStream(
        encryptedFile: File,
        out: OutputStream,
        sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
        channels: Int = 1
    ) {
        val samples = decryptToShortArray(encryptedFile)
        writeStandardWavToStream(out, samples, sampleRate, channels)
    }

    fun deleteKey() {
        keySource.deleteKey()
    }

    private fun writeStandardWavToStream(
        out: OutputStream,
        samples: ShortArray,
        sampleRate: Int,
        channels: Int
    ) {
        val totalAudioLen = samples.size * 2L
        val totalDataLen = totalAudioLen + 36
        val byteRate = sampleRate * channels * 2

        val header = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(totalDataLen.toInt())
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16) // Subchunk1Size
        header.putShort(1.toShort()) // PCM format = 1
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * 2).toShort()) // BlockAlign
        header.putShort(16.toShort()) // BitsPerSample
        header.put("data".toByteArray())
        header.putInt(totalAudioLen.toInt())
        out.write(header.array())

        val pcmBytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        pcmBytes.asShortBuffer().put(samples)
        out.write(pcmBytes.array())
    }
}

class EncryptedWavWriter(
    private val outputFile: File,
    private val secretKey: SecretKey,
    val sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
    val channels: Int = 1,
    val bitsPerSample: Int = 16
) : AutoCloseable {

    // The folder is created before the file is opened: "delete all audio" removes it (F6).
    private val outputStream = run {
        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).buffered()
    }
    private val transformation = "AES/GCM/NoPadding"

    init {
        outputStream.write(AudioStorageCipher.MAGIC)
        val headerBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        headerBuf.putInt(sampleRate)
        headerBuf.putShort(channels.toShort())
        headerBuf.putShort(bitsPerSample.toShort())
        outputStream.write(headerBuf.array())
        outputStream.flush()
    }

    @Synchronized
    fun writeChunk(pcmSamples: ShortArray) {
        if (pcmSamples.isEmpty()) return
        val maxSamples = AudioStorageCipher.MAX_CHUNK_PLAINTEXT_BYTES / 2
        if (pcmSamples.size > maxSamples) {
            var from = 0
            while (from < pcmSamples.size) {
                val to = minOf(from + maxSamples, pcmSamples.size)
                writeChunk(pcmSamples.copyOfRange(from, to))
                from = to
            }
            return
        }

        val byteBuf = ByteBuffer.allocate(pcmSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        byteBuf.asShortBuffer().put(pcmSamples)
        val pcmBytes = byteBuf.array()

        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(pcmBytes)

        val meta = ByteBuffer.allocate(4 + iv.size).order(ByteOrder.LITTLE_ENDIAN)
        meta.putInt(ciphertext.size)
        meta.put(iv)
        outputStream.write(meta.array())
        outputStream.write(ciphertext)
    }

    override fun close() {
        outputStream.flush()
        outputStream.close()
    }
}
