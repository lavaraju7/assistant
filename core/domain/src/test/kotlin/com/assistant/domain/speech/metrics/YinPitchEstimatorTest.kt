package com.assistant.domain.speech.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** PRAGMA_FINDINGS G2: the pitch metric (F6.6, ARCHITECTURE.md section 6) on signals with a known answer. */
class YinPitchEstimatorTest {

    private val estimator = YinPitchEstimator()
    private val sampleRate = estimator.sampleRate

    private fun tone(hz: Double, seconds: Double = 1.0, amplitude: Float = 0.5f) =
        FloatArray((sampleRate * seconds).toInt()) { i -> (amplitude * sin(2 * PI * hz * i / sampleRate)).toFloat() }

    /** A voice-like tone: a fundamental with falling harmonics, which tempts octave errors. */
    private fun harmonicTone(hz: Double, seconds: Double = 1.0) =
        FloatArray((sampleRate * seconds).toInt()) { i ->
            val t = i.toDouble() / sampleRate
            (0.5 * sin(2 * PI * hz * t) + 0.3 * sin(2 * PI * 2 * hz * t) + 0.15 * sin(2 * PI * 3 * hz * t)).toFloat()
        }

    private fun assertWithinPercent(expected: Double, actual: Double, percent: Double) {
        assertTrue("expected $expected ±$percent%, got $actual", abs(actual - expected) <= expected * percent / 100)
    }

    @Test
    fun framingFollowsArchitecture() {
        assertEquals(640, estimator.frameSize) // 40 ms at 16 kHz
        assertEquals(160, estimator.hopSize) // 10 ms
    }

    @Test
    fun pureTonesAcrossTheSpeechRangeAreFoundWithinAQuarterPercent() {
        for (hz in listOf(80.0, 120.0, 165.0, 220.0, 300.0)) {
            val frame = estimator.estimateFrame(tone(hz, seconds = 0.1))
            assertTrue("$hz Hz should be voiced", frame.isVoiced)
            val f0 = frame.f0Hz
            assertNotNull("$hz Hz should have a pitch", f0)
            assertWithinPercent(hz, f0!!, 0.25) // needs the sub-sample interpolation
        }
    }

    @Test
    fun harmonicsDoNotCauseAnOctaveError() {
        val frames = estimator.processAudio(harmonicTone(150.0))
        val metrics = estimator.computeMetrics(frames)!!
        assertWithinPercent(150.0, metrics.medianF0Hz, 1.0)
        assertTrue(metrics.voicedRatio > 0.95)
    }

    @Test
    fun silenceIsUnvoiced() {
        val frame = estimator.estimateFrame(FloatArray(estimator.frameSize))
        assertFalse(frame.isVoiced)
        assertNull(frame.f0Hz)
    }

    @Test
    fun whiteNoiseIsMostlyUnvoiced() {
        val random = Random(42)
        val noise = FloatArray(sampleRate) { random.nextFloat() * 2 - 1 }
        val metrics = estimator.computeMetrics(estimator.processAudio(noise))!!
        assertTrue("voiced ratio on noise was ${metrics.voicedRatio}", metrics.voicedRatio < 0.1)
    }

    @Test
    fun voicedFramesAlwaysReportAPitchInsideTheSearchRange() {
        val random = Random(7)
        val mixed = FloatArray(sampleRate) { i ->
            (0.4 * sin(2 * PI * 200.0 * i / sampleRate) + 0.2 * (random.nextFloat() * 2 - 1)).toFloat()
        }
        estimator.processAudio(mixed).filter { it.isVoiced }.forEach { frame ->
            val f0 = frame.f0Hz!!
            assertTrue("f0 $f0 outside 60-400 Hz", f0 in estimator.minFrequency..estimator.maxFrequency)
            assertTrue(frame.aperiodicity < 0.35)
        }
    }

    @Test
    fun processAudioYieldsOneFramePerHop() {
        assertTrue(estimator.processAudio(FloatArray(estimator.frameSize - 1)).isEmpty())
        assertEquals(1, estimator.processAudio(FloatArray(estimator.frameSize)).size)
        // 1 s: (16000 - 640) / 160 + 1 = 97 frames
        assertEquals(97, estimator.processAudio(FloatArray(sampleRate)).size)
    }

    @Test
    fun metricsOfNoFramesAreNull() {
        assertNull(estimator.computeMetrics(emptyList()))
    }

    @Test
    fun metricsWithNoVoicedFramesAreZero() {
        val metrics = estimator.computeMetrics(List(5) { PitchFrame(null, isVoiced = false, aperiodicity = 0.9) })!!
        assertEquals(PitchMetrics(0.0, 0.0, 0.0, 0.0, 0.0), metrics)
    }

    @Test
    fun percentilesInterpolateBetweenSortedVoicedValues() {
        // 100, 110, ... 200 in shuffled order, plus unvoiced frames that must be ignored.
        val voiced = (0..10).map { PitchFrame(100.0 + it * 10, isVoiced = true, aperiodicity = 0.05) }.shuffled(Random(1))
        val unvoiced = List(11) { PitchFrame(null, isVoiced = false, aperiodicity = 0.8) }
        val metrics = estimator.computeMetrics(voiced + unvoiced)!!

        assertEquals(150.0, metrics.medianF0Hz, 1e-9)
        assertEquals(105.0, metrics.p5F0Hz, 1e-9)
        assertEquals(195.0, metrics.p95F0Hz, 1e-9)
        assertEquals(0.5, metrics.voicedRatio, 1e-9)
    }

    @Test
    fun aSteadyPitchHasNoVariability() {
        val metrics = estimator.computeMetrics(List(10) { PitchFrame(180.0, isVoiced = true, aperiodicity = 0.05) })!!
        assertEquals(0.0, metrics.stdDevSemitones, 1e-9)
        assertEquals(180.0, metrics.p5F0Hz, 1e-9)
        assertEquals(180.0, metrics.p95F0Hz, 1e-9)
        assertEquals(1.0, metrics.voicedRatio, 1e-9)
    }

    @Test
    fun variabilityIsMeasuredInSemitonesAroundTheMedian() {
        // Median of (100, 200, 400) is 200; the others sit exactly 12 semitones away.
        val frames = listOf(100.0, 200.0, 400.0).map { PitchFrame(it, isVoiced = true, aperiodicity = 0.05) }
        val metrics = estimator.computeMetrics(frames)!!
        val expected = kotlin.math.sqrt((12.0 * 12.0 + 0.0 + 12.0 * 12.0) / 3)
        assertEquals(expected, metrics.stdDevSemitones, 1e-9)
    }
}
