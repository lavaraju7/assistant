package com.assistant.domain.evaluation

import com.assistant.domain.common.BehaviouralFramework
import com.assistant.domain.common.FocusArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DimensionAreasTest {

    @Test
    fun everyBuiltInRubricKeyHasAnArea() {
        val keys = BuiltInPacks.ALL_BUILT_IN_PACKS.flatMap { it.rubrics }.flatMap { r -> r.dimensions.map { it.key } } +
            StoryRubric.KEYS +
            DeliveryDimensions.KEYS +
            BehaviouralFramework.entries.flatMap { f ->
                BehaviouralFrameworkRubric.extend(Rubric("r", "1", emptyList()), f).dimensions.map { it.key }
            }
        assertTrue(keys.isNotEmpty())
        keys.forEach { assertNotNull("no area for $it", DimensionAreas.areaOf(it)) }
    }

    @Test
    fun theAreaMatchesTheOneProgressUses() {
        FocusArea.entries.forEach { area ->
            area.dimensions.forEach { assertEquals(area, DimensionAreas.areaOf(it)) }
        }
    }

    @Test
    fun deliveryKeysTheRubricsDoNotCarryAreDelivery() {
        listOf("pace", "fluency", "pronunciation", "Intonation").forEach { assertEquals(FocusArea.DELIVERY, DimensionAreas.areaOf(it)) }
    }

    @Test
    fun frameworkElementsAreStructure() {
        assertEquals(FocusArea.CLARITY_STRUCTURE, DimensionAreas.areaOf("star_result"))
    }

    @Test
    fun anUnknownKeyHasNoAreaAndLandsInOther() {
        assertEquals(null, DimensionAreas.areaOf("charisma"))
        val groups = DimensionAreas.group(listOf(DimensionScore("charisma", 3), DimensionScore("clarity", 4)))
        assertEquals(listOf("charisma"), groups.other.map { it.key })
        assertEquals(listOf(FocusArea.CLARITY_STRUCTURE), groups.byArea.map { it.first })
    }

    @Test
    fun groupsFollowTheAreaOrderAndKeepEachAreasListOrder() {
        val groups = DimensionAreas.group(
            listOf(DimensionScore("grammar", 3), DimensionScore("clarity", 4), DimensionScore("vocabulary", 2), DimensionScore("conciseness", 5))
        )
        assertEquals(listOf(FocusArea.CLARITY_STRUCTURE, FocusArea.LANGUAGE), groups.byArea.map { it.first })
        assertEquals(listOf("clarity", "conciseness"), groups.byArea[0].second.map { it.key })
        assertEquals(listOf("grammar", "vocabulary"), groups.byArea[1].second.map { it.key })
    }

    @Test
    fun noDimensionsGivesNoGroups() {
        val groups = DimensionAreas.group(emptyList())
        assertTrue(groups.byArea.isEmpty() && groups.other.isEmpty())
    }
}
