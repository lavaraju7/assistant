package com.assistant.domain.learning.adaptive

import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.interview.InterviewState
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillIntake
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.SessionType
import com.assistant.domain.speech.RecordingRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

/** What Insights shows (P2.4 Task 10). Measured and AI-judged parts stay apart (Hard Rule 5). */
data class LearningInsights(
    val contextWeaknesses: List<ContextWeakness>,
    val slips: RecentSlips,
    /** Established topic skills below the review level, weakest first (AI opinion). */
    val weakTopics: List<Skill>,
    val difficultyRange: DifficultyRangeResult,
    val drillEffects: List<DrillEffect>
) {
    val isEmpty: Boolean
        get() = contextWeaknesses.isEmpty() && slips.isEmpty && weakTopics.isEmpty() &&
            difficultyRange.byDifficulty.isEmpty() && drillEffects.isEmpty()
}

/**
 * Gathers stored history and runs the P2.4 rules over it. Reads only; [backfillTopics] is the
 * one write, adding topic observations for interviews evaluated before P2.4 (decision 57).
 */
class LearningInsightsUseCase(
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository,
    private val evaluationRepository: EvaluationRepository,
    private val recordingRepository: RecordingRepository,
    private val skillIntake: SkillIntake
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun load(activities: List<PracticeActivity>): LearningInsights {
        val skills = learningRepository.getSkillsFlow().first()
        val observations = learningRepository.getAllObservations()
        val sessions = sessionRepository.getAllSessions().first()
        return LearningInsights(
            contextWeaknesses = ContextWeaknesses.from(skills, observations, sessions),
            slips = RegressionWatch.find(skills, observations, recordingRepository.getAllSpeechReports().asReversed()),
            weakTopics = TopicKnowledge.weakTopics(skills),
            difficultyRange = DifficultyRange.compute(difficultyAnswers(sessions)),
            drillEffects = ExerciseEffect.compute(activities, learningRepository.getExerciseAttempts(), observations)
        )
    }

    /**
     * Adds a topic observation for each stored interview answer that has a content assessment
     * and none yet. Safe to run repeatedly: observation ids are fixed per assessment.
     * @return observations added.
     */
    suspend fun backfillTopics(): Int {
        val existing = learningRepository.getAllObservations().map { it.id }.toSet()
        var added = 0
        for ((session, state) in interviews(sessionRepository.getAllSessions().first())) {
            if (TopicKnowledge.skillId(state.topic) == null) continue
            for (question in state.questions) {
                val assessmentId = question.contentAssessmentId ?: continue
                if (TopicKnowledge.observationId(assessmentId) in existing) continue
                val assessment = evaluationRepository.getAssessment(assessmentId) ?: continue
                val observation = TopicKnowledge.observationFor(assessment, session.id, state.topic) ?: continue
                skillIntake.recordTopic(observation, state.topic)
                added++
            }
        }
        return added
    }

    private suspend fun difficultyAnswers(sessions: List<Session>): List<DifficultyAnswer> =
        interviews(sessions).flatMap { (session, state) ->
            state.questions.mapNotNull { question ->
                val difficulty = question.difficulty ?: return@mapNotNull null
                val assessment = question.contentAssessmentId?.let { evaluationRepository.getAssessment(it) }
                    ?.takeIf { it.kind == AssessmentKind.CONTENT } ?: return@mapNotNull null
                val notAssessable = assessment.report.notAssessable.toSet()
                val bands = assessment.report.dimensions.filter { it.key !in notAssessable && it.band in 1..5 }.map { it.band }
                if (bands.isEmpty()) null else DifficultyAnswer(session.id, difficulty, bands.average())
            }
        }

    private fun interviews(sessions: List<Session>): List<Pair<Session, InterviewState>> =
        sessions.filter { it.type == SessionType.INTERVIEW }.mapNotNull { session ->
            val state = session.stateJson?.let { runCatching { json.decodeFromString(InterviewState.serializer(), it) }.getOrNull() }
            state?.let { session to it }
        }
}
