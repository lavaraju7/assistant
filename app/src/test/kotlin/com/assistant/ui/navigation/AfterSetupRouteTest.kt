package com.assistant.ui.navigation

import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.setup.AfterSetup
import com.assistant.domain.setup.FirstPractice
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where first-time setup ends (PLAN.md U1e). */
class AfterSetupRouteTest {

    @Test
    fun homeIsHome() {
        assertEquals(Destinations.HOME, Destinations.afterSetupRoute(AfterSetup.HOME))
    }

    @Test
    fun theStartingCheckOpensTheBaseline() {
        assertEquals(Destinations.BASELINE, Destinations.afterSetupRoute(AfterSetup.BASELINE))
    }

    @Test
    fun aFirstExerciseOpensPracticeAtTheShortestBuiltInExercise() {
        val shortest = FirstPractice.shortestExercise(BuiltInPacks.COMMUNICATION_MASTERY_PACK.exercises)!!
        assertEquals("practice?exerciseId=${shortest.id}", Destinations.afterSetupRoute(AfterSetup.FIRST_EXERCISE))
    }

    @Test
    fun everyChoiceLeadsToARegisteredDestination() {
        val routes = listOf(Destinations.HOME, Destinations.BASELINE, Destinations.PRACTICE)
        AfterSetup.entries.forEach { next ->
            val route = Destinations.afterSetupRoute(next).substringBefore('?')
            assert(routes.any { it.substringBefore('?') == route }) { "$next leads to $route" }
        }
    }
}
