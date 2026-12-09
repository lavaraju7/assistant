package com.assistant.feature.packs

import com.assistant.R
import com.assistant.ui.UiText
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.PackValidationResult
import com.assistant.domain.evaluation.PackValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoachingPacksViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeCoachingPackRepository : CoachingPackRepository {
        val installedPacks = MutableStateFlow<List<CoachingPack>>(BuiltInPacks.ALL_BUILT_IN_PACKS)
        val activePack = MutableStateFlow<CoachingPack?>(BuiltInPacks.COMMUNICATION_MASTERY_PACK)

        override fun getInstalledPacks(): Flow<List<CoachingPack>> = installedPacks.asStateFlow()

        override suspend fun getPack(id: String, version: String?): CoachingPack? {
            val matches = installedPacks.value.filter { it.id == id }
            return if (version != null) {
                matches.find { it.version == version }
            } else {
                matches.maxByOrNull { it.version }
            }
        }

        override fun getActivePack(): Flow<CoachingPack?> = activePack.asStateFlow()

        override suspend fun setActivePack(id: String, version: String): DomainResult<Unit> {
            val pack = installedPacks.value.find { it.id == id && it.version == version }
                ?: return DomainResult.Failure("Pack not found: $id v$version")
            activePack.value = pack
            return DomainResult.Success(Unit)
        }

        override suspend fun installPack(jsonContent: String): DomainResult<CoachingPack> {
            val validation = PackValidator.parseAndValidate(jsonContent)
            if (validation is PackValidationResult.Invalid) {
                val errorDetails = validation.errors.joinToString("; ") { "${it.field}: ${it.message}" }
                return DomainResult.Failure("Pack validation failed: $errorDetails")
            }
            val pack = (validation as PackValidationResult.Valid).pack
            val current = installedPacks.value.filterNot { it.id == pack.id && it.version == pack.version }
            installedPacks.value = current + pack
            return DomainResult.Success(pack)
        }

        override suspend fun deletePack(id: String, version: String): DomainResult<Unit> {
            if (BuiltInPacks.ALL_BUILT_IN_PACKS.any { it.id == id }) {
                return DomainResult.Failure("Built-in packs cannot be deleted")
            }
            installedPacks.value = installedPacks.value.filterNot { it.id == id && it.version == version }
            if (activePack.value?.id == id && activePack.value?.version == version) {
                activePack.value = BuiltInPacks.COMMUNICATION_MASTERY_PACK
            }
            return DomainResult.Success(Unit)
        }
    }

    private lateinit var fakeRepository: FakeCoachingPackRepository
    private lateinit var viewModel: CoachingPacksViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeRepository = FakeCoachingPackRepository()
        viewModel = CoachingPacksViewModel(fakeRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialStateLoadsInstalledPackGroupsAndIdentifiesActivePack() = runTest {
        advanceUntilIdle()
        val state = viewModel.uiState.value

        assertFalse(state.isLoading)
        assertEquals(6, state.packGroups.size)

        // Active pack is Communication Mastery and it is placed first
        val firstGroup = state.packGroups.first()
        assertEquals("pack-communication-mastery", firstGroup.id)
        assertTrue(firstGroup.isActive)
        assertEquals("1.0.0", firstGroup.activeVersion)
        assertTrue(firstGroup.isBuiltIn)
        assertEquals("Communication Mastery", firstGroup.name)
    }

    @Test
    fun testShowAndHidePackDetails() = runTest {
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.selectedPackDetails)

        val targetPack = BuiltInPacks.STORYTELLING_PACK
        viewModel.showPackDetails(targetPack)
        assertEquals(targetPack, viewModel.uiState.value.selectedPackDetails)

        viewModel.hidePackDetails()
        assertNull(viewModel.uiState.value.selectedPackDetails)
    }

    @Test
    fun testShowAndHideVersionHistory() = runTest {
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.selectedPackForVersions)

        val group = viewModel.uiState.value.packGroups.first { it.id == "pack-storytelling" }
        viewModel.showVersionHistory(group)
        assertEquals(group.id, viewModel.uiState.value.selectedPackForVersions?.id)

        viewModel.hideVersionHistory()
        assertNull(viewModel.uiState.value.selectedPackForVersions)
    }

    @Test
    fun testActivatePackUpdatesActivePointerAndUiState() = runTest {
        advanceUntilIdle()

        viewModel.activatePack("pack-storytelling", "1.0.0")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("pack-storytelling", state.activePackId)
        assertEquals("1.0.0", state.activePackVersion)
        assertEquals(UiText.of(R.string.packs_msg_active_updated), state.userMessage)

        val storytellingGroup = state.packGroups.first { it.id == "pack-storytelling" }
        assertTrue(storytellingGroup.isActive)
    }

    @Test
    fun testRollbackToOlderVersionRestoresActivePointer() = runTest {
        advanceUntilIdle()

        // Install a custom pack with v1.0.0 and v1.1.0
        val v1Json = """
            {
              "id": "pack-drill",
              "version": "1.0.0",
              "name": "Drill Pack",
              "description": "Version 1.0.0",
              "instructions": "V1 instructions",
              "questionGuidance": "V1 guidance",
              "rubrics": [
                {
                  "id": "rubric-drill-v1",
                  "version": "1.0.0",
                  "dimensions": [
                    {
                      "key": "dim1",
                      "name": "Dimension One",
                      "bandDescriptors": ["D1", "D2", "D3", "D4", "D5"]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-1",
                  "title": "Exercise 1",
                  "prompt": "Do drill 1",
                  "durationSec": 30,
                  "targetSkills": ["dim1"]
                }
              ]
            }
        """.trimIndent()

        val v2Json = """
            {
              "id": "pack-drill",
              "version": "1.1.0",
              "name": "Drill Pack",
              "description": "Version 1.1.0 updated",
              "instructions": "V2 instructions",
              "questionGuidance": "V2 guidance",
              "rubrics": [
                {
                  "id": "rubric-drill-v2",
                  "version": "1.1.0",
                  "dimensions": [
                    {
                      "key": "dim1",
                      "name": "Dimension One Enhanced",
                      "bandDescriptors": ["E1", "E2", "E3", "E4", "E5"]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-1",
                  "title": "Exercise 1",
                  "prompt": "Do drill 1",
                  "durationSec": 30,
                  "targetSkills": ["dim1"]
                }
              ]
            }
        """.trimIndent()

        viewModel.importPack(v1Json)
        viewModel.importPack(v2Json)
        advanceUntilIdle()

        val drillGroup = viewModel.uiState.value.packGroups.first { it.id == "pack-drill" }
        assertEquals(2, drillGroup.allVersions.size)
        assertEquals("1.1.0", drillGroup.allVersions[0].version)
        assertEquals("1.0.0", drillGroup.allVersions[1].version)

        // Activate v1.1.0
        viewModel.activatePack("pack-drill", "1.1.0")
        advanceUntilIdle()
        assertEquals("1.1.0", viewModel.uiState.value.activePackVersion)

        // Roll back to v1.0.0
        viewModel.activatePack("pack-drill", "1.0.0")
        advanceUntilIdle()

        val stateAfterRollback = viewModel.uiState.value
        assertEquals("pack-drill", stateAfterRollback.activePackId)
        assertEquals("1.0.0", stateAfterRollback.activePackVersion)
        assertEquals(UiText.of(R.string.packs_msg_active_updated), stateAfterRollback.userMessage)
    }

    @Test
    fun testImportValidPackSuccess() = runTest {
        advanceUntilIdle()

        val customPackJson = """
            {
              "id": "pack-interview-master",
              "version": "1.0.0",
              "name": "Interview Master Drill",
              "description": "Custom drills for technical explanations",
              "instructions": "Coach the user on trade-off analysis.",
              "questionGuidance": "Probe edge cases.",
              "rubrics": [
                {
                  "id": "rubric-custom-im",
                  "version": "1.0.0",
                  "dimensions": [
                    {
                      "key": "edge_case_awareness",
                      "name": "Edge Case Awareness",
                      "bandDescriptors": ["None", "Minimal", "Basic", "Thorough", "Exhaustive"]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-im-1",
                  "title": "Edge Case Drill",
                  "prompt": "List 3 edge cases for an LRU cache.",
                  "durationSec": 60,
                  "targetSkills": ["edge_case_awareness"]
                }
              ]
            }
        """.trimIndent()

        viewModel.importPack(customPackJson)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(UiText.of(R.string.packs_msg_imported, "Interview Master Drill", "1.0.0"), state.userMessage)
        assertNull(state.errorMessage)

        val installedGroup = state.packGroups.find { it.id == "pack-interview-master" }
        assertNotNull(installedGroup)
        assertFalse(installedGroup!!.isBuiltIn)
    }

    @Test
    fun testImportInvalidPackWithUnknownFieldFailsAndSetsErrorMessage() = runTest {
        advanceUntilIdle()

        val invalidJson = """
            {
              "id": "pack-bad",
              "version": "1.0.0",
              "name": "Bad Pack",
              "description": "Bad pack with unknown field",
              "unknown_rogue_field": "disallowed",
              "rubrics": []
            }
        """.trimIndent()

        viewModel.importPack(invalidJson)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.errorMessage)
        assertTrue((state.errorMessage as UiText.Plain).text.contains("Pack validation failed"))
        assertNull(state.userMessage)
    }

    @Test
    fun testDeleteCustomPackSuccess() = runTest {
        advanceUntilIdle()

        val customPackJson = """
            {
              "id": "pack-to-delete",
              "version": "1.0.0",
              "name": "To Delete Pack",
              "description": "Temporary pack",
              "rubrics": [
                {
                  "id": "rubric-del",
                  "version": "1.0.0",
                  "dimensions": [
                    {
                      "key": "del_key",
                      "name": "Delete Key",
                      "bandDescriptors": ["1", "2", "3", "4", "5"]
                    }
                  ]
                }
              ],
              "exercises": [
                {
                  "id": "ex-del",
                  "title": "Del Ex",
                  "prompt": "Prompt",
                  "durationSec": 30,
                  "targetSkills": ["del_key"]
                }
              ]
            }
        """.trimIndent()

        viewModel.importPack(customPackJson)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.packGroups.any { it.id == "pack-to-delete" })

        viewModel.deletePack("pack-to-delete", "1.0.0")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(UiText.of(R.string.packs_msg_deleted), state.userMessage)
        assertFalse(state.packGroups.any { it.id == "pack-to-delete" })
    }

    @Test
    fun testDeleteBuiltInPackFails() = runTest {
        advanceUntilIdle()

        viewModel.deletePack("pack-communication-mastery", "1.0.0")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(UiText.Plain("Built-in packs cannot be deleted"), state.errorMessage)
    }

    @Test
    fun testSemverComparisonUtility() {
        assertTrue(CoachingPacksViewModel.compareSemver("1.0.0", "1.1.0") < 0)
        assertTrue(CoachingPacksViewModel.compareSemver("2.0.0", "1.9.9") > 0)
        assertEquals(0, CoachingPacksViewModel.compareSemver("1.0.0", "1.0.0"))
        assertTrue(CoachingPacksViewModel.compareSemver("1.0.0", "1.0.1") < 0)
        assertTrue(CoachingPacksViewModel.compareSemver("v1.2.0", "1.1.5") > 0)
    }
}
