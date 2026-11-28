package com.assistant.engine.speech.audio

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
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioStorageCipher @Inject constructor() {

    private val keyAlias = "com.assistant.audio_encryption_key"
    private val keyStoreProvider = "AndroidKeyStore"
    private val transformation = "AES/GCM/NoPadding"
    private val gcmTagLength = 128
    private val ivLength = 12

    companion object {
        val MAGIC = byteArrayOf(
            0x45, 0x4E, 0x43, 0x57, 0x41, 0x56, 0x30, 0x31
        ) // "ENCWAV01"
    }

    private var fallbackKey: SecretKey? = null

    @Synchronized
    fun getOrCreateKey(): SecretKey {
        return try {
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
            // Fallback for JVM test environments where AndroidKeyStore is not present
            fallbackKey ?: run {
                val keyGen = KeyGenerator.getInstance("AES")
                keyGen.init(256)
                val key = keyGen.generateKey()
                fallbackKey = key
                key
            }
        }
    }

    fun createEncryptedWriter(
        outputFile: File,
        sampleRate: Int = 16000,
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

    fun decryptToShortArray(encryptedFile: File): ShortArray {
        FileInputStream(encryptedFile).buffered().use { input ->
            val magic = ByteArray(MAGIC.size)
            var bytesRead = input.read(magic)
            if (bytesRead != MAGIC.size || !magic.contentEquals(MAGIC)) {
                throw IllegalArgumentException("Invalid encrypted audio file: magic header mismatch")
            }

            val meta = ByteArray(8)
            bytesRead = input.read(meta)
            if (bytesRead != 8) {
                throw IllegalArgumentException("Invalid encrypted audio file: incomplete metadata")
            }

            val allSamples = mutableListOf<Short>()
            val key = getOrCreateKey()
            val lenBuf = ByteArray(4)

            while (input.read(lenBuf) == 4) {
                val cipherLen = ByteBuffer.wrap(lenBuf).order(ByteOrder.LITTLE_ENDIAN).int
                if (cipherLen <= 0) break

                val iv = ByteArray(ivLength)
                if (input.read(iv) != ivLength) {
                    throw IllegalStateException("Premature EOF reading IV")
                }

                val ciphertext = ByteArray(cipherLen)
                var totalRead = 0
                while (totalRead < cipherLen) {
                    val r = input.read(ciphertext, totalRead, cipherLen - totalRead)
                    if (r == -1) break
                    totalRead += r
                }
                if (totalRead != cipherLen) {
                    throw IllegalStateException("Premature EOF reading ciphertext")
                }

                val cipher = Cipher.getInstance(transformation)
                val spec = GCMParameterSpec(gcmTagLength, iv)
                cipher.init(Cipher.DECRYPT_MODE, key, spec)
                val plaintext = cipher.doFinal(ciphertext)

                val sampleBuf = ByteBuffer.wrap(plaintext).order(ByteOrder.LITTLE_ENDIAN)
                while (sampleBuf.hasRemaining()) {
                    allSamples.add(sampleBuf.short)
                }
            }

            return allSamples.toShortArray()
        }
    }

    fun decryptToWavFile(
        encryptedFile: File,
        outputWavFile: File,
        sampleRate: Int = 16000,
        channels: Int = 1
    ) {
        val samples = decryptToShortArray(encryptedFile)
        outputWavFile.parentFile?.mkdirs()
        FileOutputStream(outputWavFile).use { out ->
            writeStandardWavToStream(out, samples, sampleRate, channels)
        }
    }

    fun decryptToWavStream(
        encryptedFile: File,
        out: OutputStream,
        sampleRate: Int = 16000,
        channels: Int = 1
    ) {
        val samples = decryptToShortArray(encryptedFile)
        writeStandardWavToStream(out, samples, sampleRate, channels)
    }

    @Synchronized
    fun deleteKey() {
        fallbackKey = null
        try {
            val keyStore = KeyStore.getInstance(keyStoreProvider).apply { load(null) }
            if (keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias)
            }
        } catch (_: Exception) {
            // Ignore in JVM test environments
        }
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

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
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
        for (s in samples) {
            pcmBytes.putShort(s)
        }
        out.write(pcmBytes.array())
    }
}

class EncryptedWavWriter(
    private val outputFile: File,
    private val secretKey: SecretKey,
    val sampleRate: Int = 16000,
    val channels: Int = 1,
    val bitsPerSample: Int = 16
) : AutoCloseable {

    private val outputStream = FileOutputStream(outputFile).buffered()
    private val transformation = "AES/GCM/NoPadding"

    init {
        outputFile.parentFile?.mkdirs()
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

        val byteBuf = ByteBuffer.allocate(pcmSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcmSamples) {
            byteBuf.putShort(s)
        }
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
