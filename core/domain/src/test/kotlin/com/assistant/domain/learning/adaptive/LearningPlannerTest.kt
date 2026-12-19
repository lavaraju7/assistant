package com.assistant.domain.learning.adaptive

import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.RankingInput
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.ActivityType
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class LearningPlannerTest {

    private val day = ReviewCard.DAY_MS
    private val now = 100 * day + 8 * 60 * 60 * 1000L // 08:00 UTC
    private val zone = ZoneOffset.UTC

    private val history = listOf(
        ExerciseAttempt("h1", "explain_60s", completedAt = now - 2 * day),
        ExerciseAttempt("h2", "star_story", completedAt = now - 2 * day),
        ExerciseAttempt("h3", "no_fillers", completedAt = now - 2 * day),
        ExerciseAttempt("h4", "full_sentences", completedAt = now - 2 * day)
    )

    private val chatTwoDaysAgo = Session("chat0", SessionType.CHAT, "free_chat", startedAt = now - 2 * day, endedAt = now - 2 * day)

    private fun input(
        preferences: LearningPreferences = LearningPreferences.DEFAULT,
        attempts: List<ExerciseAttempt> = history,
        cards: List<ReviewCard> = emptyList(),
        skills: List<Skill> = emptyList()
    ) = RankingInput(
        preferences = preferences, activities = PracticeActivityCatalog.ALL, skills = skills, reviewCards = cards,
        exerciseAttempts = attempts, sessions = listOf(chatTwoDaysAgo), installedRoles = setOf(ModelRole.CHAT), nowMs = now
    )

    @Test
    fun theWeekHasSevenDaysEachWithinTheBudgetAndWithoutRepeats() {
        val plan = LearningPlanner.plan(input(), zone)
        val budget = LearningPlanner.dailyBudget(LearningPreferences.DEFAULT)
        assertEquals(LearningPlanner.DAYS, plan.days.size)
        assertEquals((0 until 7).map { java.time.LocalDate.ofEpochDay(100L + it) }, plan.days.map { it.date })
        plan.days.forEach { d ->
            assertTrue(d.items.isNotEmpty())
            assertEquals(d.items.size, d.items.map { it.activity.id }.distinct().size)
            assertTrue(d.items.size == 1 || d.plannedMinutes <= budget)
        }
    }

    @Test
    fun everyAreaAppearsInTheWeekAndDaysVary() {
        val plan = LearningPlanner.plan(input(), zone)
        val all = plan.days.flatMap { it.items }
        for (area in FocusArea.entries) assertTrue("$area is never planned", all.any { it.activity.area == area })
        assertTrue(plan.days.map { d -> d.items.map { it.activity.id } }.distinct().size > 1)
    }

    @Test
    fun aDisabledAreaIsNeverPlanned() {
        val prefs = LearningPreferences.DEFAULT.withAreaEnabled(FocusArea.DELIVERY, false)
        val plan = LearningPlanner.plan(input(preferences = prefs), zone)
        assertTrue(plan.days.flatMap { it.items }.none { it.activity.area == FocusArea.DELIVERY })
    }

    @Test
    fun theDailyBudgetIsTheShareWeightedAverageOfPreferredMinutes() {
        assertEquals(LearningPreferences.DEFAULT_MINUTES, LearningPlanner.dailyBudget(LearningPreferences.DEFAULT))
        val prefs = LearningPreferences.DEFAULT
            .withPreferredMinutes(FocusArea.CLARITY_STRUCTURE, 30)
            .withAreaEnabled(FocusArea.STORYTELLING, false)
            .withAreaEnabled(FocusArea.DELIVERY, false)
            .withAreaEnabled(FocusArea.LANGUAGE, false)
        assertEquals(30, LearningPlanner.dailyBudget(prefs))
    }

    @Test
    fun aDueReviewIsPlannedTodayAndNotAgainThatWeek() {
        val skills = listOf(Skill("transitions", SkillCategory.COMMUNICATION, "Transitions", level = 3.0, isProvisional = false, observationCount = 4, sessionCount = 3))
        val cards = listOf(ReviewCard("c1", "transitions", nextReviewDue = now - day))
        val plan = LearningPlanner.plan(input(cards = cards, skills = skills), zone)
        val reviews = plan.days.flatMap { d -> d.items.filter { it.reason is RecommendationReason.ReviewDue }.map { d.date } }
        assertEquals(listOf(plan.days.first().date), reviews)
    }

    @Test
    fun practiceDoneTodayIsMarkedButDoesNotReshuffleToday() {
        val before = LearningPlanner.plan(input(), zone)
        val firstDrill = before.days.first().items.first { it.activity.type == ActivityType.DRILL }.activity
        val doneNow = ExerciseAttempt("t", firstDrill.exerciseId!!, completedAt = now + 60_000)
        val after = LearningPlanner.plan(input(attempts = history + doneNow).copy(nowMs = now + 120_000), zone)

        assertEquals(before.days.first().items.map { it.activity.id }, after.days.first().items.map { it.activity.id })
        assertTrue(after.days.first().items.first { it.activity.id == firstDrill.id }.done)
        assertFalse(before.days.first().items.any { it.done })
    }

    @Test
    fun theSameInputGivesTheSamePlan() {
        assertEquals(LearningPlanner.plan(input(), zone), LearningPlanner.plan(input(), zone))
    }
}
