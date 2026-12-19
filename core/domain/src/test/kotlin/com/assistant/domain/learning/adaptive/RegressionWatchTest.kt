package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.domain.speech.metrics.SpeechReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegressionWatchTest {

    private val base: SpeechReport = SpeechMetricsCalculator.compute(
        pcm = ShortArray(16000 * 3), sampleRate = 16000, totalDurationMs = 3000L,
        segments = listOf(SpeechSegment(0L, 1200L, true), SpeechSegment(2000L, 3000L, true)),
        words = listOf(AsrWord("Hello", 0L, 500L), AsrWord("there", 2000L, 2500L)),
        capabilities = AsrCapabilities(wordTimestamps = true, confidence = false, punctuation = true, keepsFillers = true)
    )

    private fun report(fillersPer100: Double, pausesPerMinute: Double = 5.0) = base.copy(
        fluency = base.fluency.copy(value = base.fluency.value.copy(fillersPer100Words = fillersPer100)),
        pauses = base.pauses.copy(value = base.pauses.value.copy(pausesPerMinute = pausesPerMinute))
    )

    private fun skill(trend: SkillTrend, provisional: Boolean = false) =
        Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", level = 3.0, isProvisional = provisional, observationCount = 6, sessionCount = 4, trend = trend)

    private val observations = listOf(4.0, 4.0, 4.0, 3.0, 2.0, 2.0).mapIndexed { i, score ->
        SkillObservation("o$i", "clarity", "s$i", score, timestamp = i.toLong(), evidence = "")
    }

    @Test
    fun aRegressingEstablishedSkillIsReportedWithItsMeans() {
        val slip = RegressionWatch.find(listOf(skill(SkillTrend.REGRESSING)), observations, emptyList()).aiJudged.single()
        assertEquals(7.0 / 3, slip.recentMean, 1e-9)
        assertEquals(4.0, slip.earlierMean, 1e-9)
    }

    @Test
    fun stableOrProvisionalSkillsAreNotSlips() {
        assertTrue(RegressionWatch.find(listOf(skill(SkillTrend.STABLE)), observations, emptyList()).isEmpty)
        assertTrue(RegressionWatch.find(listOf(skill(SkillTrend.REGRESSING, provisional = true)), observations, emptyList()).isEmpty)
    }

    @Test
    fun measuredFillersAboveTheUsersOwnRangeAreAMeasuredSlip() {
        val reports = listOf(2.0, 3.0, 2.5, 3.0, 2.0, 6.0, 7.0, 6.5).map { report(it) }
        val slips = RegressionWatch.find(emptyList(), emptyList(), reports)
        val slip = slips.measured.single()
        assertEquals(SlipMetric.FILLERS_PER_100_WORDS, slip.metric)
        assertEquals(6.5, slip.recentMedian, 1e-9)
        assertEquals(3.0, slip.earlierUpperQuartile, 1e-9)
        assertEquals(5, slip.earlierRecordings)
        assertTrue(slips.aiJudged.isEmpty())
    }

    @Test
    fun oneBadRecordingOrTooLittleHistoryIsNotASlip() {
        val oneBad = listOf(2.0, 3.0, 2.5, 3.0, 2.0, 2.5, 9.0, 2.0).map { report(it) }
        assertTrue(RegressionWatch.find(emptyList(), emptyList(), oneBad).measured.isEmpty())
        val short = listOf(2.0, 2.0, 2.0, 2.0, 9.0, 9.0, 9.0).map { report(it) }
        assertTrue(RegressionWatch.find(emptyList(), emptyList(), short).measured.isEmpty())
    }

    @Test
    fun aDismissedSkillIsNotASlip() {
        val dismissed = skill(SkillTrend.REGRESSING).copy(isDismissed = true)
        assertTrue(RegressionWatch.find(listOf(dismissed), observations, emptyList()).isEmpty)
    }
}
