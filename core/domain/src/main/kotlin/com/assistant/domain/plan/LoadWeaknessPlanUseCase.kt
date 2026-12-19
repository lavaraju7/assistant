package com.assistant.domain.plan

import com.assistant.domain.baseline.LoadBaselineUseCase
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.Skill
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.speech.RecordingRepository
import java.time.Instant
import java.time.ZoneId

/** The plan and what changed since the last practice day; both null without a finished baseline. */
data class WeaknessPlanState(
    val plan: WeaknessPlan?,
    val lastPracticeAt: Long?,
    val changes: List<ItemChange>,
    /** The user's targets the plan was built with. */
    val targets: SpeakingTargets = SpeakingTargets.DEFAULT
)

/**
 * Reads stored baseline, recordings, skills and observations and builds the weakness plan (P3.4).
 * Reads only: nothing here runs a model or changes a skill (Hard Rule 6).
 */
class LoadWeaknessPlanUseCase(
    private val loadBaseline: LoadBaselineUseCase,
    private val recordingRepository: RecordingRepository,
    private val learningRepository: LearningRepository,
    /** The user's pace and filler targets (decision 119); the defaults when not given. */
    private val targetsSource: suspend () -> SpeakingTargets = { SpeakingTargets.DEFAULT }
) {
    suspend fun load(attempts: List<ExerciseAttempt>, skills: List<Skill>, zone: ZoneId): WeaknessPlanState {
        val targets = targetsSource()
        val report = loadBaseline.load(attempts).report ?: return WeaknessPlanState(null, null, emptyList(), targets)
        val recordings = recordingRepository.getAllRecordings()
            .filter { it.createdAt > report.completedAt }
            .mapNotNull { item -> recordingRepository.getSpeechReport(item.id)?.let { TimedReport(item.createdAt, it) } }
        val evidence = PlanEvidence(recordings, skills, learningRepository.getAllObservations())

        val plan = WeaknessPlanBuilder.build(report, evidence, zone, targets)
        val lastPracticeAt = recordings.maxOfOrNull { it.createdAt }
        // The value "before the last practice day": the same rules over everything before that day.
        val lastDayStart = lastPracticeAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli() }
        val before = lastDayStart?.let { WeaknessPlanBuilder.build(report, evidence.before(it), zone, targets) }
        return WeaknessPlanState(plan, lastPracticeAt, plan?.let { SinceLastPractice.changes(it, before) }.orEmpty(), targets)
    }
}
