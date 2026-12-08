package com.assistant.domain.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.2 Task 4, SPEC AS1: aligner times onto the recogniser's words. */
class TranscriptAlignerTest {

    // Whisper's words with evenly spread (estimated) times.
    private fun whisper(vararg w: String) = w.mapIndexed { i, s -> AsrWord(s, i * 1000L, i * 1000L + 900) }

    private fun iv(text: String, s: Long, e: Long) = AlignedInterval(text, s, e)

    @Test
    fun matchedWordsTakeTheAlignerTimesDespiteCaseAndPunctuation() {
        val words = whisper("Hello,", "World.")
        val tier = listOf(iv("", 0, 200), iv("hello", 200, 600), iv("", 600, 1500), iv("world", 1500, 1900))

        val out = TranscriptAligner.apply(words, tier)

        assertEquals(2, out.modelTimedCount)
        assertEquals(listOf("Hello,", "World."), out.words.map { it.word }) // text is never changed
        assertEquals(200L to 600L, out.words[0].startMs to out.words[0].endMs)
        assertEquals(1500L to 1900L, out.words[1].startMs to out.words[1].endMs)
    }

    @Test
    fun anUnplacedWordIsSpreadBetweenItsNeighbours() {
        // "Kubernetes" is out of the aligner's dictionary and comes back as <unk>.
        val words = whisper("we", "used", "Kubernetes", "daily")
        val tier = listOf(iv("we", 0, 300), iv("used", 300, 700), iv("<unk>", 700, 1500), iv("daily", 1600, 2000))

        val out = TranscriptAligner.apply(words, tier)

        assertEquals(3, out.modelTimedCount)
        assertEquals(0.75, out.modelTimedShare, 1e-9)
        assertEquals(700L, out.words[2].startMs)
        assertEquals(1600L, out.words[2].endMs)
    }

    @Test
    fun timesStayInOrderAcrossSeveralUnmatchedWords() {
        val words = whisper("a", "x", "y", "z", "b")
        val tier = listOf(iv("a", 0, 100), iv("b", 1000, 1100))

        val out = TranscriptAligner.apply(words, tier).words

        out.zipWithNext().forEach { (p, q) -> assertTrue("$p then $q", p.startMs <= q.startMs && p.endMs <= q.startMs + 1) }
        assertEquals(100L, out[1].startMs)
        assertEquals(1000L, out[3].endMs)
    }

    @Test
    fun withNothingAlignedTheEstimatesAreKept() {
        val words = whisper("one", "two")
        assertEquals(words, TranscriptAligner.apply(words, emptyList()).words)
        assertEquals(0, TranscriptAligner.apply(words, listOf(iv("other", 0, 10))).modelTimedCount)
    }

    @Test
    fun repeatedWordsPairInOrder() {
        val words = whisper("the", "the", "plan")
        val tier = listOf(iv("the", 100, 200), iv("the", 300, 400), iv("plan", 500, 900))

        val out = TranscriptAligner.apply(words, tier).words

        assertEquals(listOf(100L, 300L, 500L), out.map { it.startMs })
    }

    @Test
    fun unmatchedWordsAtTheEdgesStayWithinTheirOwnEstimates() {
        val words = whisper("um", "hello", "there", "okay")
        val tier = listOf(iv("hello", 1200, 1500), iv("there", 1600, 1900))

        val out = TranscriptAligner.apply(words, tier).words

        assertTrue(out[0].startMs <= out[0].endMs && out[0].endMs <= 1200)
        assertTrue(out[3].startMs >= 1900 && out[3].endMs >= out[3].startMs)
    }
}
