package com.assistant.feature.recommendations

import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecommendationsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeLearningRepository : LearningRepository {
        val skillsState = MutableStateFlow<List<Skill>>(emptyList())
        val reviewCardsState = MutableStateFlow<List<ReviewCard>>(emptyList())
        val attemptsState = MutableStateFlow<List<ExerciseAttempt>>(emptyList())

        override fun getSkillsFlow(): Flow<List<Skill>> = skillsState.asStateFlow()
        override fun getSkill(id: String): Flow<Skill?> = MutableStateFlow(null)
        override suspend fun saveSkill(skill: Skill) {}
        override suspend fun recordObservations(observations: List<SkillObservation>) {}
        override suspend fun getObservationsForSkill(skillId: String): List<SkillObservation> = emptyList()
        override suspend fun getAllObservations(): List<SkillObservation> = emptyList()

        override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> = MutableStateFlow(emptyList())
        override suspend fun getConfirmedMemoryItems(): List<MemoryItem> = emptyList()
        override suspend fun saveMemoryItem(item: MemoryItem): String = item.id
        override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) {}
        override suspend fun deleteMemoryItem(id: String) {}
        override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) {}
        override suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidence> = emptyList()

        override fun getReviewCardsFlow(): Flow<List<ReviewCard>> = reviewCardsState.asStateFlow()
        override suspend fun getDueReviewCards(nowMs: Long): List<ReviewCard> =
            reviewCardsState.value.filter { it.nextReviewDue <= nowMs }
        override suspend fun saveReviewCard(card: ReviewCard) {}
        override suspend fun deleteReviewCard(id: String) {}

        override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> = attemptsState.asStateFlow()
        override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) {
            attemptsState.value = attemptsState.value + attempt
        }
        override suspend fun getExerciseAttempts(): List<ExerciseAttempt> = attemptsState.value

        override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) {}
        override suspend fun clearAll() {}
    }

    private lateinit var learningRepository: FakeLearningRepository
    private lateinit var viewModel: RecommendationsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        learningRepository = FakeLearningRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialStateRanksDueReviewCardsFirst() = runTest {
        val now = System.currentTimeMillis()
        val card = ReviewCard(
            id = "card-1",
            skillId = "conciseness",
            box = 1,
            nextReviewDue = now - 1000L
        )
        learningRepository.reviewCardsState.value = listOf(card)

        viewModel = RecommendationsViewModel(learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.recommendations.isNotEmpty())

        val top = state.recommendations.first()
        assertEquals(1, top.priority) // Due review card has priority 1
        assertEquals("conciseness", top.targetSkillId)
        assertTrue(top.reason.contains("Review drill due"))
    }

    @Test
    fun testWeakestNonProvisionalSkillRankedSecond() = runTest {
        val weakSkill = Skill(
            id = "clarity",
            category = SkillCategory.COMMUNICATION,
            name = "Clarity",
            level = 2.1,
            spread = 0.2,
            observationCount = 4,
            sessionCount = 2,
            lastAssessedAt = 1000L,
            trend = SkillTrend.REGRESSING,
            isProvisional = false
        )
        learningRepository.skillsState.value = listOf(weakSkill)

        viewModel = RecommendationsViewModel(learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.recommendations.isNotEmpty())

        val top = state.recommendations.first()
        assertEquals(2, top.priority) // Weakest skill priority 2
        assertEquals("clarity", top.targetSkillId)
        assertTrue(top.reason.contains("Focus area"))
    }

    @Test
    fun testLeastRecentlyPractisedExerciseRankedPriorityThree() = runTest {
        // No review cards, no skills
        viewModel = RecommendationsViewModel(learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.recommendations.isNotEmpty())

        val top = state.recommendations.first()
        assertEquals(3, top.priority)
        assertTrue(top.reason.contains("drill") || top.reason.contains("practice"))
    }

    @Test
    fun testAttemptsCountPopulatedCorrectly() = runTest {
        learningRepository.attemptsState.value = listOf(
            ExerciseAttempt("att-1", "two_minute_elevator_pitch", null, 1000L, null, null),
            ExerciseAttempt("att-2", "two_minute_elevator_pitch", null, 2000L, null, null)
        )

        viewModel = RecommendationsViewModel(learningRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.attemptsCountByExercise["two_minute_elevator_pitch"])
    }
}
