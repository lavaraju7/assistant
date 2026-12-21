package com.assistant.feature.story

import androidx.lifecycle.SavedStateHandle
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.story.LoadStoryTellingsUseCase
import com.assistant.domain.story.Story
import com.assistant.domain.story.StoryInputError
import com.assistant.domain.story.StoryType
import com.assistant.testing.AttemptsLearningRepository
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.InMemoryStoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class StoryViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val stories = InMemoryStoryRepository()
    private val learning = AttemptsLearningRepository()
    private val evaluations = object : EvaluationRepository {
        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun getAssessment(id: String): AssessmentRecord? = null
        override suspend fun getAssessmentsForRecording(recordingId: String) = emptyList<AssessmentRecord>()
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
        override fun observeAssessedRecordingIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
        override suspend fun getAssessmentsForTurn(turnId: String) = emptyList<AssessmentRecord>()
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }
    private val loadTellings = LoadStoryTellingsUseCase(FakeRecordingRepository(), evaluations)

    private val launchNight = Story("s1", "Launch night", StoryType.PROBLEM_SOLVED, "server, date", createdAt = 1, updatedAt = 1)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun bank() = StoryBankViewModel(stories, learning, loadTellings).apply {
        clock = { 500L }
        newId = { "new-id" }
    }

    private fun detail(id: String = "s1") = StoryViewModel(SavedStateHandle(mapOf("storyId" to id)), stories, learning, loadTellings).apply {
        clock = { 900L }
    }

    private fun telling(id: String, storyId: String?, at: Long) =
        ExerciseAttempt(id, "story_tell_problem", PracticeSessions.sessionIdFor("rec-$id"), at, storyId = storyId)

    @Test
    fun theBankSplitsArchivedStoriesAndCountsTellings() = runTest(dispatcher) {
        stories.saveStory(launchNight)
        stories.saveStory(Story("s2", "First job", StoryType.LESSON, createdAt = 1, updatedAt = 2, archived = true))
        learning.attempts.value = listOf(telling("a", "s1", 10), telling("b", "s1", 20), telling("c", null, 30))

        val vm = bank()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(listOf("s1"), state.stories.map { it.id })
        assertEquals(listOf("s2"), state.archived.map { it.id })
        assertEquals(2, state.tellingCounts["s1"])
        assertNull(state.tellingCounts["s2"])
    }

    @Test
    fun theBankSaysWhenEachStoryWasLastTold() = runTest(dispatcher) {
        stories.saveStory(launchNight)
        learning.attempts.value = listOf(telling("a", "s1", 40), telling("b", "s1", 20))

        val vm = bank()
        advanceUntilIdle()

        // No stored measurement: the date is still shown, the pace is not invented.
        assertEquals(StoryHistory(40, null), vm.uiState.value.history["s1"])
    }

    @Test
    fun aNewStoryNeedsATitleThenIsSavedTrimmedAndOpened() = runTest(dispatcher) {
        val vm = bank()
        advanceUntilIdle()
        vm.startNewStory()

        vm.saveEditor()
        assertEquals(setOf(StoryInputError.TITLE_MISSING), vm.uiState.value.editor?.errors)
        assertTrue(stories.stories.value.isEmpty())

        vm.updateEditor { it.copy(title = "  The wrong date  ", type = StoryType.LESSON, notes = " beats ") }
        assertTrue("typing clears the shown errors", vm.uiState.value.editor!!.errors.isEmpty())
        var opened: String? = null
        vm.saveEditor { opened = it }
        advanceUntilIdle()

        val saved = stories.stories.value.getValue("new-id")
        assertEquals("The wrong date", saved.title)
        assertEquals(StoryType.LESSON, saved.type)
        assertEquals("beats", saved.notes)
        assertEquals(500L, saved.createdAt)
        assertEquals("new-id", opened)
        assertNull(vm.uiState.value.editor)
    }

    @Test
    fun aStoryShowsItsTellingFirstThenTheDrillsAndOnlyItsOwnTellings() = runTest(dispatcher) {
        stories.saveStory(launchNight)
        learning.attempts.value = listOf(telling("b", "s1", 20), telling("x", "other", 15), telling("a", "s1", 10))

        val vm = detail()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals("story_tell_problem", state.exercises.first().id)
        assertEquals(PracticeExercise.STORY_DRILLS, state.exercises.drop(1))
        assertEquals(listOf("a", "b"), state.tellings.map { it.attemptId })
        assertEquals("rec-a", state.tellings.first().recordingId)
        assertFalse("two tellings are never called a change", state.comparison!!.canShowChange)
        assertEquals(1, state.tellingsUntilChange)
    }

    @Test
    fun aNewTellingAppearsWithoutReopeningTheStory() = runTest(dispatcher) {
        stories.saveStory(launchNight)
        val vm = detail()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.tellings.isEmpty())
        assertNull(vm.uiState.value.comparison)

        learning.recordExerciseAttempt(telling("a", "s1", 10))
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.tellings.size)
    }

    @Test
    fun editingKeepsTheStorysIdCreationTimeAndArchiveState() = runTest(dispatcher) {
        stories.saveStory(launchNight.copy(archived = true))
        val vm = detail()
        advanceUntilIdle()

        vm.startEdit()
        assertEquals("Launch night", vm.uiState.value.editor?.title)
        vm.updateEditor { it.copy(title = "Launch night, 2 a.m.") }
        vm.saveEditor()
        advanceUntilIdle()

        val saved = stories.stories.value.getValue("s1")
        assertEquals("Launch night, 2 a.m.", saved.title)
        assertEquals(1L, saved.createdAt)
        assertEquals(900L, saved.updatedAt)
        assertTrue(saved.archived)
        assertNull(vm.uiState.value.editor)
    }

    @Test
    fun archivingAndDeletingAreStored() = runTest(dispatcher) {
        stories.saveStory(launchNight)
        val vm = detail()
        advanceUntilIdle()

        vm.setArchived(true)
        advanceUntilIdle()
        assertTrue(stories.stories.value.getValue("s1").archived)

        vm.askDelete()
        assertTrue(vm.uiState.value.confirmDelete)
        var left = false
        vm.confirmDelete { left = true }
        advanceUntilIdle()

        assertEquals(listOf("s1"), stories.deleted)
        assertTrue(left)
        assertNull(vm.uiState.value.story)
        assertFalse(vm.uiState.value.isLoading)
    }
}
