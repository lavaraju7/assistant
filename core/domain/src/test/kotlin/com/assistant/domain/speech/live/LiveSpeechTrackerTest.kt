package com.assistant.domain.speech.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** P2.3 Task 2. */
class LiveSpeechTrackerTest {

    @Test
    fun silenceBeforeTheFirstWordIsNotCounted() {
        val state = LiveSpeechTracker().accept(LiveTestAudio.quietFrames(0, 8_000, inSpeech = false))
        assertFalse(state.speechStarted)
        assertEquals(0L, state.silenceMs)
    }

    @Test
    fun silenceAfterSpeechGrowsUntilSpeechResumes() {
        val tracker = LiveSpeechTracker()
        tracker.accept(LiveTestAudio.quietFrames(0, 3_000, inSpeech = true))
        val silent = tracker.accept(LiveTestAudio.quietFrames(3_000, 7_500, inSpeech = false))
        assertEquals(3_000L, silent.silenceStartMs)
        assertEquals(4_500L, silent.silenceMs)

        val resumed = tracker.accept(LiveTestAudio.quietFrames(7_500, 8_000, inSpeech = true))
        assertNull(resumed.silenceStartMs)
        assertEquals(7_500L, resumed.runStartMs)
        assertEquals(500L, resumed.runMs)
    }

    @Test
    fun aPauseEndsTheSpeakingRun() {
        val tracker = LiveSpeechTracker()
        tracker.accept(LiveTestAudio.quietFrames(0, 12_000, inSpeech = true))
        tracker.accept(LiveTestAudio.quietFrames(12_000, 12_300, inSpeech = false))
        val state = tracker.accept(LiveTestAudio.quietFrames(12_300, 15_000, inSpeech = true))
        assertEquals(12_300L, state.runStartMs)
        assertEquals(2_700L, state.runMs)
    }

    @Test
    fun aHeldFlatSoundIsReportedAsAPossibleFillerOnceItEnds() {
        val tracker = LiveSpeechTracker()
        val held = LiveTestAudio.frames(LiveTestAudio.silence(300) + LiveTestAudio.tone(500, hz = 140.0) + LiveTestAudio.silence(300))
        val state = tracker.accept(held)
        assertNotNull(state.latestPossibleFillerEndMs)
        assertTrue("${state.latestPossibleFillerEndMs}", state.latestPossibleFillerEndMs!! in 700L..900L)
    }

    @Test
    fun aHeldSoundLongerThanTheWindowIsNotAFiller() {
        val tracker = LiveSpeechTracker()
        val long = LiveTestAudio.frames(LiveTestAudio.tone(5_000, hz = 140.0) + LiveTestAudio.silence(300))
        assertNull(tracker.accept(long).latestPossibleFillerEndMs)
    }

    @Test
    fun aMovingPitchIsNotAFiller() {
        val tracker = LiveSpeechTracker()
        val glide = LiveTestAudio.frames(LiveTestAudio.tone(600) .let {
            // Rebuild with a rising pitch: four octaves a second, about half a semitone per frame.
            var phase = 0.0
            ShortArray(it.size) { i ->
                val t = i.toDouble() / LiveTestAudio.RATE
                phase += 2 * Math.PI * 120.0 * 2.0.pow(t * 4) / LiveTestAudio.RATE
                (0.3 * kotlin.math.sin(phase) * 32767).toInt().toShort()
            }
        } + LiveTestAudio.silence(300))
        assertNull(tracker.accept(glide).latestPossibleFillerEndMs)
    }
}
