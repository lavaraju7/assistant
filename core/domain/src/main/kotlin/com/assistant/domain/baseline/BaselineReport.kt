package com.assistant.domain.baseline

import com.assistant.domain.common.FocusArea
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.SpeechReport

/** What was stored for one baseline task: its recording's measurements and, if the user ran it, the AI assessment. */
data class BaselineTaskResult(
    val task: BaselineTask,
    val speech: SpeechReport?,
    val assessment: AssessmentRecord?
)

enum class MeasuredWeaknessKind(val area: FocusArea) {
    FILLER_WORDS(FocusArea.DELIVERY),
    PACE_TOO_FAST(FocusArea.DELIVERY),
    PACE_TOO_SLOW(FocusArea.DELIVERY)
}

/** A weakness found by measuring the recordings. [value] is fillers per 100 words, or words per minute for pace. */
data class MeasuredWeakness(
    val kind: MeasuredWeaknessKind,
    val value: Double,
    val tasksCounted: Int,
    val confidence: MetricConfidence,
    /** How far past its limit, as a ratio; the list is ordered by this. */
    val severity: Double
) {
    val area: FocusArea get() = kind.area
}

/** A weakness the AI model judged: a rubric dimension whose bands were low. An opinion, never a measurement. */
data class AiWeakness(
    val dimensionKey: String,
    val area: FocusArea,
    val meanBand: Double,
    val tasksScored: Int,
    val confidence: AssessmentConfidence
)

sealed interface BaselineReport {
    /** The five tasks are not all done: nothing is ranked (Hard Rule 6). */
    data class NotEnoughData(val missingTaskIds: List<String>) : BaselineReport

    /**
     * All five tasks are done. [measured] and [aiJudged] stay apart (Hard Rule 5). Either list can
     * be empty because nothing is weak, or because there was too little to say:
     * [measuredPossible] and [aiPossible] tell which.
     */
    data class Ready(
        val completedAt: Long,
        val measured: List<MeasuredWeakness>,
        val aiJudged: List<AiWeakness>,
        val recordingsMeasured: Int,
        val tasksEvaluated: Int
    ) : BaselineReport {
        val measuredPossible: Boolean get() = recordingsMeasured >= BaselineReportBuilder.MIN_TASKS
        val aiPossible: Boolean get() = tasksEvaluated >= BaselineReportBuilder.MIN_TASKS

        /** Answers still without an AI review. Above zero the report is labelled incomplete. */
        val aiReviewsMissing: Int get() = BaselineTasks.ALL.size - tasksEvaluated
        val isFullyReviewed: Boolean get() = aiReviewsMissing == 0
    }
}

/**
 * Measurements from the tasks recorded so far in a round that is not finished. Shown as
 * provisional and never ranked or turned into weaknesses (Hard Rule 6); the measured values only.
 */
data class EarlyMeasures(
    val tasksRecorded: Int,
    /** Recordings long and clear enough to measure; the medians come from these. */
    val tasksMeasured: Int,
    val medianWpm: Double,
    val medianFillersPer100Words: Double
)

/**
 * Turns a finished round into a ranked weakness list. Pure and deterministic.
 *
 * A weakness needs evidence from at least [MIN_TASKS] of the five tasks, so one recording or one
 * response never decides anything (Hard Rule 6). Thresholds are first guesses, as the live coach's
 * are (decision 50); they are named here so they can be tuned in one place after device use.
 */
object BaselineReportBuilder {
    const val MIN_TASKS = 3

    /** Fillers per 100 words at or above which fillers count as a weakness. */
    const val FILLERS_PER_100_WORDS_HIGH = 5.0
    const val PACE_FAST_WPM = 170.0
    const val PACE_SLOW_WPM = 105.0

    /** A rubric dimension whose mean band is below this is listed. */
    const val AI_WEAK_BELOW_BAND = 3.5

