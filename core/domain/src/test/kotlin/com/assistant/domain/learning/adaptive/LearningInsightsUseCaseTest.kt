package com.assistant.domain.learning.adaptive

import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.interview.InterviewDifficulty
import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.interview.InterviewQuestionRecord
import com.assistant.domain.interview.InterviewState
import com.assistant.domain.learning.FakeLearningRepository
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillIntake
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionOrchestratorTest
import com.assistant.domain.session.SessionType
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningInsightsUseCaseTest {

    private val learning = FakeLearningRepository()
    private val sessions = SessionOrchestratorTest.FakeSessionRepository()
    private val assessments = mutableMapOf<String, AssessmentRecord>()

    private val evaluations = object : EvaluationRepository {
        override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> {
            assessments[record.id] = record; return DomainResult.Success(Unit)
        }
        override suspend fun getAssessment(id: String) = assessments[id]
        override suspend fun getAssessmentsForRecording(recordingId: String) = emptyList<AssessmentRecord>()
        override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
        override suspend fun getAssessmentsForTurn(turnId: String) = assessments.values.filter { it.turnId == turnId }
        override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
        override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
    }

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

    private val useCase = LearningInsightsUseCase(learning, sessions, evaluations, recordings, SkillIntake(learning))
    private val json = Json

    private fun content(id: String, band: Int) = AssessmentRecord(
        id = id, turnId = "t-$id", kind = AssessmentKind.CONTENT,
        rubricId = "r", rubricVersion = "1", packId = "p", packVersion = "1", promptVersion = "1",
        modelId = "m", samplingParameters = "{}", evidence = emptyList(), confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(dimensions = listOf(DimensionScore("depth", band, listOf("q"))), notAssessable = emptyList()),
        createdAtMs = 1000L
    )

    private suspend fun interview(id: String, topic: String, vararg answers: Pair<Int, InterviewDifficulty?>) {
        val questions = answers.mapIndexed { i, (band, difficulty) ->
            val a = content("$id-a$i", band)
            assessments[a.id] = a
            InterviewQuestionRecord(index = i, questionText = "Q$i", questionTurnId = "q$i", contentAssessmentId = a.id, difficulty = difficulty)
        }
        val state = InterviewState(mode = InterviewMode.TECHNICAL, topic = topic, packId = "p", packVersion = "1", questions = questions)
        sessions.saveSession(Session(id, SessionType.INTERVIEW, "technical", stateJson = json.encodeToString(InterviewState.serializer(), state)))
    }

    @Test
    fun backfillAddsOneTopicObservationPerAnswerOnlyOnce() = runTest {
        interview("i1", "Databases", 2 to null, 2 to null)
        interview("i2", "databases!", 2 to null)

        assertEquals(3, useCase.backfillTopics())
        assertEquals(0, useCase.backfillTopics())

        val topic = learning.skills.value.getValue("topic:databases")
        assertEquals(SkillCategory.TOPIC_KNOWLEDGE, topic.category)
        assertEquals("Databases", topic.name)
        assertEquals(3, learning.observations.count { it.skillId == "topic:databases" })
        // Two sessions, three answers: established and weak, so Insights lists it.
        assertEquals(listOf("topic:databases"), useCase.load(PracticeActivityCatalog.ALL).weakTopics.map { it.id })
    }

    @Test
    fun difficultyRangeUsesOnlyAnswersWithARecordedDifficulty() = runTest {
        interview("i1", "Go", 4 to InterviewDifficulty.HARD, 4 to InterviewDifficulty.HARD, 5 to null)
        interview("i2", "Go", 3 to InterviewDifficulty.HARD)

        val range = useCase.load(PracticeActivityCatalog.ALL).difficultyRange
        assertEquals(InterviewDifficulty.HARD, range.highestHolding)
        assertEquals(3, range.byDifficulty.getValue(InterviewDifficulty.HARD).answers)
        assertTrue(InterviewDifficulty.MEDIUM !in range.byDifficulty)
    }

    @Test
    fun intakeWithATopicRecordsTheTopicSkillWithoutAReviewCard() = runTest {
        SkillIntake(learning).record(content("a1", 1), "s1", emptyMap(), topic = "Caching")
        assertEquals(1, learning.observations.count { it.skillId == "topic:caching" })
        assertTrue(learning.cards.value.values.none { it.skillId.startsWith("topic:") })
    }

    @Test
    fun answersAreFoundByTheirQuestionTurnAsTheAppStoresThem() = runTest {
        // The app saves content assessments against the question's last turn and never sets
        // contentAssessmentId (found 2026-12-08); the back-fill must still find them.
        val a = content("i1-a0", 2).copy(turnId = "q-last")
        assessments[a.id] = a
        val state = InterviewState(
            mode = InterviewMode.TECHNICAL, topic = "Queues", packId = "p", packVersion = "1",
            questions = listOf(InterviewQuestionRecord(index = 0, questionText = "Q", questionTurnId = "q-last", difficulty = InterviewDifficulty.EASY))
        )
        sessions.saveSession(Session("i1", SessionType.INTERVIEW, "technical", stateJson = json.encodeToString(InterviewState.serializer(), state)))

        assertEquals(1, useCase.backfillTopics())
        assertEquals(1, useCase.load(PracticeActivityCatalog.ALL).difficultyRange.byDifficulty.getValue(InterviewDifficulty.EASY).answers)
    }
}
