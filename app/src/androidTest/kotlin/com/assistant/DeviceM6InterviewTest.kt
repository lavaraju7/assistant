package com.assistant

import com.assistant.domain.common.AppDispatchers
import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.entity.InstalledModelEntity
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.data.evaluation.EvaluationRepositoryImpl
import com.assistant.data.session.SessionRepositoryImpl
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.EvaluateInterviewContentUseCase
import com.assistant.domain.evaluation.EvaluationProgress
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.evaluation.InterviewContentEvaluationRequest
import com.assistant.domain.common.BehaviouralFramework
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.interview.InterviewEngine
import com.assistant.domain.interview.InterviewQuestionGenerator
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.session.SessionRepository
import com.assistant.engine.llm.LiteRtLmEngine
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Verifies the two remaining M6 acceptance checks on physical hardware:
 * 1. Behavioural interview with STAR identifies a missing Result.
 * 2. Challenge mode produces a counter-question to a stated assumption.
 */
@RunWith(AndroidJUnit4::class)
class DeviceM6InterviewTest {

    private val tag = "DeviceM6Interview"
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var llmEngine: LiteRtLmEngine
    private lateinit var modelRepository: ModelRepository
    private lateinit var sessionRepository: SessionRepository
    private lateinit var evaluationRepository: EvaluationRepository
    private lateinit var interviewEngine: InterviewEngine
    private lateinit var contentUseCase: EvaluateInterviewContentUseCase

    private val dbName = "device_m6_interview.db"

