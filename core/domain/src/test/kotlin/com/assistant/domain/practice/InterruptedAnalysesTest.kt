package com.assistant.domain.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InterruptedAnalysesTest {

    private fun pending(name: String, process: String = "old", startedAt: Long = 0L) =
        PendingAnalysis(name, "ex", null, 1_000L, startedAt, process)

    private fun select(vararg items: PendingAnalysis, saved: Set<String> = emptySet(), present: Set<String> = items.map { it.audioFileName }.toSet()) =
        InterruptedAnalyses.select(items.toList(), currentProcessToken = "now", savedAudioFileNames = saved, audioExists = { it in present })

    @Test
    fun anAnalysisFromAnEndedProcessWithItsAudioIsOffered() {
        val result = select(pending("a.encwav"))

        assertEquals(listOf("a.encwav"), result.interrupted.map { it.audioFileName })
        assertTrue(result.stale.isEmpty())
    }

    @Test
    fun anAnalysisOfThisProcessIsLeftAloneBecauseItMayStillBeRunning() {
        val result = select(pending("a.encwav", process = "now"))

        assertTrue(result.interrupted.isEmpty())
        assertTrue(result.stale.isEmpty())
    }

    @Test
    fun oneSavedBeforeItsMarkerWasRemovedIsStaleNotOfferedTwice() {
        val result = select(pending("a.encwav"), saved = setOf("a.encwav"))

        assertTrue(result.interrupted.isEmpty())
        assertEquals(listOf("a.encwav"), result.stale.map { it.audioFileName })
    }

    @Test
    fun oneWhoseAudioIsGoneIsStale() {
        val result = select(pending("a.encwav"), present = emptySet())

        assertTrue(result.interrupted.isEmpty())
        assertEquals(listOf("a.encwav"), result.stale.map { it.audioFileName })
    }

    @Test
    fun theNewestIsOfferedFirst() {
        val result = select(pending("old.encwav", startedAt = 1L), pending("new.encwav", startedAt = 2L))

        assertEquals(listOf("new.encwav", "old.encwav"), result.interrupted.map { it.audioFileName })
    }
}

class PendingAnalysisCodecTest {

    @Test
    fun aMarkerReadsBackAsWritten() {
        val pending = PendingAnalysis("a.encwav", "story-telling", "story-1", 1_000L, 5L, "p1")
        assertEquals(pending, PendingAnalysisCodec.decode(PendingAnalysisCodec.encode(pending)))
    }

    @Test
    fun aDamagedMarkerIsNotAPendingAnalysis() {
        assertEquals(null, PendingAnalysisCodec.decode("not json"))
        assertEquals(null, PendingAnalysisCodec.decode("{\"audioFileName\":\"a\"}"))
    }
}

class NeverAnalysedTakesTest {
    @Test
    fun aStoppedTakeWithNoOwningProcessIsAlwaysOffered() {
        val take = PendingAnalysis("t.encwav", "ex", null, 1_000L, 1L, PendingAnalysis.NO_PROCESS)
        val result = InterruptedAnalyses.select(listOf(take), "now", emptySet()) { true }
        assertEquals(listOf(take), result.interrupted)
        assertTrue(take.neverAnalysed)
    }
}
