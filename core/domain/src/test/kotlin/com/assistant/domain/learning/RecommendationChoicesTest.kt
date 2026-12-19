package com.assistant.domain.learning

import com.assistant.domain.learning.adaptive.LearningPlan
import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.learning.adaptive.PlannedItem
import com.assistant.domain.practice.PracticeActivityCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class RecommendationChoicesTest {

    private val zone = ZoneOffset.UTC
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day + 10 * 60 * 60 * 1000L // 10:00 UTC
    private val yesterday = now - day

    private fun choice(activity: String, kind: ChoiceKind, at: Long = now - 1000, id: String = "$activity-$kind-$at") =
        RecommendationChoice(id, activity, kind, at, reasonKey = "WeakSkill")

    private fun item(id: String) = PlannedItem(
        PracticeActivityCatalog.ALL.first { it.id == id },
        RecommendationReason.AreaPriority(com.assistant.domain.common.FocusArea.DELIVERY, 25),
        done = false
    )

    private val explain = "drill:explain_60s"
    private val fillers = "drill:no_fillers"
    private val star = "drill:star_story"

    private fun plan(vararg days: List<String>) = LearningPlan(
        days.mapIndexed { i, ids -> PlanDay(LocalDate.ofEpochDay(100L + i), ids.map(::item)) }
    )

    @Test
    fun anActivitySetAsideTodayIsNotOfferedAgainToday() {
        val set = RecommendationChoices.setAsideToday(
            listOf(choice(explain, ChoiceKind.SOMETHING_ELSE), choice(fillers, ChoiceKind.SKIPPED_IN_PLAN), choice(star, ChoiceKind.MOVED_TO_TOMORROW)),
            now, zone
        )
        assertEquals(setOf(explain, fillers, star), set)
    }

    @Test
    fun yesterdaysChoicesDoNotCarryOver() {
        val choices = listOf(choice(explain, ChoiceKind.SOMETHING_ELSE, at = yesterday), choice(fillers, ChoiceKind.NOT_TODAY, at = yesterday))
        assertTrue(RecommendationChoices.setAsideToday(choices, now, zone).isEmpty())
        assertFalse(RecommendationChoices.isRestDay(choices, now, zone))
    }

    @Test
    fun startingSomethingDoesNotSetItAside() {
        assertTrue(RecommendationChoices.setAsideToday(listOf(choice(explain, ChoiceKind.STARTED)), now, zone).isEmpty())
    }

    @Test
    fun notTodayMakesARestDayUntilTomorrow() {
        assertTrue(RecommendationChoices.isRestDay(listOf(choice(explain, ChoiceKind.NOT_TODAY)), now, zone))
        assertFalse(RecommendationChoices.isRestDay(listOf(choice(explain, ChoiceKind.SOMETHING_ELSE)), now, zone))
        // The same instant in a zone where it is already tomorrow is a different day.
        assertFalse(RecommendationChoices.isRestDay(listOf(choice(explain, ChoiceKind.NOT_TODAY, at = now - 11 * 60 * 60 * 1000L)), now, zone))
    }

    @Test
    fun theReasonIsKeptWithTheChoice() {
        val reason = RecommendationReason.WeakSkill("clarity", "Clarity", 2.0, 3)
        assertEquals("WeakSkill", RecommendationChoices.reasonKey(reason))
        assertEquals("WeakSkill", choice(explain, ChoiceKind.NOT_TODAY).reasonKey)
    }

    @Test
    fun aSkippedItemLeavesTodayAndStaysOutOfTomorrow() {
        val applied = RecommendationChoices.applyToPlan(plan(listOf(explain, fillers), listOf(star)), listOf(choice(fillers, ChoiceKind.SKIPPED_IN_PLAN)), now, zone)
        assertEquals(listOf(explain), applied.days[0].items.map { it.activity.id })
        assertEquals(listOf(star), applied.days[1].items.map { it.activity.id })
    }

    @Test
    fun aMovedItemLeavesTodayAndComesFirstTomorrow() {
        val applied = RecommendationChoices.applyToPlan(plan(listOf(explain, fillers), listOf(star)), listOf(choice(fillers, ChoiceKind.MOVED_TO_TOMORROW)), now, zone)
        assertEquals(listOf(explain), applied.days[0].items.map { it.activity.id })
        assertEquals(listOf(fillers, star), applied.days[1].items.map { it.activity.id })
    }

    @Test
    fun anItemAlreadyPlannedTomorrowIsNotAddedTwice() {
        val applied = RecommendationChoices.applyToPlan(plan(listOf(explain), listOf(explain, star)), listOf(choice(explain, ChoiceKind.MOVED_TO_TOMORROW)), now, zone)
        assertTrue(applied.days[0].items.isEmpty())
        assertEquals(listOf(explain, star), applied.days[1].items.map { it.activity.id })
    }

    @Test
    fun withNoChoicesThePlanIsUnchanged() {
        val p = plan(listOf(explain), listOf(star))
        assertEquals(p, RecommendationChoices.applyToPlan(p, emptyList(), now, zone))
        assertEquals(p, RecommendationChoices.applyToPlan(p, listOf(choice(explain, ChoiceKind.SKIPPED_IN_PLAN, at = yesterday)), now, zone))
    }
}
