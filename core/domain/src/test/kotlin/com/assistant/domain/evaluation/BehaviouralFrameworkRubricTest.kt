package com.assistant.domain.evaluation

import com.assistant.domain.interview.BehaviouralFramework
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BehaviouralFrameworkRubricTest {

    private val base = BuiltInPacks.COMMUNICATION_MASTERY_PACK.rubrics.first()

    @Test
    fun testNullFrameworkReturnsBaseRubricUnchanged() {
        val extended = BehaviouralFrameworkRubric.extend(base, null)
        assertEquals(base, extended)
    }

    @Test
    fun testStarAddsFourDimensions() {
        val extended = BehaviouralFrameworkRubric.extend(base, BehaviouralFramework.STAR)
        assertEquals(base.dimensions.size + 4, extended.dimensions.size)
        assertTrue(extended.dimensions.any { it.key == "star_situation" })
        assertTrue(extended.dimensions.any { it.key == "star_task" })
        assertTrue(extended.dimensions.any { it.key == "star_action" })
        assertTrue(extended.dimensions.any { it.key == "star_result" })
        assertEquals("${base.id}+star", extended.id)
    }

    @Test
    fun testCarAddsThreeDimensions() {
        val extended = BehaviouralFrameworkRubric.extend(base, BehaviouralFramework.CAR)
        assertEquals(base.dimensions.size + 3, extended.dimensions.size)
        assertTrue(extended.dimensions.any { it.key == "car_challenge" })
        assertTrue(extended.dimensions.any { it.key == "car_action" })
        assertTrue(extended.dimensions.any { it.key == "car_result" })
    }

    @Test
    fun testSoarAddsFourDimensions() {
        val extended = BehaviouralFrameworkRubric.extend(base, BehaviouralFramework.SOAR)
        assertEquals(base.dimensions.size + 4, extended.dimensions.size)
        assertTrue(extended.dimensions.any { it.key == "soar_situation" })
        assertTrue(extended.dimensions.any { it.key == "soar_obstacle" })
        assertTrue(extended.dimensions.any { it.key == "soar_action" })
        assertTrue(extended.dimensions.any { it.key == "soar_result" })
    }

    @Test
    fun testAllExtraDimensionsHaveExactlyFiveBandDescriptors() {
        BehaviouralFramework.entries.forEach { framework ->
            val extended = BehaviouralFrameworkRubric.extend(base, framework)
            val extraDims = extended.dimensions.drop(base.dimensions.size)
            extraDims.forEach { dim ->
                assertEquals("Dimension ${dim.key} must have 5 band descriptors", 5, dim.bandDescriptors.size)
                dim.bandDescriptors.forEach { assertTrue(it.isNotBlank()) }
            }
        }
    }

    @Test
    fun testExtraDimensionKeysAreUniqueAcrossBaseAndExtension() {
        BehaviouralFramework.entries.forEach { framework ->
            val extended = BehaviouralFrameworkRubric.extend(base, framework)
            val keys = extended.dimensions.map { it.key }
            assertEquals("Dimension keys must be unique for framework $framework", keys.size, keys.toSet().size)
        }
    }
}