    @Before
    fun setUp() {
        runBlocking {
            System.loadLibrary("sqlcipher")
            context = ApplicationProvider.getApplicationContext()
            context.deleteDatabase(dbName)

            val keyManager = DatabaseKeyManager(context)
            val factory = SupportOpenHelperFactory(keyManager.getOrCreatePassphrase())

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
            sessionRepository = SessionRepositoryImpl(database.sessionDao(), database.turnDao())
            evaluationRepository = EvaluationRepositoryImpl(database.assessmentDao(), dispatchers = AppDispatchers.platform())

            interviewEngine = InterviewEngine(
                sessionRepository = sessionRepository,
                modelRepository = modelRepository,
                generator = InterviewQuestionGenerator(llmEngine)
            )

            contentUseCase = EvaluateInterviewContentUseCase(
                llmEngine = llmEngine,
                evaluationRepository = evaluationRepository,
                modelRepository = modelRepository,
                residencyManager = null
            )

            val modelPath = "/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm"
            val modelFile = File(modelPath)
            assertTrue("Model missing at $modelPath", modelFile.exists())

            database.installedModelDao().upsertModel(
                InstalledModelEntity(
                    id = "gemma-4-e2b-it-litertlm",
                    role = "CHAT",
                    runtime = "litertlm",
                    displayName = "Gemma 4 E2B Instruct",
                    fileName = modelFile.name,
                    path = modelFile.absolutePath,
                    sizeBytes = modelFile.length(),
                    sha256 = "benchmark_sha256",
                    status = "INSTALLED",
                    license = "Apache-2.0"
                )
            )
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

    private fun reportStatus(msg: String) {
        Log.i(tag, msg)
        InstrumentationRegistry.getInstrumentation().sendStatus(
            0,
            Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n$msg\n") }
        )
    }

    @Test
    fun testBehavioralStarIdentifiesMissingResult() {
        runBlocking {
            val startResult = interviewEngine.start(
                mode = InterviewMode.BEHAVIOURAL,
                topic = "Conflict resolution and cross-team alignment",
                pack = BuiltInPacks.LEADERSHIP_COMMUNICATION_PACK,
                difficulty = InterviewDifficulty.MEDIUM,
                challengeModeEnabled = false,
                useLibrary = false,
                framework = BehaviouralFramework.STAR,
                targetQuestionCount = 2
            )
            assertTrue("Start failed: $startResult", startResult is DomainResult.Success)
            val snap1 = (startResult as DomainResult.Success).data
            val q1 = snap1.state.currentQuestion!!
            reportStatus("STAR Q1: ${q1.questionText}")

            // Answer gives Situation, Task, Action, and explicitly omits any Result/outcome.
            val answerWithoutResult = "At my previous company, the mobile and backend teams disagreed on the authentication token format right before a major release. As the tech lead, my task was to resolve the disagreement before code freeze. I organized a 60-minute design workshop, listed both teams' constraints on a whiteboard, and drafted a unified versioned schema."

            val submitResult = interviewEngine.submitAnswer(
                sessionId = snap1.session.id,
                pack = BuiltInPacks.LEADERSHIP_COMMUNICATION_PACK,
                answerText = answerWithoutResult
            )
            assertTrue("Submit failed: $submitResult", submitResult is DomainResult.Success)
            val snap2 = (submitResult as DomainResult.Success).data
            val followUpOrNext = snap2.state.currentQuestion!!
            reportStatus("STAR Follow-up (followUpCount=${followUpOrNext.followUpCount}): ${followUpOrNext.questionText}")

            // Also run STAR content evaluation to verify missing Result is flagged in outcome_and_impact / problems.
            val evalEvents = contentUseCase.execute(
                InterviewContentEvaluationRequest(
                    question = q1.originalQuestionText,
                    answer = answerWithoutResult,
                    pack = BuiltInPacks.LEADERSHIP_COMMUNICATION_PACK
                )
            ).toList()
            val completed = evalEvents.filterIsInstance<EvaluationProgress.Completed>().firstOrNull()
            assertNotNull("Content evaluation did not complete: $evalEvents", completed)

            val report = completed!!.record.report
            val outcomeDim = report.dimensions.find { it.key == "outcome_and_impact" }
            val outcomeInNotAssessable = "outcome_and_impact" in report.notAssessable
            val problemsText = report.problems.joinToString(" | ") { "${it.point}: ${it.impact}" }
            reportStatus("STAR Eval: outcomeDim=$outcomeDim, notAssessable=$outcomeInNotAssessable, problems=$problemsText")

            val resultFlaggedInFollowUp = followUpOrNext.followUpCount > 0 &&
                (followUpOrNext.questionText.contains("result", ignoreCase = true) ||
                    followUpOrNext.questionText.contains("outcome", ignoreCase = true) ||
                    followUpOrNext.questionText.contains("impact", ignoreCase = true) ||
                    followUpOrNext.questionText.contains("happen", ignoreCase = true))

            val resultFlaggedInEval = (outcomeDim != null && outcomeDim.band <= 2) ||
                outcomeInNotAssessable ||
                problemsText.contains("result", ignoreCase = true) ||
                problemsText.contains("outcome", ignoreCase = true) ||
                problemsText.contains("impact", ignoreCase = true)

            assertTrue(
                "Expected missing STAR Result to be identified in follow-up or evaluation",
                resultFlaggedInFollowUp || resultFlaggedInEval
            )
        }
    }

    @Test
    fun testChallengeModeProducesCounterQuestionToAssumption() {
        runBlocking {
            val startResult = interviewEngine.start(
                mode = InterviewMode.TECHNICAL,
                topic = "System Scalability and Database Architecture",
                pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK,
                difficulty = InterviewDifficulty.MEDIUM,
                challengeModeEnabled = true,
                useLibrary = false,
                framework = null,
                targetQuestionCount = 2
            )
            assertTrue("Start failed: $startResult", startResult is DomainResult.Success)
            val snap1 = (startResult as DomainResult.Success).data
            val q1 = snap1.state.currentQuestion!!
            reportStatus("Challenge Q1: ${q1.questionText}")

            // Answer states an explicit, challengeable assumption.
            val answerWithAssumption = "To handle 100,000 concurrent writes per second, I will assume a single unsharded PostgreSQL instance on one machine is completely sufficient without any caching or read replicas, because vertical scaling has no practical limits."

            val submitResult = interviewEngine.submitAnswer(
                sessionId = snap1.session.id,
                pack = BuiltInPacks.TECHNICAL_INTERVIEW_PACK,
                answerText = answerWithAssumption
            )
            assertTrue("Submit failed: $submitResult", submitResult is DomainResult.Success)
            val snap2 = (submitResult as DomainResult.Success).data
            val qAfter = snap2.state.currentQuestion!!
            reportStatus("Challenge Mode Response (challengeUsed=${qAfter.challengeUsed}, followUpCount=${qAfter.followUpCount}): ${qAfter.questionText}")

            assertTrue(
                "Expected Challenge mode to produce a counter-question (challengeUsed or followUpCount > 0)",
                qAfter.challengeUsed || qAfter.followUpCount > 0
            )
            assertTrue(
                "Counter-question should end with '?' or probe the assumption",
                qAfter.questionText.contains("?")
            )
        }
    }
}
