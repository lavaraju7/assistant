package com.assistant.feature.lens

import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.lens.LoadLensUseCase
import com.assistant.domain.lens.ReadAloudExercises
import com.assistant.domain.lens.TendencyCheck
import com.assistant.domain.lens.TendencyStatus
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.AsrCapabilities
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.RhythmMetrics
import com.assistant.domain.speech.metrics.SpeechMetricsCalculator
import com.assistant.domain.speech.metrics.SpeechReport
import com.assistant.feature.practicehub.PracticeHubViewModel
import com.assistant.testing.AttemptsLearningRepository
import com.assistant.testing.FakeLanguageProfileRepository
import com.assistant.testing.FakeModelRepository
import com.assistant.testing.FakeProfileRepository
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.userProfileWithNativeLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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

@OptIn(ExperimentalCoroutinesApi::class)
class LensViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeProfileRepository()
    private val learning = AttemptsLearningRepository()
    private val recordings = FakeRecordingRepository()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = LensViewModel(profiles, learning, LoadLensUseCase(recordings, FakeLanguageProfileRepository()))

    private val baseReport: SpeechReport = SpeechMetricsCalculator.compute(
        pcm = ShortArray(16000),
        sampleRate = 16000,
        totalDurationMs = 1000L,
        segments = listOf(SpeechSegment(0L, 1000L, true)),
        words = listOf(AsrWord("Hello", 0L, 500L)),
        capabilities = AsrCapabilities(wordTimestamps = false, confidence = false, punctuation = true, keepsFillers = true)
    )

    private suspend fun save(id: String, at: Long, words: List<String> = listOf("hello"), npvi: Double? = null) {
        val report = baseReport.copy(rhythm = npvi?.let { Measured(RhythmMetrics(it, 45.0, 50.0, 40.0, 50), MetricConfidence.MEDIUM) })
        recordings.saveRecording(
            RecordingItem(id = id, filePath = "", durationMs = 1000L, createdAt = at),
            words.mapIndexed { i, w -> AsrWord(w, i * 100L, i * 100L + 90) },
            report, "asr", PracticeSessions.sessionIdFor(id)
        )
    }

    private fun statusOf(vm: LensViewModel, check: TendencyCheck) =
        vm.uiState.value.report!!.items.first { it.tendency.check == check }.status

    @Test
    fun theLensIsOffWithoutAFirstLanguageThatHasAProfile() = runTest(dispatcher) {
        profiles.profile.value = userProfileWithNativeLanguage("kn")
        val vm = viewModel()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.report)
        assertNull(vm.uiState.value.languageName)
    }

    @Test
    fun rhythmAndReadAloudComeFromStoredRecordingsAndNeedTwoEach() = runTest(dispatcher) {
        profiles.profile.value = userProfileWithNativeLanguage("te")
        val th = ReadAloudExercises.byId("read_aloud_th")!!
        val misheard = th.text.replace("three thin", "tree tin").replace("Three, then", "Tree, then").split(" ")
        save("r1", at = 1, npvi = 40.0)
        save("read1", at = 2, words = misheard)
        val vm = viewModel()
        learning.attempts.value = listOf(ExerciseAttempt("a1", th.id, PracticeSessions.sessionIdFor("read1"), completedAt = 2))
        advanceUntilIdle()

        assertEquals("Telugu", vm.uiState.value.languageName)
        assertEquals(TendencyStatus.NotEnoughData(1, 2), statusOf(vm, TendencyCheck.RHYTHM))
        assertEquals(TendencyStatus.NotEnoughData(1, 2), statusOf(vm, TendencyCheck.READ_ALOUD))

        save("r2", at = 3, npvi = 50.0)
        save("read2", at = 4, words = misheard)
        learning.attempts.value = learning.attempts.value +
            ExerciseAttempt("a2", th.id, PracticeSessions.sessionIdFor("read2"), completedAt = 4)
        advanceUntilIdle()

        val rhythm = statusOf(vm, TendencyCheck.RHYTHM) as TendencyStatus.RhythmChecked
        assertEquals(45.0, rhythm.medianNpvi, 1e-9)
        assertEquals(2, rhythm.recordings)
        val reading = statusOf(vm, TendencyCheck.READ_ALOUD) as TendencyStatus.ReadAloudChecked
        assertEquals(2, reading.attempts)
        assertEquals(listOf("thin", "three"), reading.oftenNotHeard)
        assertEquals(TendencyStatus.ExplainedOnly, statusOf(vm, TendencyCheck.EXPLAINED_ONLY))
    }

    @Test
    fun thePracticeTabShowsTheLensOnlyForALanguageWithAProfile() = runTest(dispatcher) {
        val vm = PracticeHubViewModel(FakeModelRepository(), profiles)
        backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()
        assertNull(vm.uiState.value.lensLanguage)

        profiles.profile.value = userProfileWithNativeLanguage("hi")
        advanceUntilIdle()
        assertEquals("Hindi", vm.uiState.value.lensLanguage)

        profiles.profile.value = userProfileWithNativeLanguage("other")
        advanceUntilIdle()
        assertNull(vm.uiState.value.lensLanguage)
        assertTrue(!vm.uiState.value.isLoading)
    }
}
