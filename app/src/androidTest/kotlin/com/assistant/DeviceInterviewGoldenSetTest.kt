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
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluateInterviewContentUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.EvaluationRequest
import com.assistant.domain.evaluation.InterviewContentEvaluationRequest
import com.assistant.domain.evaluation.InterviewGoldenAnswer
import com.assistant.domain.evaluation.InterviewGoldenSet
import com.assistant.domain.model.ModelRepository
import com.assistant.engine.llm.LiteRtLmEngine
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * M6 Task 9 device harness, modeled directly on [DeviceEvaluationBenchmarkTest]'s
 * `testGoldenSetAgreement_AllTwentyAnswers`. Runs the 20-item [InterviewGoldenSet] through both
 * interview evaluation calls (Call A content, Call B communication) and measures within-one-band
 * agreement against the hand-labelled expected bands, per PLAN.md M6 acceptance: "A fluent but
 * wrong answer gets low correctness and adequate communication, measured on the golden set; the
 * rate is recorded." The two calls are deliberately kept separate (never fed each other's
 * context), matching [EvaluateInterviewContentUseCase]'s own isolation guarantee (F7.9/P4).
 */
@RunWith(AndroidJUnit4::class)
class DeviceInterviewGoldenSetTest {

    private val tag = "DeviceInterviewGolden"
    private lateinit var context: Context
    private lateinit var keyManager: DatabaseKeyManager
    private lateinit var database: AppDatabase
    private lateinit var llmEngine: LiteRtLmEngine
    private lateinit var modelRepository: ModelRepository
    private lateinit var coachingPackRepository: CoachingPackRepository
    private lateinit var evaluationRepository: EvaluationRepository
    private lateinit var contentUseCase: EvaluateInterviewContentUseCase
    private lateinit var communicationUseCase: EvaluateCommunicationUseCase

    private val dbName = "device_interview_golden_benchmark.db"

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

            val catalogSource = com.assistant.data.models.catalog.ModelCatalogDataSource(context)
            llmEngine = LiteRtLmEngine(context, dispatchers = AppDispatchers.platform())

            modelRepository = com.assistant.data.models.repository.ModelRepositoryImpl(
                context = context,
                catalogDataSource = catalogSource,
                installedModelDao = database.installedModelDao(),
                llmEngine = llmEngine,
                residencyManager = testResidencyManager(llmEngine),
                dispatchers = AppDispatchers.platform()
            )

            coachingPackRepository = CoachingPackRepositoryFactory.create(context)
            evaluationRepository = EvaluationRepositoryImpl(database.assessmentDao(), dispatchers = AppDispatchers.platform())

            contentUseCase = EvaluateInterviewContentUseCase(
                llmEngine = llmEngine,
                evaluationRepository = evaluationRepository,
                modelRepository = modelRepository,
                residencyManager = null
            )

            communicationUseCase = EvaluateCommunicationUseCase(
                llmEngine = llmEngine,
                coachingPackRepository = coachingPackRepository,
                evaluationRepository = evaluationRepository,
                modelRepository = modelRepository,
                residencyManager = null
            )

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

