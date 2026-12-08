package com.assistant.data.knowledge

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Where the document key lives. Production uses [AndroidKeyStoreDocumentKeySource]; tests inject their own. */
interface DocumentKeySource {
    fun getOrCreateKey(): SecretKey
}

/** Thrown when the document key cannot be obtained, so an import fails instead of storing plaintext. */
class DocumentKeyUnavailableException(cause: Throwable) :
    IllegalStateException("The document encryption key is unavailable; the document cannot be stored safely", cause)

/** The document key in AndroidKeyStore. No in-memory fallback, for the reason given in PRAGMA_FINDINGS F4. */
class AndroidKeyStoreDocumentKeySource : DocumentKeySource {
    private val keyAlias = "com.assistant.document_encryption_key"
    private val keyStoreProvider = "AndroidKeyStore"

    @Synchronized
    override fun getOrCreateKey(): SecretKey = try {
        val keyStore = KeyStore.getInstance(keyStoreProvider).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            (keyStore.getEntry(keyAlias, null) as KeyStore.SecretKeyEntry).secretKey
        } else {
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, keyStoreProvider)
                .apply { init(spec) }
                .generateKey()
        }
    } catch (e: Exception) {
        throw DocumentKeyUnavailableException(e)
    }
}

/**
 * Imported documents at rest (SPEC N4, PRAGMA_FINDINGS G5). File layout: the 8-byte magic
 * `ENCDOC01`, a 12-byte IV, then the AES-256-GCM ciphertext with its 16-byte tag.
 *
 * Files written before G5 are plaintext; [read] still accepts them and [encryptInPlace]
 * converts them. Writes go through a temporary file and an atomic rename, so a crash never
 * leaves a half-written document in place of a good one.
 */
@Singleton
class DocumentFileCipher(private val keySource: DocumentKeySource) {

    @Inject
    constructor() : this(AndroidKeyStoreDocumentKeySource())

    fun write(plaintext: ByteArray, dest: File) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keySource.getOrCreateKey())
        val iv = cipher.iv
        check(iv.size == IV_BYTES) { "Unexpected GCM IV length ${iv.size}" }
        val ciphertext = cipher.doFinal(plaintext)

        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        try {
            tmp.outputStream().use { out ->
                out.write(MAGIC)
                out.write(iv)
                out.write(ciphertext)
            }
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            tmp.delete()
        }
    }

    /** The document's plaintext. A file without the magic header is a pre-G5 plaintext file. */
    fun read(file: File): ByteArray {
        val bytes = file.readBytes()
        if (!hasMagic(bytes)) return bytes
        require(bytes.size >= MAGIC.size + IV_BYTES + TAG_BYTES) { "Encrypted document is truncated" }

        val iv = bytes.copyOfRange(MAGIC.size, MAGIC.size + IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keySource.getOrCreateKey(), GCMParameterSpec(TAG_BYTES * 8, iv))
        return cipher.doFinal(bytes, MAGIC.size + IV_BYTES, bytes.size - MAGIC.size - IV_BYTES)
    }

    fun isEncrypted(file: File): Boolean {
        val head = ByteArray(MAGIC.size)
        val read = file.inputStream().use { it.readNBytesCompat(head) }
        return read == MAGIC.size && head.contentEquals(MAGIC)
    }

    /** Encrypts a pre-G5 plaintext file in place. Returns true if the file was changed. */
    fun encryptInPlace(file: File): Boolean {
        if (!file.isFile || isEncrypted(file)) return false
        write(file.readBytes(), file)
        return true
    }

    private fun hasMagic(bytes: ByteArray): Boolean =
        bytes.size >= MAGIC.size && (MAGIC.indices).all { bytes[it] == MAGIC[it] }

    private fun java.io.InputStream.readNBytesCompat(buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val r = read(buffer, total, buffer.size - total)
            if (r == -1) break
            total += r
        }
        return total
    }

    companion object {
        val MAGIC = "ENCDOC01".toByteArray(Charsets.US_ASCII)
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
    }
}
