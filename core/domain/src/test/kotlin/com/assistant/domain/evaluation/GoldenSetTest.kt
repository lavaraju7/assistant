package com.assistant.domain.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Keeps the golden set able to tell a good scorer from a lazy one (decision 137). */
class GoldenSetTest {

    private val answers = GoldenSet.ANSWERS

    /** The rubric dimensions that words alone can show. */
    private val judgeable: Set<String> = BuiltInPacks.COMMUNICATION_MASTERY_PACK.rubrics
        .flatMap { it.dimensions }
        .map { it.key }
        .filterNot(DeliveryDimensions::isDelivery)
        .toSet()

    @Test
    fun thereAreTwentyAnswersWithStableIdsAndFourOfEachKind() {
        assertEquals((1..20).map { "golden-%02d".format(it) }, answers.map { it.id })
        assertEquals(listOf(4, 4, 4, 4, 4), answers.groupBy { it.category }.values.map { it.size })
    }

    @Test
    fun everyDimensionTextCanShowIsJudgedAndNoOther() {
        assertEquals(judgeable, answers.map { it.primaryDimension }.toSet())
    }

    @Test
    fun everyBandIsUsedAndOneRepeatedBandCannotPassTheGate() {
        assertEquals((1..5).toSet(), answers.map { it.expectedBand }.toSet())
        assertTrue(
            "one repeated band agrees with ${GoldenScoring.bestConstant(answers)} of ${answers.size}",
            GoldenScoring.bestConstant(answers) < 0.6 * answers.size
        )
    }

    @Test
    fun agreementCountsWithinOneAndExactAndTreatsAMissingBandAsNone() {
        val three = answers.take(3)
        val bands = mapOf(three[0].id to three[0].expectedBand, three[1].id to three[1].expectedBand - 1)

        val agreement = GoldenScoring.agreement(three, bands)

        assertEquals(3, agreement.total)
        assertEquals(2, agreement.withinOne)
        assertEquals(1, agreement.exact)
    }
}
