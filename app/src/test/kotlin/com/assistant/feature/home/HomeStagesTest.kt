package com.assistant.feature.home

import com.assistant.domain.baseline.BaselineProgress
import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.learning.adaptive.PlannedItem
import com.assistant.domain.plan.ItemKind
import com.assistant.domain.plan.ItemStatus
import com.assistant.domain.plan.TargetRange
import com.assistant.domain.plan.WeaknessItem
import com.assistant.domain.plan.WeaknessPlan
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.ui.components.PracticeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** DESIGN-SPEC.md 6.1: which state Home is in, what links the objective, and what comes next. */
class HomeStagesTest {

    private val a = PracticeActivityCatalog.ALL[0]
    private val b = PracticeActivityCatalog.ALL[1]
    private val c = PracticeActivityCatalog.ALL[2]
    private val day = LocalDate.of(2026, 12, 19)
    private val finished = BaselineProgress.from(BaselineTasks.ALL.mapIndexed { i, t -> ExerciseAttempt("b$i", t.id, completedAt = i.toLong()) })

    private fun item(activity: com.assistant.domain.practice.PracticeActivity, done: Boolean = false, reason: RecommendationReason = RecommendationReason.NewActivity) =
        PlannedItem(activity, reason, done)

    private fun recommended(activity: com.assistant.domain.practice.PracticeActivity, reason: RecommendationReason) =
        RecommendationResult.Recommended(ActivityRecommendation(activity, null, reason, 1.0, 0L))

    private fun weakness(key: String) = WeaknessItem(
        key = key, kind = ItemKind.PACE, dimensionKey = null, baselineValue = 180.0, target = TargetRange(120.0, 160.0),
        current = 172.0, evidenceCount = 3, status = ItemStatus.IN_PROGRESS
    )

    @Test
    fun theStageFollowsTheBaselineAndTodaysPlan() {
        assertEquals(HomeStage.LOADING, HomeStages.of(HomeUiState(isLoading = true)))
        assertEquals(HomeStage.BASELINE, HomeStages.of(HomeUiState(isLoading = false)))
        val running = HomeUiState(isLoading = false, baseline = finished, todayPlan = PlanDay(day, listOf(item(a, done = true), item(b))))
        assertEquals(HomeStage.PLAN, HomeStages.of(running))
        val done = running.copy(todayPlan = PlanDay(day, listOf(item(a, done = true), item(b, done = true))))
        assertEquals(HomeStage.DONE, HomeStages.of(done))
        assertEquals("a rest day is not a completion", HomeStage.PLAN, HomeStages.of(done.copy(restDay = true)))
    }

    @Test
    fun theObjectiveIsLinkedOnlyWhenTodaysPickTrainsIt() {
        val plan = WeaknessPlan(0L, listOf(weakness("fillers"), weakness("pace")), waiting = 0, mastered = emptyList())
        val (served, linked) = HomeStages.objectiveOf(plan, recommended(a, RecommendationReason.PlanItem("pace", measured = true)))!!
        assertEquals("pace", served.key)
        assertTrue(linked)
        val (first, notLinked) = HomeStages.objectiveOf(plan, recommended(a, RecommendationReason.NewActivity))!!
        assertEquals("fillers", first.key)
        assertFalse(notLinked)
        assertNull(HomeStages.objectiveOf(null, null))
    }

    @Test
    fun aDueReviewComesFirstThenTomorrowThenOptionalPractice() {
        val tomorrow = PlanDay(day.plusDays(1), listOf(item(c)))
        val review = recommended(a, RecommendationReason.ReviewDue("s", "S", 1))
        assertEquals(NextSuggestion.RevisionDue(a), HomeStages.suggestionOf(review, tomorrow))
        val plain = recommended(b, RecommendationReason.NewActivity)
        assertEquals(NextSuggestion.Tomorrow(c), HomeStages.suggestionOf(plain, tomorrow))
        assertEquals(NextSuggestion.Optional(b), HomeStages.suggestionOf(plain, null))
        assertNull(HomeStages.suggestionOf(null, null))
    }

    @Test
    fun beforeTheBaselineEveryUpcomingCardIsOptionalAfterwardsTheReasonDecides() {
        val weak = RecommendationReason.WeakSkill("pace", "Pace", 0.4, 3)
        assertEquals(PracticeKind.Optional, HomeStages.kindOf(HomeStage.BASELINE, weak))
        assertEquals(PracticeKind.Optional, HomeStages.kindOf(HomeStage.BASELINE, null))
        assertEquals(PracticeKind.Recommended, HomeStages.kindOf(HomeStage.PLAN, weak))
        assertEquals(PracticeKind.Optional, HomeStages.kindOf(HomeStage.PLAN, null))
    }

    @Test
    fun upcomingSkipsTheMainPickAndDoneItemsThenAddsTomorrowUpToThree() {
        val today = PlanDay(day, listOf(item(a), item(b, done = true), item(c)))
        val tomorrow = PlanDay(day.plusDays(1), listOf(item(c), item(PracticeActivityCatalog.ALL[3]), item(PracticeActivityCatalog.ALL[4])))
        val upcoming = HomeStages.upcoming(today, tomorrow, mainActivityId = a.id)
        assertEquals(listOf(c.id, PracticeActivityCatalog.ALL[3].id, PracticeActivityCatalog.ALL[4].id), upcoming.map { it.item.activity.id })
        assertEquals(listOf(false, true, true), upcoming.map { it.tomorrow })
    }
}
