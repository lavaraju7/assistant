package com.assistant.domain.plan

import com.assistant.domain.baseline.AiWeakness
import com.assistant.domain.baseline.BaselineReport
import com.assistant.domain.baseline.MeasuredWeakness
import com.assistant.domain.baseline.MeasuredWeaknessKind
import com.assistant.domain.common.FocusArea
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.speech.metrics.AcousticMetrics
import com.assistant.domain.speech.metrics.FluencyMetrics
import com.assistant.domain.speech.metrics.LoudnessMetrics
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.PaceMetrics
import com.assistant.domain.speech.metrics.PauseMetrics
import com.assistant.domain.speech.metrics.SpeechReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class WeaknessPlanTest {

    private val day = 24L * 60 * 60 * 1000
    private val baselineAt = 10 * day
    private val zone = ZoneOffset.UTC

    private fun speech(wpm: Double = 140.0, fillers: Double = 1.0, confidence: MetricConfidence = MetricConfidence.HIGH) = SpeechReport(
        pace = Measured(PaceMetrics(60.0, 55.0, 120, wpm, wpm + 10, emptyList(), 0.1, wpm - 10, wpm + 10, 5.0), confidence),
        pauses = Measured(PauseMetrics(5, 400.0, 900, 5.0, 0.1, 3, 2, 0, emptyList()), confidence),
        fluency = Measured(FluencyMetrics(2, 0, 0, 0, 2.0, fillers, emptyList()), confidence),
        acoustics = Measured(AcousticMetrics(null, LoudnessMetrics(-20.0, 3.0, -35.0, -12.0), 200.0, 0.3, emptyList()), confidence),
        observations = emptyList(), positives = emptyList(), improvementAreas = emptyList()
    )

    private fun fillerWeakness(value: Double = 8.0) =
        MeasuredWeakness(MeasuredWeaknessKind.FILLER_WORDS, value, 5, MetricConfidence.MEDIUM, value / 5.0)

    private fun paceWeakness(value: Double = 185.0) =
        MeasuredWeakness(MeasuredWeaknessKind.PACE_TOO_FAST, value, 5, MetricConfidence.MEDIUM, value / 170.0)

    private fun aiWeakness(key: String = "grammar", band: Double = 2.6) =
        AiWeakness(key, FocusArea.LANGUAGE, band, 5, AssessmentConfidence.MEDIUM)

    private fun baseline(measured: List<MeasuredWeakness> = emptyList(), ai: List<AiWeakness> = emptyList()) =
        BaselineReport.Ready(baselineAt, measured, ai, recordingsMeasured = 5, tasksEvaluated = 5)

    /** Recordings on separate days after the baseline, one per day, with the given filler rates. */
    private fun fillerDays(vararg fillers: Double) =
        fillers.mapIndexed { i, f -> TimedReport(baselineAt + (i + 1) * day, speech(fillers = f)) }

    private fun evidence(
        recordings: List<TimedReport> = emptyList(),
        skills: List<Skill> = emptyList(),
        observations: List<SkillObservation> = emptyList()
    ) = PlanEvidence(recordings, skills, observations)

    private fun build(report: BaselineReport.Ready?, evidence: PlanEvidence) = WeaknessPlanBuilder.build(report, evidence, zone)

    @Test
    fun noBaselineMeansNoPlan() {
        assertNull(build(null, evidence()))
    }

    @Test
    fun itemsFollowTheBaselineOrderMeasuredFirstAndAtMostThreeAreOpen() {
        val plan = build(
            baseline(listOf(fillerWeakness(), paceWeakness()), listOf(aiWeakness("grammar"), aiWeakness("vocabulary"))),
            evidence()
        )!!
        assertEquals(listOf("fillers", "pace", "ai:grammar"), plan.open.map { it.key })
        assertEquals(1, plan.waiting)
        assertTrue(plan.open.all { it.status == ItemStatus.IN_PROGRESS && it.current == null })
        assertEquals(listOf(true, true, false), plan.open.map { it.measured })
    }

    @Test
    fun theBaselinesOwnRecordingsAndLowConfidenceOnesDoNotCount() {
        val plan = build(
            baseline(listOf(fillerWeakness())),
            evidence(
                listOf(
                    TimedReport(baselineAt - day, speech(fillers = 0.0)),
                    TimedReport(baselineAt + day, speech(fillers = 0.0, confidence = MetricConfidence.LOW)),
                    TimedReport(baselineAt + 2 * day, speech(fillers = 0.0))
                )
            )
        )!!
        assertEquals(1, plan.open.single().evidenceCount)
        assertNull("three recordings are needed for a current value", plan.open.single().current)
    }

    @Test
    fun aMeasuredValueIsTheMedianOfTheLastThreeRecordings() {
        val plan = build(baseline(listOf(fillerWeakness())), evidence(fillerDays(9.0, 6.0, 2.0, 4.0)))!!
        val item = plan.open.single()
        assertEquals(4.0, item.current!!, 1e-9)
        assertEquals(ItemStatus.IN_PROGRESS, item.status)
        assertEquals((4.0 - 3.0) / (8.0 - 3.0), item.gap, 1e-9)
    }

    @Test
    fun oneGoodDayDoesNotMasterAnItemButReachesIt() {
        val sameDay = (1..3).map { TimedReport(baselineAt + day + it * 1000L, speech(fillers = 1.0)) }
        val plan = build(baseline(listOf(fillerWeakness())), evidence(sameDay))!!
        assertEquals(ItemStatus.REACHED, plan.open.single().status)
        assertTrue(plan.mastered.isEmpty())
    }

    @Test
    fun meetingTheTargetOnThreeSeparateDaysMastersAndASlipReopensIt() {
        val good = fillerDays(6.0, 2.0, 1.0, 2.0)
        val mastered = build(baseline(listOf(fillerWeakness())), evidence(good))!!
        assertEquals(ItemStatus.MASTERED, mastered.mastered.single().status)
        assertTrue(mastered.open.isEmpty())

        val reopened = build(baseline(listOf(fillerWeakness())), evidence(good + TimedReport(baselineAt + 6 * day, speech(fillers = 9.0))))!!
        assertTrue("the last three days are no longer all on target", reopened.mastered.isEmpty())
        assertEquals(ItemKind.FILLERS, reopened.open.single().kind)
    }

    @Test
    fun paceIsMeasuredAgainstTheSteadyRange() {
        val days = listOf(180.0, 150.0, 140.0, 130.0).mapIndexed { i, w -> TimedReport(baselineAt + (i + 1) * day, speech(wpm = w)) }
        val item = build(baseline(listOf(paceWeakness())), evidence(days))!!.mastered.single()
        assertEquals(ItemKind.PACE, item.kind)
        assertEquals(140.0, item.current!!, 1e-9)
    }

    @Test
    fun theUsersOwnTargetsDecideWhenAnItemIsMet() {
        // 175 wpm on three days misses the default 120 to 160 but meets a user target of 140 to 180.
        val days = listOf(175.0, 175.0, 175.0).mapIndexed { i, w -> TimedReport(baselineAt + (i + 1) * day, speech(wpm = w)) }
        val defaults = build(baseline(listOf(paceWeakness())), evidence(days))!!
        assertTrue(defaults.mastered.isEmpty())
        val own = WeaknessPlanBuilder.build(
            baseline(listOf(paceWeakness())), evidence(days), zone,
            com.assistant.domain.profile.SpeakingTargets(paceMinWpm = 140.0, paceMaxWpm = 180.0)
        )!!
        assertEquals(ItemStatus.MASTERED, own.mastered.single().status)
        assertEquals(180.0, own.mastered.single().target.max, 0.0)
    }

    @Test
    fun aLooserFillerTargetIsUsedForTheFillerItem() {
        val plan = WeaknessPlanBuilder.build(
            baseline(listOf(fillerWeakness())), evidence(fillerDays(4.5, 4.5, 4.5)), zone,
            com.assistant.domain.profile.SpeakingTargets(fillersMaxPer100Words = 5.0)
        )!!
        assertEquals(ItemStatus.MASTERED, plan.mastered.single().status)
    }

    private fun skill(level: Double?, provisional: Boolean = false) =
        Skill("grammar", SkillCategory.COMMUNICATION, "Grammar", level = level, isProvisional = provisional)

    private fun observation(id: String, session: String, score: Double, at: Long) =
        SkillObservation(id, "grammar", session, score, at, "e")

    @Test
    fun anAiItemMovesOnlyWithTheEstablishedLevelNeverOneAssessment() {
        val oneGoodAssessment = listOf(observation("o1", "s1", 5.0, baselineAt + day))
        val provisional = build(baseline(ai = listOf(aiWeakness())), evidence(skills = listOf(skill(null, provisional = true)), observations = oneGoodAssessment))!!
        assertNull(provisional.open.single().current)
        assertEquals(ItemStatus.IN_PROGRESS, provisional.open.single().status)

        val established = build(baseline(ai = listOf(aiWeakness())), evidence(skills = listOf(skill(3.0)), observations = oneGoodAssessment))!!
        assertEquals(3.0, established.open.single().current!!, 1e-9)
        assertEquals(ItemStatus.IN_PROGRESS, established.open.single().status)
    }

    @Test
    fun anAiItemIsMasteredOnlyAfterTwoSeparateSessionsAtTheTarget() {
        val skills = listOf(skill(3.8))
        val one = listOf(observation("o1", "s1", 4.0, baselineAt + day))
        assertEquals(
            ItemStatus.REACHED,
            build(baseline(ai = listOf(aiWeakness())), evidence(skills = skills, observations = one))!!.open.single().status
        )
        val two = one + observation("o2", "s2", 3.8, baselineAt + 2 * day)
        assertEquals(
            ItemStatus.MASTERED,
            build(baseline(ai = listOf(aiWeakness())), evidence(skills = skills, observations = two))!!.mastered.single().status
        )
        val oldSessionsOnly = listOf(observation("o0", "s0", 4.5, baselineAt - day), observation("o3", "s3", 4.5, baselineAt - 2 * day))
        assertEquals(
            ItemStatus.REACHED,
            build(baseline(ai = listOf(aiWeakness())), evidence(skills = skills, observations = oldSessionsOnly))!!.open.single().status
        )
    }

    @Test
    fun changesSinceTheLastPracticeNeedBothValuesAndPassAFixedMargin() {
        val report = baseline(listOf(fillerWeakness()))
        val earlier = fillerDays(8.0, 7.0, 6.0)
        val now = earlier + TimedReport(baselineAt + 4 * day, speech(fillers = 2.0)) + TimedReport(baselineAt + 5 * day, speech(fillers = 2.0))
        val cutoff = baselineAt + 4 * day
        val current = build(report, evidence(now))!!
        val before = build(report, evidence(now).before(cutoff))!!

        val changes = SinceLastPractice.changes(current, before)
        assertEquals(ChangeDirection.IMPROVED, changes.single().direction)
        assertEquals(7.0, changes.single().previous, 1e-9)

        assertTrue("same values are no change", SinceLastPractice.changes(before, before).isEmpty())
        assertTrue("no earlier plan, no change", SinceLastPractice.changes(current, null).isEmpty())
        val tooFew = build(report, evidence(fillerDays(8.0, 7.0)))!!
        assertTrue(SinceLastPractice.changes(current, tooFew).isEmpty())
    }

    @Test
    fun theWeeklyReviewIsDueSevenDaysAfterTheBaseline() {
        val plan = build(baseline(listOf(fillerWeakness())), evidence())!!
        assertFalse(plan.reviewDue(baselineAt + 6 * day))
        assertTrue(plan.reviewDue(baselineAt + 7 * day))
    }

    @Test
    fun theRankerIsToldHowFarEachOpenItemIs() {
        val plan = build(baseline(listOf(fillerWeakness()), listOf(aiWeakness())), evidence(fillerDays(8.0, 8.0, 8.0)))!!
        val focus = plan.focus()
        assertEquals(setOf("filler_rate"), focus.first().targetSkills)
        assertEquals(1.0, focus.first().gap, 1e-9)
        assertEquals(setOf("grammar"), focus.last().targetSkills)
        assertEquals(listOf(true, false), focus.map { it.measured })
    }

    @Test
    fun aDismissedSkillLeavesThePlanAndTheNextOneMovesUp() {
        val report = baseline(listOf(fillerWeakness()), listOf(aiWeakness("grammar"), aiWeakness("vocabulary")))
        assertEquals(listOf("fillers", "ai:grammar", "ai:vocabulary"), build(report, evidence())!!.open.map { it.key })

        val dismissed = Skill("grammar", SkillCategory.COMMUNICATION, "Grammar", level = 2.0, isProvisional = false,
            observationCount = 5, sessionCount = 3, isDismissed = true)
        val plan = build(report, evidence(skills = listOf(dismissed)))!!
        assertEquals(listOf("fillers", "ai:vocabulary"), plan.open.map { it.key })
        assertEquals(0, plan.waiting)
    }
}
