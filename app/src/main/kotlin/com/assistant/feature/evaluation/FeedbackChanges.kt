package com.assistant.feature.evaluation

import com.assistant.R
import com.assistant.domain.attempt.AttemptComparison
import com.assistant.domain.attempt.Direction
import com.assistant.domain.attempt.Measure
import com.assistant.domain.attempt.MeasuredChange
import com.assistant.domain.attempt.NotComparable
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.ui.UiText
import com.assistant.ui.components.Change
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The words beside each measured value on Feedback (DESIGN-SPEC.md 6.4): how it moved since the last
 * comparable attempt. A move is called better or worse only against the user's own target
 * (decision 119); without a target it is described, never judged. It changes no skill (Hard Rule 6).
 */
object FeedbackChanges {

    /**
     * The change for [measure], or null when there is nothing to say: no earlier attempt, or the
     * recording was not an exercise. A refused comparison becomes [Change.NotComparable] with its reason.
     */
    fun of(comparison: AttemptComparison?, measure: Measure, targets: SpeakingTargets): Change? = when (comparison) {
        null -> null
        is AttemptComparison.Refused -> refusalReason(comparison.reason)?.let { Change.NotComparable(UiText.of(it)) }
        is AttemptComparison.Comparable -> comparison.measured.firstOrNull { it.measure == measure }?.let { describe(it, targets) }
    }

    /** The reason text for a refusal worth showing; null for "no earlier attempt" and "not an exercise". */
    fun refusalReason(reason: NotComparable): Int? = when (reason) {
        NotComparable.NO_PREVIOUS, NotComparable.NOT_AN_EXERCISE -> null
        NotComparable.DIFFERENT_EXERCISE -> R.string.feedback_nc_different_exercise
        NotComparable.NO_TRANSCRIPT -> R.string.feedback_nc_no_transcript
        NotComparable.TOO_SHORT -> R.string.feedback_nc_too_short
        NotComparable.NO_MEASURES -> R.string.feedback_nc_no_measures
        NotComparable.LOW_CONFIDENCE -> R.string.feedback_nc_low_confidence
        NotComparable.DIFFERENT_LENGTH -> R.string.feedback_nc_different_length
    }

    private fun describe(change: MeasuredChange, targets: SpeakingTargets): Change {
        if (change.direction == Direction.SAME) return Change.Same(UiText.of(R.string.feedback_change_same))
        val up = change.direction == Direction.HIGHER
        val amount = amount(change.measure, abs(change.current - change.previous))
        val target = targetOf(change.measure, targets)
            ?: return Change.Moved(UiText.of(if (up) R.string.feedback_change_higher else R.string.feedback_change_lower, amount), up)
        val before = distance(change.previous, target)
        val now = distance(change.current, target)
        return when {
            now < before -> Change.Better(
                UiText.of(if (up) R.string.feedback_change_higher_closer else R.string.feedback_change_lower_closer, amount), up
            )
            now > before -> Change.Worse(
                UiText.of(if (up) R.string.feedback_change_higher_further else R.string.feedback_change_lower_further, amount), up
            )
            // Both inside the target: it moved, and neither value is better.
            else -> Change.Moved(UiText.of(if (up) R.string.feedback_change_higher else R.string.feedback_change_lower, amount), up)
        }
    }

    /** The user's target range for [measure]; pauses and length have none. */
    fun targetOf(measure: Measure, targets: SpeakingTargets): ClosedFloatingPointRange<Double>? = when (measure) {
        Measure.PACE -> targets.paceMinWpm..targets.paceMaxWpm
        Measure.FILLERS -> 0.0..targets.fillersMaxPer100Words
        Measure.PAUSES, Measure.DURATION -> null
    }

    /** How far [value] is outside [target]; zero inside it. */
    private fun distance(value: Double, target: ClosedFloatingPointRange<Double>): Double = when {
        value < target.start -> target.start - value
        value > target.endInclusive -> value - target.endInclusive
        else -> 0.0
    }

    private fun amount(measure: Measure, diff: Double): String = when (measure) {
        Measure.PACE, Measure.DURATION -> diff.roundToInt().toString()
        Measure.FILLERS, Measure.PAUSES -> String.format(Locale.ROOT, "%.1f", diff)
    }
}
