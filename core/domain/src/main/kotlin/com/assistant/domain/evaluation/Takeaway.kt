package com.assistant.domain.evaluation

/**
 * What Evaluation shows first (PLAN.md U3b, UX redesign 3.6): the outcome, at most two strengths
 * and one priority, picked from the validated report. Everything here is a choice among things the
 * model already said; nothing is added or inferred (Hard Rule 4), and all of it stays an AI
 * opinion in the UI. The next exercise comes from the report's own `exercise_id`.
 */
data class Takeaway(
    val summary: FeedbackSummary?,
    val strengths: List<StrengthItem>,
    val priority: ProblemItem?,
    /** The weakest scored dimension, or null when every scored dimension has the same band. */
    val weakestDimensionKey: String?
) {
    /** True when the report gave nothing to show above the fold. */
    val isEmpty: Boolean get() = summary == null && strengths.isEmpty() && priority == null
}

object Takeaways {

    const val MAX_STRENGTHS = 2

    /**
     * Strengths and the priority that quote the answer come first, because a point with evidence
     * can be checked; ties keep the order the model listed them. A problem without a suggestion is
     * not offered as the priority: the user would have nothing to do about it.
     */
    fun of(report: EvaluationReport): Takeaway {
        val strengths = report.strengths
            .filter { it.point.isNotBlank() }
            .sortedBy { it.evidence.isBlank() }
            .take(MAX_STRENGTHS)
        val priority = report.problems
            .filter { it.point.isNotBlank() && it.suggestion.isNotBlank() }
            .minByOrNull { if (it.evidence.isBlank()) 1 else 0 }
        val notAssessable = report.notAssessable.toSet()
        val scored = report.dimensions.filter { it.key !in notAssessable && it.band in 1..5 }
        val weakest = scored.minByOrNull { it.band }
            ?.takeIf { weakest -> scored.any { it.band > weakest.band } }
            ?.key
        return Takeaway(
            summary = FeedbackSummaries.of(report),
            strengths = strengths,
            priority = priority,
            weakestDimensionKey = weakest
        )
    }
}
