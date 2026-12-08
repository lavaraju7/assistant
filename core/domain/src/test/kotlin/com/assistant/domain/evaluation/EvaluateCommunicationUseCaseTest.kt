package com.assistant.domain.evaluation

import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Token
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream

class EvaluateCommunicationUseCaseTest {

    private class FakeLlmEngine : LlmEngine {
        val outputsQueue = mutableListOf<String>()
        val receivedRequests = mutableListOf<GenerationRequest>()

        private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
        override val state: StateFlow<EngineState> = _state.asStateFlow()

        override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
            _state.value = EngineState.Ready(model.id)
            return LoadResult.Success(model.id)
        }

        override fun generate(request: GenerationRequest): Flow<Token> = flow {
            receivedRequests.add(request)
            val output = if (outputsQueue.isNotEmpty()) outputsQueue.removeAt(0) else "{}"
            output.chunked(10).forEachIndexed { index, chunk ->
                emit(Token(text = chunk, index = index))
            }
        }

        override suspend fun unload() {
            _state.value = EngineState.Unloaded
        }
    }

    private class FakeCoachingPackRepository : CoachingPackRepository {
        var activePack: CoachingPack? = BuiltInPacks.COMMUNICATION_MASTERY_PACK

        override fun getInstalledPacks(): Flow<List<CoachingPack>> = flowOf(listOf(BuiltInPacks.COMMUNICATION_MASTERY_PACK))
        override suspend fun getPack(id: String, version: String?): CoachingPack? = BuiltInPacks.COMMUNICATION_MASTERY_PACK
        override fun getActivePack(): Flow<CoachingPack?> = flowOf(activePack)
        override suspend fun setActivePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun installPack(jsonContent: String): DomainResult<CoachingPack> = DomainResult.Success(BuiltInPacks.COMMUNICATION_MASTERY_PACK)
        override suspend fun deletePack(id: String, version: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

    private class FakeEvaluationRepository : EvaluationRepository {
        val savedAssessments = mutableListOf<AssessmentRecord>()

        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> {
            savedAssessments.add(record)
            return DomainResult.Success(Unit)
        }

        override suspend fun getAssessment(id: String): AssessmentRecord? = savedAssessments.find { it.id == id }
        override suspend fun getAssessmentsForRecording(recordingId: String): List<AssessmentRecord> = savedAssessments
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(savedAssessments)
        override suspend fun getAssessmentsForTurn(turnId: String): List<AssessmentRecord> = savedAssessments
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(savedAssessments)
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> {
            savedAssessments.removeIf { it.id == id }
            return DomainResult.Success(Unit)
        }
    }

    private class FakeModelRepository : ModelRepository {
        var chatModel: InstalledModel? = InstalledModel(
            id = "test-chat-model",
            role = ModelRole.CHAT,
            runtime = "llama.cpp",
            displayName = "Test Model",
            fileName = "test.gguf",
            path = "/data/models/test.gguf",
            sizeBytes = 1000L,
            sha256 = "dummy",
            status = ModelStatus.INSTALLED,
            license = "MIT"
        )

        override fun getInstalledModels(): Flow<List<InstalledModel>> = flowOf(listOfNotNull(chatModel))
        override suspend fun getInstalledModel(id: String): InstalledModel? = chatModel
        override suspend fun getInstalledModelsByRole(role: ModelRole): List<InstalledModel> =
            if (role == ModelRole.CHAT) listOfNotNull(chatModel) else emptyList()
        override fun getCatalog(): Flow<List<CatalogModel>> = flowOf(emptyList())
        override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun importModel(fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> = DomainResult.Failure("unused")
        override suspend fun getStorageStats(): StorageStats = StorageStats(0, 0, 0)
    }

    private lateinit var fakeLlmEngine: FakeLlmEngine
    private lateinit var fakeCoachingPackRepository: FakeCoachingPackRepository
    private lateinit var fakeEvaluationRepository: FakeEvaluationRepository
    private lateinit var fakeModelRepository: FakeModelRepository
    private lateinit var useCase: EvaluateCommunicationUseCase

    private val sampleAnswer = """
        When architecting our offline assistant, we encountered significant heap memory constraints during speech recognition.
        Specifically, loading multiple models simultaneously caused low memory warnings and process termination.
        To solve this, we implemented an explicit residency manager that unloads conflicting models before activating new ones.
        As a result, available memory stayed safely above three gigabytes throughout all operations.
    """.trimIndent()

    private val validJson = """
        {
          "dimensions": [
            {
              "key": "logical_structure",
              "band": 4,
              "evidence": ["To solve this, we implemented an explicit residency manager"],
              "rationale": "Clear problem-solution progression."
            },
            {
              "key": "clarity",
              "band": 4,
              "evidence": ["loading multiple models simultaneously caused low memory warnings"],
              "rationale": "Clear articulation of the root cause."
            },
            {
              "key": "conciseness",
              "band": 4,
              "evidence": ["available memory stayed safely above three gigabytes throughout all operations"],
              "rationale": "Delivers the outcome without padding."
            },
            {
              "key": "articulation",
              "band": 4,
              "evidence": ["we encountered significant heap memory constraints during speech recognition"],
              "rationale": "Precise technical phrasing throughout."
            },
            {
              "key": "vocabulary",
              "band": 4,
              "evidence": ["unloads conflicting models before activating new ones"],
              "rationale": "Accurate domain-specific terminology."
            },
            {
              "key": "grammar",
              "band": 5,
              "evidence": ["As a result, available memory stayed safely above three gigabytes"],
              "rationale": "No grammatical errors found."
            },
            {
              "key": "transitions",
              "band": 4,
              "evidence": ["Specifically, loading multiple models simultaneously caused low memory warnings"],
              "rationale": "Smooth signposted transition from the general problem to the specific cause."
            },
            {
              "key": "explanation_quality",
              "band": 4,
              "evidence": ["we implemented an explicit residency manager that unloads conflicting models"],
              "rationale": "Explains the mechanism, not just the outcome."
            }
          ],
          "strengths": [
            {
              "point": "Concise explanation of the memory management strategy.",
              "evidence": "available memory stayed safely above three gigabytes throughout all operations"
            }
          ],
          "problems": [
            {
              "point": "Slightly complex sentence opening.",
              "evidence": "When architecting our offline assistant",
              "impact": "Delays the main subject.",
              "suggestion": "Lead directly with the challenge."
            }
          ],
          "improved_example": {
            "original": "When architecting our offline assistant",
            "improved": "During our mobile architecture development"
          },
          "exercise_id": "ex-concise-pitch",
          "not_assessable": ["storytelling", "sentence_construction"]
        }
    """.trimIndent()

    @Before
    fun setup() {
        fakeLlmEngine = FakeLlmEngine()
        fakeCoachingPackRepository = FakeCoachingPackRepository()
        fakeEvaluationRepository = FakeEvaluationRepository()
        fakeModelRepository = FakeModelRepository()

        useCase = EvaluateCommunicationUseCase(
            llmEngine = fakeLlmEngine,
            coachingPackRepository = fakeCoachingPackRepository,
            evaluationRepository = fakeEvaluationRepository,
            modelRepository = fakeModelRepository
        )
    }

    @Test
    fun testEvaluateCommunicationSuccessFirstAttempt() = runTest {
        fakeLlmEngine.outputsQueue.add(validJson)

        val events = useCase.execute(
            EvaluationRequest(
                userAnswer = sampleAnswer,
                turnId = "turn_123",
                recordingId = "rec_456"
            )
        ).toList()

        assertTrue(events.any { it is EvaluationProgress.Starting })
        assertTrue(events.any { it is EvaluationProgress.LoadingModel })
        assertTrue(events.any { it is EvaluationProgress.Evaluating })
        assertTrue(events.any { it is EvaluationProgress.Validating })

        val completed = events.last()
        assertTrue("Expected Completed but was $completed", completed is EvaluationProgress.Completed)

        val record = (completed as EvaluationProgress.Completed).record
        assertEquals("turn_123", record.turnId)
        assertEquals("rubric-communication-f4", record.rubricId)
        assertEquals("pack-communication-mastery", record.packId)
        assertEquals(AssessmentConfidence.MEDIUM, record.confidence)
        assertEquals(8, record.report.dimensions.size)

        // Ensure saved to repository
        assertEquals(1, fakeEvaluationRepository.savedAssessments.size)
        assertEquals(record.id, fakeEvaluationRepository.savedAssessments[0].id)
    
        // Provenance keeps the exact format of records stored before S8.
        assertEquals("{\"temperature\":0.2,\"top_p\":0.9,\"repeat_penalty\":1.1}", record.samplingParameters)
        assertEquals(StructuredEvaluationRunner.MAX_TOKENS, fakeLlmEngine.receivedRequests.single().maxTokens)
    }

    @Test
    fun testSavedAssessmentFeedsSkillsWhenTheSessionIsKnown() = runTest {
        val learning = com.assistant.domain.learning.FakeLearningRepository()
        val withIntake = EvaluateCommunicationUseCase(
            llmEngine = fakeLlmEngine,
            coachingPackRepository = fakeCoachingPackRepository,
            evaluationRepository = fakeEvaluationRepository,
            modelRepository = fakeModelRepository,
            skillIntake = com.assistant.domain.learning.SkillIntake(learning)
        )
        fakeLlmEngine.outputsQueue.add(validJson)

        val completed = withIntake.execute(
            EvaluationRequest(userAnswer = sampleAnswer, turnId = "turn_123", sessionId = "session_1")
        ).toList().last()

        assertTrue(completed is EvaluationProgress.Completed)
        val scored = (completed as EvaluationProgress.Completed).record.report.dimensions.map { it.key }.toSet()
        assertEquals(scored, learning.observations.map { it.skillId }.toSet())
        assertTrue(learning.observations.all { it.sessionId == "session_1" })
        // Names come from the rubric, not the raw key.
        assertEquals("Clarity", learning.skills.value.getValue("clarity").name)
    }

    @Test
    fun testSavedAssessmentDoesNotFeedSkillsWithoutASession() = runTest {
        val learning = com.assistant.domain.learning.FakeLearningRepository()
        val withIntake = EvaluateCommunicationUseCase(
            llmEngine = fakeLlmEngine,
            coachingPackRepository = fakeCoachingPackRepository,
            evaluationRepository = fakeEvaluationRepository,
            modelRepository = fakeModelRepository,
            skillIntake = com.assistant.domain.learning.SkillIntake(learning)
        )
        fakeLlmEngine.outputsQueue.add(validJson)

        val completed = withIntake.execute(EvaluationRequest(userAnswer = sampleAnswer, turnId = "turn_123")).toList().last()

        assertTrue(completed is EvaluationProgress.Completed)
        assertTrue(learning.observations.isEmpty())
        assertEquals(1, fakeEvaluationRepository.savedAssessments.size)
    }

    @Test
    fun testEvaluateCommunicationRetriesOnValidationFailureAndSucceeds() = runTest {
        // Attempt 1: Output with fabricated quote that fails validation
        val invalidAttempt1 = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 3,
                  "evidence": ["This quote was never spoken by the user anywhere"],
                  "rationale": "Made up quote"
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-pitch",
              "not_assessable": []
            }
        """.trimIndent()

        // Attempt 2: Valid JSON
        fakeLlmEngine.outputsQueue.add(invalidAttempt1)
        fakeLlmEngine.outputsQueue.add(validJson)

        val events = useCase.execute(
            EvaluationRequest(userAnswer = sampleAnswer)
        ).toList()

        // Verify that retry was emitted
        val retryEvent = events.find { it is EvaluationProgress.Retrying }
        assertNotNull("Expected Retrying event in stream", retryEvent)
        assertTrue((retryEvent as EvaluationProgress.Retrying).reason.contains("Fabricated quote"))

        // Verify that 2 LLM requests were executed
        assertEquals(2, fakeLlmEngine.receivedRequests.size)

        // Check completion
        val completed = events.last()
        assertTrue("Expected Completed after retry but got $completed", completed is EvaluationProgress.Completed)
        assertEquals(1, fakeEvaluationRepository.savedAssessments.size)
    }

    @Test
    fun testEvaluateCommunicationFailsAfterSecondAttempt() = runTest {
        val invalidJson = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 6,
                  "evidence": ["When architecting our offline assistant"],
                  "rationale": "Band 6 is invalid"
                }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-pitch",
              "not_assessable": []
            }
        """.trimIndent()

        fakeLlmEngine.outputsQueue.add(invalidJson)
        fakeLlmEngine.outputsQueue.add(invalidJson)

        val events = useCase.execute(
            EvaluationRequest(userAnswer = sampleAnswer)
        ).toList()

        val failed = events.last()
        assertTrue("Expected Failed after 2 invalid attempts but was $failed", failed is EvaluationProgress.Failed)
        assertTrue((failed as EvaluationProgress.Failed).error.contains("Evaluation failed validation after retry"))
        assertEquals(0, fakeEvaluationRepository.savedAssessments.size)
    }

    @Test
    fun testEvaluateCommunicationEmptyAnswerFailsFast() = runTest {
        val events = useCase.execute(
            EvaluationRequest(userAnswer = "   ")
        ).toList()

        val failed = events.last()
        assertTrue(failed is EvaluationProgress.Failed)
        assertEquals("User answer is empty", (failed as EvaluationProgress.Failed).error)
    }

    @Test
    fun testEvaluateCommunicationMissingModelFails() = runTest {
        fakeModelRepository.chatModel = null

        val events = useCase.execute(
            EvaluationRequest(userAnswer = sampleAnswer)
        ).toList()

        val failed = events.last()
        assertTrue(failed is EvaluationProgress.Failed)
        assertTrue((failed as EvaluationProgress.Failed).error.contains("No installed chat model available"))
    }

    @Test
    fun testDerivedConfidenceLowForShortAnswer() = runTest {
        val shortAnswer = "When architecting our offline assistant, loading multiple models simultaneously caused low memory warnings. To solve this, we implemented an explicit residency manager."

        val validJsonShort = """
            {
              "dimensions": [
                {
                  "key": "clarity",
                  "band": 3,
                  "evidence": ["loading multiple models simultaneously caused low memory warnings"],
                  "rationale": "Clear problem statement."
                }
              ],
              "strengths": [
                {
                  "point": "Direct problem resolution.",
                  "evidence": "To solve this, we implemented an explicit residency manager"
                }
              ],
              "problems": [],
              "improved_example": {
                "original": "When architecting our offline assistant",
                "improved": "During architecture design"
              },
              "exercise_id": "ex-concise-pitch",
              "not_assessable": ["storytelling", "logical_structure", "conciseness", "sentence_construction", "vocabulary", "grammar", "transitions", "explanation_quality", "articulation"]
            }
        """.trimIndent()

        fakeLlmEngine.outputsQueue.add(validJsonShort)

        val events = useCase.execute(
            EvaluationRequest(userAnswer = shortAnswer)
        ).toList()

        val completed = events.last()
        assertTrue("Expected Completed but was $completed", completed is EvaluationProgress.Completed)
        assertEquals(AssessmentConfidence.LOW, (completed as EvaluationProgress.Completed).record.confidence)
    }

    @Test
    fun testBehaviouralFrameworkExtendsRubricAndTagsProvenance() = runTest {
        // Base 10 F4 dims + 4 STAR dims = 14; must all be covered per decision 11.
        val starJson = """
            {
              "dimensions": [
                { "key": "logical_structure", "band": 4, "evidence": ["To solve this, we implemented an explicit residency manager"], "rationale": "Clear progression." },
                { "key": "clarity", "band": 4, "evidence": ["loading multiple models simultaneously caused low memory warnings"], "rationale": "Clear." },
                { "key": "conciseness", "band": 4, "evidence": ["available memory stayed safely above three gigabytes throughout all operations"], "rationale": "Concise." },
                { "key": "articulation", "band": 4, "evidence": ["we encountered significant heap memory constraints during speech recognition"], "rationale": "Precise." },
                { "key": "vocabulary", "band": 4, "evidence": ["unloads conflicting models before activating new ones"], "rationale": "Accurate terms." },
                { "key": "grammar", "band": 5, "evidence": ["As a result, available memory stayed safely above three gigabytes"], "rationale": "Correct." },
                { "key": "transitions", "band": 4, "evidence": ["Specifically, loading multiple models simultaneously caused low memory warnings"], "rationale": "Smooth." },
                { "key": "explanation_quality", "band": 4, "evidence": ["we implemented an explicit residency manager that unloads conflicting models"], "rationale": "Explains the mechanism." },
                { "key": "star_situation", "band": 3, "evidence": ["we encountered significant heap memory constraints during speech recognition"], "rationale": "Situation named." },
                { "key": "star_task", "band": 2, "evidence": ["we encountered significant heap memory constraints during speech recognition"], "rationale": "Task implied only." },
                { "key": "star_action", "band": 4, "evidence": ["we implemented an explicit residency manager that unloads conflicting models"], "rationale": "Specific action stated." },
                { "key": "star_result", "band": 4, "evidence": ["available memory stayed safely above three gigabytes throughout all operations"], "rationale": "Clear result." }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-concise-pitch",
              "not_assessable": ["storytelling", "sentence_construction"]
            }
        """.trimIndent()
        fakeLlmEngine.outputsQueue.add(starJson)

        val events = useCase.execute(
            EvaluationRequest(
                userAnswer = sampleAnswer,
                behaviouralFramework = com.assistant.domain.common.BehaviouralFramework.STAR
            )
        ).toList()

        val completed = events.last()
        assertTrue("Expected Completed but was $completed", completed is EvaluationProgress.Completed)
        val record = (completed as EvaluationProgress.Completed).record
        assertEquals("rubric-communication-f4+star", record.rubricId)
        assertEquals(12, record.report.dimensions.size)
        assertTrue(record.report.dimensions.any { it.key == "star_result" })
    }
}
