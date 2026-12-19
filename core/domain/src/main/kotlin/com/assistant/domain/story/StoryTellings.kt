package com.assistant.domain.story

import com.assistant.domain.attempt.AttemptComparisons
import com.assistant.domain.attempt.Measure
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.StoryRubric
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.SpeechReport
import kotlin.math.abs

/** Measured facts of one telling, from its stored speech report. */
data class TellingFacts(
    val durationSec: Double,
    val wordsPerMinute: Double,
    val fillersPer100Words: Double,
    val pausesPerMinute: Double,
    val confidence: MetricConfidence
) {
    companion object {
        fun from(report: SpeechReport) = TellingFacts(
            durationSec = report.pace.value.totalDurationSec,
            wordsPerMinute = report.pace.value.overallWpm,
            fillersPer100Words = report.fluency.value.fillersPer100Words,
            pausesPerMinute = report.pauses.value.pausesPerMinute,
            confidence = report.pace.confidence
        )
    }
}

/**
 * The AI's story bands for one telling: story rubric keys only, in rubric order. AI opinion, kept
 * apart from [TellingFacts] (Hard Rule 5).
 */
data class TellingAiBands(val bands: Map<String, Int>, val confidence: AssessmentConfidence) {
    val mean: Double get() = bands.values.average()

    companion object {
        /** Null when the assessment scored none of the story keys. */
        fun from(record: AssessmentRecord): TellingAiBands? {
            val byKey = record.report.dimensions.associate { it.key to it.band }
            val bands = StoryRubric.KEYS.mapNotNull { key -> byKey[key]?.let { key to it } }.toMap()
            return if (bands.isEmpty()) null else TellingAiBands(bands, record.confidence)
        }
    }
}

/** One telling of a story: a recording linked to the story through its exercise attempt. */
data class StoryTelling(
    val attemptId: String,
    val exerciseId: String,
    val completedAt: Long,
    val recordingId: String?,
    val facts: TellingFacts?,
    val ai: TellingAiBands?
)

enum class ChangeKind { DURATION, PACE, FILLERS, PAUSES, AI_STORY_MEAN }

enum class ChangeDirection { LOWER, SAME, HIGHER }

data class TellingChange(val kind: ChangeKind, val first: Double, val latest: Double, val direction: ChangeDirection)

/**
 * First and latest telling side by side (SPEC.md CC7, PLAN.md ST5). [changes] is empty until there
 * are [StoryTellings.MIN_TELLINGS_FOR_CHANGE] tellings: two tellings are shown, never called a
 * change. Showing these values never changes a skill (Hard Rule 6).
 */
data class StoryComparison(
    val first: StoryTelling,
    val latest: StoryTelling,
    val tellingCount: Int,
    val changes: List<TellingChange>
) {
    val canShowChange: Boolean get() = tellingCount >= StoryTellings.MIN_TELLINGS_FOR_CHANGE
}

object StoryTellings {
    const val MIN_TELLINGS_FOR_CHANGE = 3

    /** Differences smaller than these are reported as [ChangeDirection.SAME]. */
    private val sameWithin = mapOf(
        ChangeKind.DURATION to AttemptComparisons.sameWithin(Measure.DURATION),
        ChangeKind.PACE to AttemptComparisons.sameWithin(Measure.PACE),
        ChangeKind.FILLERS to AttemptComparisons.sameWithin(Measure.FILLERS),
        ChangeKind.PAUSES to AttemptComparisons.sameWithin(Measure.PAUSES),
        ChangeKind.AI_STORY_MEAN to 0.25
    )

    /** Attempts that told [storyId], oldest first. */
    fun attemptsFor(storyId: String, attempts: List<ExerciseAttempt>): List<ExerciseAttempt> =
        attempts.filter { it.storyId == storyId }.sortedBy { it.completedAt }

    /** Null with fewer than two tellings: there is nothing to put side by side. */
    fun compare(tellings: List<StoryTelling>): StoryComparison? {
        if (tellings.size < 2) return null
        val ordered = tellings.sortedBy { it.completedAt }
        val first = ordered.first()
        val latest = ordered.last()
        val changes = if (ordered.size < MIN_TELLINGS_FOR_CHANGE) emptyList() else buildList {
            val a = first.facts
            val b = latest.facts
            if (a != null && b != null) {
                add(change(ChangeKind.DURATION, a.durationSec, b.durationSec))
                add(change(ChangeKind.PACE, a.wordsPerMinute, b.wordsPerMinute))
                add(change(ChangeKind.FILLERS, a.fillersPer100Words, b.fillersPer100Words))
                add(change(ChangeKind.PAUSES, a.pausesPerMinute, b.pausesPerMinute))
            }
            val aiA = first.ai
            val aiB = latest.ai
            if (aiA != null && aiB != null) add(change(ChangeKind.AI_STORY_MEAN, aiA.mean, aiB.mean))
        }
        return StoryComparison(first, latest, ordered.size, changes)
    }

    private fun change(kind: ChangeKind, first: Double, latest: Double): TellingChange {
        val diff = latest - first
        val direction = when {
            abs(diff) < sameWithin.getValue(kind) -> ChangeDirection.SAME
            diff < 0 -> ChangeDirection.LOWER
            else -> ChangeDirection.HIGHER
        }
        return TellingChange(kind, first, latest, direction)
    }
}

/** Reads a story's tellings from stored attempts, speech reports and assessments. Reads only. */
class LoadStoryTellingsUseCase(
    private val recordingRepository: RecordingRepository,
    private val evaluationRepository: EvaluationRepository
) {
    suspend fun load(storyId: String, attempts: List<ExerciseAttempt>): List<StoryTelling> =
        StoryTellings.attemptsFor(storyId, attempts).map { attempt ->
            val recordingId = attempt.sessionId?.let(PracticeSessions::recordingIdFor)
            StoryTelling(
                attemptId = attempt.id,
                exerciseId = attempt.exerciseId,
                completedAt = attempt.completedAt,
                recordingId = recordingId,
                facts = recordingId?.let { recordingRepository.getSpeechReport(it) }?.let(TellingFacts::from),
                ai = recordingId?.let { evaluationRepository.getAssessmentsForRecording(it).firstOrNull() }
                    ?.let(TellingAiBands::from)
            )
        }
}
