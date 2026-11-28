package com.assistant.dsp

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.speech.metrics.RmsLoudnessEstimator
import com.assistant.domain.speech.metrics.YinPitchEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class DeviceDspBenchmarkTest {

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
    fun testYinAccuracyOnDeviceFrom80To300Hz() {
        val testFrequencies = listOf(80.0, 100.0, 120.0, 150.0, 200.0, 250.0, 300.0)
        val estimator = YinPitchEstimator(sampleRate = sampleRate)

        for (targetFreq in testFrequencies) {
            val audio = generateSineWave(frequencyHz = targetFreq, amplitude = 0.8, durationSeconds = 0.5)
            val frames = estimator.processAudio(audio)
            val metrics = estimator.computeMetrics(frames)
            assertNotNull(metrics)
            val estimatedF0 = metrics!!.medianF0Hz
            val percentError = (abs(estimatedF0 - targetFreq) / targetFreq) * 100.0
            assertTrue(
                "YIN on device for $targetFreq Hz had error $percentError% (est: $estimatedF0), exceeding 2%",
                percentError <= 2.0
            )
        }
    }

    @Test
    fun testFiveMinuteRecordingExecutionSpeedOnDevice() {
        val audio = generateSineWave(frequencyHz = 150.0, amplitude = 0.7, durationSeconds = 300.0)
        val yinEstimator = YinPitchEstimator(sampleRate = sampleRate)
        val rmsEstimator = RmsLoudnessEstimator(sampleRate = sampleRate)

        val t0 = System.currentTimeMillis()
        val pitchFrames = yinEstimator.processAudio(audio)
        val pitchMetrics = yinEstimator.computeMetrics(pitchFrames)
        val rmsFrames = rmsEstimator.processAudio(audio)
        val rmsMetrics = rmsEstimator.computeMetrics(rmsFrames)
        val elapsedMs = System.currentTimeMillis() - t0

        println("DSP DEVICE BENCHMARK: Processed 5 minutes (300 s) in ${elapsedMs} ms on Motorola Edge 60 Pro (${300000.0 / elapsedMs}x real-time)")
        assertNotNull(pitchMetrics)
        assertNotNull(rmsMetrics)
        // Ensure execution is faster than 10x real-time (< 30 seconds) on device
        assertTrue("5 minutes of audio analysis on device should take < 30 seconds", elapsedMs < 30000)
    }
}
