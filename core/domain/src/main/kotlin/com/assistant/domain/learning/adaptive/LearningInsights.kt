package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.speech.RecordingRepository
import kotlinx.coroutines.flow.first

/** What Insights shows (P2.4 Task 10). Measured and AI-judged parts stay apart (Hard Rule 5). */
data class LearningInsights(
    val contextWeaknesses: List<ContextWeakness>,
    val slips: RecentSlips,
    val drillEffects: List<DrillEffect>
) {
    val isEmpty: Boolean
        get() = contextWeaknesses.isEmpty() && slips.isEmpty && drillEffects.isEmpty()
}

/**
 * Gathers stored history and runs the P2.4 rules over it. Reads only.
 */
class LearningInsightsUseCase(
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository,
    private val recordingRepository: RecordingRepository
) {
    suspend fun load(activities: List<PracticeActivity>): LearningInsights {
        val skills = learningRepository.getSkillsFlow().first()
        val observations = learningRepository.getAllObservations()
        val sessions = sessionRepository.getAllSessions().first()
        return LearningInsights(
            contextWeaknesses = ContextWeaknesses.from(skills, observations, sessions),
            slips = RegressionWatch.find(skills, observations, recordingRepository.getAllSpeechReports().asReversed()),
            drillEffects = ExerciseEffect.compute(activities, learningRepository.getExerciseAttempts(), observations)
        )
    }
}
