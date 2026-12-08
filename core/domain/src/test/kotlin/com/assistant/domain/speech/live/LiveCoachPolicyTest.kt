package com.assistant.domain.speech.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.3 Task 4, SPEC LC1–LC5, decisions 50 and 52. */
class LiveCoachPolicyTest {

    private fun state(
        now: Long,
        started: Boolean = true,
        silenceStart: Long? = null,
        runStart: Long? = null,
        fillerEnd: Long? = null,
        rate: Double? = null
    ) = LiveSpeechState(now, started, silenceStart, runStart, fillerEnd, rate)

    private fun gentle(threshold: Double? = null) = LiveCoachPolicy(LiveCoachLevel.GENTLE, threshold)

    @Test
    fun longSilenceIsNudgedOncePerSilence() {
        val policy = gentle()
        assertNull(policy.evaluate(state(15_000, silenceStart = 12_000)))
        assertEquals(LiveNudge(16_000, LiveNudgeType.LONG_SILENCE), policy.evaluate(state(16_000, silenceStart = 12_000)))
        // The same silence carries on well past every limit: still only one nudge.
        assertNull(policy.evaluate(state(200_000, silenceStart = 12_000)))
    }

    @Test
    fun silenceBeforeSpeechStartsIsNeverNudged() {
        assertNull(gentle().evaluate(state(30_000, started = false, silenceStart = 0)))
    }

    @Test
    fun longRunWithoutAPauseIsNudged() {
        val policy = gentle()
        assertNull(policy.evaluate(state(25_000, runStart = 6_000)))
        assertEquals(LiveNudgeType.LONG_RUN, policy.evaluate(state(26_000, runStart = 6_000))?.type)
    }

    @Test
    fun aFreshPossibleFillerIsNudgedButAStaleOneIsNot() {
        assertEquals(LiveNudgeType.POSSIBLE_FILLER, gentle().evaluate(state(20_000, fillerEnd = 19_500))?.type)
        assertNull(gentle().evaluate(state(20_000, fillerEnd = 18_000)))
    }

    @Test
    fun nothingInTheFirstTenSeconds() {
        assertNull(gentle().evaluate(state(9_990, silenceStart = 1_000)))
    }

    @Test
    fun fasterThanUsualNeedsAPersonalThresholdAndTenSecondsAboveIt() {
        val noBaseline = gentle(threshold = null)
        (10_000L..40_000L step 1_000).forEach { assertNull(noBaseline.evaluate(state(it, rate = 9.0))) }

        val policy = gentle(threshold = 5.0)
        assertNull(policy.evaluate(state(20_000, rate = 6.0)))
        assertNull(policy.evaluate(state(29_000, rate = 6.0)))
        assertEquals(LiveNudgeType.FASTER_THAN_USUAL, policy.evaluate(state(30_000, rate = 6.0))?.type)
    }

    @Test
    fun droppingBelowTheThresholdRestartsTheFastStretch() {
        val policy = gentle(threshold = 5.0)
        policy.evaluate(state(20_000, rate = 6.0))
        policy.evaluate(state(25_000, rate = 4.0))
        assertNull(policy.evaluate(state(30_000, rate = 6.0)))
        assertEquals(LiveNudgeType.FASTER_THAN_USUAL, policy.evaluate(state(40_000, rate = 6.0))?.type)
    }

    @Test
    fun gentleKeepsThirtySecondsBetweenNudges() {
        val policy = gentle()
        assertTrue(policy.evaluate(state(20_000, fillerEnd = 19_800)) != null)
        assertNull(policy.evaluate(state(30_000, silenceStart = 25_000)))
        assertEquals(LiveNudgeType.LONG_SILENCE, policy.evaluate(state(50_000, silenceStart = 25_000))?.type)
    }

    @Test
    fun theSameTypeWaitsSixtySeconds() {
        val policy = LiveCoachPolicy(LiveCoachLevel.ACTIVE, null)
        assertTrue(policy.evaluate(state(20_000, silenceStart = 15_000)) != null)
        assertNull(policy.evaluate(state(50_000, silenceStart = 45_000)))
        assertEquals(LiveNudgeType.LONG_SILENCE, policy.evaluate(state(80_000, silenceStart = 45_000))?.type)
    }

    @Test
    fun aLongRecordingNeverExceedsTheCap() {
        for (level in listOf(LiveCoachLevel.GENTLE, LiveCoachLevel.ACTIVE)) {
            val policy = LiveCoachPolicy(level, personalRateThreshold = 1.0)
            // An hour of constant triggers, one state every 100 ms.
            var episode = 0L
            for (now in 10_000L..3_600_000L step 100) {
                if (now % 5_000 == 0L) episode = now
                policy.evaluate(state(now, silenceStart = episode - 5_000, runStart = episode - 25_000, fillerEnd = now - 100, rate = 9.0))
            }
            assertEquals(level.maxPerRecording, policy.nudges.size)
            policy.nudges.zipWithNext().forEach { (a, b) -> assertTrue(b.atMs - a.atMs >= level.minGapMs) }
        }
    }

    @Test
    fun offNeverNudges() {
        val policy = LiveCoachPolicy(LiveCoachLevel.OFF, 1.0)
        (10_000L..120_000L step 500).forEach {
            assertNull(policy.evaluate(state(it, silenceStart = 0, runStart = 0, fillerEnd = it - 10, rate = 9.0)))
        }
    }
}
