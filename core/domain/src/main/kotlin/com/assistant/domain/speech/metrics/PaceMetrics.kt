package com.assistant.domain.speech.metrics

import kotlinx.serialization.Serializable

/**
 * Pace metrics calculated across a 10-second window (F6.1).
 */
@Serializable
data class WindowRate(
    val windowIndex: Int,
    val startSec: Double,
    val endSec: Double,
    val speechDurationSec: Double,
    val wordCount: Int,
    val wpm: Double
)

/**
 * Speaking pace metrics as defined in ARCHITECTURE.md section 8.1 and F6.1.
 *
 * @property totalDurationSec T = recording duration excluding user-paused time.
 * @property speechDurationSec S = summed VAD speech time.
 * @property wordCountExcludingFillers W = word count excluding fillers.
 * @property overallWpm W / (T / 60.0) words per minute.
 * @property articulationWpm W / (S / 60.0) words per minute of active speech.
 * @property windowedRates Rate per 10-second window with at least 3s of speech.
 * @property paceConsistencyCv Coefficient of variation across eligible 10s windows (sigma / mu).
 * @property minWindowWpm Minimum pace among eligible windows.
 * @property maxWindowWpm Maximum pace among eligible windows.
 * @property stdDevWindowWpm Standard deviation of pace across eligible windows.
 */
@Serializable
data class PaceMetrics(
    val totalDurationSec: Double,
    val speechDurationSec: Double,
    val wordCountExcludingFillers: Int,
    val overallWpm: Double,
    val articulationWpm: Double,
    val windowedRates: List<WindowRate>,
    val paceConsistencyCv: Double,
    val minWindowWpm: Double,
    val maxWindowWpm: Double,
    val stdDevWindowWpm: Double
)
