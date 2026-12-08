package com.assistant.domain.speech.live

import com.assistant.domain.speech.metrics.RmsLoudnessEstimator

/**
 * The live input level shown while recording (Practice's meter): one frame's loudness in dBFS and
 * its 0–1 meter position. Uses the same RMS and dBFS rule as the loudness metric, so the two never
 * disagree (PRAGMA_FINDINGS G4; it was a separate copy in `PracticeViewModel`).
 */
object InputLevel {
    /** Silence, and the lowest level reported. */
    const val SILENT_DBFS = -100.0

    /** The meter shows -60 dBFS and below as empty, 0 dBFS as full. */
    const val METER_FLOOR_DBFS = -60.0

    private val estimator = RmsLoudnessEstimator(silenceFloorDbfs = SILENT_DBFS)

    /** Loudness of 16-bit samples in dBFS, from [SILENT_DBFS] to 0. */
    fun dbfs(samples: ShortArray): Double {
        if (samples.isEmpty()) return SILENT_DBFS
        val normalised = FloatArray(samples.size) { samples[it] / 32768f }
        return estimator.rmsToDbfs(estimator.computeFrameRms(normalised, 0, normalised.size)).coerceAtMost(0.0)
    }

    /** Position on the meter, 0 (at or below [METER_FLOOR_DBFS]) to 1 (full scale). */
    fun meterPosition(dbfs: Double): Float =
        ((dbfs.coerceIn(METER_FLOOR_DBFS, 0.0) - METER_FLOOR_DBFS) / -METER_FLOOR_DBFS).toFloat()
}
