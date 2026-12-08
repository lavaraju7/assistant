package com.assistant.domain.speech

import com.assistant.domain.speech.metrics.DisfluencyItem
import com.assistant.domain.speech.metrics.DisfluencyType
import com.assistant.domain.speech.metrics.PauseClassification
import com.assistant.domain.speech.metrics.PauseEvent
import com.assistant.domain.speech.metrics.PauseLocation
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.1 Tasks 4 and 5: the waveform envelope and the delivery timeline. */
class ReplayDataTest {

    // --- WaveformEnvelope ---

    @Test
    fun envelopeIsThePeakPerBucketScaledToTheLoudest() {
        val pcm = shortArrayOf(0, 100, -200, 50, 400, -400, 10, 0)
        val env = WaveformEnvelope.compute(pcm, bucketCount = 4)
        assertArrayEquals(floatArrayOf(0.25f, 0.5f, 1f, 0.025f), env, 1e-6f)
    }

    @Test
    fun envelopeHandlesSilenceEmptyInputAndTheMostNegativeSample() {
        assertArrayEquals(FloatArray(3), WaveformEnvelope.compute(ShortArray(30), 3), 0f)
        assertArrayEquals(FloatArray(2), WaveformEnvelope.compute(ShortArray(0), 2), 0f)
        val env = WaveformEnvelope.compute(shortArrayOf(Short.MIN_VALUE, 0), 2)
        assertEquals(1f, env[0], 0f)
    }

    @Test
    fun envelopeWithMoreBucketsThanSamplesStillHasTheRequestedLength() {
        assertEquals(10, WaveformEnvelope.compute(shortArrayOf(1, 2, 3), 10).size)
    }

    // --- DeliveryTimeline ---

    private val words = listOf(
        AsrWord("So", 0, 300),
        AsrWord("um", 400, 600),
        AsrWord("we", 2_000, 2_200),
        AsrWord("shipped", 2_300, 2_800)
    )
    private val pauses = listOf(
        PauseEvent(700, 1_900, 1_200, PauseLocation.WITHIN_SENTENCE, PauseClassification.HESITATION)
    )
    private val fillers = listOf(DisfluencyItem(DisfluencyType.FILLER_UNAMBIGUOUS, "um", 400, 600))

    private fun timeline(estimated: Boolean = true) =
        DeliveryTimeline.build(3_000, words, pauses, fillers, wordTimingEstimated = estimated)

    @Test
    fun activeWordFollowsThePlayhead() {
        val t = timeline()
        assertEquals(0, t.activeWordIndex(100))
        assertEquals(1, t.activeWordIndex(500))
        assertEquals(1, t.activeWordIndex(650)) // the gap after a word keeps it lit
        assertEquals(3, t.activeWordIndex(2_900))
    }

    @Test
    fun noWordIsActiveInsideAPauseOrBeforeTheFirstWord() {
        val late = DeliveryTimeline.build(3_000, listOf(AsrWord("Hi", 1_000, 1_200)), emptyList(), emptyList(), true)
        assertNull(late.activeWordIndex(500))
        assertNull(timeline().activeWordIndex(1_000))
    }

    @Test
    fun fillersAreMarkedOnTheirWords() {
        assertEquals(listOf(false, true, false, false), timeline().words.map { it.isFiller })
    }

    @Test
    fun timesAreClampedToTheRecordingAndBlankWordsDropped() {
        val t = DeliveryTimeline.build(
            1_000,
            listOf(AsrWord(" ", 0, 10), AsrWord("late", 900, 5_000)),
            listOf(PauseEvent(950, 4_000, 3_050, PauseLocation.UNKNOWN, PauseClassification.THINKING)),
            emptyList(),
            true
        )
        assertEquals(1, t.words.size)
        assertEquals(1_000L, t.words.single().endMs)
        assertEquals(1_000L, t.pauses.single().endMs)
        assertEquals(1f, t.fraction(9_999), 0f)
    }

    @Test
    fun theTimingSourceIsCarriedThrough() {
        assertTrue(timeline(estimated = true).wordTimingEstimated)
        assertFalse(timeline(estimated = false).wordTimingEstimated)
    }

    @Test
    fun soundFillersAndTheAlignedShareAreCarriedAndClamped() {
        val t = DeliveryTimeline.build(
            3_000, words, pauses, fillers, wordTimingEstimated = false,
            possibleFillers = listOf(
                com.assistant.domain.speech.metrics.PossibleFiller(2_500, 4_000),
                com.assistant.domain.speech.metrics.PossibleFiller(900, 1_300)
            ),
            alignedWordShare = 0.95
        )
        assertEquals(listOf(900L..1_300L, 2_500L..3_000L), t.soundFillers)
        assertEquals(0.95, t.alignedWordShare!!, 0.0)
    }

    @Test
    fun liveNudgeTimesAreSortedAndClamped() {
        val t = DeliveryTimeline.build(
            3_000, words, pauses, fillers, wordTimingEstimated = false,
            liveNudges = listOf(
                com.assistant.domain.speech.live.LiveNudge(5_000, com.assistant.domain.speech.live.LiveNudgeType.LONG_RUN),
                com.assistant.domain.speech.live.LiveNudge(1_200, com.assistant.domain.speech.live.LiveNudgeType.LONG_SILENCE)
            )
        )
        assertEquals(listOf(1_200L, 3_000L), t.liveNudgeTimes)
        assertTrue(DeliveryTimeline.build(3_000, words, pauses, fillers, wordTimingEstimated = false).liveNudgeTimes.isEmpty())
    }
}
