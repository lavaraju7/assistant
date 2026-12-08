package com.assistant.domain.speech.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos

/** P2.3 Task 3, decision 49. */
class SyllableRateEstimatorTest {

    /** A voiced tone whose loudness pulses [perSecond] times a second, like syllables. */
    private fun pulsed(perSecond: Double, ms: Int) =
        LiveTestAudio.tone(ms) { t -> 0.55 - 0.45 * cos(2 * PI * perSecond * t) }

    private fun rateOf(audio: ShortArray, inSpeech: Boolean = true): Double? {
        val estimator = SyllableRateEstimator()
        LiveTestAudio.frames(audio, inSpeech).forEach(estimator::accept)
        return estimator.rate()
    }

    @Test
    fun countsLoudnessPulsesAsSyllables() {
        assertEquals(4.0, rateOf(pulsed(4.0, 10_000))!!, 0.5)
        assertEquals(6.0, rateOf(pulsed(6.0, 10_000))!!, 0.6)
    }

    @Test
    fun fasterPulsesGiveAHigherRate() {
        assertTrue(rateOf(pulsed(6.5, 10_000))!! > rateOf(pulsed(3.5, 10_000))!! + 2.0)
    }

    @Test
    fun aSteadyToneHasNoSyllables() {
        assertEquals(0.0, rateOf(LiveTestAudio.tone(6_000))!!, 0.2)
    }

    @Test
    fun noRateWithUnderThreeSecondsOfSpeech() {
        assertNull(rateOf(pulsed(4.0, 2_500)))
        assertNull(rateOf(pulsed(4.0, 10_000), inSpeech = false))
    }

    @Test
    fun onlyTheLastTenSecondsCount() {
        val audio = pulsed(3.0, 10_000) + pulsed(6.0, 10_000)
        assertEquals(6.0, rateOf(audio)!!, 0.6)
    }

    @Test
    fun recordingP90NeedsEnoughSpeech() {
        assertNull(SyllableRateEstimator.p90Of(LiveTestAudio.frames(pulsed(4.0, 5_000))))
        val p90 = SyllableRateEstimator.p90Of(LiveTestAudio.frames(pulsed(4.0, 20_000)))
        assertNotNull(p90)
        assertEquals(4.0, p90!!, 0.5)
    }

    @Test
    fun personalThresholdIsTheMedianOfTheRecentRecordingsOnceThereAreFive() {
        assertNull(SyllableRateEstimator.personalThreshold(listOf(4.0, 4.2, 4.4, 4.6)))
        assertEquals(4.4, SyllableRateEstimator.personalThreshold(listOf(4.0, 4.2, 4.4, 4.6, 9.0))!!, 1e-9)
        // Only the 20 most recent count.
        val old = List(30) { 2.0 }
        val recent = List(20) { 5.0 }
        assertEquals(5.0, SyllableRateEstimator.personalThreshold(old + recent)!!, 1e-9)
    }
}
