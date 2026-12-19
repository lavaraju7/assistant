package com.assistant.domain.attempt

import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.SessionType
import com.assistant.domain.speech.RecordingRepository
import kotlinx.coroutines.flow.first

/**
 * Every attempt at an exercise that still has its recording, for [FourWeekMeasure]
 * (PLAN.md U6e, U6f). Reads only.
 */
class LoadRecentAttemptsUseCase(
    private val recordingRepository: RecordingRepository,
    evaluationRepository: EvaluationRepository,
    private val sessionRepository: SessionRepository
) {
    private val reader = AttemptReader(recordingRepository, evaluationRepository)

    suspend fun load(sinceMs: Long): List<Attempt> =
        sessionRepository.getAllSessions().first()
            .filter { it.type == SessionType.PRACTICE && it.mode.isNotBlank() && (it.endedAt ?: it.startedAt) >= sinceMs }
            .mapNotNull { session ->
                val recordingId = PracticeSessions.recordingIdFor(session.id) ?: return@mapNotNull null
                // A deleted recording leaves its session behind: there is nothing left to measure.
                if (recordingRepository.getRecording(recordingId) == null) return@mapNotNull null
                reader.attemptOf(recordingId, session.mode, session.endedAt ?: session.startedAt)
            }
}
