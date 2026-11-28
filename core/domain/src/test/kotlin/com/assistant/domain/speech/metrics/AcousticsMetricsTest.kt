package com.assistant.domain.speech.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class AcousticsMetricsTest {

    private val sampleRate = 16000

    private fun generateSineWave(
        frequencyHz: Double,
        amplitude: Double = 0.8,
        durationSeconds: Double = 1.0
    ): FloatArray {
        val numSamples = (sampleRate * durationSeconds).toInt()
        val samples = FloatArray(numSamples)
        val angularFreq = 2.0 * PI * frequencyHz
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            samples[i] = (amplitude * sin(angularFreq * t)).toFloat()
        }
        return samples
    }

    @Test
    fun testYinAccuracyOnSyntheticTonesFrom80To300Hz() {
        // Acceptance check from PLAN.md: YIN is within 2% on synthetic tones from 80 to 300 Hz
        val testFrequencies = listOf(80.0, 100.0, 120.0, 150.0, 180.0, 200.0, 220.0, 250.0, 280.0, 300.0)
        val estimator = YinPitchEstimator(sampleRate = sampleRate)

        for (targetFreq in testFrequencies) {
            val audio = generateSineWave(frequencyHz = targetFreq, amplitude = 0.8, durationSeconds = 0.5)
            val frames = estimator.processAudio(audio)
            
            val voicedFrames = frames.filter { it.isVoiced && it.f0Hz != null }
            assertTrue("Expected majority of frames to be voiced for $targetFreq Hz", voicedFrames.size > frames.size * 0.8)

            val metrics = estimator.computeMetrics(frames)
            assertNotNull("Metrics should not be null for voiced audio", metrics)
            val estimatedF0 = metrics!!.medianF0Hz

            val percentError = (abs(estimatedF0 - targetFreq) / targetFreq) * 100.0
            assertTrue(
                "YIN error for $targetFreq Hz was $percentError% (estimated: $estimatedF0), which exceeds 2%",
                percentError <= 2.0
            )
        }
    }

    @Test
    fun testYinRejectsSilenceAndWhiteNoise() {
        val estimator = YinPitchEstimator(sampleRate = sampleRate)

        // Silence
        val silence = FloatArray(sampleRate) // 1 second of zero
        val silenceFrames = estimator.processAudio(silence)
        val voicedSilence = silenceFrames.filter { it.isVoiced }
        assertEquals("Silence must have 0 voiced frames", 0, voicedSilence.size)

        // Random uniform noise
        val rng = Random(42)
        val noise = FloatArray(sampleRate) { (rng.nextDouble() * 0.4 - 0.2).toFloat() }
        val noiseFrames = estimator.processAudio(noise)
        val voicedNoise = noiseFrames.filter { it.isVoiced }
        assertTrue("Noise should have near-zero voiced frames (got ${voicedNoise.size}/${noiseFrames.size})", voicedNoise.size < noiseFrames.size * 0.05)
    }

    @Test
    fun testRmsAccuracyAgainstTheoreticalDbfs() {
        val estimator = RmsLoudnessEstimator(sampleRate = sampleRate)

        // Full scale sine wave: amplitude 1.0 -> theoretical RMS = 1/sqrt(2) ~= 0.7071 -> -3.01 dBFS
        val fullScaleSine = generateSineWave(frequencyHz = 200.0, amplitude = 1.0, durationSeconds = 0.2)
        val fullScaleFrames = estimator.processAudio(fullScaleSine)
        val fullScaleMetrics = estimator.computeMetrics(fullScaleFrames)
        assertEquals(-3.01, fullScaleMetrics.meanDbfs, 0.15)

        // Half scale sine wave: amplitude 0.5 -> theoretical RMS = 0.5/sqrt(2) ~= 0.3535 -> -9.03 dBFS
        val halfScaleSine = generateSineWave(frequencyHz = 200.0, amplitude = 0.5, durationSeconds = 0.2)
        val halfScaleFrames = estimator.processAudio(halfScaleSine)
        val halfScaleMetrics = estimator.computeMetrics(halfScaleFrames)
        assertEquals(-9.03, halfScaleMetrics.meanDbfs, 0.15)
    }

    @Test
    fun testFiveMinuteRecordingExecutionSpeedOnJvm() {
        // 5 minutes at 16 kHz = 4,800,000 samples
        val fiveMinutesSamples = sampleRate * 60 * 5
        val audio = generateSineWave(frequencyHz = 150.0, amplitude = 0.7, durationSeconds = 300.0)
        assertEquals(fiveMinutesSamples, audio.size)

        val yinEstimator = YinPitchEstimator(sampleRate = sampleRate)
        val rmsEstimator = RmsLoudnessEstimator(sampleRate = sampleRate)

        val t0 = System.currentTimeMillis()
        val pitchFrames = yinEstimator.processAudio(audio)
        val pitchMetrics = yinEstimator.computeMetrics(pitchFrames)
        val rmsFrames = rmsEstimator.processAudio(audio)
        val rmsMetrics = rmsEstimator.computeMetrics(rmsFrames)
        val elapsedMs = System.currentTimeMillis() - t0

        println("Processed 5 minutes (300 s) of audio in ${elapsedMs} ms on JVM (${300000.0 / elapsedMs}x real-time)")
        assertNotNull(pitchMetrics)
        assertNotNull(rmsMetrics)
        assertTrue("5 minutes of audio analysis should take less than 10 seconds on JVM", elapsedMs < 10000)
    }
}
