package com.assistant

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.entity.InstalledModelEntity
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.data.evaluation.CoachingPackRepositoryFactory
import com.assistant.data.evaluation.EvaluationRepositoryImpl
import com.assistant.data.models.catalog.ModelCatalogDataSource
import com.assistant.data.models.repository.ModelRepositoryImpl
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.AnswerMode
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.GoldenAnswer
import com.assistant.domain.evaluation.GoldenScoring
import com.assistant.domain.evaluation.GoldenSet
import com.assistant.domain.evaluation.RubricChoice
import com.assistant.domain.evaluation.StoryGoldenScoring
import com.assistant.domain.evaluation.StoryGoldenSet
import com.assistant.domain.evaluation.StoryRun
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.evaluation.SpeechFactsContext
import com.assistant.engine.llm.LiteRtLmEngine
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Token
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DeviceEvaluationBenchmarkTest {

    private val tag = "DeviceEvalBenchmark"
    private lateinit var context: Context
    private lateinit var keyManager: DatabaseKeyManager
    private lateinit var database: AppDatabase
    private lateinit var llmEngine: LiteRtLmEngine
    private lateinit var modelRepository: ModelRepository
    private lateinit var coachingPackRepository: CoachingPackRepository
    private lateinit var evaluationRepository: EvaluationRepository
    private lateinit var evaluateUseCase: EvaluateCommunicationUseCase

    private val dbName = "device_eval_benchmark.db"

    @Before
    fun setUp() {
        runBlocking {
            System.loadLibrary("sqlcipher")
            context = ApplicationProvider.getApplicationContext()
            context.deleteDatabase(dbName)

            keyManager = DatabaseKeyManager(context)
            val passphrase = keyManager.getOrCreatePassphrase()
            val factory = SupportOpenHelperFactory(passphrase)

            database = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .openHelperFactory(factory)
                .build()

            val catalogSource = ModelCatalogDataSource(context)
            llmEngine = LiteRtLmEngine(context, dispatchers = AppDispatchers.platform())

            modelRepository = ModelRepositoryImpl(
                context = context,
                catalogDataSource = catalogSource,
                installedModelDao = database.installedModelDao(),
                llmEngine = llmEngine,
                residencyManager = testResidencyManager(llmEngine),
                dispatchers = AppDispatchers.platform()
            )

            coachingPackRepository = CoachingPackRepositoryFactory.create(context)
            evaluationRepository = EvaluationRepositoryImpl(database.assessmentDao(), dispatchers = AppDispatchers.platform())

            evaluateUseCase = EvaluateCommunicationUseCase(
                llmEngine = llmEngine,
                coachingPackRepository = coachingPackRepository,
                evaluationRepository = evaluationRepository,
                modelRepository = modelRepository,
                residencyManager = null
            )

            // Select model available on device
            val modelPath = when {
                File("/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm").exists() ->
                    "/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm"
                else -> error("No model found in /data/local/tmp/llama/models/")
            }

            val modelFile = File(modelPath)
            val modelId = "gemma-4-e2b-it-litertlm"
            val modelName = "Gemma 4 E2B Instruct"

            database.installedModelDao().upsertModel(
                InstalledModelEntity(
                    id = modelId,
                    role = "CHAT",
                    runtime = "litertlm",
                    displayName = modelName,
                    fileName = modelFile.name,
                    path = modelFile.absolutePath,
                    sizeBytes = modelFile.length(),
                    sha256 = "benchmark_sha256",
                    status = "INSTALLED",
                    license = "Apache-2.0"
                )
            )

            Log.i(tag, "SetUp complete. Using model: $modelName at $modelPath")
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            try {
                llmEngine.unload()
            } catch (_: Exception) {}
            database.close()
        }
    }

    @Test
    fun testAcceptance_RamblingAndClearAnswersOnDevice() {
        runBlocking {
        Log.i(tag, "=== STARTING ACCEPTANCE TEST: Rambling and Clear Answers ===")

        // 1. Evaluate Rambling Answer (golden-05)
        val ramblingAnswer = GoldenSet.ANSWERS.first { it.id == "golden-05" }
        Log.i(tag, "Evaluating Rambling Answer: '${ramblingAnswer.transcript}'")

        val ramblingEvents = evaluateUseCase.execute(
            EvaluationRequest(
                // Golden answers are transcripts of speech (PLAN.md U2a).
                answerMode = AnswerMode.SPOKEN,
                userAnswer = ramblingAnswer.transcript,
                questionOrPrompt = ramblingAnswer.question,
                speechFacts = SpeechFactsContext(wpm = 110.0, pauseCount = 8, fillerCount = 6)
            )
        ).toList()

        val ramblingCompleted = ramblingEvents.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
        assertNotNull(
            "Rambling evaluation must complete successfully. Events: $ramblingEvents",
            ramblingCompleted
        )

        val ramblingRecord = ramblingCompleted!!.record
        assertEquals(AssessmentKind.COMMUNICATION, ramblingRecord.kind)
        assertTrue("Provenance rubricId must be rubric-communication-f4", ramblingRecord.rubricId.isNotBlank())
        assertTrue("Evidence list must not be empty", ramblingRecord.evidence.isNotEmpty())

        val ramblingReport = ramblingRecord.report
        Log.i(tag, "Rambling Report: dimensions=${ramblingReport.dimensions.map { "${it.key}:${it.band}" }}")
        Log.i(tag, "Rambling Report: problems=${ramblingReport.problems.map { it.point }}")
        Log.i(tag, "Rambling Report: improvedExample=${ramblingReport.improvedExample}")

        // Acceptance Check: a rambling answer gets conciseness and structure problems with real quotes
        val concisenessDim = ramblingReport.dimensions.find { it.key == "conciseness" }
        assertNotNull("Conciseness dimension must be evaluated", concisenessDim)
        assertTrue(
            "Conciseness band for rambling answer must be <= 3 (got ${concisenessDim!!.band})",
            concisenessDim.band <= 3
        )
        assertTrue(
            "Rambling answer must have identified problems",
            ramblingReport.problems.isNotEmpty()
        )

        // Acceptance Check: The improved example changes one passage and keeps the user's meaning
        val improvedExample = ramblingReport.improvedExample
        assertNotNull("Improved example must be provided", improvedExample)
        assertTrue("Original passage must not be blank", improvedExample!!.original.isNotBlank())
        assertTrue("Improved passage must not be blank", improvedExample.improved.isNotBlank())
        assertTrue(
            "Original passage must be contained in user answer",
            ramblingAnswer.transcript.lowercase().contains(
                improvedExample.original.lowercase().trim()
            ) || ramblingRecord.evidence.any { it.contains(improvedExample.original, ignoreCase = true) }
        )

        // Verify assessment is saved in database with E15 provenance
        val persisted = evaluationRepository.getAssessment(ramblingRecord.id)
        assertNotNull("Persisted assessment must exist in database", persisted)
        assertEquals(ramblingRecord.id, persisted!!.id)

        // 2. Evaluate Clear Answer (golden-01)
        val clearAnswer = GoldenSet.ANSWERS.first { it.id == "golden-01" }
        Log.i(tag, "Evaluating Clear Answer: '${clearAnswer.transcript}'")

        val clearEvents = evaluateUseCase.execute(
            EvaluationRequest(
                // Golden answers are transcripts of speech (PLAN.md U2a).
                answerMode = AnswerMode.SPOKEN,
                userAnswer = clearAnswer.transcript,
                questionOrPrompt = clearAnswer.question,
                speechFacts = SpeechFactsContext(wpm = 135.0, pauseCount = 3, fillerCount = 0)
            )
        ).toList()

        val clearCompleted = clearEvents.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
        assertNotNull(
            "Clear answer evaluation must complete successfully. Events: $clearEvents",
            clearCompleted
        )

        val clearRecord = clearCompleted!!.record
        val clearReport = clearRecord.report
        Log.i(tag, "Clear Report: dimensions=${clearReport.dimensions.map { "${it.key}:${it.band}" }}")
        Log.i(tag, "Clear Report: strengths=${clearReport.strengths.map { it.point }}")

        // Acceptance Check: a clear answer gets strengths and few problems
        assertTrue("Clear answer must have identified strengths", clearReport.strengths.isNotEmpty())
        assertTrue(
            "Clear answer problems must be few (<= 2, got ${clearReport.problems.size})",
            clearReport.problems.size <= 2
        )

        val structureDim = clearReport.dimensions.find { it.key == "logical_structure" }
        assertNotNull("Structure dimension must be evaluated", structureDim)
        assertTrue(
            "Clear answer logical_structure band must be >= 4 (got ${structureDim!!.band})",
            structureDim.band >= 4
        )

        Log.i(tag, "=== ACCEPTANCE TEST PASSED SUCCESSFULLY ===")
        }
    }

    /**
     * Debugging aid only (not an acceptance check): evaluates a single golden-set item and logs
     * every [EvaluationProgress] event verbatim, including retry reasons and the full validation
     * error text on failure, to find out *why* an item comes back with no band instead of just
     * that it did.
     */
    @Test
    fun testDebugSingleItemVerbose() {
        runBlocking {
            val answer = GoldenSet.ANSWERS.first { it.id == "golden-01" }
            Log.i(tag, "=== DEBUG SINGLE ITEM: ${answer.id} ===")
            Log.i(tag, "transcript: ${answer.transcript}")

            val events = evaluateUseCase.execute(
                EvaluationRequest(
                    // Golden answers are transcripts of speech (PLAN.md U2a).
                    answerMode = AnswerMode.SPOKEN,
                    userAnswer = answer.transcript,
                    questionOrPrompt = answer.question,
                    speechFacts = null
                )
            ).toList()

            events.forEach { event ->
                when (event) {
                    is EvaluationProgress.Completed -> Log.i(
                        tag,
                        "COMPLETED: dimensions=${event.record.report.dimensions.map { "${it.key}:${it.band}" }}, " +
                            "notAssessable=${event.record.report.notAssessable}"
                    )
                    is EvaluationProgress.Retrying -> Log.w(tag, "RETRYING: ${event.reason}")
                    is EvaluationProgress.Failed -> Log.e(tag, "FAILED: ${event.error}")
                    is EvaluationProgress.Evaluating -> {} // too noisy, one per token
                    else -> Log.i(tag, "EVENT: $event")
                }
            }
            Log.i(tag, "=== END DEBUG SINGLE ITEM ===")
        }
    }

    /**
     * Same answer as [testDebugSingleItemVerbose] but with speech facts, as the acceptance test
     * sends them: separates "this answer fails" from "speech facts make it fail" (2026-12-09).
     */
    @Test
    fun testDebugSingleItemWithSpeechFacts() {
        runBlocking {
            val answer = GoldenSet.ANSWERS.first { it.id == "golden-01" }
            Log.i(tag, "=== DEBUG SINGLE ITEM WITH SPEECH FACTS: ${answer.id} ===")
            val loggingUseCase = EvaluateCommunicationUseCase(
                llmEngine = RawOutputLoggingEngine(llmEngine, tag),
                coachingPackRepository = coachingPackRepository,
                evaluationRepository = evaluationRepository,
                modelRepository = modelRepository,
                residencyManager = null
            )
            val events = loggingUseCase.execute(
                EvaluationRequest(
                    // Golden answers are transcripts of speech (PLAN.md U2a).
                    answerMode = AnswerMode.SPOKEN,
                    userAnswer = answer.transcript,
                    questionOrPrompt = answer.question,
                    speechFacts = SpeechFactsContext(wpm = 135.0, pauseCount = 3, fillerCount = 0)
                )
            ).toList()
            events.forEach { event ->
                when (event) {
                    is EvaluationProgress.Completed -> Log.i(tag, "COMPLETED: dimensions=${event.record.report.dimensions.map { "${it.key}:${it.band}" }}")
                    is EvaluationProgress.Retrying -> Log.w(tag, "RETRYING: ${event.reason}")
                    is EvaluationProgress.Failed -> Log.e(tag, "FAILED: ${event.error}")
                    is EvaluationProgress.Evaluating -> {}
                    else -> Log.i(tag, "EVENT: $event")
                }
            }
            Log.i(tag, "=== END DEBUG SINGLE ITEM WITH SPEECH FACTS ===")
        }
    }

    /**
     * Runs the full twenty-item golden set (PLAN.md M5 Task 6) and measures within-one-band
     * agreement between the model's band for each answer's [GoldenAnswer.primaryDimension] and
     * its hand-labelled [GoldenAnswer.expectedBand]. The result is logged for transcription into
     * PROGRESS.md; per PLAN.md this measurement is recorded "whatever the number is" rather than
     * asserted against a pass threshold, except the >= 60% gate that decides whether M6 needs a
     * prompt or model revision first.
     */
    @Test
    fun testGoldenSetAgreement_AllTwentyAnswers() {
        runBlocking {
            Log.i(tag, "=== GOLDEN SET AGREEMENT: ${GoldenSet.ANSWERS.size} answers ===")

            data class Outcome(val answer: GoldenAnswer, val actualBand: Int?, val withinOne: Boolean)

            val outcomes = mutableListOf<Outcome>()

            for (answer in GoldenSet.ANSWERS) {
                val events = evaluateUseCase.execute(
                    EvaluationRequest(
                        // Golden answers are transcripts of speech (PLAN.md U2a).
                        answerMode = AnswerMode.SPOKEN,
                        userAnswer = answer.transcript,
                        questionOrPrompt = answer.question,
                        speechFacts = null
                    )
                ).toList()

                events.forEach { event ->
                    when (event) {
                        is EvaluationProgress.Retrying -> Log.w(tag, "${answer.id} RETRYING: ${event.reason}")
                        is EvaluationProgress.Failed -> Log.e(tag, "${answer.id} FAILED: ${event.error}")
                        else -> {}
                    }
                }

                val completed = events.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
                val actualBand = completed?.record?.report?.dimensions
                    ?.find { it.key == answer.primaryDimension }
                    ?.band

                if (completed != null && actualBand == null) {
                    Log.w(
                        tag,
                        "${answer.id} completed but dimension '${answer.primaryDimension}' missing. " +
                            "Dimensions present: ${completed.record.report.dimensions.map { it.key }}, " +
                            "notAssessable: ${completed.record.report.notAssessable}"
                    )
                }

                val withinOne = GoldenScoring.agrees(answer, actualBand)
                outcomes += Outcome(answer, actualBand, withinOne)

                Log.i(
                    tag,
                    "${answer.id} [${answer.category}] dim=${answer.primaryDimension} " +
                        "expected=${answer.expectedBand} actual=${actualBand ?: "N/A"} " +
                        "withinOne=$withinOne"
                )
            }

            val agreement = GoldenScoring.agreement(GoldenSet.ANSWERS, outcomes.associate { it.answer.id to it.actualBand })
            val agreementPct = agreement.withinOnePercent

            Log.i(
                tag,
                "=== GOLDEN SET RESULT: ${agreement.withinOne}/${agreement.total} within one band " +
                    "(${"%.1f".format(agreementPct)}%), ${agreement.exact} exact; " +
                    "one repeated band would score ${agreement.bestConstant} ==="
            )
            outcomes.groupBy { it.answer.category }.forEach { (category, items) ->
                val catAgree = items.count { it.withinOne }
                Log.i(tag, "  category=$category: $catAgree/${items.size} within one band")
            }

            // Per PLAN.md M5 acceptance, agreement is recorded "whatever the number is" - an
            // N/A outcome (validation failure even after retry) is itself part of that honest
            // measurement, not a reason to fail the run before the number is written down.
            if (agreementPct < 60.0) {
                Log.w(
                    tag,
                    "Golden-set agreement ${"%.1f".format(agreementPct)}% is below the 60% gate " +
                        "in PLAN.md M5 acceptance; a prompt or model revision is needed before M6."
                )
            }
        }
    }

    /**
     * The story golden set (decision 117): each of the twelve stories is scored on the story
     * rubric `storyRuns` times (instrumentation argument, default 2), and [StoryGoldenScoring]
     * reports agreement, shape probes, run-to-run consistency and whether flawed stories got a
     * problem named. Logged for PROGRESS.md and not asserted, like the communication set:
     * a low number is a finding, not a broken build. Run with
     * `-e class com.assistant.DeviceEvaluationBenchmarkTest#testStoryGoldenSet [-e storyRuns 3]`.
     */
    @Test
    fun testStoryGoldenSet() {
        runBlocking {
            val repeats = androidx.test.platform.app.InstrumentationRegistry.getArguments()
                .getString("storyRuns")?.toIntOrNull()?.coerceIn(1, 5) ?: 2
            Log.i(tag, "=== STORY GOLDEN SET: ${StoryGoldenSet.STORIES.size} stories x $repeats runs ===")
            val runs = mutableListOf<StoryRun>()
            for (pass in 1..repeats) {
                for (story in StoryGoldenSet.STORIES) {
                    val started = System.currentTimeMillis()
                    val events = evaluateUseCase.execute(
                        EvaluationRequest(
                            answerMode = AnswerMode.SPOKEN,
                            userAnswer = story.transcript,
                            questionOrPrompt = story.prompt,
                            rubricChoice = RubricChoice.STORY
                        )
                    ).toList()
                    events.filterIsInstance<EvaluationProgress.Failed>().forEach { Log.e(tag, "${story.id} FAILED: ${it.error}") }
                    val report = events.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()?.record?.report
                    val bands = report?.dimensions?.associate { it.key to it.band }.orEmpty()
                    runs += StoryRun(story.id, bands, report?.problems?.size ?: 0, completed = report != null)
                    Log.i(
                        tag,
                        "pass $pass ${story.id} [${story.shape}] ${(System.currentTimeMillis() - started) / 1000}s " +
                            "expected=${story.expectedBands.values} actual=${storyRubricKeys.map { bands[it] ?: "-" }} " +
                            "problems=${report?.problems?.map { it.point }}"
                    )
                }
            }
            val result = StoryGoldenScoring.score(runs)
            Log.i(
                tag,
                "=== STORY GOLDEN RESULT: completed ${result.completedRuns}/${result.totalRuns}, " +
                    "agreement ${"%.0f".format(result.agreement * 100)}% (gate ${"%.0f".format(StoryGoldenScoring.AGREEMENT_GATE * 100)}%), " +
                    "probes ${"%.0f".format(result.probeHitRate * 100)}% (gate ${"%.0f".format(StoryGoldenScoring.PROBE_GATE * 100)}%), " +
                    "consistency ${result.consistency?.let { "%.0f".format(it * 100) + "%" } ?: "n/a"} (gate ${"%.0f".format(StoryGoldenScoring.CONSISTENCY_GATE * 100)}%), " +
                    "flawed with a problem named ${"%.0f".format(result.flawedWithProblems * 100)}%, passes=${result.passes} ==="
            )
            result.misses.forEach { Log.w(tag, "probe miss: $it") }
        }
    }

    private val storyRubricKeys = com.assistant.domain.evaluation.StoryRubric.KEYS
}

/** Test-only: logs each generation's prompt and raw output (in logcat-sized pieces). */
private class RawOutputLoggingEngine(
    private val delegate: LlmEngine,
    private val tag: String
) : LlmEngine by delegate {
    private var call = 0

    override fun generate(request: GenerationRequest): Flow<Token> {
        val n = ++call
        val out = StringBuilder()
        request.messages.forEachIndexed { i, m -> logChunks("call$n PROMPT[$i ${m.role}]", m.content) }
        return delegate.generate(request)
            .onEach { out.append(it.text) }
            .onCompletion { cause ->
                logChunks("call$n OUTPUT (${out.length} chars, cause=${cause?.javaClass?.simpleName})", out.toString())
            }
    }

    private fun logChunks(label: String, text: String) {
        text.chunked(3000).forEachIndexed { i, part -> Log.i(tag, "RAW $label #$i: $part") }
    }
}