    fun build(round: BaselineRound, results: List<BaselineTaskResult>): BaselineReport {
        val present = results.map { it.task.id }.toSet()
        val missing = BaselineTasks.ALL.map { it.id }.filter { it !in present }
        if (missing.isNotEmpty()) return BaselineReport.NotEnoughData(missing)

        val reports = results.mapNotNull { r -> r.speech?.takeIf { it.pace.confidence != MetricConfidence.LOW } }
        val assessments = results.mapNotNull { it.assessment }
        return BaselineReport.Ready(
            completedAt = round.completedAt,
            measured = if (reports.size >= MIN_TASKS) measuredWeaknesses(reports) else emptyList(),
            aiJudged = if (assessments.size >= MIN_TASKS) aiWeaknesses(assessments) else emptyList(),
            recordingsMeasured = reports.size,
            tasksEvaluated = assessments.size
        )
    }

    /**
     * Provisional measurements of an unfinished round: medians over the recordings measured so
     * far, with the same quality filter as [build]. Null when nothing could be measured yet.
     */
    fun early(results: List<BaselineTaskResult>): EarlyMeasures? {
        val reports = results.mapNotNull { r -> r.speech?.takeIf { it.pace.confidence != MetricConfidence.LOW } }
        if (reports.isEmpty()) return null
        return EarlyMeasures(
            tasksRecorded = results.size,
            tasksMeasured = reports.size,
            medianWpm = median(reports.map { it.pace.value.overallWpm }),
            medianFillersPer100Words = median(reports.map { it.fluency.value.fillersPer100Words })
        )
    }

    private fun measuredWeaknesses(reports: List<SpeechReport>): List<MeasuredWeakness> {
        val confidence = reports.minOf { it.pace.confidence }
        val fillers = median(reports.map { it.fluency.value.fillersPer100Words })
        val wpm = median(reports.map { it.pace.value.overallWpm })
        return buildList {
            if (fillers >= FILLERS_PER_100_WORDS_HIGH) {
                add(MeasuredWeakness(MeasuredWeaknessKind.FILLER_WORDS, fillers, reports.size, confidence, fillers / FILLERS_PER_100_WORDS_HIGH))
            }
            if (wpm > PACE_FAST_WPM) {
                add(MeasuredWeakness(MeasuredWeaknessKind.PACE_TOO_FAST, wpm, reports.size, confidence, wpm / PACE_FAST_WPM))
            }
            if (wpm in 1.0..PACE_SLOW_WPM) {
                add(MeasuredWeakness(MeasuredWeaknessKind.PACE_TOO_SLOW, wpm, reports.size, confidence, PACE_SLOW_WPM / wpm))
            }
        }.sortedWith(compareByDescending<MeasuredWeakness> { it.severity }.thenBy { it.kind.ordinal })
    }

    private fun aiWeaknesses(assessments: List<AssessmentRecord>): List<AiWeakness> {
        val bands = HashMap<String, MutableList<Int>>()
        assessments.forEach { record ->
            record.report.dimensions
                .filter { it.key !in record.report.notAssessable && it.band in 1..5 }
                .forEach { bands.getOrPut(it.key) { mutableListOf() } += it.band }
        }
        val lowestConfidence = assessments.minOf { it.confidence }
        return bands.mapNotNull { (key, list) ->
            val area = FocusArea.entries.firstOrNull { key in it.dimensions } ?: return@mapNotNull null
            val mean = list.average()
            if (list.size < MIN_TASKS || mean >= AI_WEAK_BELOW_BAND) return@mapNotNull null
            AiWeakness(
                dimensionKey = key,
                area = area,
                meanBand = mean,
                tasksScored = list.size,
                // An AI opinion over at most five answers is never shown as high confidence.
                confidence = if (list.size < BaselineTasks.ALL.size) AssessmentConfidence.LOW
                else minOf(lowestConfidence, AssessmentConfidence.MEDIUM)
            )
        }.sortedWith(compareBy<AiWeakness> { it.meanBand }.thenBy { it.dimensionKey })
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}