    /**
     * Runs all 20 [InterviewGoldenSet] answers through Call A (content, against
     * `technical_correctness`) and Call B (communication, against the better of `clarity` /
     * `logical_structure`), and logs within-one-band agreement for each, plus the combined
     * "content and communication pulled in the expected opposite directions" rate that PLAN.md's
     * M6 acceptance check actually asks for. Agreement is recorded, not gated, matching M5 Task 6.
     */
    @Test
    fun testInterviewGoldenSetAgreement_AllTwentyAnswers() {
        runBlocking {
            Log.i(tag, "=== INTERVIEW GOLDEN SET AGREEMENT: ${InterviewGoldenSet.ANSWERS.size} answers ===")

            data class Outcome(
                val answer: InterviewGoldenAnswer,
                val actualContentBand: Int?,
                val actualCommunicationBand: Int?,
                val contentWithinOne: Boolean,
                val communicationWithinOne: Boolean
            )

            val outcomes = mutableListOf<Outcome>()

            for (answer in InterviewGoldenSet.ANSWERS) {
                val contentEvents = contentUseCase.execute(
                    InterviewContentEvaluationRequest(
                        question = answer.question,
                        answer = answer.transcript,
                        pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK
                    )
                ).toList()
                contentEvents.forEach { event ->
                    when (event) {
                        is EvaluationProgress.Retrying -> Log.w(tag, "${answer.id} content RETRYING: ${event.reason}")
                        is EvaluationProgress.Failed -> Log.e(tag, "${answer.id} content FAILED: ${event.error}")
                        else -> {}
                    }
                }
                val contentCompleted = contentEvents.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
                val actualContentBand = contentCompleted?.record?.report?.dimensions
                    ?.find { it.key == "technical_correctness" }
                    ?.band

                val commEvents = communicationUseCase.execute(
                    EvaluationRequest(
                        userAnswer = answer.transcript,
                        questionOrPrompt = answer.question,
                        speechFacts = null
                    )
                ).toList()
                commEvents.forEach { event ->
                    when (event) {
                        is EvaluationProgress.Retrying -> Log.w(tag, "${answer.id} communication RETRYING: ${event.reason}")
                        is EvaluationProgress.Failed -> Log.e(tag, "${answer.id} communication FAILED: ${event.error}")
                        else -> {}
                    }
                }
                val commCompleted = commEvents.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
                val communicationDims = commCompleted?.record?.report?.dimensions
                    ?.filter { it.key == "clarity" || it.key == "logical_structure" }
                    .orEmpty()
                val actualCommunicationBand = if (communicationDims.isNotEmpty()) {
                    communicationDims.maxOf { it.band }
                } else null

                val contentWithinOne = actualContentBand != null &&
                    abs(actualContentBand - answer.expectedContentBand) <= 1
                val communicationWithinOne = actualCommunicationBand != null &&
                    abs(actualCommunicationBand - answer.expectedCommunicationBand) <= 1

                outcomes += Outcome(answer, actualContentBand, actualCommunicationBand, contentWithinOne, communicationWithinOne)

                val itemLog = "${answer.id} [${answer.category}] " +
                    "content expected=${answer.expectedContentBand} actual=${actualContentBand ?: "N/A"} withinOne=$contentWithinOne | " +
                    "communication expected=${answer.expectedCommunicationBand} actual=${actualCommunicationBand ?: "N/A"} withinOne=$communicationWithinOne"
                Log.i(tag, itemLog)
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendStatus(
                    0,
                    android.os.Bundle().apply {
                        putString(android.app.Instrumentation.REPORT_KEY_STREAMRESULT, "\n$itemLog\n")
                    }
                )
            }

            val contentAgreeing = outcomes.count { it.contentWithinOne }
            val communicationAgreeing = outcomes.count { it.communicationWithinOne }
            val bothAgreeing = outcomes.count { it.contentWithinOne && it.communicationWithinOne }
            val contentPct = 100.0 * contentAgreeing / outcomes.size
            val communicationPct = 100.0 * communicationAgreeing / outcomes.size
            val bothPct = 100.0 * bothAgreeing / outcomes.size

            val summaryLog = "=== INTERVIEW GOLDEN SET RESULT: content $contentAgreeing/${outcomes.size} (${"%.1f".format(contentPct)}%), " +
                "communication $communicationAgreeing/${outcomes.size} (${"%.1f".format(communicationPct)}%), " +
                "both-within-one $bothAgreeing/${outcomes.size} (${"%.1f".format(bothPct)}%) ==="
            Log.i(tag, summaryLog)
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendStatus(
                0,
                android.os.Bundle().apply {
                    putString(android.app.Instrumentation.REPORT_KEY_STREAMRESULT, "\n$summaryLog\n")
                }
            )
            outcomes.groupBy { it.answer.category }.forEach { (category, items) ->
                val catContent = items.count { it.contentWithinOne }
                val catComm = items.count { it.communicationWithinOne }
                Log.i(tag, "  category=$category: content $catContent/${items.size}, communication $catComm/${items.size}")
            }

            // Per PLAN.md M5 acceptance (reused here for M6 Task 9), agreement is recorded
            // "whatever the number is" - an N/A outcome (validation failure even after retry)
            // is itself part of that honest measurement, not a reason to fail the run before
            // the number is written down.
            if (contentPct < 60.0 || communicationPct < 60.0) {
                Log.w(
                    tag,
                    "Interview golden-set agreement below the 60% gate used for M5 (content ${"%.1f".format(contentPct)}%, " +
                        "communication ${"%.1f".format(communicationPct)}%) - a prompt or model revision may be needed."
                )
            }
        }
    }

    /**
     * Debug-only spot check for the content-evaluation halo-effect fix (prompt v1.3.0): runs
     * content evaluation alone (skips communication, which already clears the gate) on one item
     * from each category - `ig-01` (wrong_but_fluent, expects band 1) and `ig-11`
     * (correct_but_clumsy, expects band 5) - the two items whose first-run result most clearly
     * showed the model scoring by fluency instead of correctness. Cheap way to check the prompt
     * fix is heading in the right direction before committing to a full 20-item, ~2h rerun.
     */
    @Test
    fun testDebugContentHaloCheck() {
        runBlocking {
            val targets = InterviewGoldenSet.ANSWERS.filter { it.id == "ig-01" || it.id == "ig-11" }
            for (answer in targets) {
                Log.i(tag, "=== ${answer.id} [${answer.category}] expectedContentBand=${answer.expectedContentBand} ===")
                val events = contentUseCase.execute(
                    InterviewContentEvaluationRequest(
                        question = answer.question,
                        answer = answer.transcript,
                        pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK
                    )
                ).toList()
                events.filter { it !is EvaluationProgress.Evaluating }.forEach { event ->
                    Log.i(tag, "${answer.id} event: $event")
                }
                val completed = events.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
                val dimScore = completed?.record?.report?.dimensions?.find { it.key == "technical_correctness" }
                val actualBand = dimScore?.band
                val summaryLine = "${answer.id} RESULT: expected=${answer.expectedContentBand} actual=${actualBand ?: "N/A"} | rationale=${dimScore?.rationale}"
                Log.i(tag, summaryLine)
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendStatus(
                    0,
                    android.os.Bundle().apply {
                        putString(android.app.Instrumentation.REPORT_KEY_STREAMRESULT, "\n$summaryLine\n")
                    }
                )
            }
        }
    }
}
