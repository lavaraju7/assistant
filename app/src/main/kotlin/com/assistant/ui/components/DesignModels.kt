package com.assistant.ui.components

import com.assistant.domain.learning.ActivityStatus
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.ui.UiText

/**
 * The UI models the design-system components take (DESIGN-SPEC.md section 4). ViewModels map
 * domain types to them; the components never see a domain type.
 */

/** Where a value on screen comes from (hard rule 5). Every number sits under one of these. */
sealed interface Evidence {
    /** Measured from the audio, with the measurement's own confidence. */
    data class Measured(val confidence: MetricConfidence) : Evidence

    /** An AI opinion from the on-device model. [partial] marks a short or partly parsed review. */
    data class AiOpinion(val partial: Boolean = false) : Evidence

    /** No value yet, and why, so absence is explained rather than hidden. */
    data class NotEnough(val reason: UiText) : Evidence
}

/**
 * How a value moved since the last comparable attempt. Which way counts as better is decided by the
 * caller against the user's target, never by the sign of the number alone.
 */
sealed interface Change {
    /** Moved towards the target. [up] is the number's own direction, which the arrow shows. */
    data class Better(val text: UiText, val up: Boolean = false) : Change

    /** Moved away from the target. */
    data class Worse(val text: UiText, val up: Boolean = true) : Change

    /** Moved, with no target to say whether that is better. */
    data class Moved(val text: UiText, val up: Boolean) : Change

    data class Same(val text: UiText) : Change

    /** The attempts are not comparable (different conditions, too little speech); says why. */
    data class NotComparable(val reason: UiText) : Change
}

/** Why an exercise is offered, shown as a tag on its card. */
sealed interface PracticeKind {
    data object Recommended : PracticeKind

    /** A review is due; [daysOverdue] is null when the history does not say by how much. */
    data class RevisionDue(val daysOverdue: Int?) : PracticeKind

    data object Optional : PracticeKind
    data object Baseline : PracticeKind

    companion object {
        /**
         * The tag for an activity from its history and the ranker's reason. A due review wins; an
         * activity tied to a weakness, a plan item, a focus objective or a user priority is
         * recommended; variety picks (new, not done lately) and unranked activities are optional.
         */
        fun of(status: ActivityStatus?, reason: RecommendationReason?): PracticeKind = when {
            reason is RecommendationReason.ReviewDue -> RevisionDue(reason.daysOverdue)
            status == ActivityStatus.DUE_FOR_REVISION -> RevisionDue(null)
            reason == null -> Optional
            reason is RecommendationReason.NewActivity || reason is RecommendationReason.NotPractisedRecently -> Optional
            else -> Recommended
        }
    }
}

/** The states of a recording, each shown with words and an icon as well as colour. */
enum class RecState { READY, RECORDING, PAUSED, STOPPING, STOPPED }

/** The state of the two kinds of model, as the header chip shows them. */
enum class ModelState { READY, MISSING, LOADING }

/** A step of a multi-part task such as the baseline. */
data class Step(val label: String, val status: StepStatus)

enum class StepStatus { DONE, CURRENT, TO_DO }

/** Where a value and its target band sit on a track, as fractions of the track's width. */
data class TargetScale(val min: Double, val max: Double) {
    init {
        require(max > min) { "the scale must have a positive span" }
    }

    /** The fraction of the track for [value], clamped to the track. */
    fun fraction(value: Double): Float = ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
}

/** The periods a trend can be shown for. */
enum class Period { WEEK, MONTH, ALL }
