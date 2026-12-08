package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.SpeechAudio
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Result of pitch estimation on a single audio frame.
 *
 * @property f0Hz Estimated fundamental frequency in Hertz, or null if unvoiced.
 * @property isVoiced Whether the frame contains voiced speech.
 * @property aperiodicity The normalized difference value at the detected period (lower is more periodic).
 */
@Serializable
data class PitchFrame(
    val f0Hz: Double?,
    val isVoiced: Boolean,
    val aperiodicity: Double
)

/**
 * Aggregated fundamental frequency metrics across voiced frames (F6.6).
 *
 * @property medianF0Hz Median fundamental frequency in Hz.
 * @property stdDevSemitones Standard deviation of F0 in semitones around the median.
 * @property p5F0Hz 5th percentile fundamental frequency in Hz.
 * @property p95F0Hz 95th percentile fundamental frequency in Hz.
 * @property voicedRatio Ratio of voiced frames to total frames analyzed.
 */
@Serializable
data class PitchMetrics(
    val medianF0Hz: Double,
    val stdDevSemitones: Double,
    val p5F0Hz: Double,
    val p95F0Hz: Double,
    val voicedRatio: Double
)

/**
 * YIN fundamental frequency (pitch) estimator.
 *
 * Implements the YIN algorithm (de Cheveigné & Kawahara, 2002) with:
 * 1. Squared difference function.
 * 2. Cumulative mean normalized difference function.
 * 3. Absolute thresholding for candidate period selection.
 * 4. Parabolic interpolation for sub-sample accuracy.
 *
 * Conforms to ARCHITECTURE.md section 6:
 * - 40 ms frames with 10 ms hop
 * - Search range 60–400 Hz
 * - Reports median F0, semitone variability, and 5th–95th percentile range.
 */
