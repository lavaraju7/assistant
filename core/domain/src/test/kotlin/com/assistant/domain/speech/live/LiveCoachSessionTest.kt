package com.assistant.domain.speech.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.3 Tasks 2–4 together, on chunked audio as the recorder delivers it. */
class LiveCoachSessionTest {

    private fun run(session: LiveCoachSession, audio: ShortArray, speech: (Long) -> Boolean): List<LiveNudge> {
        val chunk = LiveTestAudio.RATE / 10
        val out = mutableListOf<LiveNudge>()
        var offset = 0
        while (offset < audio.size) {
            val end = minOf(offset + chunk, audio.size)
            val startMs = offset * 1000L / LiveTestAudio.RATE
            session.accept(audio.copyOfRange(offset, end), startMs, speech(startMs))?.let { out += it }
            offset = end
        }
        return out
    }

    @Test
    fun aFiveSecondSilenceAfterSpeechGivesOneNudgeAboutFourSecondsIn() {
        // 12 s of speech, 5 s of silence, 3 s of speech.
        val audio = LiveTestAudio.tone(12_000) + LiveTestAudio.silence(5_000) + LiveTestAudio.tone(3_000)
        val session = LiveCoachSession(LiveCoachLevel.GENTLE, personalRateThreshold = null)
        val nudges = run(session, audio) { it < 12_000 || it >= 17_000 }

        assertEquals(1, nudges.size)
        assertEquals(LiveNudgeType.LONG_SILENCE, nudges[0].type)
        // A frame takes the speech flag of the chunk that completes its 40 ms window, so silence
        // may begin up to 30 ms before the chunk boundary.
        assertTrue("at ${nudges[0].atMs}", nudges[0].atMs in 15_950L..16_200L)
        assertEquals(nudges, session.nudges)
    }

    @Test
    fun offGivesNothing() {
        val audio = LiveTestAudio.tone(12_000) + LiveTestAudio.silence(6_000)
        val session = LiveCoachSession(LiveCoachLevel.OFF, personalRateThreshold = null)
        assertTrue(run(session, audio) { it < 12_000 }.isEmpty())
    }
}
