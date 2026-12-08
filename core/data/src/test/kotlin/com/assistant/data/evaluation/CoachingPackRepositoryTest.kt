package com.assistant.data.evaluation

import kotlinx.coroutines.Dispatchers
import com.assistant.domain.common.AppDispatchers
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.BuiltInPacks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CoachingPackRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var repository: CoachingPackRepositoryImpl
    private lateinit var packsDir: java.io.File

    @Before
    fun setup() {
        val testDataStoreFile = tempFolder.newFile("test_packs_settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testDataStoreFile }
        )
        packsDir = tempFolder.newFolder("packs")

        repository = CoachingPackRepositoryImpl(
            context = null, // Uses domain BuiltInPacks
            dataStore = dataStore,
            packsDir = packsDir,
            dispatchers = AppDispatchers(io = testDispatcher, default = testDispatcher, main = Dispatchers.Main)
        )
    }

    @Test
    fun testInitialBuiltInPacksDiscoveredAndDefaultActive() = testScope.runTest {
        val packs = repository.getInstalledPacks().first()
        assertTrue(packs.isNotEmpty())
        assertTrue(packs.any { it.id == "pack-communication-mastery" })
        assertTrue(packs.any { it.id == "pack-storytelling" })

        val active = repository.getActivePack().first()
        assertNotNull(active)
        assertEquals("pack-communication-mastery", active?.id)
        assertEquals("1.0.0", active?.version)
    }

    @Test
    fun testSetActivePackChangesActivePack() = testScope.runTest {
        val result = repository.setActivePack("pack-storytelling", "1.0.0")
        assertTrue(result is DomainResult.Success)

        val active = repository.getActivePack().first()
        assertEquals("pack-storytelling", active?.id)
    }

    @Test
    fun testSetActivePackNonExistentReturnsFailure() = testScope.runTest {
        val result = repository.setActivePack("non-existent-pack", "1.0.0")
        assertTrue(result is DomainResult.Failure)
        assertEquals("Coaching pack 'non-existent-pack' (version 1.0.0) is not installed", (result as DomainResult.Failure).message)
    }

    @Test
    fun testGetPackByIdAndVersion() = testScope.runTest {
        val pack = repository.getPack("pack-storytelling", "1.0.0")
        assertNotNull(pack)
        assertEquals("Storytelling", pack?.name)

        val latest = repository.getPack("pack-storytelling")
        assertNotNull(latest)
        assertEquals("1.0.0", latest?.version)

        val nonExistent = repository.getPack("missing-pack")
        assertNull(nonExistent)
    }

    @Test
    fun testInstallValidCustomPackPersistsAndCanBeActivated() = testScope.runTest {
        val customJson = """
            {
              "id": "pack-custom-persuasion",
              "version": "1.0.0",
              "name": "Persuasive Speaking",
              "description": "Focuses on rhetorical appeals and argument structure.",
              "instructions": "Coach the user on persuasion principles.",
              "questionGuidance": "Suggest counterarguments where needed.",
              "rubrics": [
                {
                  "id": "rubric-persuasion",
                  "version": "1.0.0",
                  "dimensions": [
                    {
                      "key": "ethos",
                      "name": "Credibility",
                      "bandDescriptors": [
                        "No credibility established",
                        "Weak claims to authority",
                        "Adequate personal or factual basis",
                        "Well-grounded trust and competence",
                        "Exceptional authority and integrity"
                      ]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-elevator-pitch",
                  "title": "Elevator Pitch",
                  "prompt": "Pitch your idea in 60 seconds.",
                  "durationSec": 60,
                  "targetSkills": ["ethos"]
                }
              ],
              "references": []
            }
        """.trimIndent()

        val installResult = repository.installPack(customJson)
        assertTrue(installResult is DomainResult.Success)
        val installedPack = (installResult as DomainResult.Success).data
        assertEquals("pack-custom-persuasion", installedPack.id)

        // Check file exists
        val savedFile = java.io.File(packsDir, "pack-custom-persuasion_1.0.0.json")
        assertTrue(savedFile.exists())

        // Check in installed list
        val allPacks = repository.getInstalledPacks().first()
        assertTrue(allPacks.any { it.id == "pack-custom-persuasion" })

        // Activate it
        val activateResult = repository.setActivePack("pack-custom-persuasion", "1.0.0")
        assertTrue(activateResult is DomainResult.Success)
        val active = repository.getActivePack().first()
        assertEquals("pack-custom-persuasion", active?.id)
    }

    @Test
    fun testInstallInvalidPackFailsAndDoesNotPersist() = testScope.runTest {
        // Missing required fields and containing forbidden URL
        val invalidJson = """
            {
              "id": "pack-malicious",
              "version": "1.0.0",
              "name": "Malicious Pack",
              "description": "Pack with http://evil.com link",
              "instructions": "Visit http://evil.com/instructions",
              "rubrics": []
            }
        """.trimIndent()

        val installResult = repository.installPack(invalidJson)
        assertTrue(installResult is DomainResult.Failure)
        val failureMsg = (installResult as DomainResult.Failure).message
        assertTrue(failureMsg.contains("Pack validation failed"))

        // Ensure no file was created
        val files = packsDir.listFiles() ?: emptyArray()
        assertEquals(0, files.size)
    }

    @Test
    fun testDeleteBuiltInPackIsForbidden() = testScope.runTest {
        val result = repository.deletePack("pack-communication-mastery", "1.0.0")
        assertTrue(result is DomainResult.Failure)
        assertEquals("Built-in packs cannot be deleted", (result as DomainResult.Failure).message)
    }

    @Test
    fun testDeleteCustomPackRemovesFileAndResetsActivePointerIfActive() = testScope.runTest {
        val customJson = """
            {
              "id": "pack-temp",
              "version": "1.0.0",
              "name": "Temporary Pack",
              "description": "Temporary test pack",
              "instructions": "Temp instructions",
              "questionGuidance": "Temp guidance",
              "rubrics": [
                {
                  "id": "rubric-temp",
                  "version": "1.0.0",
                  "dimensions": [
                    {
                      "key": "temp_dim",
                      "name": "Temp Dimension",
                      "bandDescriptors": ["D1", "D2", "D3", "D4", "D5"]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-temp",
                  "title": "Temp Ex",
                  "prompt": "Temp prompt",
                  "durationSec": 30,
                  "targetSkills": ["temp_dim"]
                }
              ]
            }
        """.trimIndent()

        val installRes = repository.installPack(customJson)
        assertTrue(installRes is DomainResult.Success)

        // Make it active
        repository.setActivePack("pack-temp", "1.0.0")
        assertEquals("pack-temp", repository.getActivePack().first()?.id)

        // Delete it
        val deleteRes = repository.deletePack("pack-temp", "1.0.0")
        assertTrue(deleteRes is DomainResult.Success)

        // Ensure file removed
        val file = java.io.File(packsDir, "pack-temp_1.0.0.json")
        assertFalse(file.exists())

        // Ensure removed from installed list
        val packs = repository.getInstalledPacks().first()
        assertFalse(packs.any { it.id == "pack-temp" })

        // Ensure active pack reverted to default communication mastery
        val active = repository.getActivePack().first()
        assertEquals("pack-communication-mastery", active?.id)
    }

    /**
     * PLAN.md M7 Acceptance check:
     * "Rolling a pack back restores the previous rubric for new sessions."
     */
    @Test
    fun testAcceptance_RollbackRestoresPreviousRubricForNewSessions() = testScope.runTest {
        // 1. Install pack v1.0.0 with Rubric V1
        val packV1Json = """
            {
              "id": "pack-versioned",
              "version": "1.0.0",
              "name": "Versioned Pack",
              "description": "Initial release",
              "instructions": "V1 coaching policy",
              "questionGuidance": "V1 guidance",
              "rubrics": [
                {
                  "id": "rubric-v1",
                  "version": "1.0.0",
                  "dimensions": [
                    {
                      "key": "rubric_dimension_v1",
                      "name": "Rubric Dimension V1",
                      "bandDescriptors": ["D1", "D2", "D3", "D4", "D5"]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-v1",
                  "title": "Exercise V1",
                  "prompt": "Practice V1",
                  "durationSec": 30,
                  "targetSkills": ["rubric_dimension_v1"]
                }
              ]
            }
        """.trimIndent()

        // 2. Install pack v1.1.0 with Rubric V2
        val packV2Json = """
            {
              "id": "pack-versioned",
              "version": "1.1.0",
              "name": "Versioned Pack",
              "description": "Updated release",
              "instructions": "V2 coaching policy",
              "questionGuidance": "V2 guidance",
              "rubrics": [
                {
                  "id": "rubric-v2",
                  "version": "1.1.0",
                  "dimensions": [
                    {
                      "key": "rubric_dimension_v2",
                      "name": "Rubric Dimension V2",
                      "bandDescriptors": ["E1", "E2", "E3", "E4", "E5"]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-v2",
                  "title": "Exercise V2",
                  "prompt": "Practice V2",
                  "durationSec": 30,
                  "targetSkills": ["rubric_dimension_v2"]
                }
              ]
            }
        """.trimIndent()

        val res1 = repository.installPack(packV1Json)
        assertTrue("Pack v1.0.0 install must succeed", res1 is DomainResult.Success)
        val res2 = repository.installPack(packV2Json)
        assertTrue("Pack v1.1.0 install must succeed", res2 is DomainResult.Success)

        // 3. Activate v1.1.0
        val actV2 = repository.setActivePack("pack-versioned", "1.1.0")
        assertTrue(actV2 is DomainResult.Success)

        val activeV2 = repository.getActivePack().first()
        assertNotNull(activeV2)
        assertEquals("1.1.0", activeV2?.version)
        assertEquals("rubric-v2", activeV2?.rubrics?.first()?.id)
        assertEquals("rubric_dimension_v2", activeV2?.rubrics?.first()?.dimensions?.first()?.key)

        // 4. Roll back to v1.0.0
        val rollbackResult = repository.setActivePack("pack-versioned", "1.0.0")
        assertTrue("Rollback to v1.0.0 must succeed", rollbackResult is DomainResult.Success)

        // 5. Verify the active pack pointer restored previous rubric for new sessions
        val activeAfterRollback = repository.getActivePack().first()
        assertNotNull(activeAfterRollback)
        assertEquals("pack-versioned", activeAfterRollback?.id)
        assertEquals("1.0.0", activeAfterRollback?.version)
        assertEquals("rubric-v1", activeAfterRollback?.rubrics?.first()?.id)
        assertEquals("rubric_dimension_v1", activeAfterRollback?.rubrics?.first()?.dimensions?.first()?.key)
        assertEquals("V1 coaching policy", activeAfterRollback?.instructions)
    }

    private fun packJson(id: String, version: String) = """
        {
          "id": "$id",
          "version": "$version",
          "name": "Pack $version",
          "description": "Test pack.",
          "instructions": "Coach the user.",
          "questionGuidance": "Ask questions.",
          "rubrics": [
            {
              "id": "rubric-test",
              "version": "1.0.0",
              "dimensions": [
                {
                  "key": "clarity",
                  "name": "Clarity",
                  "bandDescriptors": ["One", "Two", "Three", "Four", "Five"]
                }
              ]
            }
          ],
          "exercises": [],
          "references": []
        }
    """.trimIndent()

    @Test
    fun latestVersionIsChosenBySemverNotText() = testScope.runTest {
        assertTrue(repository.installPack(packJson("pack-versions", "1.9.0")) is DomainResult.Success)
        assertTrue(repository.installPack(packJson("pack-versions", "1.10.0")) is DomainResult.Success)

        assertEquals("1.10.0", repository.getPack("pack-versions")?.version)
    }

    @Test
    fun importCannotReplaceABuiltInPack() = testScope.runTest {
        val result = repository.installPack(packJson("pack-storytelling", "1.0.0"))

        assertTrue(result is DomainResult.Failure)
        assertEquals("Storytelling", repository.getPack("pack-storytelling", "1.0.0")?.name)
    }

    @Test
    fun reloadDropsPacksWhoseFilesWereDeleted() = testScope.runTest {
        assertTrue(repository.installPack(packJson("pack-gone", "1.0.0")) is DomainResult.Success)
        packsDir.deleteRecursively()

        repository.reload()

        assertNull(repository.getPack("pack-gone"))
    }
}
