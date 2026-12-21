package com.assistant.feature.profile

import com.assistant.R
import com.assistant.ui.UiText
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.MemoryItemType
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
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
class ProfileViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeUserProfileRepository : UserProfileRepository {
        val profileState = MutableStateFlow<UserProfile?>(
            UserProfile(id = 1, name = "Ada Lovelace", goals = "Master tech interviews")
        )

        override fun getProfileFlow(): Flow<UserProfile?> = profileState.asStateFlow()
        override suspend fun getProfile(): UserProfile? = profileState.value
        override suspend fun saveProfile(profile: UserProfile) {
            profileState.value = profile
        }
        override suspend fun clearAll() {
            profileState.value = null
        }
    }

    private class FakeLearningRepository : LearningRepository {
        val skillsState = MutableStateFlow<List<Skill>>(emptyList())
        val memoryItemsState = MutableStateFlow<List<MemoryItem>>(emptyList())
        val evidenceMap = mutableMapOf<String, MutableList<MemoryEvidence>>()

        override fun getSkillsFlow(): Flow<List<Skill>> = skillsState.asStateFlow()
        override fun getSkill(id: String): Flow<Skill?> = skillsState.map { list -> list.find { it.id == id } }
        override suspend fun saveSkill(skill: Skill) {
            skillsState.value = skillsState.value.filterNot { it.id == skill.id } + skill
        }
        override suspend fun recordObservations(observations: List<SkillObservation>) {}
        override suspend fun getObservationsForSkill(skillId: String): List<SkillObservation> = emptyList()
        var observations: List<SkillObservation> = emptyList()
        override suspend fun getAllObservations(): List<SkillObservation> = observations

        override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> = memoryItemsState.asStateFlow()
        override suspend fun getConfirmedMemoryItems(): List<MemoryItem> =
            memoryItemsState.value.filter { it.status == MemoryItemStatus.CONFIRMED }

        override suspend fun saveMemoryItem(item: MemoryItem): String {
            memoryItemsState.value = memoryItemsState.value.filterNot { it.id == item.id } + item
            return item.id
        }

        override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) {
            val item = memoryItemsState.value.find { it.id == id } ?: return
            saveMemoryItem(item.copy(status = status, updatedAt = System.currentTimeMillis()))
        }

        override suspend fun deleteMemoryItem(id: String) {
            memoryItemsState.value = memoryItemsState.value.filterNot { it.id == id }
            evidenceMap.remove(id)
        }

        override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) {
            for (ev in evidence) {
                evidenceMap.getOrPut(ev.memoryItemId) { mutableListOf() }.add(ev)
            }
        }

        override suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidence> =
            evidenceMap[memoryItemId] ?: emptyList()

        override fun getReviewCardsFlow(): Flow<List<ReviewCard>> = MutableStateFlow(emptyList())
        override suspend fun getDueReviewCards(nowMs: Long): List<ReviewCard> = emptyList()
        override suspend fun saveReviewCard(card: ReviewCard) {}
        override suspend fun deleteReviewCard(id: String) {}

        override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> = MutableStateFlow(emptyList())
        override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) {}
        override suspend fun getExerciseAttempts(): List<ExerciseAttempt> = emptyList()

        override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) {}

        override suspend fun dismissSkill(skillId: String, nowMs: Long) { skillsState.value = skillsState.value.map { if (it.id == skillId) it.copy(isDismissed = true) else it } }
        override suspend fun restoreSkill(skillId: String) { skillsState.value = skillsState.value.map { if (it.id == skillId) it.copy(isDismissed = false) else it } }
        override suspend fun deleteSkill(skillId: String) { skillsState.value = skillsState.value.filterNot { it.id == skillId } }
        override suspend fun clearAll() {
            skillsState.value = emptyList()
            memoryItemsState.value = emptyList()
            evidenceMap.clear()
        }
    }

    private lateinit var userProfileRepository: FakeUserProfileRepository
    private lateinit var learningRepository: FakeLearningRepository
    private lateinit var viewModel: ProfileViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        userProfileRepository = FakeUserProfileRepository()
        learningRepository = FakeLearningRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aSkillCanBeDismissedAndBroughtBackAndItsEvidenceIsShown() = runTest(testDispatcher) {
        val skill = Skill("clarity", SkillCategory.COMMUNICATION, "Clarity", level = 3.0, isProvisional = false, observationCount = 4, sessionCount = 2)
        learningRepository.skillsState.value = listOf(skill)
        learningRepository.observations = (1..5).map {
            SkillObservation("o$it", "clarity", "s1", 3.0, timestamp = it.toLong(), evidence = if (it == 2) "" else "quote $it")
        }
        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        assertEquals(listOf("quote 5", "quote 4", "quote 3"), viewModel.uiState.value.evidenceBySkill.getValue("clarity").map { it.evidence })
        assertFalse(viewModel.uiState.value.skills.single().isDismissed)

        viewModel.dismissSkill("clarity")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.skills.single().isDismissed)

        viewModel.restoreSkill("clarity")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.skills.single().isDismissed)
    }

    @Test
    fun testInitialStateLoadsProfileSkillsAndMemoryItems() = runTest {
        val skill1 = Skill(
            id = "conciseness",
            category = SkillCategory.COMMUNICATION,
            name = "Conciseness",
            level = 4.2,
            spread = 0.3,
            observationCount = 5,
            sessionCount = 3,
            lastAssessedAt = 1000L,
            trend = SkillTrend.IMPROVING,
            isProvisional = false
        )
        learningRepository.saveSkill(skill1)

        val memory1 = MemoryItem(
            id = "mem-1",
            type = MemoryItemType.RECURRING_MISTAKE,
            status = MemoryItemStatus.CONFIRMED,
            content = "Tends to start answers with apologies",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        learningRepository.saveMemoryItem(memory1)
        learningRepository.addMemoryEvidence(
            listOf(
                MemoryEvidence(
                    id = "ev-1",
                    memoryItemId = "mem-1",
                    sessionId = "sess-1",
                    turnId = "t-1",
                    excerpt = "Sorry to bother you, but...",
                    timestamp = 1000L
                )
            )
        )

        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("Ada Lovelace", state.userName)
        assertEquals("Master tech interviews", state.userGoals)
        assertEquals(1, state.skills.size)
        assertEquals("Conciseness", state.skills[0].name)
        assertEquals(1, state.memoryItems.size)
        assertEquals("mem-1", state.memoryItems[0].item.id)
        assertEquals(1, state.memoryItems[0].evidenceList.size)
        assertEquals("Sorry to bother you, but...", state.memoryItems[0].evidenceList[0].excerpt)
    }

    @Test
    fun testAddMemoryItemValid() = runTest {
        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        viewModel.addMemoryItem(
            MemoryItemType.STRENGTH,
            "Explains complex distributed systems tradeoffs clearly"
        )
        advanceUntilIdle()

        val items = learningRepository.memoryItemsState.value
        assertEquals(1, items.size)
        assertEquals(MemoryItemType.STRENGTH, items[0].type)
        assertEquals(MemoryItemStatus.CONFIRMED, items[0].status)
        assertEquals("Explains complex distributed systems tradeoffs clearly", items[0].content)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun testAddMemoryItemRejectsForbiddenPsychologicalTerms() = runTest {
        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        // Hard Rule 7: Rejects psychological judgments like neurotic, extroverted, insecure
        viewModel.addMemoryItem(
            MemoryItemType.RECURRING_MISTAKE,
            "Appears anxious and insecure when questioned"
        )
        advanceUntilIdle()

        val items = learningRepository.memoryItemsState.value
        assertEquals(0, items.size)
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertEquals(UiText.of(R.string.profile_error_psychological), viewModel.uiState.value.errorMessage)
    }

    @Test
    fun testEditMemoryItem() = runTest {
        val memory = MemoryItem(
            id = "mem-edit",
            type = MemoryItemType.GOAL,
            status = MemoryItemStatus.CONFIRMED,
            content = "Practice STAR method",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        learningRepository.saveMemoryItem(memory)

        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        viewModel.editMemoryItem("mem-edit", "Practice STAR method with quantifiable metrics")
        advanceUntilIdle()

        val updated = learningRepository.memoryItemsState.value.find { it.id == "mem-edit" }
        assertNotNull(updated)
        assertEquals("Practice STAR method with quantifiable metrics", updated!!.content)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun testEditMemoryItemRejectsForbiddenPsychologicalTerms() = runTest {
        val memory = MemoryItem(
            id = "mem-edit-2",
            type = MemoryItemType.GOAL,
            status = MemoryItemStatus.CONFIRMED,
            content = "Keep calm",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        learningRepository.saveMemoryItem(memory)

        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        viewModel.editMemoryItem("mem-edit-2", "Stop being neurotic during stress")
        advanceUntilIdle()

        // Should not have updated content
        val item = learningRepository.memoryItemsState.value.find { it.id == "mem-edit-2" }
        assertEquals("Keep calm", item!!.content)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun testRejectMemoryItemChangesStatusToRejected() = runTest {
        val memory = MemoryItem(
            id = "mem-rej",
            type = MemoryItemType.RECURRING_MISTAKE,
            status = MemoryItemStatus.SUGGESTED,
            content = "Talks too fast in introductions",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        learningRepository.saveMemoryItem(memory)

        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        viewModel.updateItemStatus("mem-rej", MemoryItemStatus.REJECTED)
        advanceUntilIdle()

        val updated = learningRepository.memoryItemsState.value.find { it.id == "mem-rej" }
        assertNotNull(updated)
        assertEquals(MemoryItemStatus.REJECTED, updated!!.status)
    }

    @Test
    fun testDeleteMemoryItem() = runTest {
        val memory = MemoryItem(
            id = "mem-del",
            type = MemoryItemType.PREFERENCE,
            status = MemoryItemStatus.CONFIRMED,
            content = "Prefers technical questions first",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        learningRepository.saveMemoryItem(memory)

        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        viewModel.deleteMemoryItem("mem-del")
        advanceUntilIdle()

        val items = learningRepository.memoryItemsState.value
        assertTrue(items.isEmpty())
    }

    @Test
    fun testUpdateGoals() = runTest {
        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        viewModel.updateGoals("Senior Systems Architect communication")
        advanceUntilIdle()

        val profile = userProfileRepository.getProfile()
        assertNotNull(profile)
        assertEquals("Senior Systems Architect communication", profile!!.goals)
    }

    @Test
    fun testClearAllPersonalMemory() = runTest {
        val skill = Skill(
            id = "clarity",
            category = SkillCategory.COMMUNICATION,
            name = "Clarity",
            level = 3.5,
            spread = 0.2,
            observationCount = 4,
            sessionCount = 2,
            lastAssessedAt = 1000L,
            trend = SkillTrend.STABLE,
            isProvisional = false
        )
        learningRepository.saveSkill(skill)
        val memory = MemoryItem(
            id = "mem-clear",
            type = MemoryItemType.STRENGTH,
            status = MemoryItemStatus.CONFIRMED,
            content = "Great analogies",
            createdAt = 1000L,
            updatedAt = 1000L
        )
        learningRepository.saveMemoryItem(memory)

        viewModel = ProfileViewModel(userProfileRepository, learningRepository)
        advanceUntilIdle()

        viewModel.clearAllPersonalMemory()
        advanceUntilIdle()

        assertTrue(learningRepository.skillsState.value.isEmpty())
        assertTrue(learningRepository.memoryItemsState.value.isEmpty())
    }
}
