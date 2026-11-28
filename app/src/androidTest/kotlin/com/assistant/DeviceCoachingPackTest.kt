package com.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.evaluation.CoachingPackRepositoryFactory
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.PackValidationResult
import com.assistant.domain.evaluation.PackValidator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceCoachingPackTest {

    private lateinit var context: Context
    private lateinit var repository: CoachingPackRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        repository = CoachingPackRepositoryFactory.create(context)
    }

    @Test
    fun testBuiltInPackAssetsExistAndPassValidationOnDevice() {
        val assetManager = context.assets

        // 1. Communication Mastery pack in assets
        val commJson = assetManager.open("packs/communication_mastery.json").bufferedReader().use { it.readText() }
        val commResult = PackValidator.parseAndValidate(commJson)
        assertTrue(commResult is PackValidationResult.Valid)
        val commPack = (commResult as PackValidationResult.Valid).pack
        assertEquals("pack-communication-mastery", commPack.id)
        assertEquals("1.0.0", commPack.version)
        assertEquals(1, commPack.rubrics.size)

        val commRubric = commPack.rubrics[0]
        assertEquals("rubric-communication-f4", commRubric.id)
        // Verify all 10 F4 dimensions
        assertEquals(10, commRubric.dimensions.size)
        val expectedF4Keys = listOf(
            "articulation", "logical_structure", "clarity", "conciseness",
            "storytelling", "sentence_construction", "vocabulary", "grammar",
            "transitions", "explanation_quality"
        )
        assertEquals(expectedF4Keys, commRubric.dimensions.map { it.key })
        commRubric.dimensions.forEach { dim ->
            assertEquals("Dimension '${dim.key}' must have exactly 5 band descriptors", 5, dim.bandDescriptors.size)
        }
        assertEquals(5, commPack.exercises.size)

        // 2. Storytelling pack in assets
        val storyJson = assetManager.open("packs/storytelling.json").bufferedReader().use { it.readText() }
        val storyResult = PackValidator.parseAndValidate(storyJson)
        assertTrue(storyResult is PackValidationResult.Valid)
        val storyPack = (storyResult as PackValidationResult.Valid).pack
        assertEquals("pack-storytelling", storyPack.id)
        assertEquals("1.0.0", storyPack.version)
        assertEquals(1, storyPack.rubrics.size)
        val storyRubric = storyPack.rubrics[0]
        assertEquals(5, storyRubric.dimensions.size)
        storyRubric.dimensions.forEach { dim ->
            assertEquals(5, dim.bandDescriptors.size)
        }
        assertEquals(4, storyPack.exercises.size)
    }

    @Test
    fun testCoachingPackRepositoryLifecycleAndSwitchingOnDevice() = runBlocking {
        val installed = repository.getInstalledPacks().first()
        assertTrue(installed.size >= 2)
        assertTrue(installed.any { it.id == "pack-communication-mastery" })
        assertTrue(installed.any { it.id == "pack-storytelling" })

        // Check active pack
        val initialActive = repository.getActivePack().first()
        assertNotNull(initialActive)
        assertEquals("pack-communication-mastery", initialActive?.id)

        // Switch to Storytelling
        val switchRes = repository.setActivePack("pack-storytelling", "1.0.0")
        assertTrue(switchRes is DomainResult.Success)

        val updatedActive = repository.getActivePack().first()
        assertEquals("pack-storytelling", updatedActive?.id)

        // Re-create repository to confirm persistence across repository instances
        val repo2 = CoachingPackRepositoryFactory.create(context)
        val persistedActive = repo2.getActivePack().first()
        assertEquals("pack-storytelling", persistedActive?.id)

        // Reset back to default
        val resetRes = repo2.setActivePack("pack-communication-mastery", "1.0.0")
        assertTrue(resetRes is DomainResult.Success)
        assertEquals("pack-communication-mastery", repo2.getActivePack().first()?.id)
    }

    @Test
    fun testCustomPackInstallationAndRollbackPointerOnDevice() = runBlocking {
        val customJson = """
            {
              "id": "pack-device-drill",
              "version": "1.0.0",
              "name": "Device Practice Drill",
              "description": "On-device drill pack",
              "instructions": "Drill communication speed and precision",
              "questionGuidance": "Provide rapid-fire technical prompts",
              "rubrics": [
                {
                  "id": "rubric-device-drill",
                  "version": "1.0.0",
                  "dimensions": [
                    {
                      "key": "rapid_response",
                      "name": "Rapid Response",
                      "bandDescriptors": [
                        "Hesitant with long delays",
                        "Slow formation of thoughts",
                        "Steady prompt response",
                        "Crisp, immediate reasoning",
                        "Instantaneous, comprehensive synthesis"
                      ]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-rapid-drill",
                  "title": "30-Second Rapid Summary",
                  "prompt": "Summarize what an operating system kernel is in 30 seconds.",
                  "durationSec": 30,
                  "targetSkills": ["rapid_response"]
                }
              ]
            }
        """.trimIndent()

        // Install
        val installRes = repository.installPack(customJson)
        assertTrue(installRes is DomainResult.Success)

        // Verify installed
        val pack = repository.getPack("pack-device-drill", "1.0.0")
        assertNotNull(pack)
        assertEquals("Device Practice Drill", pack?.name)

        // Activate
        repository.setActivePack("pack-device-drill", "1.0.0")
        assertEquals("pack-device-drill", repository.getActivePack().first()?.id)

        // Delete
        val delRes = repository.deletePack("pack-device-drill", "1.0.0")
        assertTrue(delRes is DomainResult.Success)

        // Verify active pointer rolled back to default
        assertEquals("pack-communication-mastery", repository.getActivePack().first()?.id)
    }

    @Test
    fun testAcceptance_PackWithUnknownFieldRejectedAndRollbackPointerRestoresRubricOnDevice() {
        runBlocking {
            // 1. Pack with unknown field rejected on device
            val jsonWithUnknown = """
                {
                  "id": "pack-device-rogue",
                  "version": "1.0.0",
                  "name": "Rogue Pack",
                  "description": "Unknown field test",
                  "disallowed_key": "bad_value",
                  "rubrics": []
                }
            """.trimIndent()
            val rejRes = repository.installPack(jsonWithUnknown)
            assertTrue(rejRes is DomainResult.Failure)
            assertTrue((rejRes as DomainResult.Failure).message.contains("Pack validation failed"))

            // 2. Install v1.0.0 and v1.1.0 of a test pack
            val v1Json = """
                {
                  "id": "pack-device-versioned",
                  "version": "1.0.0",
                  "name": "Device Versioned Pack",
                  "description": "V1",
                  "rubrics": [
                    {
                      "id": "rubric-dev-v1",
                      "version": "1.0.0",
                      "dimensions": [
                        {
                          "key": "dim_v1",
                          "name": "Dimension V1",
                          "bandDescriptors": ["1", "2", "3", "4", "5"]
                        }
                      ]
                    }
                  ],
                  "exercises": [
                    {
                      "id": "ex-v1",
                      "title": "Ex V1",
                      "prompt": "Prompt V1",
                      "durationSec": 30,
                      "targetSkills": ["dim_v1"]
                    }
                  ]
                }
            """.trimIndent()

            val v2Json = """
                {
                  "id": "pack-device-versioned",
                  "version": "1.1.0",
                  "name": "Device Versioned Pack",
                  "description": "V2",
                  "rubrics": [
                    {
                      "id": "rubric-dev-v2",
                      "version": "1.1.0",
                      "dimensions": [
                        {
                          "key": "dim_v2",
                          "name": "Dimension V2",
                          "bandDescriptors": ["1", "2", "3", "4", "5"]
                        }
                      ]
                    }
                  ],
                  "exercises": [
                    {
                      "id": "ex-v2",
                      "title": "Ex V2",
                      "prompt": "Prompt V2",
                      "durationSec": 30,
                      "targetSkills": ["dim_v2"]
                    }
                  ]
                }
            """.trimIndent()

            assertTrue(repository.installPack(v1Json) is DomainResult.Success)
            assertTrue(repository.installPack(v2Json) is DomainResult.Success)

            // Activate v1.1.0
            repository.setActivePack("pack-device-versioned", "1.1.0")
            val activeV2 = repository.getActivePack().first()
            assertEquals("1.1.0", activeV2?.version)
            assertEquals("rubric-dev-v2", activeV2?.rubrics?.first()?.id)

            // Roll back to v1.0.0
            repository.setActivePack("pack-device-versioned", "1.0.0")
            val activeV1 = repository.getActivePack().first()
            assertEquals("1.0.0", activeV1?.version)
            assertEquals("rubric-dev-v1", activeV1?.rubrics?.first()?.id)

            // Cleanup
            repository.deletePack("pack-device-versioned", "1.0.0")
            repository.deletePack("pack-device-versioned", "1.1.0")
        }
    }
}
