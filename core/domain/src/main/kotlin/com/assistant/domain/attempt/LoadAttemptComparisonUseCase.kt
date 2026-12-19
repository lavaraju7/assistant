package com.assistant.domain.attempt

import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.SessionType
import com.assistant.domain.speech.RecordingRepository
import kotlinx.coroutines.flow.first

/**
 * Finds the attempt before a recording at the same exercise and compares the two (PLAN.md U3e).
 * Reads only: it saves nothing and touches no skill (Hard Rule 6).
 */
class LoadAttemptComparisonUseCase(
    private val recordingRepository: RecordingRepository,
    private val evaluationRepository: EvaluationRepository,
    private val sessionRepository: SessionRepository
) {
    suspend fun load(recordingId: String): AttemptComparison {
        val session = sessionRepository.getSession(PracticeSessions.sessionIdFor(recordingId))
            ?: return AttemptComparison.Refused(NotComparable.NOT_AN_EXERCISE)
        if (session.mode.isBlank()) return AttemptComparison.Refused(NotComparable.NOT_AN_EXERCISE)
        val current = attemptOf(recordingId, session.mode, session.endedAt ?: session.startedAt)

        val earlier = sessionRepository.getAllSessions().first()
            .filter { it.type == SessionType.PRACTICE && it.mode == session.mode && it.id != session.id }
            .mapNotNull { other ->
                val id = PracticeSessions.recordingIdFor(other.id) ?: return@mapNotNull null
                // A deleted recording leaves its session behind: it cannot be compared with.
                if (recordingRepository.getRecording(id) == null) return@mapNotNull null
                attemptOf(id, other.mode, other.endedAt ?: other.startedAt)
            }
        return AttemptComparisons.compare(AttemptComparisons.previousOf(current, earlier), current)
    }

    private suspend fun attemptOf(recordingId: String, exerciseId: String, completedAt: Long): Attempt {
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
