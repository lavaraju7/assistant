package com.assistant.domain.learning

import com.assistant.domain.common.LearningObjective
import com.assistant.domain.common.LearningTrack
import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionStatus
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityRankerTest {

    private val day = ReviewCard.DAY_MS
    private val now = 100 * day
    private val chat = setOf(ModelRole.CHAT)

    /** Some history in both tracks, a day old, so starting points do not apply. */
    private val practisedBoth = listOf(
        ExerciseAttempt("att-1", "explain_60s", completedAt = now - day),
        ExerciseAttempt("att-2", "explain_120s", completedAt = now - day)
    )

    private fun input(
        preferences: LearningPreferences = LearningPreferences.DEFAULT,
        skills: List<Skill> = emptyList(),
        cards: List<ReviewCard> = emptyList(),
        attempts: List<ExerciseAttempt> = practisedBoth,
        sessions: List<Session> = emptyList(),
        installed: Set<ModelRole> = chat
    ) = RankingInput(
        preferences = preferences,
        activities = PracticeActivityCatalog.ALL,
        skills = skills,
        reviewCards = cards,
        exerciseAttempts = attempts,
        sessions = sessions,
        installedRoles = installed,
        nowMs = now
    )

    private fun established(id: String, level: Double, category: SkillCategory = SkillCategory.COMMUNICATION) =
        Skill(id, category, id.replaceFirstChar { it.uppercase() }, level = level, isProvisional = false,
            observationCount = 4, sessionCount = 3)

    private fun recommended(result: RecommendationResult): ActivityRecommendation {
        assertTrue("expected a recommendation, got $result", result is RecommendationResult.Recommended)
        return (result as RecommendationResult.Recommended).recommendation
    }

    // --- Starting points (SPEC.md H4, decision 24) ---

    @Test
    fun aFirstTimeUserStartsWithTheCommunicationStartingPointOnATie() {
        val rec = recommended(ActivityRanker.recommend(input(attempts = emptyList())))
        assertEquals("drill:explain_60s", rec.activity.id)
        assertEquals(RecommendationReason.StartingPoint(LearningTrack.COMMUNICATION), rec.reason)
    }

    @Test
    fun theHigherPriorityTrackGetsItsStartingPointFirst() {
        val prefs = LearningPreferences.DEFAULT.withWeight(LearningTrack.INTERVIEW, 70)
        val rec = recommended(ActivityRanker.recommend(input(preferences = prefs, attempts = emptyList())))
        assertEquals("interview:technical", rec.activity.id)
    }

    @Test
    fun theOtherTracksStartingPointFollowsOnceTheFirstIsDone() {
        val done = listOf(ExerciseAttempt("a", "explain_60s", completedAt = now - day))
        val rec = recommended(ActivityRanker.recommend(input(attempts = done)))
        assertEquals("interview:technical", rec.activity.id)
        assertEquals(RecommendationReason.StartingPoint(LearningTrack.INTERVIEW), rec.reason)
    }

    @Test
    fun anInterviewStartingPointIsSkippedWithoutAChatModel() {
        val done = listOf(ExerciseAttempt("a", "explain_60s", completedAt = now - day))
        val rec = recommended(ActivityRanker.recommend(input(attempts = done, installed = emptySet())))
        assertTrue(rec.reason !is RecommendationReason.StartingPoint)
        assertTrue(rec.activity.isAvailableWith(emptySet()))
    }

    // --- Ranking ---

    @Test
    fun aDueReviewBeatsAWeakSkill() {
        val skills = listOf(established("transitions", 2.0), established("logical_structure", 3.5))
        val cards = listOf(ReviewCard("c1", "logical_structure", nextReviewDue = now - day))

        val rec = recommended(ActivityRanker.recommend(input(skills = skills, cards = cards)))

        assertTrue(rec.activity.targetSkills.contains("logical_structure"))
        assertEquals(RecommendationReason.ReviewDue("logical_structure", "Logical_structure", 1), rec.reason)
        assertEquals("logical_structure", rec.targetSkillId)
    }

    @Test
    fun aWeakEstablishedSkillIsTargetedAndReportedWithItsSessionCount() {
        val skills = listOf(established("transitions", 1.5))
        val rec = recommended(ActivityRanker.recommend(input(skills = skills)))
        assertEquals("drill:practise_transitions", rec.activity.id)
        assertEquals(RecommendationReason.WeakSkill("transitions", "Transitions", 1.5, 3), rec.reason)
    }

    @Test
    fun provisionalSkillsAreIgnoredSoOneResponseChangesNothing() {
        val baseline = ActivityRanker.recommend(input())
        val oneResponse = Skill("transitions", SkillCategory.COMMUNICATION, "Transitions", level = null,
            isProvisional = true, observationCount = 1, sessionCount = 1)
        assertEquals(baseline, ActivityRanker.recommend(input(skills = listOf(oneResponse))))
    }

    @Test
    fun aDisabledTrackIsNeverChosenEvenWithADueReview() {
        val prefs = LearningPreferences.DEFAULT.withTrackEnabled(LearningTrack.INTERVIEW, false)
        val cards = listOf(ReviewCard("c1", "trade_off_analysis", nextReviewDue = now - 5 * day))
        val ranked = ActivityRanker.rank(input(preferences = prefs, cards = cards))
        assertTrue(ranked.isNotEmpty())
        assertTrue(ranked.all { it.track == LearningTrack.COMMUNICATION })
    }

    @Test
    fun theHigherPriorityTrackWinsWhenOtherSignalsAreEqual() {
        val interviewFirst = LearningPreferences.DEFAULT.withWeight(LearningTrack.INTERVIEW, 80)
        val rec = recommended(ActivityRanker.recommend(input(preferences = interviewFirst)))
        assertEquals(LearningTrack.INTERVIEW, rec.track)
        assertEquals(RecommendationReason.TrackPriority(LearningTrack.INTERVIEW, 80), rec.reason)
        val communicationFirst = LearningPreferences.DEFAULT.withWeight(LearningTrack.COMMUNICATION, 80)
        assertEquals(LearningTrack.COMMUNICATION, recommended(ActivityRanker.recommend(input(preferences = communicationFirst))).track)
    }

    @Test
    fun aChosenObjectiveFavoursItsActivities() {
        val prefs = LearningPreferences.DEFAULT
            .withTrackEnabled(LearningTrack.COMMUNICATION, false)
            .withObjective(LearningObjective.BEHAVIOURAL_STORIES, true)
        val sessions = listOf(interviewSession("i1", "technical"))
        val rec = recommended(ActivityRanker.recommend(input(preferences = prefs, sessions = sessions)))
        assertTrue(LearningObjective.BEHAVIOURAL_STORIES in rec.activity.objectives)
    }

    @Test
    fun aMissingModelExcludesTheActivityAndNamesIt() {
        // A due review on a skill only interviews train makes an interview the best activity.
        val cards = listOf(ReviewCard("c1", "ownership_and_action", nextReviewDue = now - 3 * day))

        val result = ActivityRanker.recommend(input(cards = cards, installed = emptySet()))

        assertTrue(result is RecommendationResult.Recommended)
        result as RecommendationResult.Recommended
        assertEquals("interview:behavioural", result.blocked?.activity?.id)
        assertEquals(setOf(ModelRole.CHAT), result.blocked?.missingRoles)
        assertTrue(result.recommendation.activity.isAvailableWith(emptySet()))
    }

    @Test
    fun noBlockedNoteWhenTheBestActivityCanRun() {
        val cards = listOf(ReviewCard("c1", "ownership_and_action", nextReviewDue = now - 3 * day))
        val result = ActivityRanker.recommend(input(cards = cards)) as RecommendationResult.Recommended
        assertEquals("interview:behavioural", result.recommendation.activity.id)
        assertNull(result.blocked)
    }

    @Test
    fun nothingEligibleNamesTheMissingModel() {
        val chatOnly = PracticeActivityCatalog.ALL.filter { it.requiredModelRoles.isNotEmpty() }
        val result = ActivityRanker.recommend(input(installed = emptySet()).copy(activities = chatOnly))
        assertEquals(RecommendationResult.NothingEligible(setOf(ModelRole.CHAT)), result)
    }

    @Test
    fun aLongUnpractisedActivityBeatsOneDoneToday() {
        val prefs = LearningPreferences.DEFAULT.withTrackEnabled(LearningTrack.INTERVIEW, false)
        val catalog = PracticeActivityCatalog.ALL.filter { it.exerciseId in setOf("no_fillers", "summarize_idea") }
        val attempts = listOf(
            ExerciseAttempt("a", "no_fillers", completedAt = now - 10 * day),
            ExerciseAttempt("b", "summarize_idea", completedAt = now)
        )
        val rec = recommended(ActivityRanker.recommend(input(preferences = prefs, attempts = attempts).copy(activities = catalog)))
        assertEquals("drill:no_fillers", rec.activity.id)
        assertEquals(RecommendationReason.NotPractisedRecently(10), rec.reason)
    }

    @Test
    fun theSameInputAlwaysGivesTheSameResult() {
        val skills = listOf(established("clarity", 3.0), established("depth", 3.0, SkillCategory.INTERVIEW_CONTENT))
        val first = ActivityRanker.rank(input(skills = skills))
        repeat(5) { assertEquals(first, ActivityRanker.rank(input(skills = skills))) }
        assertEquals(first.map { it.activity.id }.distinct(), first.map { it.activity.id })
    }

    @Test
    fun aRecommendationCarriesEverythingHomeNeeds() {
        val rec = recommended(ActivityRanker.recommend(input()))
        assertEquals(now, rec.computedAt)
        assertEquals(rec.activity.estimatedMinutes, rec.estimatedMinutes)
        assertEquals(rec.activity.requiredModelRoles, rec.requiredModelRoles)
        assertNotEquals(0.0, rec.score)
    }

    private fun interviewSession(id: String, mode: String) = Session(
        id = id, type = SessionType.INTERVIEW, mode = mode, startedAt = now - day, endedAt = now - day,
        status = SessionStatus.COMPLETED
    )

    // --- Adaptive factors (P2.4, decision 60) ---

    @Test
    fun aSlippingSkillOutranksAPlainWeakSkillAndSaysSo() {
        val skills = listOf(
            established("transitions", 1.5),
            established("logical_structure", 3.5).copy(trend = SkillTrend.REGRESSING)
        )
        val rec = recommended(ActivityRanker.recommend(input(skills = skills)))
        assertTrue(rec.activity.targetSkills.contains("logical_structure"))
        assertEquals(RecommendationReason.RecentSlip("logical_structure", "Logical_structure"), rec.reason)
    }

    @Test
    fun aDueReviewStillComesBeforeASlip() {
        val skills = listOf(established("logical_structure", 3.5).copy(trend = SkillTrend.REGRESSING))
        val cards = listOf(ReviewCard("c1", "logical_structure", nextReviewDue = now - day))
        val rec = recommended(ActivityRanker.recommend(input(skills = skills, cards = cards)))
        assertTrue(rec.reason is RecommendationReason.ReviewDue)
    }

    @Test
    fun aWeakSpotInASituationPointsAtThatSituation() {
        val weak = com.assistant.domain.learning.adaptive.ContextWeakness(
            skillId = "clarity", skillName = "Clarity",
            context = com.assistant.domain.learning.adaptive.ObservationContext(SessionType.INTERVIEW, "behavioural"),
            contextMean = 2.0, elsewhereMean = 4.0, contextObservations = 3, contextSessions = 2
        )
        val rec = recommended(ActivityRanker.recommend(input().copy(contextWeaknesses = listOf(weak))))
        assertEquals("interview:behavioural", rec.activity.id)
        assertEquals(RecommendationReason.WeakInContext("clarity", "Clarity", 2.0, 2), rec.reason)
    }
}
