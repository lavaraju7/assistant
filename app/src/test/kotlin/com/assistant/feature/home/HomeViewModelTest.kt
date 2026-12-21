package com.assistant.feature.home

import com.assistant.testing.testAppDispatchers
import com.assistant.domain.common.DomainResult
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelAvailabilityRule
import com.assistant.domain.model.ModelReadiness
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.SessionType
import com.assistant.domain.session.Turn
import com.assistant.feature.goals.FakeLearningPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.io.File
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.of(2026, 12, 10, 8, 30).atZone(zone).toInstant().toEpochMilli()

    private class FakeProfiles : UserProfileRepository {
        override fun getProfileFlow(): Flow<UserProfile?> = flowOf(UserProfile(name = "Sam", goals = "", isOnboarded = true))
        override suspend fun getProfile(): UserProfile? = null
        override suspend fun saveProfile(profile: UserProfile) = Unit
        override suspend fun clearAll() = Unit
    }

    private class FakeModels(models: List<InstalledModel>) : ModelRepository {
        val installed = MutableStateFlow(models)
        override fun getInstalledModels(): Flow<List<InstalledModel>> = installed
        override suspend fun getInstalledModel(id: String) = installed.value.find { it.id == id }
        override suspend fun getInstalledModelsByRole(role: ModelRole) = installed.value.filter { it.role == role }
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)
    }

    private class FakeSessions(sessions: List<Session>) : SessionRepository {
        val all = MutableStateFlow(sessions)
        override fun getAllSessions(): Flow<List<Session>> = all
        override fun getTurnsForSession(sessionId: String): Flow<List<Turn>> = flowOf(emptyList())
        override suspend fun getSession(id: String) = all.value.find { it.id == id }
        override suspend fun getTurn(id: String): Turn? = null
        override suspend fun saveSession(session: Session) = Unit
        override suspend fun saveTurn(turn: Turn) = Unit
        override suspend fun deleteTurn(id: String) = Unit
        override suspend fun deleteSession(id: String) = Unit
        override suspend fun clearAll() = Unit
    }

    private val chatModel = InstalledModel(
        id = "chat", role = ModelRole.CHAT, runtime = "litertlm", displayName = "Chat model", fileName = "c",
        path = "/c", sizeBytes = 1, sha256 = "", status = ModelStatus.INSTALLED, license = "x"
    )

    private val speechModel = chatModel.copy(id = "asr", role = ModelRole.ASR, runtime = "sherpa-onnx", displayName = "Speech model")

    private fun viewModel(
        models: List<InstalledModel> = listOf(chatModel, speechModel),
        sessions: List<Session> = emptyList(),
        preferences: LearningPreferences? = LearningPreferences.DEFAULT,
        choices: com.assistant.testing.InMemoryRecommendationChoices? = null
    ) = HomeViewModel(
        profileRepository = FakeProfiles(),
        modelRepository = FakeModels(models),
        sessionRepository = FakeSessions(sessions),
        learningPreferencesRepository = FakeLearningPreferencesRepository(preferences),
        dispatchers = testAppDispatchers(dispatcher),
        choiceRepository = choices
    ).apply {
        clock = { now }
        zone = this@HomeViewModelTest.zone
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aFirstTimeUserSeesSetupAndAStartingPointButNoProgress() = runTest(dispatcher) {
        val vm = viewModel(preferences = null)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state.isFirstTime)
        assertFalse(state.showProgress)
        val rec = (state.recommendation as RecommendationResult.Recommended).recommendation
        assertEquals(RecommendationReason.StartingPoint(FocusArea.CLARITY_STRUCTURE), rec.reason)
        assertEquals("drill:explain_60s", rec.activity.id)
    }

    @Test
    fun somethingElseSetsThePickAsideForTodayAndOffersTheNextBest() = runTest(dispatcher) {
        val choices = com.assistant.testing.InMemoryRecommendationChoices()
        val vm = viewModel(choices = choices)
        advanceUntilIdle()
        val first = (vm.uiState.value.recommendation as RecommendationResult.Recommended).recommendation

        vm.somethingElse()
        advanceUntilIdle()

        val saved = choices.choices.value.single()
        assertEquals(com.assistant.domain.learning.ChoiceKind.SOMETHING_ELSE, saved.kind)
        assertEquals(first.activity.id, saved.activityId)
        assertEquals("the reason it was offered is kept", com.assistant.domain.learning.RecommendationChoices.reasonKey(first.reason), saved.reasonKey)
        val next = (vm.uiState.value.recommendation as RecommendationResult.Recommended).recommendation
        assertTrue(next.activity.id != first.activity.id)
        assertFalse(vm.uiState.value.restDay)
        assertTrue(vm.uiState.value.todayPlan?.items.orEmpty().none { it.activity.id == first.activity.id })
    }

    @Test
    fun notTodayMakesARestDayAndUndoBringsTheSuggestionBack() = runTest(dispatcher) {
        val choices = com.assistant.testing.InMemoryRecommendationChoices()
        val vm = viewModel(choices = choices)
        advanceUntilIdle()

        vm.notToday()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.restDay)

        vm.undoNotToday()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.restDay)
        assertTrue(choices.choices.value.isEmpty())
    }

    @Test
    fun aChoiceFromYesterdayChangesNothingToday() = runTest(dispatcher) {
        val yesterday = com.assistant.domain.learning.RecommendationChoice(
            "old", "drill:explain_60s", com.assistant.domain.learning.ChoiceKind.NOT_TODAY, now - 24L * 60 * 60 * 1000
        )
        val vm = viewModel(choices = com.assistant.testing.InMemoryRecommendationChoices(listOf(yesterday)))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.restDay)
        assertTrue(vm.uiState.value.recommendation is RecommendationResult.Recommended)
    }

    @Test
    fun startingTheSuggestionIsRemembered() = runTest(dispatcher) {
        val choices = com.assistant.testing.InMemoryRecommendationChoices()
        val vm = viewModel(choices = choices)
        advanceUntilIdle()
        val pick = (vm.uiState.value.recommendation as RecommendationResult.Recommended).recommendation

        vm.activityStarted(pick.activity)
        advanceUntilIdle()

        val saved = choices.choices.value.single()
        assertEquals(com.assistant.domain.learning.ChoiceKind.STARTED, saved.kind)
        assertEquals(pick.activity.id, saved.activityId)
        // Starting does not set the pick aside.
        assertEquals(pick.activity.id, (vm.uiState.value.recommendation as RecommendationResult.Recommended).recommendation.activity.id)
    }

    @Test
    fun theModelHeaderIsMissingWhenNoChatModelIsInstalled() = runTest(dispatcher) {
        val vm = viewModel(models = listOf(speechModel))
        advanceUntilIdle()
        assertEquals(ModelReadiness.MISSING, vm.uiState.value.modelAvailability.readiness)
        assertEquals(setOf(ModelRole.CHAT), vm.uiState.value.modelAvailability.missingRoles)
    }

    @Test
    fun withoutSpeechRecognitionTheHeaderSaysSoForASpokenDrill() = runTest(dispatcher) {
        val vm = viewModel(models = listOf(chatModel))
        advanceUntilIdle()
        assertEquals(ModelReadiness.MISSING, vm.uiState.value.modelAvailability.readiness)
        assertEquals(setOf(ModelRole.ASR), vm.uiState.value.modelAvailability.missingRoles)
    }

    @Test
    fun anInstalledChatModelNotInMemoryIsInstalledNotLoaded() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(ModelReadiness.INSTALLED_NOT_LOADED, vm.uiState.value.modelAvailability.readiness)
        assertEquals("Chat model", vm.uiState.value.chatModelName)
    }

    @Test
    fun theHeaderChecksTheRecommendedActivitysOwnModel() = runTest(dispatcher) {
        // Language only, with a past chat so no starting point applies.
        val prefs = FocusArea.entries.filter { it != FocusArea.LANGUAGE }
            .fold(LearningPreferences.DEFAULT) { p, area -> p.withAreaEnabled(area, false) }
        val past = Session("c0", SessionType.CHAT, "free_chat", startedAt = now - 86_400_000L, endedAt = now - 86_000_000L)
        val vm = viewModel(sessions = listOf(past), preferences = prefs)
        advanceUntilIdle()
        val rec = (vm.uiState.value.recommendation as RecommendationResult.Recommended).recommendation
        assertEquals(rec.requiredModelRoles.ifEmpty { ModelAvailabilityRule.DRILL_ROLES }, vm.uiState.value.modelAvailability.checkedRoles)
    }

    @Test
    fun aReturningUserSeesProgressStatsAndTheLatestChatToContinue() = runTest(dispatcher) {
        val chat = Session("chat-1", SessionType.CHAT, "free_chat", startedAt = now - 3_600_000L)
        val vm = viewModel(sessions = listOf(chat))
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isFirstTime)
        assertTrue(state.showProgress)
        assertEquals(1, state.stats.dayStreak)
        assertEquals("chat-1", state.continueSession?.id)
    }

    @Test
    fun nothingToContinueForANewUser() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertNull(vm.uiState.value.continueSession)
    }

    @Test
    fun theGreetingFollowsTheLocalTime() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(Greeting.MORNING, vm.uiState.value.greeting)
    }

    @Test
    fun recomputingDoesNotCreateSessions() = runTest(dispatcher) {
        val sessions = FakeSessions(emptyList())
        val vm = HomeViewModel(FakeProfiles(), FakeModels(listOf(chatModel)), sessions,
            learningPreferencesRepository = FakeLearningPreferencesRepository(LearningPreferences.DEFAULT),
            dispatchers = testAppDispatchers(dispatcher))
            .apply { clock = { now }; zone = this@HomeViewModelTest.zone }
        advanceUntilIdle()
        sessions.all.value = emptyList() // triggers a recompute
        advanceUntilIdle()
        assertTrue(sessions.all.value.isEmpty())
        assertTrue(vm.uiState.value.recommendation is RecommendationResult.Recommended)
    }

    @Test
    fun anOpenPlanItemSteersTodaysPickAndSaysSoWithAMeasuredReason() = kotlinx.coroutines.test.runTest(dispatcher) {
        val day = com.assistant.domain.learning.ReviewCard.DAY_MS
        val learning = com.assistant.feature.plan.InMemoryLearningRepository()
        val recordings = com.assistant.testing.FakeRecordingRepository()
        val report = com.assistant.domain.speech.metrics.SpeechMetricsCalculator.compute(
            pcm = ShortArray(16000), sampleRate = 16000, totalDurationMs = 1000L,
            segments = listOf(com.assistant.domain.speech.SpeechSegment(0L, 1000L, true)),
            words = listOf(com.assistant.domain.speech.AsrWord("Hello", 0L, 500L)),
            capabilities = com.assistant.domain.speech.AsrCapabilities(wordTimestamps = false, confidence = false, punctuation = true, keepsFillers = true)
        )
        val noisy = report.copy(fluency = report.fluency.copy(value = report.fluency.value.copy(fillersPer100Words = 9.0)),
            pace = report.pace.copy(value = report.pace.value.copy(overallWpm = 140.0), confidence = com.assistant.domain.speech.metrics.MetricConfidence.HIGH))
        com.assistant.domain.baseline.BaselineTasks.ALL.forEachIndexed { i, task ->
            recordings.saveRecording(
                com.assistant.domain.speech.RecordingItem(id = "b$i", filePath = "", durationMs = 1000L, createdAt = now - 20 * day + i),
                emptyList(), noisy, "asr", null
            )
            learning.recordExerciseAttempt(
                com.assistant.domain.learning.ExerciseAttempt("ba$i", task.id, com.assistant.domain.practice.PracticeSessions.sessionIdFor("b$i"), now - 20 * day + i)
            )
        }
        // Every starting drill has been practised, so ranking (not a starting point) decides.
        listOf("explain_60s", "star_story", "full_sentences", "no_fillers").forEach {
            learning.recordExerciseAttempt(com.assistant.domain.learning.ExerciseAttempt("h-$it", it, completedAt = now - 3 * day))
        }
        val evaluations = object : com.assistant.domain.evaluation.EvaluationRepository {
            override suspend fun saveAssessment(record: com.assistant.domain.evaluation.AssessmentRecord, recordingId: String?, sessionId: String?): com.assistant.domain.common.DomainResult<Unit> = com.assistant.domain.common.DomainResult.Success(Unit)
            override suspend fun getAssessment(id: String): com.assistant.domain.evaluation.AssessmentRecord? = null
            override suspend fun getAssessmentsForRecording(recordingId: String) = emptyList<com.assistant.domain.evaluation.AssessmentRecord>()
            override fun observeAssessmentsForRecording(recordingId: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.evaluation.AssessmentRecord>())
            override fun observeAssessedRecordingIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
            override suspend fun getAssessmentsForTurn(turnId: String) = emptyList<com.assistant.domain.evaluation.AssessmentRecord>()
            override fun observeAssessmentsForTurn(turnId: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.assistant.domain.evaluation.AssessmentRecord>())
            override suspend fun deleteAssessment(id: String): com.assistant.domain.common.DomainResult<Unit> = com.assistant.domain.common.DomainResult.Success(Unit)
        }
        val vm = HomeViewModel(
            FakeProfiles(), FakeModels(listOf(chatModel)), FakeSessions(emptyList()),
            learningRepository = learning,
            learningPreferencesRepository = FakeLearningPreferencesRepository(LearningPreferences.DEFAULT),
            loadWeaknessPlan = com.assistant.domain.plan.LoadWeaknessPlanUseCase(
                com.assistant.domain.baseline.LoadBaselineUseCase(recordings, evaluations), recordings, learning
            ),
            dispatchers = testAppDispatchers(dispatcher)
        ).apply { clock = { now }; zone = this@HomeViewModelTest.zone }
        advanceUntilIdle()

        val rec = (vm.uiState.value.recommendation as RecommendationResult.Recommended).recommendation
        assertEquals("drill:no_fillers", rec.activity.id)
        assertEquals(com.assistant.domain.learning.RecommendationReason.PlanItem("fillers", measured = true), rec.reason)
        // Home also carries today's plan and the weakness items (P3.5, HP2 and HP3).
        assertEquals("fillers", vm.uiState.value.weaknessPlan!!.open.single().key)
        assertTrue(vm.uiState.value.todayPlan!!.items.isNotEmpty())
    }

    @Test
    fun doingTodaysPlanTurnsHomeToDoneWithoutARestart() = runTest(dispatcher) {
        val learning = com.assistant.feature.plan.InMemoryLearningRepository()
        // A finished baseline a week ago, so Home is past state A.
        com.assistant.domain.baseline.BaselineTasks.ALL.forEachIndexed { i, task ->
            learning.recordExerciseAttempt(com.assistant.domain.learning.ExerciseAttempt("b$i", task.id, completedAt = now - 7 * 86_400_000L + i))
        }
        val sessions = FakeSessions(emptyList())
        val vm = HomeViewModel(
            FakeProfiles(), FakeModels(listOf(chatModel, speechModel)), sessions,
            learningRepository = learning,
            learningPreferencesRepository = FakeLearningPreferencesRepository(LearningPreferences.DEFAULT),
            dispatchers = testAppDispatchers(dispatcher)
        ).apply { clock = { now }; zone = this@HomeViewModelTest.zone }
        advanceUntilIdle()
        assertEquals(HomeStage.PLAN, vm.uiState.value.stage)
        assertEquals(com.assistant.ui.components.ModelState.READY, vm.uiState.value.speechModel)
        assertEquals(com.assistant.ui.components.ModelState.READY, vm.uiState.value.aiModel)

        // Practise every item of today's plan; the stored data changes and Home follows.
        vm.uiState.value.todayPlan!!.items.forEachIndexed { i, item ->
            val exercise = item.activity.exerciseId
            if (exercise != null) {
                learning.recordExerciseAttempt(com.assistant.domain.learning.ExerciseAttempt("t$i", exercise, completedAt = now - 60_000L))
            } else {
                sessions.all.value = sessions.all.value + Session("c$i", SessionType.CHAT, "free_chat", startedAt = now - 60_000L)
            }
        }
        advanceUntilIdle()
        assertEquals(HomeStage.DONE, vm.uiState.value.stage)
        assertEquals(vm.uiState.value.todayPlan!!.lastDone!!.activity, vm.uiState.value.completion!!.activity)
    }

    @get:org.junit.Rule val folder = org.junit.rules.TemporaryFolder()

    @Test
    fun aTakeLeftByAKilledAnalysisIsOfferedAndCanBeDeleted() = kotlinx.coroutines.test.runTest(dispatcher) {
        val recordings = com.assistant.testing.FakeRecordingRepository()
        val audio = java.io.File(folder.root, "rec_k.encwav").apply { writeBytes(ByteArray(8)) }
        // An earlier process started the analysis and was killed (PLAN.md U2d).
        com.assistant.speech.PendingAnalysisStore(folder.root, recordings, testAppDispatchers(dispatcher))
            .markStarted(audio.path, "ex", null, 5_000L)

        val vm = HomeViewModel(
            profileRepository = FakeProfiles(),
            modelRepository = FakeModels(listOf(chatModel, speechModel)),
            sessionRepository = FakeSessions(emptyList()),
            learningPreferencesRepository = FakeLearningPreferencesRepository(LearningPreferences.DEFAULT),
            dispatchers = testAppDispatchers(dispatcher),
            pendingAnalyses = com.assistant.speech.PendingAnalysisStore(folder.root, recordings, testAppDispatchers(dispatcher))
        ).apply { clock = { now }; zone = this@HomeViewModelTest.zone }
        advanceUntilIdle()

        val take = vm.uiState.value.interruptedTakes.single()
        assertEquals("rec_k.encwav", take.audioFileName)

        vm.discardInterruptedTake(take)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.interruptedTakes.isEmpty())
        assertFalse(audio.exists())
    }
}
