package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** P2.2 Task 7, SPEC AS5. Frames are 10 ms. */
class PitchDetailTest {

    private fun hz(semitonesAbove150: Double) = 150.0 * 2.0.pow(semitonesAbove150 / 12.0)
    private fun frames(n: Int, f: (Int) -> Double?) = List(n) { i -> f(i)?.let { PitchFrame(it, true, 0.05) } ?: PitchFrame(null, false, 0.9) }
    private fun allSpeech(ms: Long) = listOf(SpeechSegment(0, ms, true))

    private fun compute(
        pitch: List<PitchFrame>,
        words: List<AsrWord> = emptyList(),
        intonations: List<SentenceIntonation> = emptyList(),
        segments: List<SpeechSegment> = allSpeech(pitch.size * 10L),
        measured: Boolean = true
    ) = PitchDetail.compute(words, pitch, segments, intonations, measured, isShortSpeech = false)

    @Test
    fun eachSentenceGetsItsPitchRangeAndItsFinalContour() {
        // Sentence 1 (0–2 s) sweeps 6 semitones; sentence 2 (2–4 s) stays on one pitch.
        val pitch = frames(400) { i -> if (i < 200) hz(6.0 * i / 199) else hz(0.0) }
        val words = listOf(AsrWord("First", 0, 1_000), AsrWord("one.", 1_000, 2_000), AsrWord("Second.", 2_000, 4_000))
        val intonation = SentenceIntonation(0, "First one.", 2_000, -20.0, IntonationSlope.FALLING)

        val s = compute(pitch, words, listOf(intonation)).value.sentences

        assertEquals(2, s.size)
        assertTrue("range ${s[0].rangeSemitones}", s[0].rangeSemitones!! in 4.0..6.0)
        assertEquals(0.0, s[1].rangeSemitones!!, 1e-9)
        assertEquals(IntonationSlope.FALLING, s[0].finalContour)
        assertNull(s[1].finalContour)
    }

    @Test
    fun aMostlyUnvoicedSentenceHasNoRange() {
        val pitch = frames(200) { i -> if (i < 10) hz(0.0) else null }
        assertNull(compute(pitch, listOf(AsrWord("Hm.", 0, 2_000))).value.sentences.single().rangeSemitones)
    }

    @Test
    fun sixSecondsOnNearlyOnePitchIsAFlatStretch() {
        val pitch = frames(600) { i -> hz(if (i % 2 == 0) 0.0 else 0.5) }
        val flat = compute(pitch).value.flatStretches

        assertEquals(1, flat.size)
        assertEquals(0L to 6_000L, flat.single().startMs to flat.single().endMs)
        assertTrue(flat.single().rangeSemitones < PitchDetail.FLAT_RANGE_SEMITONES)
    }

    @Test
    fun movingPitchOrShortStretchesAreNotFlat() {
        val moving = frames(800) { i -> hz(4.0 * kotlin.math.sin(i / 30.0)) }
        assertTrue(compute(moving).value.flatStretches.isEmpty())

        val short = frames(400) { hz(0.0) } // 4 s
        assertTrue(compute(short).value.flatStretches.isEmpty())
    }

    @Test
    fun aOneSecondPauseDoesNotBreakAStretchButALongerOneDoes() {
        val withShortPause = frames(700) { i -> if (i in 300 until 400) null else hz(0.0) }
        assertEquals(1, compute(withShortPause).value.flatStretches.size)

        val withLongPause = frames(800) { i -> if (i in 300 until 500) null else hz(0.0) }
        assertTrue(compute(withLongPause).value.flatStretches.isEmpty()) // 3 s + 3 s
    }

    @Test
    fun confidenceIsLowWhenSentenceEdgesComeFromEstimatedTimes() {
        val pitch = frames(100) { hz(0.0) }
        assertEquals(MetricConfidence.MEDIUM, compute(pitch).confidence)
        assertEquals(MetricConfidence.LOW, compute(pitch, measured = false).confidence)
    }
}
