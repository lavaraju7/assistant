package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.SpeechAudio
import kotlinx.serialization.Serializable
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Aggregated loudness metrics in dBFS across speech frames (F6.6).
 *
 * @property meanDbfs Mean loudness in dBFS across evaluated speech frames.
 * @property stdDevDbfs Standard deviation of loudness in dBFS across evaluated speech frames.
 * @property minDbfs Minimum observed loudness in dBFS.
 * @property maxDbfs Maximum observed loudness in dBFS.
 */
@Serializable
data class LoudnessMetrics(
    val meanDbfs: Double,
    val stdDevDbfs: Double,
    val minDbfs: Double,
    val maxDbfs: Double
)

/**
 * Root Mean Square (RMS) and loudness estimator in dBFS.
 *
 * Conforms to ARCHITECTURE.md section 6:
 * - 40 ms frames with 10 ms hop
 * - Loudness: RMS per frame in dBFS; mean and standard deviation over speech frames.
 */
class RmsLoudnessEstimator(
    val sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
    val frameDurationMs: Double = 40.0,
    val hopDurationMs: Double = 10.0,
    val silenceFloorDbfs: Double = -100.0
) {
    val frameSize: Int = ((sampleRate * frameDurationMs) / 1000.0).roundToInt()
    val hopSize: Int = ((sampleRate * hopDurationMs) / 1000.0).roundToInt()

    /**
     * Computes linear RMS of a frame.
     */
    fun computeFrameRms(frame: FloatArray, offset: Int = 0, length: Int = frameSize): Double {
        if (length <= 0) return 0.0
        var sumSquares = 0.0
        for (i in 0 until length) {
            val sample = frame[offset + i].toDouble()
            sumSquares += sample * sample
        }
        return sqrt(sumSquares / length)
    }

    /**
     * Converts linear RMS to decibels relative to full scale (dBFS).
     */
    fun rmsToDbfs(rms: Double): Double {
        if (rms <= 0.0) return silenceFloorDbfs
        val dbfs = 20.0 * log10(rms)
        return max(silenceFloorDbfs, dbfs)
    }

    /**
     * Computes frame-by-frame dBFS values across the audio stream.
     */
    fun processAudio(samples: FloatArray): List<Double> {
        if (samples.size < frameSize) return emptyList()
        val results = mutableListOf<Double>()
        var offset = 0
        while (offset + frameSize <= samples.size) {
            val rms = computeFrameRms(samples, offset, frameSize)
            results.add(rmsToDbfs(rms))
            offset += hopSize
        }
        return results
    }

    /**
     * Computes aggregated loudness metrics over speech frames.
     * If [speechMask] is provided, only frames where `speechMask[i] == true` are included.
     */
    fun computeMetrics(
        dbfsFrames: List<Double>,
        speechMask: List<Boolean>? = null
    ): LoudnessMetrics {
        val selected = if (speechMask != null && speechMask.size == dbfsFrames.size) {
            dbfsFrames.filterIndexed { idx, _ -> speechMask[idx] }
        } else {
            // By default, exclude silence below -50 dBFS if no mask is provided
            dbfsFrames.filter { it > -50.0 }
        }

        if (selected.isEmpty()) {
            return LoudnessMetrics(
                meanDbfs = silenceFloorDbfs,
                stdDevDbfs = 0.0,
                minDbfs = silenceFloorDbfs,
                maxDbfs = silenceFloorDbfs
            )
        }

        val mean = selected.sum() / selected.size
        var sumSqDiff = 0.0
        var minVal = Double.MAX_VALUE
        var maxVal = -Double.MAX_VALUE
        for (v in selected) {
            val diff = v - mean
            sumSqDiff += diff * diff
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
        val stdDev = sqrt(sumSqDiff / selected.size)

        return LoudnessMetrics(
            meanDbfs = mean,
            stdDevDbfs = stdDev,
            minDbfs = minVal,
            maxDbfs = maxVal
        )
    }
}
