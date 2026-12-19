package com.assistant.domain.baseline

import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.common.DomainResult
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoadBaselineUseCaseTest {

    private val assessment = AssessmentRecord(
        id = "x", turnId = "t", kind = AssessmentKind.COMMUNICATION, rubricId = "r", rubricVersion = "1", packId = "p",
        packVersion = "1", promptVersion = "1", modelId = "m", samplingParameters = "{}", evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(listOf(DimensionScore("grammar", 2))), createdAtMs = 1
    )

    private val recordings = object : RecordingRepository {
        override suspend fun saveRecording(recording: RecordingItem, words: List<AsrWord>, report: SpeechReport, asrModelId: String, sessionId: String?) = error("unused")
        override suspend fun getRecording(id: String): RecordingItem? = null
        override fun observeAllRecordings(): Flow<List<RecordingItem>> = flowOf(emptyList())
        override suspend fun getAllRecordings() = emptyList<RecordingItem>()
        override suspend fun getTranscriptWords(recordingId: String) = emptyList<AsrWord>()
        override suspend fun getSpeechReport(recordingId: String): SpeechReport? = null
        override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = flowOf(null)
        override suspend fun deleteRecording(id: String) = Unit
        override suspend fun deleteAllRecordings() = Unit
        override suspend fun enforceRetentionPolicy(currentTimeMs: Long) = 0
    }
    private val evaluations = object : EvaluationRepository {
        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun getAssessment(id: String): AssessmentRecord? = null
        override suspend fun getAssessmentsForRecording(recordingId: String) = listOf(assessment)
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(listOf(assessment))
        override fun observeAssessedRecordingIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
        override suspend fun getAssessmentsForTurn(turnId: String) = emptyList<AssessmentRecord>()
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }
    private val useCase = LoadBaselineUseCase(recordings, evaluations)

    private fun attemptsFor(tasks: List<BaselineTask>) = tasks.mapIndexed { i, t ->
        ExerciseAttempt("a$i", t.id, PracticeSessions.sessionIdFor("rec$i"), 1000L + i)
    }

    @Test
    fun withoutAFinishedRoundThereIsNoReport() = runTest {
        val state = useCase.load(attemptsFor(BaselineTasks.ALL.take(3)))
        assertNull(state.report)
        assertEquals(3, state.progress.doneCount)
    }

    @Test
    fun aFinishedRoundIsReadFromItsRecordingsAndAssessments() = runTest {
        val state = useCase.load(attemptsFor(BaselineTasks.ALL))

        val report = state.report!!
        assertEquals(5, report.tasksEvaluated)
        assertEquals(0, report.recordingsMeasured)
        assertEquals(listOf("grammar"), report.aiJudged.map { it.dimensionKey })
    }

    @Test
    fun theTasksShowTheRoundUnderWayWithWhatIsStored() = runTest {
        val state = useCase.load(attemptsFor(BaselineTasks.ALL.take(2)))
        assertEquals(BaselineTasks.ALL.map { it.id }, state.tasks.map { it.task.id })
        assertEquals(listOf(true, true, false, false, false), state.tasks.map { it.done })
        assertEquals("rec0", state.tasks[0].recordingId)
        assertEquals(true, state.tasks[0].evaluated)
        assertEquals(false, state.tasks[0].analysed)
        assertNull(state.tasks[4].recordingId)
    }

    @Test
    fun afterAFinishedRoundTheTasksShowThatRoundAndARepeatKeepsTheOldReport() = runTest {
        val finished = attemptsFor(BaselineTasks.ALL)
        assertEquals(List(5) { true }, useCase.load(finished).tasks.map { it.done })

        val repeating = finished + ExerciseAttempt("r0", BaselineTasks.ALL[0].id, PracticeSessions.sessionIdFor("new0"), 99_000L)
        val state = useCase.load(repeating)
        assertEquals(listOf(true, false, false, false, false), state.tasks.map { it.done })
        assertEquals("new0", state.tasks[0].recordingId)
        assertEquals(1004L, state.report!!.completedAt)
    }
}