class YinPitchEstimator(
    val sampleRate: Int = SpeechAudio.SAMPLE_RATE_HZ,
    val frameDurationMs: Double = 40.0,
    val hopDurationMs: Double = 10.0,
    val minFrequency: Double = 60.0,
    val maxFrequency: Double = 400.0,
    val threshold: Double = 0.15
) {
    val frameSize: Int = ((sampleRate * frameDurationMs) / 1000.0).roundToInt()
    val hopSize: Int = ((sampleRate * hopDurationMs) / 1000.0).roundToInt()

    // Minimum and maximum lag (tau) in samples corresponding to frequency bounds
    private val minTau: Int = max(2, (sampleRate / maxFrequency).toInt())
    private val maxTau: Int = min(frameSize / 2, (sampleRate / minFrequency).toInt())

    /**
     * Estimates fundamental frequency (F0) for a single audio frame.
     * Expects [frame] of length at least [frameSize].
     */
    fun estimateFrame(frame: FloatArray, offset: Int = 0): PitchFrame {
        val halfSize = frameSize / 2
        val actualMaxTau = min(maxTau, halfSize - 1)
        if (actualMaxTau <= minTau) {
            return PitchFrame(null, isVoiced = false, aperiodicity = 1.0)
        }

        // Step 1: Difference function
        val diff = DoubleArray(actualMaxTau + 1)
        for (tau in 1..actualMaxTau) {
            var sum = 0.0
            for (j in 0 until halfSize) {
                val delta = frame[offset + j].toDouble() - frame[offset + j + tau].toDouble()
                sum += delta * delta
            }
            diff[tau] = sum
        }

        // Step 2: Cumulative mean normalized difference function
        val cmndf = DoubleArray(actualMaxTau + 1)
        cmndf[0] = 1.0
        var runningSum = 0.0
        for (tau in 1..actualMaxTau) {
            runningSum += diff[tau]
            cmndf[tau] = if (runningSum == 0.0) 1.0 else (diff[tau] * tau) / runningSum
        }

        // Step 3: Absolute threshold
        var selectedTau = -1
        for (tau in minTau..actualMaxTau) {
            if (cmndf[tau] < threshold) {
                // Find local minimum
                var localMinTau = tau
                while (localMinTau + 1 <= actualMaxTau && cmndf[localMinTau + 1] < cmndf[localMinTau]) {
                    localMinTau++
                }
                selectedTau = localMinTau
                break
            }
        }

        // If no lag fell below threshold, choose global minimum if it is confident enough (< 0.35)
        var isVoiced = true
        if (selectedTau == -1) {
            var bestTau = minTau
            var minVal = cmndf[minTau]
            for (tau in (minTau + 1)..actualMaxTau) {
                if (cmndf[tau] < minVal) {
                    minVal = cmndf[tau]
                    bestTau = tau
                }
            }
            if (minVal < 0.35) {
                selectedTau = bestTau
            } else {
                isVoiced = false
                selectedTau = bestTau
            }
        }

        val aperiodicity = cmndf[selectedTau]

        if (!isVoiced || aperiodicity >= 0.35) {
            return PitchFrame(null, isVoiced = false, aperiodicity = aperiodicity)
        }

        // Step 4: Parabolic interpolation
        val interpolatedTau = parabolicInterpolation(cmndf, selectedTau, minTau, actualMaxTau)
        if (interpolatedTau <= 0.0) {
            return PitchFrame(null, isVoiced = false, aperiodicity = aperiodicity)
        }

        val f0 = sampleRate / interpolatedTau
        return if (f0 in minFrequency..maxFrequency) {
            PitchFrame(f0, isVoiced = true, aperiodicity = aperiodicity)
        } else {
            PitchFrame(null, isVoiced = false, aperiodicity = aperiodicity)
        }
    }

    /**
     * Processes full audio stream and returns pitch frame results for all hops.
     */
    fun processAudio(samples: FloatArray): List<PitchFrame> {
        if (samples.size < frameSize) return emptyList()
        val results = mutableListOf<PitchFrame>()
        var offset = 0
        while (offset + frameSize <= samples.size) {
            results.add(estimateFrame(samples, offset))
            offset += hopSize
        }
        return results
    }

    /**
     * Computes aggregate pitch metrics over voiced frames.
     */
    fun computeMetrics(frames: List<PitchFrame>): PitchMetrics? {
        if (frames.isEmpty()) return null
        val voicedF0s = frames.mapNotNull { if (it.isVoiced) it.f0Hz else null }.sorted()
        val voicedRatio = voicedF0s.size.toDouble() / frames.size.toDouble()

        if (voicedF0s.isEmpty()) {
            return PitchMetrics(
                medianF0Hz = 0.0,
                stdDevSemitones = 0.0,
                p5F0Hz = 0.0,
                p95F0Hz = 0.0,
                voicedRatio = 0.0
            )
        }

        val medianF0 = percentile(voicedF0s, 0.50)
        val p5F0 = percentile(voicedF0s, 0.05)
        val p95F0 = percentile(voicedF0s, 0.95)

        // Variability as standard deviation in semitones around the median
        // semitones = 12 * log2(f0 / medianF0)
        var sumSqSemitones = 0.0
        for (f0 in voicedF0s) {
            val semitone = 12.0 * log2(f0 / medianF0)
            sumSqSemitones += semitone * semitone
        }
        val stdDevSemitones = sqrt(sumSqSemitones / voicedF0s.size)

        return PitchMetrics(
            medianF0Hz = medianF0,
            stdDevSemitones = stdDevSemitones,
            p5F0Hz = p5F0,
            p95F0Hz = p95F0,
            voicedRatio = voicedRatio
        )
    }

    private fun parabolicInterpolation(array: DoubleArray, index: Int, minIdx: Int, maxIdx: Int): Double {
        if (index <= minIdx || index >= maxIdx) return index.toDouble()
        val s0 = array[index - 1]
        val s1 = array[index]
        val s2 = array[index + 1]
        val denom = 2.0 * (2.0 * s1 - s0 - s2)
        if (abs(denom) < 1e-9) return index.toDouble()
        val delta = (s2 - s0) / denom
        return index.toDouble() + delta
    }

    private fun percentile(sortedValues: List<Double>, p: Double): Double {
        if (sortedValues.isEmpty()) return 0.0
        if (sortedValues.size == 1) return sortedValues[0]
        val index = p * (sortedValues.size - 1)
        val lower = index.toInt()
        val upper = min(lower + 1, sortedValues.size - 1)
        val weight = index - lower
        return sortedValues[lower] * (1.0 - weight) + sortedValues[upper] * weight
    }
}
