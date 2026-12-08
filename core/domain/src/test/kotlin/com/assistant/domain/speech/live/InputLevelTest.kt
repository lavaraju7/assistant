package com.assistant.domain.speech.live

import com.assistant.domain.speech.metrics.RmsLoudnessEstimator
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** PRAGMA_FINDINGS G4: the Practice meter's level, moved out of the ViewModel. */
class InputLevelTest {

    @Test
    fun silenceAndNoSamplesAreTheFloor() {
        assertEquals(InputLevel.SILENT_DBFS, InputLevel.dbfs(ShortArray(0)), 0.0)
        assertEquals(InputLevel.SILENT_DBFS, InputLevel.dbfs(ShortArray(1600)), 0.0)
    }

    @Test
    fun fullScaleSquareWaveIsZeroDbfs() {
        val square = ShortArray(1600) { if (it % 2 == 0) Short.MIN_VALUE else Short.MAX_VALUE }
        assertEquals(0.0, InputLevel.dbfs(square), 1e-3)
    }

    @Test
    fun aHalfScaleSineIsAboutNineDbBelowFullScale() {
        // RMS of a sine at amplitude A is A/√2; at A = 0.5 that is 20·log10(0.3536) ≈ -9.03 dBFS.
        val sine = ShortArray(16_000) { (16384 * sin(2 * PI * 440 * it / 16_000)).toInt().toShort() }
        assertEquals(-9.03, InputLevel.dbfs(sine), 0.02)
    }

    @Test
    fun agreesWithTheLoudnessMetric() {
        val samples = ShortArray(640) { (3000 * sin(2 * PI * 200 * it / 16_000)).toInt().toShort() }
        val estimator = RmsLoudnessEstimator()
        val expected = estimator.rmsToDbfs(estimator.computeFrameRms(FloatArray(640) { samples[it] / 32768f }, 0, 640))
        assertEquals(expected, InputLevel.dbfs(samples), 1e-9)
    }

    @Test
    fun meterPositionMapsMinusSixtyToZeroDbfsOntoZeroToOne() {
        assertEquals(0f, InputLevel.meterPosition(InputLevel.SILENT_DBFS), 0f)
        assertEquals(0f, InputLevel.meterPosition(-60.0), 0f)
        assertEquals(0.5f, InputLevel.meterPosition(-30.0), 1e-6f)
        assertEquals(1f, InputLevel.meterPosition(0.0), 0f)
        assertEquals("never above full", 1f, InputLevel.meterPosition(6.0), 0f)
    }
}
