package com.assistant.speech

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.practice.InterruptedAnalyses
import com.assistant.domain.practice.PendingAnalysis
import com.assistant.domain.practice.PendingAnalysisCodec
import com.assistant.domain.speech.RecordingRepository
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Markers for practice analyses that have started but are not saved yet (PLAN.md U2d, decision
 * 111). Each is a small file beside the encrypted audio in the recordings folder, holding a
 * [PendingAnalysis]: ids and numbers, never what was said. One instance per app process, so
 * [processToken] tells this process's analyses from those of a process that was killed.
 */
@Singleton
class PendingAnalysisStore @Inject constructor(
    @Named("recordingsDir") private val recordingsDir: File,
    private val recordingRepository: RecordingRepository,
    private val dispatchers: AppDispatchers
) {
    private val processToken: String = UUID.randomUUID().toString()

    /** Takes being analysed right now by this process: never swept away under the analysis. */
    private val analysing: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Notes that the analysis of [audioPath] has started. */
    suspend fun markStarted(audioPath: String, exerciseId: String, storyId: String?, durationMs: Long) =
        write(audioPath, exerciseId, storyId, durationMs, processToken).also { analysing += File(audioPath).name }

    /**
     * Notes that [audioPath] was recorded and stopped, not analysed yet. If it is left behind,
     * Home offers it, at once and after a restart alike (PLAN.md U2e-2).
     */
    suspend fun markStopped(audioPath: String, exerciseId: String, storyId: String?, durationMs: Long) =
        write(audioPath, exerciseId, storyId, durationMs, PendingAnalysis.NO_PROCESS)

    private suspend fun write(audioPath: String, exerciseId: String, storyId: String?, durationMs: Long, token: String) = withContext(dispatchers.io) {
        val audio = File(audioPath)
        val pending = PendingAnalysis(
            audioFileName = audio.name,
            exerciseId = exerciseId,
            storyId = storyId,
            durationMs = durationMs,
            startedAt = System.currentTimeMillis(),
            processToken = token
        )
        // A marker that cannot be written only loses the offer to resume; the analysis goes on.
        try {
            markerFor(audio.name).writeText(PendingAnalysisCodec.encode(pending))
        } catch (_: java.io.IOException) {
        }
    }

    /** The analysis of [audioPath] is saved: nothing is pending any more. */
    suspend fun markFinished(audioPath: String) = withContext(dispatchers.io) {
        analysing -= File(audioPath).name
        markerFor(File(audioPath).name).delete()
        Unit
    }

    /** Analyses a killed app left unfinished, newest first; left-over markers are removed. */
    suspend fun interrupted(): List<PendingAnalysis> = withContext(dispatchers.io) {
        val markers = recordingsDir.listFiles { file -> file.isFile && file.name.endsWith(MARKER_SUFFIX) }.orEmpty()
        val pending = markers.mapNotNull { marker ->
            // An unreadable marker cannot be offered.
            PendingAnalysisCodec.decode(marker.readText()) ?: run { marker.delete(); null }
        }
        if (pending.isEmpty()) return@withContext emptyList()
        val saved = recordingRepository.getAllRecordings().mapNotNull { r -> r.filePath.takeIf { it.isNotBlank() }?.let { File(it).name } }.toSet()
        val selection = InterruptedAnalyses.select(pending, processToken, saved) { name -> File(recordingsDir, name).isFile }
        selection.stale.forEach { markerFor(it.audioFileName).delete() }
        selection.interrupted
    }

    /** The interrupted analysis of [audioFileName], if there is one. */
    suspend fun findInterrupted(audioFileName: String): PendingAnalysis? = interrupted().firstOrNull { it.audioFileName == audioFileName }

    fun audioPathOf(pending: PendingAnalysis): String = File(recordingsDir, pending.audioFileName).absolutePath

    /** Every file in the recordings folder that no saved recording names, with its markers: nothing owns them. */
    suspend fun deleteUnsavedTakes(): Int = withContext(dispatchers.io) {
        val saved = recordingRepository.getAllRecordings().mapNotNull { r -> r.filePath.takeIf { it.isNotBlank() }?.let { File(it).name } }.toSet()
        var count = 0
        recordingsDir.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
            val audioName = file.name.removeSuffix(MARKER_SUFFIX)
            if (audioName !in saved && audioName !in analysing) {
                if (!file.name.endsWith(MARKER_SUFFIX)) count++
                file.delete()
            }
        }
        count
    }

    /** Deletes the recording and its marker: the user chose not to analyse it. */
    suspend fun discard(pending: PendingAnalysis) = withContext(dispatchers.io) {
        File(recordingsDir, pending.audioFileName).delete()
        markerFor(pending.audioFileName).delete()
        Unit
    }

    private fun markerFor(audioFileName: String) = File(recordingsDir, audioFileName + MARKER_SUFFIX)

    companion object {
        const val MARKER_SUFFIX = ".pending.json"
    }
}
