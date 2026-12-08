package com.assistant.domain.evaluation

import kotlin.math.roundToInt

/** Verdict level for the feedback headline (SPEC.md S9, decision 32). Worded by the UI from fixed strings. */
enum class FeedbackVerdict { STRONG, SOLID, DEVELOPING, EARLY }

/**
 * The Session feedback headline (M11 Task 7, SPEC.md S4): the mean of this answer's scored bands,
 * its top-rated dimension, and a verdict level. Everything here is computed by code from the
 * validated report; the model writes none of it (Hard Rule 4).
 */
data class FeedbackSummary(
    val meanBand: Double,
    val topDimensionKey: String,
    val verdict: FeedbackVerdict,
    val scoredDimensions: Int
)

object FeedbackSummaries {

    const val STRONG_FROM = 4.0
    const val SOLID_FROM = 3.0
    const val DEVELOPING_FROM = 2.0

    /**
     * Null when no dimension was scored (all not assessable), so the screen shows no headline
     * rather than a made-up number. Ties for the top dimension go to the one listed first.
     */
    fun of(report: EvaluationReport): FeedbackSummary? {
        val notAssessable = report.notAssessable.toSet()
        val scored = report.dimensions.filter { it.key !in notAssessable && it.band in 1..5 }
        if (scored.isEmpty()) return null
        val mean = (scored.map { it.band }.average() * 10).roundToInt() / 10.0
        val top = scored.maxBy { it.band } // first of the highest, by list order
        return FeedbackSummary(
            meanBand = mean,
            topDimensionKey = top.key,
            verdict = when {
                mean >= STRONG_FROM -> FeedbackVerdict.STRONG
                mean >= SOLID_FROM -> FeedbackVerdict.SOLID
                mean >= DEVELOPING_FROM -> FeedbackVerdict.DEVELOPING
                else -> FeedbackVerdict.EARLY
            },
            scoredDimensions = scored.size
        )
    }
}
