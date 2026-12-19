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
        override suspend fun dismissSkill(skillId: String, nowMs: Long) = Unit
        override suspend fun restoreSkill(skillId: String) = Unit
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

    private val now = 100L * 24 * 60 * 60 * 1000

    /** Some history in both tracks so the ranking, not a starting point, decides. */
    private fun withHistory() {
        learningRepository.attemptsState.value = listOf(
            ExerciseAttempt("a1", "explain_60s", null, now - 86_400_000L, null, null),
            ExerciseAttempt("a2", "star_story", null, now - 86_400_000L, null, null),
            ExerciseAttempt("a3", "no_fillers", null, now - 86_400_000L, null, null),
            ExerciseAttempt("a4", "full_sentences", null, now - 86_400_000L, null, null)
        )
    }

    private fun create() = RecommendationsViewModel(learningRepository).apply { clock = { now } }

    @Test
    fun testFirstRowIsWhatHomeRecommends() = runTest(testDispatcher) {
        // No history at all: Home's starting point leads the list too.
        viewModel = create()
        advanceUntilIdle()

        val first = viewModel.uiState.value.allRows.first().recommendation
        assertEquals("drill:explain_60s", first.activity.id)
        assertTrue(first.reason is com.assistant.domain.learning.RecommendationReason.StartingPoint)
        assertEquals(
            "each activity appears once",
            viewModel.uiState.value.allRows.size,
            viewModel.uiState.value.allRows.map { it.recommendation.activity.id }.toSet().size
        )
    }

    @Test
    fun everyRowSaysWhetherItIsNewDueOrDoneAndWhenItWasLastDone() = runTest(testDispatcher) {
        withHistory()
        learningRepository.reviewCardsState.value = listOf(
            ReviewCard(id = "card-1", skillId = "conciseness", box = 1, nextReviewDue = now - 86_400_000L)
        )
        viewModel = create()
        advanceUntilIdle()

        val rows = viewModel.uiState.value.allRows.associateBy { it.recommendation.activity.id }
        assertEquals(com.assistant.domain.learning.ActivityStatus.NEW, rows.getValue("drill:pace_slow").progress.status)
        val noFillers = rows.getValue("drill:no_fillers").progress
        assertEquals(com.assistant.domain.learning.ActivityStatus.DONE, noFillers.status)
        assertEquals(1, noFillers.daysSince(viewModel.uiState.value.nowMs))
        // A due card for one of its skills marks a done drill as due for revision.
        val due = viewModel.uiState.value.allRows.filter {
            it.progress.status == com.assistant.domain.learning.ActivityStatus.DUE_FOR_REVISION
        }
        assertTrue(due.isNotEmpty())
        assertTrue(due.all { it.recommendation.activity.targetSkills.contains("conciseness") })
    }

    @Test
    fun testDueReviewLeadsAndShowsUnderRevision() = runTest(testDispatcher) {
        withHistory()
        learningRepository.reviewCardsState.value = listOf(
            ReviewCard(id = "card-1", skillId = "conciseness", box = 1, nextReviewDue = now - 86_400_000L)
        )
        viewModel = create()
        advanceUntilIdle()

        val top = viewModel.uiState.value.allRows.first().recommendation
        assertTrue(top.activity.targetSkills.contains("conciseness"))
        assertTrue(top.reason is com.assistant.domain.learning.RecommendationReason.ReviewDue)

        viewModel.toggleDueOnly()
        val revision = viewModel.uiState.value.rows
        assertTrue(revision.isNotEmpty())
        assertTrue(revision.all { it.recommendation.reason is com.assistant.domain.learning.RecommendationReason.ReviewDue })
    }

    @Test
    fun testWeakEstablishedSkillIsTargeted() = runTest(testDispatcher) {
        withHistory()
        learningRepository.skillsState.value = listOf(
            Skill(id = "transitions", category = SkillCategory.COMMUNICATION, name = "Transitions", level = 1.5,
                spread = 0.2, observationCount = 4, sessionCount = 2, lastAssessedAt = 1000L,
                trend = SkillTrend.STABLE, isProvisional = false)
        )
        viewModel = create()
        advanceUntilIdle()

        val top = viewModel.uiState.value.allRows.first().recommendation
        assertEquals("transitions", top.targetSkillId)
        assertTrue(top.reason is com.assistant.domain.learning.RecommendationReason.WeakSkill)
    }

    @Test
    fun testAreaFiltersShowOnlyThatArea() = runTest(testDispatcher) {
        withHistory()
        viewModel = create()
        advanceUntilIdle()

        for (area in com.assistant.domain.common.FocusArea.entries) {
            viewModel.clearFilters()
            viewModel.toggleArea(area)
            assertTrue(area.name, viewModel.uiState.value.rows.isNotEmpty())
            assertTrue(area.name, viewModel.uiState.value.rows.all { it.recommendation.area == area })
        }
    }

    @Test
    fun filtersCombineAndTheCountFollowsThem() = runTest(testDispatcher) {
        withHistory()
        viewModel = create()
        advanceUntilIdle()
        val all = viewModel.uiState.value.resultCount
        assertEquals(viewModel.uiState.value.allRows.size, all)

        viewModel.toggleSituation(com.assistant.domain.practice.Situation.PRESENTATION)
        val presentation = viewModel.uiState.value.resultCount
        assertTrue(presentation in 1 until all)

        viewModel.toggleDifficulty(com.assistant.domain.practice.Difficulty.STARTER)
        val both = viewModel.uiState.value
        assertTrue(both.resultCount in 1..presentation)
        assertTrue(both.rows.all {
            it.recommendation.activity.situation == com.assistant.domain.practice.Situation.PRESENTATION &&
                it.recommendation.activity.difficulty == com.assistant.domain.practice.Difficulty.STARTER
        })
    }

    @Test
    fun choosingAFilterAgainTurnsItOffAndClearShowsEverything() = runTest(testDispatcher) {
        withHistory()
        viewModel = create()
        advanceUntilIdle()
        val all = viewModel.uiState.value.resultCount

        viewModel.toggleDifficulty(com.assistant.domain.practice.Difficulty.STRETCH)
        assertTrue(viewModel.uiState.value.filter.isActive)
        viewModel.toggleDifficulty(com.assistant.domain.practice.Difficulty.STRETCH)
        assertFalse(viewModel.uiState.value.filter.isActive)
        assertEquals(all, viewModel.uiState.value.resultCount)

        viewModel.toggleArea(com.assistant.domain.common.FocusArea.DELIVERY)
        viewModel.toggleDuration(com.assistant.domain.learning.DurationBand.LONG)
        viewModel.toggleRecommendedOnly()
        viewModel.clearFilters()
        assertFalse(viewModel.uiState.value.filter.isActive)
        assertEquals(all, viewModel.uiState.value.resultCount)
    }

    @Test
    fun filtersThatMatchNothingLeaveAnEmptyListNotAnError() = runTest(testDispatcher) {
        withHistory()
        viewModel = create()
        advanceUntilIdle()
        viewModel.toggleArea(com.assistant.domain.common.FocusArea.DELIVERY)
        viewModel.toggleSituation(com.assistant.domain.practice.Situation.STORYTELLING)
        assertEquals(0, viewModel.uiState.value.resultCount)
        assertTrue(viewModel.uiState.value.rows.isEmpty())
    }

    @Test
    fun testChatActivitiesAreListedButCannotStartWithoutAModel() = runTest(testDispatcher) {
        withHistory()
        viewModel = create() // no model repository: nothing installed
        advanceUntilIdle()

        val conversation = viewModel.uiState.value.allRows.first { it.recommendation.activity.id == "conversation" }
        assertFalse(conversation.canStart)
        val drill = viewModel.uiState.value.allRows.first { it.recommendation.activity.id == "drill:no_fillers" }
        assertTrue(drill.canStart)
    }
}
