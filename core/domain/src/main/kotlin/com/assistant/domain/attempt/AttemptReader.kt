package com.assistant.domain.attempt

import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.speech.RecordingRepository

/** Reads one stored recording as an [Attempt]: its words, its measures and the AI's bands, kept apart. */
class AttemptReader(
    private val recordingRepository: RecordingRepository,
    private val evaluationRepository: EvaluationRepository
) {
    suspend fun attemptOf(recordingId: String, exerciseId: String, completedAt: Long): Attempt {
        val report = recordingRepository.getSpeechReport(recordingId)
        val assessment = evaluationRepository.getAssessmentsForRecording(recordingId).firstOrNull()
        val bands = assessment?.report?.let { r ->
            r.dimensions.filter { it.key !in r.notAssessable && it.band in 1..5 }.associate { it.key to it.band }
        }.orEmpty()
        return Attempt(
            recordingId = recordingId,
            exerciseId = exerciseId,
            completedAt = completedAt,
            wordCount = recordingRepository.getTranscriptWords(recordingId).size,
            facts = report?.let(AttemptFacts::from),
            aiBands = bands
        )
    }
}
