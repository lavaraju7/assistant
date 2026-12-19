package com.assistant.domain.practice

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A practice recording whose analysis has started but not yet been saved (PLAN.md U2d). Written
 * beside the encrypted audio when analysis starts and removed once the report is saved, so one
 * left behind by a run that was killed can be offered again. Holds ids and numbers only, never
 * anything the user said.
 *
 * @property audioFileName the encrypted recording's file name in the recordings folder.
 * @property processToken names the app process that started the analysis; a different token
 *   means that process is gone and the analysis can no longer be running.
 */
@Serializable
data class PendingAnalysis(
    val audioFileName: String,
    val exerciseId: String,
    val storyId: String? = null,
    val durationMs: Long,
    val startedAt: Long,
    val processToken: String
)

/** The marker file's text. A marker that does not parse is not a [PendingAnalysis]: null. */
object PendingAnalysisCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(pending: PendingAnalysis): String = json.encodeToString(PendingAnalysis.serializer(), pending)

    fun decode(text: String): PendingAnalysis? =
        try {
            json.decodeFromString(PendingAnalysis.serializer(), text)
        } catch (_: IllegalArgumentException) {
            null // SerializationException is an IllegalArgumentException
        }
}

/** Which pending analyses to offer again, and which markers are left over and can go. */
object InterruptedAnalyses {

    data class Selection(
        /** Newest first: interrupted by the app ending, audio still there, never saved. */
        val interrupted: List<PendingAnalysis>,
        /** From an ended process but saved after all, or whose audio is gone: nothing to offer. */
        val stale: List<PendingAnalysis>
    )

    /**
     * A marker from this process is left alone: its analysis may still be running, or it failed
     * on screen and the user can retry there.
     */
    fun select(
        pending: List<PendingAnalysis>,
        currentProcessToken: String,
        savedAudioFileNames: Set<String>,
        audioExists: (String) -> Boolean
    ): Selection {
        val fromEndedProcesses = pending.filter { it.processToken != currentProcessToken }
        val (offer, stale) = fromEndedProcesses.partition {
            it.audioFileName !in savedAudioFileNames && audioExists(it.audioFileName)
        }
        return Selection(offer.sortedByDescending { it.startedAt }, stale)
    }
}
