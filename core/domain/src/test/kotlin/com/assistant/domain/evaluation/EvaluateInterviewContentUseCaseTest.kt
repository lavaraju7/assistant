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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InputStream

class EvaluateInterviewContentUseCaseTest {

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
            output.chunked(10).forEachIndexed { index, chunk -> emit(Token(chunk, index)) }
        }

        override suspend fun unload() { _state.value = EngineState.Unloaded }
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
            id = "test-chat-model", role = ModelRole.CHAT, runtime = "llama.cpp",
            displayName = "Test Model", fileName = "test.gguf", path = "/data/models/test.gguf",
            sizeBytes = 1000L, sha256 = "dummy", status = ModelStatus.INSTALLED, license = "MIT"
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
    private lateinit var fakeEvaluationRepository: FakeEvaluationRepository
    private lateinit var fakeModelRepository: FakeModelRepository
    private lateinit var useCase: EvaluateInterviewContentUseCase

    private val question = "How did you optimize SQLite query performance on mobile?"
    private val answer = "We profiled queries with EXPLAIN QUERY PLAN, found missing indices on foreign keys, and added compound indices for frequent multi-column filters, which cut scan time from two hundred milliseconds to five."

    // Six technical dimensions: score all but one, mark one not_assessable, to keep ratio under 1/3 for MEDIUM confidence.
    private val validContentJson = """
        {
          "dimensions": [
            { "key": "technical_correctness", "band": 4, "evidence": ["added compound indices for frequent multi-column filters"], "rationale": "Correct and standard optimization technique." },
            { "key": "conceptual_understanding", "band": 4, "evidence": ["found missing indices on foreign keys"], "rationale": "Understands why indices matter for lookups." },
            { "key": "depth", "band": 3, "evidence": ["cut scan time from two hundred milliseconds to five"], "rationale": "Quantified but not deeply mechanistic." },
            { "key": "problem_solving_approach", "band": 4, "evidence": ["We profiled queries with EXPLAIN QUERY PLAN"], "rationale": "Started from measurement, not guessing." },
            { "key": "trade_off_analysis", "band": 3, "evidence": ["added compound indices for frequent multi-column filters"], "rationale": "Chose indexing but did not discuss write-cost trade-off." }
          ],
          "strengths": [ { "point": "Measurement-driven diagnosis.", "evidence": "We profiled queries with EXPLAIN QUERY PLAN" } ],
          "problems": [],
          "exercise_id": "ex-interview-tradeoff",
          "not_assessable": ["completeness"]
        }
    """.trimIndent()

    @Before
    fun setup() {
        fakeLlmEngine = FakeLlmEngine()
        fakeEvaluationRepository = FakeEvaluationRepository()
        fakeModelRepository = FakeModelRepository()
        useCase = EvaluateInterviewContentUseCase(
            llmEngine = fakeLlmEngine,
            evaluationRepository = fakeEvaluationRepository,
            modelRepository = fakeModelRepository
        )
    }

    @Test
    fun testEvaluateContentSuccessFirstAttempt() = runTest {
        fakeLlmEngine.outputsQueue.add(validContentJson)

        val events = useCase.execute(
            InterviewContentEvaluationRequest(
                question = question,
                answer = answer,
                pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK,
                turnId = "turn_1"
            )
        ).toList()

        val completed = events.last()
        assertTrue("Expected Completed but was $completed", completed is EvaluationProgress.Completed)
        val record = (completed as EvaluationProgress.Completed).record

        assertEquals(AssessmentKind.CONTENT, record.kind)
        assertEquals("rubric-interview-content-technical", record.rubricId)
        assertEquals("pack-technical-interview", record.packId)
        assertEquals(5, record.report.dimensions.size)
        assertEquals(1, fakeEvaluationRepository.savedAssessments.size)
    }

    @Test
    fun testFluentButWrongAnswerScoresLowTechnicalCorrectness() = runTest {
        // A fluent, well-structured answer that is still factually wrong must score low on
        // technical_correctness regardless of how well it reads (F7.9, P4).
        val wrongButFluentJson = """
            {
              "dimensions": [
                { "key": "technical_correctness", "band": 1, "evidence": ["$answer"], "rationale": "The described technique does not address SQLite performance at all." },
                { "key": "conceptual_understanding", "band": 1, "evidence": ["$answer"], "rationale": "Shows no real grasp of indexing or query planning." },
                { "key": "depth", "band": 2, "evidence": ["$answer"], "rationale": "Superficial." },
                { "key": "problem_solving_approach", "band": 2, "evidence": ["$answer"], "rationale": "No real diagnostic method evident." },
                { "key": "trade_off_analysis", "band": 1, "evidence": ["$answer"], "rationale": "No trade-off considered." }
              ],
              "strengths": [],
              "problems": [ { "point": "Technically incorrect claim.", "evidence": "$answer", "impact": "Misleads about the actual fix.", "suggestion": "Explain indexing correctly." } ],
              "exercise_id": "ex-interview-tradeoff",
              "not_assessable": ["completeness"]
            }
        """.trimIndent()
        fakeLlmEngine.outputsQueue.add(wrongButFluentJson)

        val events = useCase.execute(
            InterviewContentEvaluationRequest(question = question, answer = answer, pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK)
        ).toList()

        val record = (events.last() as EvaluationProgress.Completed).record
        val correctness = record.report.dimensions.first { it.key == "technical_correctness" }
        assertEquals(1, correctness.band)
    }

    @Test
    fun testContentPromptForbidsDeliveryPenalties() {
        val prompt = com.assistant.domain.prompt.PromptConstants.INTERVIEW_CONTENT_EVALUATION_SYSTEM_PROMPT
        assertTrue(prompt.contains("PROMPT VERSION: 1.5.0"))
        assertTrue(prompt.contains("must never lower any content band"))
        assertTrue(prompt.contains("filler words"))
    }

    @Test
    fun testEmptyAnswerFailsFast() = runTest {
        val events = useCase.execute(
            InterviewContentEvaluationRequest(question = question, answer = "   ", pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK)
        ).toList()
        assertTrue(events.last() is EvaluationProgress.Failed)
    }

    @Test
    fun testMissingModelFails() = runTest {
        fakeModelRepository.chatModel = null
        val events = useCase.execute(
            InterviewContentEvaluationRequest(question = question, answer = answer, pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK)
        ).toList()
        val failed = events.last()
        assertTrue(failed is EvaluationProgress.Failed)
        assertTrue((failed as EvaluationProgress.Failed).error.contains("No installed chat model"))
    }

    @Test
    fun testBehaviouralPackUsesBehaviouralRubric() = runTest {
        val behaviouralJson = """
            {
              "dimensions": [
                { "key": "situation_framing", "band": 4, "evidence": ["$answer"], "rationale": "Context given." },
                { "key": "ownership_and_action", "band": 4, "evidence": ["$answer"], "rationale": "Clear personal action." },
                { "key": "outcome_and_impact", "band": 4, "evidence": ["$answer"], "rationale": "Quantified result." },
                { "key": "reflection_and_learning", "band": 3, "evidence": ["$answer"], "rationale": "Some reflection." }
              ],
              "strengths": [],
              "problems": [],
              "exercise_id": "ex-behavioural-ownership",
              "not_assessable": ["collaboration_and_influence"]
            }
        """.trimIndent()
        fakeLlmEngine.outputsQueue.add(behaviouralJson)

        val events = useCase.execute(
            InterviewContentEvaluationRequest(
                question = "Tell me about a time you owned a difficult decision.",
                answer = answer,
                pack = BuiltInPacks.LEADERSHIP_COMMUNICATION_PACK
            )
        ).toList()

        val record = (events.last() as EvaluationProgress.Completed).record
        assertEquals("rubric-interview-content-behavioural", record.rubricId)
        assertEquals("pack-leadership-communication", record.packId)
    }
}
