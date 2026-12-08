package com.assistant.domain.model

enum class ModelRole {
    CHAT,
    CHAT_FALLBACK,
    ASR,
    EMBEDDING,
    VAD,
    TTS,
    /** Forced alignment of a transcript to audio for word and phone times (P2.2, decision 47). */
    ASR_ALIGNER
}

enum class ModelStatus {
    INSTALLED,
    DOWNLOADING,
    INCOMPATIBLE,
    NOT_DOWNLOADED
}

data class InstalledModel(
    val id: String,
    val role: ModelRole,
    val runtime: String,
    val displayName: String,
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
    val status: ModelStatus,
    val license: String,
    val downloadUrl: String? = null
)
