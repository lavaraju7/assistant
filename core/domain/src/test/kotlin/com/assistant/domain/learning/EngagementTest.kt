package com.assistant.domain.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class EngagementTest {
    private val zone = ZoneOffset.UTC

    private fun at(date: String) = LocalDate.parse(date).atTime(12, 0).toInstant(zone).toEpochMilli()

    private fun attempt(date: String, exercise: String = "explain_60s") =
        ExerciseAttempt(id = "$exercise-$date", exerciseId = exercise, completedAt = at(date))

    @Test
    fun aWeekStartsOnMonday() {
        assertEquals("2026-12-14", WeeklySummaries.weekKey(at("2026-12-20"), zone))
        assertEquals("2026-12-21", WeeklySummaries.weekKey(at("2026-12-21"), zone))
    }

    @Test
    fun thereIsNoSummaryForAWeekWithNothingBeforeToday() {
        fun of(vararg dates: String) = WeeklySummaries.of(
            emptyList(), dates.map { attempt(it) }, emptyList(), emptyList(), at("2026-12-20"), zone
        )

        assertNull(of())
        assertNull(of("2026-12-20"))
        assertNull(of("2026-12-13"))
        assertEquals(2, of("2026-12-20", "2026-12-14")!!.practiceDays)
    }

    @Test
    fun milestonesCarryTheDateTheFactBecameTrue() {
        val attempts = listOf(
            attempt("2026-11-30", "slow_down"),
            attempt("2026-12-01"),
            attempt("2026-12-03", "slow_down"),
            attempt("2026-12-05", "a"),
            attempt("2026-12-09", "b")
        )

        val reached = Milestones.reached(emptyList(), attempts, at("2026-12-02"), masteredCount = 0, zone = zone)
            .associate { it.milestone to it.date.toString() }

        assertEquals("2026-11-30", reached[Milestone.FIRST_RECORDING])
        assertEquals("2026-12-02", reached[Milestone.FIRST_BASELINE])
        assertEquals("2026-12-03", reached[Milestone.FIRST_REPEAT])
        assertEquals("2026-12-09", reached[Milestone.FOUR_DAYS_IN_MONTH])
        assertEquals(4, reached.size)
    }

    @Test
    fun nothingDoneMeansNoMilestonesAndAMasteredItemHasNoDate() {
        assertTrue(Milestones.reached(emptyList(), emptyList(), null, 0, zone).isEmpty())
        assertNull(Milestones.reached(emptyList(), emptyList(), null, 2, zone).single().date)
    }
}
