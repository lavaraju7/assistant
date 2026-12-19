package com.assistant.domain.learning

import com.assistant.domain.common.FocusArea
import com.assistant.domain.common.LearningObjective
import com.assistant.domain.practice.Difficulty
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.practice.Situation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityFilterTest {

    private val new = RecommendationReason.NewActivity
    private val due = RecommendationReason.ReviewDue("clarity", "Clarity", 2)

    private data class Row(val id: String, val area: FocusArea, val minutes: Int, val reason: RecommendationReason)

    private val rows = PracticeActivityCatalog.ALL.map { a ->
        Row(a.id, a.area, a.estimatedMinutes, if (a.id == "drill:no_fillers") due else new)
    }

    private fun ids(filter: ActivityFilter) = rows.filter {
        filter.matches(PracticeActivityCatalog.byId(it.id)!!, it.area, it.minutes, it.reason)
    }.map { it.id }

    @Test
    fun noFilterShowsEverything() {
        assertEquals(rows.size, ids(ActivityFilter()).size)
        assertFalse(ActivityFilter().isActive)
    }

    @Test
    fun eachFilterNarrowsTheList() {
        assertTrue(ids(ActivityFilter(area = FocusArea.STORYTELLING)).all { PracticeActivityCatalog.byId(it)!!.area == FocusArea.STORYTELLING })
        assertTrue(ids(ActivityFilter(situation = Situation.PRESENTATION)).all { PracticeActivityCatalog.byId(it)!!.situation == Situation.PRESENTATION })
        assertTrue(ids(ActivityFilter(difficulty = Difficulty.STRETCH)).all { PracticeActivityCatalog.byId(it)!!.difficulty == Difficulty.STRETCH })
        assertTrue(ids(ActivityFilter(difficulty = Difficulty.STRETCH)).isNotEmpty())
    }

    @Test
    fun filtersCombine() {
        val both = ids(ActivityFilter(area = FocusArea.CLARITY_STRUCTURE, situation = Situation.WORKPLACE_DISCUSSION))
        assertTrue(both.isNotEmpty())
        val area = ids(ActivityFilter(area = FocusArea.CLARITY_STRUCTURE)).toSet()
        val situation = ids(ActivityFilter(situation = Situation.WORKPLACE_DISCUSSION)).toSet()
        assertEquals(area intersect situation, both.toSet())
    }

    @Test
    fun filtersThatShareNothingGiveAnEmptyList() {
        assertTrue(ids(ActivityFilter(area = FocusArea.DELIVERY, situation = Situation.STORYTELLING)).isEmpty())
    }

    @Test
    fun clearingShowsEverythingAgain() {
        val filter = ActivityFilter(area = FocusArea.DELIVERY, difficulty = Difficulty.STARTER, recommendedOnly = true)
        assertTrue(filter.isActive)
        assertEquals(rows.size, ids(filter.cleared()).size)
        assertFalse(filter.cleared().isActive)
    }

    @Test
    fun durationBandsSplitAtFiveAndTenMinutes() {
        assertEquals(DurationBand.SHORT, DurationBand.of(5))
        assertEquals(DurationBand.MEDIUM, DurationBand.of(6))
        assertEquals(DurationBand.MEDIUM, DurationBand.of(10))
        assertEquals(DurationBand.LONG, DurationBand.of(11))
        val short = ids(ActivityFilter(duration = DurationBand.SHORT))
        assertTrue(short.all { PracticeActivityCatalog.byId(it)!!.estimatedMinutes <= 5 })
    }

    @Test
    fun recommendedForMeMeansAReasonAboutTheUserNotJustNewness() {
        assertEquals(listOf("drill:no_fillers"), ids(ActivityFilter(recommendedOnly = true)))
        assertTrue(ActivityFilter.isPersonal(RecommendationReason.FocusObjective(LearningObjective.TELL_STORIES)))
        assertFalse(ActivityFilter.isPersonal(RecommendationReason.AreaPriority(FocusArea.DELIVERY, 25)))
        assertFalse(ActivityFilter.isPersonal(RecommendationReason.NotPractisedRecently(9)))
    }

    @Test
    fun dueOnlyKeepsOnlyReviewsThatAreDue() {
        assertEquals(listOf("drill:no_fillers"), ids(ActivityFilter(dueOnly = true)))
    }
}
