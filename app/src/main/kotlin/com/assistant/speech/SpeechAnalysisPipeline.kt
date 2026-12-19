package com.assistant.speech

import com.assistant.domain.common.ProcessingStage
import com.assistant.domain.speech.SpeechAudio
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.speech.AlignedInterval
import com.assistant.domain.speech.AsrChunk
import com.assistant.domain.speech.AsrChunkPlanner
import com.assistant.domain.speech.AsrEngine
import com.assistant.domain.speech.AsrResult
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.ForcedAlignmentEngine
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.TranscriptAligner
import com.assistant.domain.speech.VadEngine
import com.assistant.domain.speech.live.LiveNudge
import com.assistant.domain.speech.metrics.RhythmMetrics
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.engine.speech.audio.AudioStorageCipher
import kotlinx.coroutines.flow.flow
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * Recording → VAD → ASR → optional word timing → speech report → saved recording (P2.5 Task 8,
 * decision 67). Moved unchanged from `PracticeViewModel`.
 * The caller owns everything around it: sessions, exercise attempts and UI state.
 */
class SpeechAnalysisPipeline @Inject constructor(
    private val audioCipher: AudioStorageCipher,
    private val vadEngine: VadEngine,
    private val asrEngine: AsrEngine,
    private val modelRepository: ModelRepository,
    private val recordingRepository: RecordingRepository,
    private val speechSettingsRepository: SpeechSettingsRepository,
    private val alignmentEngine: ForcedAlignmentEngine? = null
) {

    data class Result(val recordingId: String, val transcript: String, val report: SpeechReport)

    /** Thrown when the recording file is gone; the message is shown to the user. */
    class RecordingMissing : Exception("Recording file not found on disk")

    /**
     * Analyses and saves the encrypted recording at [uri].
     * @param sessionIdFor creates or names the session the recording belongs to, given the new
     *   recording id, its creation time and its duration; null for none.
     */
    suspend fun analyse(
        uri: String,
        durationMs: Long,
        liveNudges: List<LiveNudge>,
        onStage: (ProcessingStage) -> Unit,
        sessionIdFor: suspend (recordingId: String, createdAt: Long, totalDurationMs: Long) -> String?
    ): Result {
        onStage(ProcessingStage.READING_AUDIO)
        val file = File(uri)
        if (!file.exists()) throw RecordingMissing()

        // 1. Decrypt audio to PCM ShortArray
        val pcm = audioCipher.decryptToShortArray(file)
        val totalDurationMs = if (durationMs > 0) durationMs else SpeechAudio.durationMs(pcm.size.toLong())

        onStage(ProcessingStage.FINDING_SPEECH)

        // 2. VAD Segmentation
        val frameSize = 512
        val framesFlow = flow {
            var offset = 0
            var timestampMs = 0L
            while (offset < pcm.size) {
                val end = minOf(offset + frameSize, pcm.size)
                val chunk = pcm.copyOfRange(offset, end)
                val frame = if (chunk.size == frameSize) chunk else chunk.copyOf(frameSize)
                emit(AudioFrame(samples = frame, sampleRate = SpeechAudio.SAMPLE_RATE_HZ, timestampMs = timestampMs))
                timestampMs += SpeechAudio.durationMs(frameSize.toLong())
                offset += frameSize
            }
        }

        val segments = mutableListOf<SpeechSegment>()
        vadEngine.segments(framesFlow).collect { seg -> segments.add(seg) }

        // 3. ASR Transcription
        // Uses the installed speech recognition model (catalog role ASR). With none
        // installed the transcript stays empty, only the acoustic metrics are shown, and the
        // transcribing step is shown as skipped.
        if (!asrEngine.isLoaded) {
            modelRepository.getInstalledModelsByRole(ModelRole.ASR)
                .firstOrNull { it.status == ModelStatus.INSTALLED }
                ?.let {
                    onStage(ProcessingStage.TRANSCRIBING)
                    asrEngine.load(it)
                }
        }
        if (asrEngine.isLoaded) onStage(ProcessingStage.TRANSCRIBING)

        // One call per chunk of speech, at most 28 s each, at its real offset (decision 38):
        // Whisper covers 30 s per call, so one call for the whole recording lost words.
        val samplesPerMs = 16
        fun chunkPcm(chunk: AsrChunk): ShortArray {
            val from = (chunk.startMs * samplesPerMs).toInt().coerceIn(0, pcm.size)
            val to = (chunk.endMs * samplesPerMs).toInt().coerceIn(from, pcm.size)
            return pcm.copyOfRange(from, to)
        }
        val chunkResults = if (asrEngine.isLoaded) {
            AsrChunkPlanner.plan(segments, totalMs = pcm.size.toLong() / samplesPerMs)
                .map { chunk -> chunk to asrEngine.transcribe(chunkPcm(chunk), offsetMs = chunk.startMs) }
        } else {
            emptyList()
        }
        val recognisedText = chunkResults.joinToString(" ") { it.second.text.trim() }.trim()
        // Read before the aligner unloads the recogniser; empty when no model transcribed. It was a
        // hardcoded model name, recorded even when another model (or none) did the work (G3).
        val transcribedBy = if (chunkResults.isNotEmpty()) asrEngine.loadedModel?.id.orEmpty() else ""

        // 3b. Word timing from the optional speech-timing model (P2.2 Task 4, decision 47).
        // Whisper is unloaded first: the two are never resident together.
        val alignerModel = alignmentEngine?.let {
            modelRepository.getInstalledModelsByRole(ModelRole.ASR_ALIGNER)
                .firstOrNull { it.status == ModelStatus.INSTALLED }
        }
        var alignedShare: Double? = null
        var phones = emptyList<AlignedInterval>()
        var timedWords = chunkResults.flatMap { it.second.words }
        if (alignmentEngine != null && alignerModel != null && timedWords.isNotEmpty()) {
            onStage(ProcessingStage.TIMING_WORDS)
            asrEngine.unload()
            if (alignmentEngine.load(alignerModel) is LoadResult.Success) {
                try {
                    val aligned = chunkResults.map { (chunk, part) ->
                        val alignment = alignmentEngine.align(chunkPcm(chunk), chunk.startMs, part.text)
                        phones = phones + alignment.phones
                        TranscriptAligner.apply(part.words, alignment.words)
                    }
                    timedWords = aligned.flatMap { it.words }
                    alignedShare = aligned.sumOf { it.modelTimedCount }.toDouble() / timedWords.size
                } finally {
                    alignmentEngine.unload()
                }
            }
        }
        val asrResult = AsrResult(text = recognisedText, words = timedWords)
        val timingMeasured = (alignedShare ?: 0.0) >= TranscriptAligner.MEASURED_SHARE

        onStage(ProcessingStage.MEASURING)

        // 4. Compute metrics
        val fillerLexicon = speechSettingsRepository.getFillerLexicon()
        val report = SpeechMetricsCalculator.compute(
            pcm = pcm,
            sampleRate = SpeechAudio.SAMPLE_RATE_HZ,
            totalDurationMs = totalDurationMs,
            segments = segments,
            words = asrResult.words,
            fillerLexicon = fillerLexicon,
            // Aligned times count as real timestamps for pace windows and pauses (AS6).
            capabilities = asrEngine.capabilities.let { if (timingMeasured) it.copy(wordTimestamps = true) else it }
        ).copy(
            alignedWordShare = alignedShare,
            liveNudges = liveNudges,
            // Rhythm from the phone tier (P3.3, CC9); null without the speech-timing model.
            rhythm = RhythmMetrics.from(phones, alignedShare)
        )

        onStage(ProcessingStage.SAVING_REPORT)

        // 5. Apply retention policy and persist
        val retentionPolicy = speechSettingsRepository.getAudioRetentionPolicy()
        val retentionDeadline = when (retentionPolicy) {
            AudioRetentionPolicy.KEEP_FOREVER -> null
            AudioRetentionPolicy.THIRTY_DAYS -> System.currentTimeMillis() + (30L * 24 * 3600 * 1000)
            AudioRetentionPolicy.DELETE_AFTER_ANALYSIS -> null
        }

        val savedPath = if (retentionPolicy == AudioRetentionPolicy.DELETE_AFTER_ANALYSIS) {
            file.delete()
            ""
        } else {
            file.absolutePath
        }

        val recordingId = UUID.randomUUID().toString()
        val recordingItem = RecordingItem(
            id = recordingId,
            filePath = savedPath,
            durationMs = totalDurationMs,
            sampleRate = SpeechAudio.SAMPLE_RATE_HZ,
            fileSizeBytes = if (savedPath.isNotEmpty()) file.length() else 0L,
            createdAt = System.currentTimeMillis(),
            retentionDeadline = retentionDeadline
        )

        val sessionId = sessionIdFor(recordingId, recordingItem.createdAt, totalDurationMs)

        recordingRepository.saveRecording(
            recording = recordingItem,
            words = asrResult.words,
            report = report,
            asrModelId = transcribedBy,
            sessionId = sessionId
        )
        return Result(recordingId, recognisedText, report)
    }
}
