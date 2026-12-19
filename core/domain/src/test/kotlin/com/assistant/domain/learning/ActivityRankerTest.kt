package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import com.assistant.domain.common.LearningObjective
import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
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

    /** Some history in every area, a day old, so starting points do not apply. */
    private val practisedAll = listOf(
        ExerciseAttempt("att-1", "explain_60s", completedAt = now - day),
        ExerciseAttempt("att-2", "star_story", completedAt = now - day),
        ExerciseAttempt("att-3", "no_fillers", completedAt = now - day),
        ExerciseAttempt("att-4", "full_sentences", completedAt = now - day)
    )

    private fun input(
        preferences: LearningPreferences = LearningPreferences.DEFAULT,
        skills: List<Skill> = emptyList(),
        cards: List<ReviewCard> = emptyList(),
        attempts: List<ExerciseAttempt> = practisedAll,
        sessions: List<Session> = emptyList(),
        installed: Set<ModelRole> = chat,
        planFocus: List<PlanFocus> = emptyList()
    ) = RankingInput(
        preferences = preferences,
        activities = PracticeActivityCatalog.ALL,
        skills = skills,
        reviewCards = cards,
        exerciseAttempts = attempts,
        sessions = sessions,
        installedRoles = installed,
        nowMs = now,
        planFocus = planFocus
    )

    private fun established(id: String, level: Double, category: SkillCategory = SkillCategory.COMMUNICATION) =
        Skill(id, category, id.replaceFirstChar { it.uppercase() }, level = level, isProvisional = false,
            observationCount = 4, sessionCount = 3)

    private fun recommended(result: RecommendationResult): ActivityRecommendation {
        assertTrue("expected a recommendation, got $result", result is RecommendationResult.Recommended)
        return (result as RecommendationResult.Recommended).recommendation
    }

    // --- Weakness plan items (P3.4, WP4) ---

    private val fillerFocus = PlanFocus("fillers", setOf("filler_rate"), gap = 1.0, measured = true)

    @Test
    fun anOpenPlanItemPullsItsDrillToTheTopWithAMeasuredReason() {
        val without = recommended(ActivityRanker.recommend(input()))
        assertTrue(without.activity.id != "drill:no_fillers")

        val rec = recommended(ActivityRanker.recommend(input(planFocus = listOf(fillerFocus))))
        assertEquals("drill:no_fillers", rec.activity.id)
        assertEquals(RecommendationReason.PlanItem("fillers", measured = true), rec.reason)
    }

    @Test
    fun anItemNearItsTargetPullsLessButNeverToZero() {
        val near = ActivityRanker.rank(input(planFocus = listOf(fillerFocus.copy(gap = 0.0)))).first { it.activity.id == "drill:no_fillers" }
        val far = ActivityRanker.rank(input(planFocus = listOf(fillerFocus))).first { it.activity.id == "drill:no_fillers" }
        val none = ActivityRanker.rank(input()).first { it.activity.id == "drill:no_fillers" }
        assertEquals(ActivityRanker.PLAN_ITEM_MAX * ActivityRanker.PLAN_ITEM_MIN_SHARE, near.score - none.score, 1e-9)
        assertEquals(ActivityRanker.PLAN_ITEM_MAX, far.score - none.score, 1e-9)
    }

    @Test
    fun aDueReviewStillOutranksAPlanItem() {
        val card = ReviewCard("c", "clarity", nextReviewDue = now - ReviewCard.DAY_MS)
        val rec = recommended(ActivityRanker.recommend(input(cards = listOf(card), planFocus = listOf(fillerFocus))))
        assertTrue(rec.reason is RecommendationReason.ReviewDue)
    }

    // --- Starting points (SPEC.md H4, decision 24) ---

    @Test
    fun aFirstTimeUserStartsWithTheFirstAreasStartingPointOnATie() {
        val rec = recommended(ActivityRanker.recommend(input(attempts = emptyList())))
        assertEquals("drill:explain_60s", rec.activity.id)
        assertEquals(RecommendationReason.StartingPoint(FocusArea.CLARITY_STRUCTURE), rec.reason)
    }

    @Test
    fun theHigherPriorityAreaGetsItsStartingPointFirst() {
        val prefs = LearningPreferences.DEFAULT.withWeight(FocusArea.DELIVERY, 70)
        val rec = recommended(ActivityRanker.recommend(input(preferences = prefs, attempts = emptyList())))
        assertEquals("drill:no_fillers", rec.activity.id)
        assertEquals(RecommendationReason.StartingPoint(FocusArea.DELIVERY), rec.reason)
    }

    @Test
    fun eachAreasStartingPointFollowsOnceThePreviousOneIsDone() {
        val order = listOf(
            "explain_60s" to "drill:star_story",
            "star_story" to "drill:no_fillers",
            "no_fillers" to "drill:full_sentences"
        )
        var done = emptyList<ExerciseAttempt>()
        for ((finished, expectedNext) in order) {
            done = done + ExerciseAttempt("a-$finished", finished, completedAt = now - day)
            assertEquals(expectedNext, recommended(ActivityRanker.recommend(input(attempts = done))).activity.id)
        }
    }

    @Test
    fun aDisabledAreaHasNoStartingPoint() {
        val prefs = LearningPreferences.DEFAULT.withAreaEnabled(FocusArea.CLARITY_STRUCTURE, false)
        val rec = recommended(ActivityRanker.recommend(input(preferences = prefs, attempts = emptyList())))
        assertEquals("drill:star_story", rec.activity.id)
    }

    @Test
    fun everyStartingPointExistsAndRunsWithoutAModel() {
        for (area in FocusArea.entries) {
            val start = PracticeActivityCatalog.byId(ActivityRanker.startingActivityId(area))!!
            assertEquals(area, start.area)
            assertTrue(start.isAvailableWith(emptySet()))
        }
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
    fun aDisabledAreaIsNeverChosenEvenWithADueReview() {
        val prefs = LearningPreferences.DEFAULT.withAreaEnabled(FocusArea.STORYTELLING, false)
        val cards = listOf(ReviewCard("c1", "storytelling", nextReviewDue = now - 5 * day))
        val ranked = ActivityRanker.rank(input(preferences = prefs, cards = cards))
        assertTrue(ranked.isNotEmpty())
        assertTrue(ranked.all { it.area != FocusArea.STORYTELLING })
    }

    @Test
    fun theHigherPriorityAreaWinsWhenOtherSignalsAreEqual() {
        val deliveryFirst = LearningPreferences.DEFAULT.withWeight(FocusArea.DELIVERY, 70)
        val rec = recommended(ActivityRanker.recommend(input(preferences = deliveryFirst)))
        assertEquals(FocusArea.DELIVERY, rec.area)
        assertEquals(RecommendationReason.AreaPriority(FocusArea.DELIVERY, 70), rec.reason)
        val storyFirst = LearningPreferences.DEFAULT.withWeight(FocusArea.STORYTELLING, 70)
        assertEquals(FocusArea.STORYTELLING, recommended(ActivityRanker.recommend(input(preferences = storyFirst))).area)
    }

    @Test
    fun aChosenObjectiveFavoursItsActivities() {
        val prefs = LearningPreferences.DEFAULT
            .withAreaEnabled(FocusArea.CLARITY_STRUCTURE, false)
            .withAreaEnabled(FocusArea.STORYTELLING, false)
            .withObjective(LearningObjective.SOUND_NATURAL, true)
        val rec = recommended(ActivityRanker.recommend(input(preferences = prefs)))
        assertEquals(FocusArea.LANGUAGE, rec.area)
        assertTrue(LearningObjective.SOUND_NATURAL in rec.activity.objectives)
    }

    /** The two activities of two areas, one of which needs the chat model. */
    private val conversationAndFillers = PracticeActivityCatalog.ALL.filter { it.id in setOf("conversation", "drill:no_fillers") }

    @Test
    fun aMissingModelExcludesTheActivityAndNamesIt() {
        // A due review on a language skill makes the conversation the best activity.
        val cards = listOf(ReviewCard("c1", "grammar", nextReviewDue = now - 3 * day))

        val result = ActivityRanker.recommend(
            input(cards = cards, installed = emptySet()).copy(activities = conversationAndFillers)
        )

        assertTrue(result is RecommendationResult.Recommended)
        result as RecommendationResult.Recommended
        assertEquals("conversation", result.blocked?.activity?.id)
        assertEquals(setOf(ModelRole.CHAT), result.blocked?.missingRoles)
        assertEquals("drill:no_fillers", result.recommendation.activity.id)
    }

    @Test
    fun noBlockedNoteWhenTheBestActivityCanRun() {
        val cards = listOf(ReviewCard("c1", "grammar", nextReviewDue = now - 3 * day))
        val result = ActivityRanker.recommend(input(cards = cards).copy(activities = conversationAndFillers))
            as RecommendationResult.Recommended
        assertEquals("conversation", result.recommendation.activity.id)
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
        val prefs = LearningPreferences.DEFAULT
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
        val skills = listOf(established("clarity", 3.0), established("storytelling", 3.0))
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
            context = com.assistant.domain.learning.adaptive.ObservationContext(SessionType.PRACTICE, "practise_transitions"),
            contextMean = 2.0, elsewhereMean = 4.0, contextObservations = 3, contextSessions = 2
        )
        val rec = recommended(ActivityRanker.recommend(input().copy(contextWeaknesses = listOf(weak))))
        assertEquals("drill:practise_transitions", rec.activity.id)
        assertEquals(RecommendationReason.WeakInContext("clarity", "Clarity", 2.0, 2), rec.reason)
    }

    // --- Dismissed skills (PLAN.md U5c) ---

    @Test
    fun aDismissedWeakSkillNoLongerSteersTheRecommendation() {
        val weak = established("transitions", 1.5)
        assertEquals("drill:practise_transitions", recommended(ActivityRanker.recommend(input(skills = listOf(weak)))).activity.id)

        val dismissed = weak.copy(isDismissed = true)
        assertEquals(
            ActivityRanker.recommend(input()),
            ActivityRanker.recommend(input(skills = listOf(dismissed)))
        )
    }

    @Test
    fun aDismissedSkillsDueReviewIsNotAReason() {
        val skills = listOf(established("logical_structure", 3.5).copy(isDismissed = true))
        val cards = listOf(ReviewCard("c1", "logical_structure", nextReviewDue = now - day))
        assertEquals(ActivityRanker.recommend(input()), ActivityRanker.recommend(input(skills = skills, cards = cards)))
    }

    @Test
    fun aDismissedSkillThatWasSlippingIsNotReportedAsASlip() {
        val slipping = established("transitions", 3.0).copy(trend = SkillTrend.REGRESSING, isDismissed = true)
        assertEquals(ActivityRanker.recommend(input()), ActivityRanker.recommend(input(skills = listOf(slipping))))
    }
}
