package com.assistant.engine.speech.audio

import com.assistant.domain.common.AppDispatchers
import kotlinx.coroutines.CancellationException
import android.content.Context
import com.assistant.domain.profile.EncryptedAudioHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EncryptedAudioHelperImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioStorageCipher: AudioStorageCipher,
    private val dispatchers: AppDispatchers
) : EncryptedAudioHelper {

    override suspend fun decryptRecordingToWavStream(
        encryptedPath: String,
        sampleRate: Int,
        outputStream: OutputStream
    ): Boolean = withContext(dispatchers.io) {
        val file = File(encryptedPath)
        if (!file.exists() || !file.isFile) return@withContext false
        try {
            audioStorageCipher.decryptToWavStream(
                encryptedFile = file,
                out = outputStream,
                sampleRate = sampleRate,
                channels = 1
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun wipeAudioKeysAndFiles() = withContext(dispatchers.io) {
        audioStorageCipher.deleteKey()
        context.cacheDir.listFiles { _, name ->
            name.startsWith("playback_temp_") && name.endsWith(".wav")
        }?.forEach { it.delete() }
        File(context.filesDir, "recordings").deleteRecursively()
        Unit
    }
}
