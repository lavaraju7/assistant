package com.assistant.domain.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AsrChunkPlannerTest {

    private fun speech(s: Long, e: Long) = SpeechSegment(s, e, isSpeech = true)

    private fun assertInvariants(chunks: List<AsrChunk>, segments: List<SpeechSegment>, totalMs: Long, max: Long) {
        chunks.zipWithNext().forEach { (a, b) -> assertTrue("overlap $a $b", a.endMs <= b.startMs) }
        chunks.forEach {
            assertTrue("too long $it", it.durationMs <= max)
            assertTrue("outside $it", it.startMs >= 0 && it.endMs <= totalMs)
        }
        // Every speech millisecond is covered (checked at 10 ms steps).
        segments.filter { it.isSpeech }.forEach { seg ->
            var t = seg.startMs
            while (t < seg.endMs) {
                assertTrue("uncovered $t", chunks.any { t >= it.startMs && t < it.endMs })
                t += 10
            }
        }
    }

    @Test
    fun aThirtySixSecondAnswerIsSentInTwoCallsNotOne() {
        // The owner's device answer (36 s) was likely truncated by a single 30 s Whisper call.
        val segments = listOf(speech(500, 11_000), speech(12_100, 15_000), speech(15_400, 26_000), speech(26_700, 35_800))
        val chunks = AsrChunkPlanner.plan(segments, totalMs = 36_000)

        assertEquals(2, chunks.size)
        assertInvariants(chunks, segments, 36_000, AsrChunkPlanner.DEFAULT_MAX_CHUNK_MS)
    }

    @Test
    fun shortSegmentsAreGroupedIntoOneCall() {
        val segments = listOf(speech(1_000, 4_000), speech(5_000, 9_000), speech(10_000, 14_000))
        val chunks = AsrChunkPlanner.plan(segments, totalMs = 15_000)

        assertEquals(listOf(AsrChunk(800, 14_200)), chunks)
    }

    @Test
    fun oneLongSegmentIsSplit() {
        val segments = listOf(speech(0, 70_000))
        val chunks = AsrChunkPlanner.plan(segments, totalMs = 70_000)

        assertEquals(3, chunks.size)
        assertInvariants(chunks, segments, 70_000, AsrChunkPlanner.DEFAULT_MAX_CHUNK_MS)
    }

    @Test
    fun paddingNeverCrossesIntoTheNeighbourOrTheEdges() {
        val segments = listOf(speech(0, 27_000), speech(27_100, 30_000))
        val chunks = AsrChunkPlanner.plan(segments, totalMs = 30_000)

        assertEquals(0L, chunks.first().startMs)
        assertEquals(30_000L, chunks.last().endMs)
        assertInvariants(chunks, segments, 30_000, AsrChunkPlanner.DEFAULT_MAX_CHUNK_MS)
    }

    @Test
    fun withNoSpeechFoundTheWholeRecordingIsStillCovered() {
        val chunks = AsrChunkPlanner.plan(emptyList(), totalMs = 50_000)

        assertEquals(listOf(AsrChunk(0, 28_000), AsrChunk(28_000, 50_000)), chunks)
    }

    @Test
    fun silenceAndEmptySegmentsAreIgnored() {
        val segments = listOf(SpeechSegment(0, 5_000, isSpeech = false), speech(6_000, 6_000), speech(7_000, 9_000))
        val chunks = AsrChunkPlanner.plan(segments, totalMs = 10_000)

        assertEquals(listOf(AsrChunk(6_800, 9_200)), chunks)
    }

    @Test
    fun anEmptyRecordingHasNoChunks() {
        assertTrue(AsrChunkPlanner.plan(listOf(speech(0, 1_000)), totalMs = 0).isEmpty())
    }
}
