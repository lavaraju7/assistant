package com.assistant.feature.progress

import androidx.annotation.StringRes
import com.assistant.R
import com.assistant.domain.speech.metrics.SpeechReport

/**
 * The measured speech metrics Progress charts (PRAGMA_FINDINGS S4). Adding one is a new entry here,
 * not a new builder function.
 *
 * @property valueOf the metric from one report, or null when the report has no usable value.
 * @property decimals digits shown after the point in a chart label.
 */
enum class MeasuredMetric(
    val key: String,
    @StringRes val titleRes: Int,
    @StringRes val unitRes: Int,
    val lowerIsBetter: Boolean,
    val decimals: Int,
    val valueOf: (SpeechReport) -> Double?
) {
    PACE(
        "pace_wpm", R.string.progress_metric_pace_title, R.string.progress_metric_pace_unit,
        lowerIsBetter = false, decimals = 0,
        valueOf = { report -> report.pace.value.overallWpm.takeIf { it > 0.0 } }
    ),
    PAUSES(
        "pause_rate", R.string.progress_metric_pauses_title, R.string.progress_metric_pauses_unit,
        lowerIsBetter = true, decimals = 1,
        valueOf = { report -> report.pauses.value.pausesPerMinute.takeIf { it >= 0.0 } }
    ),
    FILLERS(
        "filler_rate", R.string.progress_metric_fillers_title, R.string.progress_metric_fillers_unit,
        lowerIsBetter = true, decimals = 1,
        valueOf = { report -> report.fluency.value.fillersPer100Words.takeIf { it >= 0.0 } }
    )
}
