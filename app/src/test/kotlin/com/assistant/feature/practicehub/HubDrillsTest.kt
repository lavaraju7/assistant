package com.assistant.feature.practicehub

import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.feature.recommendations.DrillRow
import org.junit.Assert.assertEquals
import org.junit.Test

/** DESIGN-SPEC.md 6.2: the Practice tab shows at most three drills, the ones that can start first. */
class HubDrillsTest {

    private fun row(index: Int, missing: Set<ModelRole> = emptySet()) = DrillRow(
        ActivityRecommendation(PracticeActivityCatalog.ALL[index], null, RecommendationReason.NewActivity, 1.0, 0L),
        missing
    )

    @Test
    fun showsAtMostThreeKeepingTheListsOrder() {
        val rows = (0..5).map { row(it) }
        assertEquals(rows.take(3), HubDrills.pick(rows))
    }

    @Test
    fun drillsThatCanStartComeBeforeOnesThatNeedAModel() {
        val needsModel = row(0, setOf(ModelRole.CHAT))
        val a = row(1)
        val b = row(2)
        val c = row(3)
        val d = row(4)
        assertEquals(listOf(a, b, c), HubDrills.pick(listOf(needsModel, a, b, c, d)))
    }

    @Test
    fun ifTooFewCanStartTheRestAreOnesThatNeedAModelInOrder() {
        val first = row(0, setOf(ModelRole.CHAT))
        val second = row(1)
        val third = row(2, setOf(ModelRole.CHAT))
        val fourth = row(3, setOf(ModelRole.CHAT))
        assertEquals(listOf(second, first, third), HubDrills.pick(listOf(first, second, third, fourth)))
    }

    @Test
    fun anEmptyListGivesNothing() {
        assertEquals(emptyList<DrillRow>(), HubDrills.pick(emptyList()))
    }
}
