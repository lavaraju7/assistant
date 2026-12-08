package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.2 Task 6, SPEC AS4. */
class BreathGroupsTest {

    private fun seg(s: Long, e: Long) = SpeechSegment(s, e, isSpeech = true)
    private fun word(text: String, s: Long, e: Long) = AsrWord(text, s, e)

    private fun compute(
        segments: List<SpeechSegment>,
        words: List<AsrWord> = emptyList(),
        fillers: List<DisfluencyItem> = emptyList(),
        measured: Boolean = true,
        short: Boolean = false
    ) = BreathGroups.compute(segments, words, fillers, measured, short)

    @Test
    fun pausesSplitGroupsAndShortGapsDoNot() {
        // 100 ms gap joins; 600 ms gap splits.
        val m = compute(listOf(seg(0, 2_000), seg(2_100, 3_000), seg(3_600, 5_000))).value

        assertEquals(listOf(0L to 3_000L, 3_600L to 5_000L), m.groups.map { it.startMs to it.endMs })
    }

    @Test
    fun wordsAreCountedPerGroupAndRateIsPerGroup() {
        val words = listOf(word("we", 100, 300), word("built", 400, 800), word("it", 3_700, 3_900))
        val m = compute(listOf(seg(0, 3_000), seg(3_600, 5_000)), words).value

        assertEquals(listOf(2, 1), m.groups.map { it.wordCount })
        assertEquals(40.0, m.groups[0].wordsPerMinute, 1e-9) // 2 words in 3 s
        assertEquals(1.5, m.meanWords, 1e-9)
    }

    @Test
    fun aWordInAPauseGoesToTheNearestGroupSoNoneIsLost() {
        val words = listOf(word("lost", 3_100, 3_300))
        val m = compute(listOf(seg(0, 3_000), seg(3_600, 5_000)), words).value

        assertEquals(listOf(1, 0), m.groups.map { it.wordCount })
    }

    @Test
    fun fillersInTheTextAreNotWords() {
        val words = listOf(word("um", 100, 300), word("so", 400, 600))
        val um = DisfluencyItem(DisfluencyType.FILLER_UNAMBIGUOUS, "um", 100, 300)

        assertEquals(1, compute(listOf(seg(0, 1_000)), words, listOf(um)).value.groups.single().wordCount)
    }

    @Test
    fun longGroupsAreNoted() {
        val m = compute(listOf(seg(0, 12_000), seg(12_500, 14_000))).value

        assertEquals(1, m.longCount)
        assertTrue(m.groups.first().isLong)
        assertEquals(12_000L, m.longestDurationMs)
    }

    @Test
    fun confidenceFollowsTheTimingSourceAndLength() {
        val segs = listOf(seg(0, 30_000))
        assertEquals(MetricConfidence.MEDIUM, compute(segs).confidence)
        assertEquals(MetricConfidence.LOW, compute(segs, measured = false).confidence)
        assertEquals(MetricConfidence.LOW, compute(segs, short = true).confidence)
    }

    @Test
    fun noSpeechGivesNoGroups() {
        val m = compute(listOf(SpeechSegment(0, 5_000, isSpeech = false)), listOf(word("x", 0, 100))).value
        assertTrue(m.groups.isEmpty())
        assertEquals(0.0, m.meanWords, 0.0)
    }
}
