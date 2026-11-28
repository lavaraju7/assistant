package com.assistant.domain.profile

import com.assistant.domain.common.DomainResult
import java.io.OutputStream

/**
 * Summary of personal data included in a full local export (D19, ARCHITECTURE.md section 13).
 */
data class ExportSummary(
    val sessionCount: Int,
    val turnCount: Int,
    val assessmentCount: Int,
    val recordingCount: Int,
    val documentCount: Int,
    val skillCount: Int,
    val memoryItemCount: Int
)

/**
 * Abstraction for decrypting encrypted audio recordings during export and wiping audio
 * encryption keys during a full data wipe, keeping `:core:data` decoupled from `:engine:speech`.
 */
interface EncryptedAudioHelper {
    suspend fun decryptRecordingToWavStream(
        encryptedPath: String,
        sampleRate: Int,
        outputStream: OutputStream
    ): Boolean

    suspend fun wipeAudioKeysAndFiles()
}

/**
 * Manages local personal data export to ZIP and complete deletion of all user data
 * from Settings (PLAN.md M9 Task 1, D19, ARCHITECTURE.md section 13).
 */
interface PersonalDataManager {
    suspend fun exportAllToZip(outputStream: OutputStream): DomainResult<ExportSummary>
    suspend fun deleteEverything(): DomainResult<Unit>
}
