package com.assistant.domain.attempt

import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.SpeechReport
import kotlin.math.abs

/** Measured facts of one attempt, from its stored speech report. Never mixed with [Attempt.aiBands]. */
data class AttemptFacts(
    val durationSec: Double,
    val wordsPerMinute: Double,
    val fillersPer100Words: Double,
    val pausesPerMinute: Double,
    val confidence: MetricConfidence
) {
    companion object {
        fun from(report: SpeechReport) = AttemptFacts(
            durationSec = report.pace.value.totalDurationSec,
            wordsPerMinute = report.pace.value.overallWpm,
            fillersPer100Words = report.fluency.value.fillersPer100Words,
            pausesPerMinute = report.pauses.value.pausesPerMinute,
            confidence = report.pace.confidence
        )
    }
}

/**
 * One recorded attempt at an exercise (PLAN.md U3e). [aiBands] are the AI's band for each
 * dimension it scored, AI opinion kept apart from [facts] (Hard Rule 5). [facts] is null when the
 * recording's speech report is gone.
 */
data class Attempt(
    val recordingId: String,
    val exerciseId: String,
    val completedAt: Long,
    val wordCount: Int,
    val facts: AttemptFacts?,
    val aiBands: Map<String, Int>
)

enum class Measure { DURATION, PACE, FILLERS, PAUSES }

enum class Direction { LOWER, SAME, HIGHER }

data class MeasuredChange(val measure: Measure, val previous: Double, val current: Double, val direction: Direction)

/** The AI's band for one dimension in both attempts. Only dimensions scored in both are listed. */
data class BandChange(val dimension: String, val previous: Int, val current: Int)

enum class NotComparable {
    /** There is no earlier attempt, so there is nothing to compare with. */
    NO_PREVIOUS,

    /** The recording was not made for an exercise, so there is no "same exercise". */
    NOT_AN_EXERCISE,

    /** The two attempts were not at the same exercise. */
    DIFFERENT_EXERCISE,

    /** One attempt has no words to compare: a silent or unrecognised recording. */
    NO_TRANSCRIPT,

    /** One attempt is too short for its pace and fillers to mean anything. */
    TOO_SHORT,

    /** One attempt's measures are no longer stored. */
    NO_MEASURES,

    /** Either attempt's speech was recognised with low confidence, so its numbers are shaky (DESIGN-SPEC.md 6.4). */
    LOW_CONFIDENCE,

    /** The two attempts' speaking times differ by more than [AttemptComparisons.MAX_LENGTH_DIFFERENCE] (DESIGN-SPEC.md 6.4). */
    DIFFERENT_LENGTH
}

sealed interface AttemptComparison {
    data class Comparable(
        val previous: Attempt,
        val current: Attempt,
        /** Measured first (pace, fillers, pauses, length), then the AI's bands. */
        val measured: List<MeasuredChange>,
        val aiChanges: List<BandChange>
    ) : AttemptComparison

    data class Refused(val reason: NotComparable) : AttemptComparison
}

/**
 * Puts two attempts at the same exercise side by side. It only describes: it never calls a change
 * an improvement and never changes a skill (Hard Rule 6). Attempts that are not alike are refused
 * with a reason, not compared anyway.
 */
object AttemptComparisons {

    /** An attempt shorter than this has too little speech for pace or fillers to be steady. */
    const val MIN_DURATION_SEC = 15.0
    const val MIN_WORDS = 20

    /** Speaking times further apart than this share of the longer one are different conditions. */
    const val MAX_LENGTH_DIFFERENCE = 0.30

    /** Differences smaller than these are [Direction.SAME]; shared with the story comparison. */
    fun sameWithin(measure: Measure): Double = when (measure) {
        Measure.DURATION -> 5.0
        Measure.PACE -> 5.0
        Measure.FILLERS -> 0.5
        Measure.PAUSES -> 0.5
    }

    fun compare(previous: Attempt?, current: Attempt): AttemptComparison {
        if (previous == null) return AttemptComparison.Refused(NotComparable.NO_PREVIOUS)
        if (previous.exerciseId.isBlank() || current.exerciseId.isBlank()) {
            return AttemptComparison.Refused(NotComparable.NOT_AN_EXERCISE)
        }
        if (previous.exerciseId != current.exerciseId) {
            return AttemptComparison.Refused(NotComparable.DIFFERENT_EXERCISE)
        }
        if (previous.wordCount == 0 || current.wordCount == 0) {
            return AttemptComparison.Refused(NotComparable.NO_TRANSCRIPT)
        }
        val a = previous.facts
        val b = current.facts
        if (a == null || b == null) return AttemptComparison.Refused(NotComparable.NO_MEASURES)
        if (a.durationSec < MIN_DURATION_SEC || b.durationSec < MIN_DURATION_SEC ||
            previous.wordCount < MIN_WORDS || current.wordCount < MIN_WORDS
        ) {
            return AttemptComparison.Refused(NotComparable.TOO_SHORT)
        }
        if (a.confidence == MetricConfidence.LOW || b.confidence == MetricConfidence.LOW) {
            return AttemptComparison.Refused(NotComparable.LOW_CONFIDENCE)
        }
        if (abs(a.durationSec - b.durationSec) > MAX_LENGTH_DIFFERENCE * maxOf(a.durationSec, b.durationSec)) {
            return AttemptComparison.Refused(NotComparable.DIFFERENT_LENGTH)
        }
        val measured = listOf(
            change(Measure.PACE, a.wordsPerMinute, b.wordsPerMinute),
            change(Measure.FILLERS, a.fillersPer100Words, b.fillersPer100Words),
            change(Measure.PAUSES, a.pausesPerMinute, b.pausesPerMinute),
            change(Measure.DURATION, a.durationSec, b.durationSec)
        )
        val ai = current.aiBands.keys.filter { it in previous.aiBands }
            .map { BandChange(it, previous.aiBands.getValue(it), current.aiBands.getValue(it)) }
        return AttemptComparison.Comparable(
            previous = previous,
            current = current,
            measured = measured,
            aiChanges = ai
        )
    }

    /** The attempt before [current] at the same exercise, or null when there is none. */
    fun previousOf(current: Attempt, others: List<Attempt>): Attempt? =
        others.filter { it.recordingId != current.recordingId && it.exerciseId == current.exerciseId && it.completedAt < current.completedAt }
            .maxByOrNull { it.completedAt }

    private fun change(measure: Measure, previous: Double, current: Double): MeasuredChange {
        val diff = current - previous
        val direction = when {
            abs(diff) < sameWithin(measure) -> Direction.SAME
            diff < 0 -> Direction.LOWER
            else -> Direction.HIGHER
        }
        return MeasuredChange(measure, previous, current, direction)
    }
}
