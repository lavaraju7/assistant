package com.assistant.domain.story

import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.AcousticMetrics
import com.assistant.domain.speech.metrics.FluencyMetrics
import com.assistant.domain.speech.metrics.LoudnessMetrics
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.domain.speech.metrics.PaceMetrics
import com.assistant.domain.speech.metrics.PauseMetrics
import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTellingsTest {

    private fun speech(durationSec: Double, wpm: Double, fillersPer100: Double, pausesPerMin: Double) = SpeechReport(
        pace = Measured(PaceMetrics(durationSec, durationSec - 5, 100, wpm, wpm + 10, emptyList(), 0.1, wpm, wpm, 1.0), MetricConfidence.HIGH),
        pauses = Measured(PauseMetrics(3, 400.0, 900, pausesPerMin, 0.1, 2, 1, 0, emptyList()), MetricConfidence.HIGH),
        fluency = Measured(FluencyMetrics(2, 0, 0, 0, 2.0, fillersPer100, emptyList()), MetricConfidence.HIGH),
        acoustics = Measured(AcousticMetrics(null, LoudnessMetrics(-20.0, 3.0, -35.0, -12.0), 200.0, 0.3, emptyList()), MetricConfidence.HIGH),
        observations = emptyList(), positives = emptyList(), improvementAreas = emptyList()
    )

    private fun assessment(bands: Map<String, Int>) = AssessmentRecord(
        id = "as", turnId = "t", kind = AssessmentKind.COMMUNICATION, rubricId = "r", rubricVersion = "1", packId = "p",
        packVersion = "1", promptVersion = "1", modelId = "m", samplingParameters = "{}", evidence = emptyList(),
        confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(bands.map { (k, b) -> DimensionScore(k, b) }), createdAtMs = 1
    )

    private fun telling(at: Long, facts: TellingFacts?, ai: TellingAiBands? = null) =
        StoryTelling("a$at", "story_tell_moment", at, "rec$at", facts, ai)

    private fun facts(durationSec: Double, wpm: Double, fillers: Double, pauses: Double) =
        TellingFacts.from(speech(durationSec, wpm, fillers, pauses))

    @Test
    fun onlyThisStorysAttemptsAreTellingsOldestFirst() {
        val attempts = listOf(
            ExerciseAttempt("b", "story_turn", completedAt = 30, storyId = "s1"),
            ExerciseAttempt("x", "explain_60s", completedAt = 20),
            ExerciseAttempt("a", "story_tell_moment", completedAt = 10, storyId = "s1"),
            ExerciseAttempt("c", "story_tell_moment", completedAt = 15, storyId = "s2")
        )
        assertEquals(listOf("a", "b"), StoryTellings.attemptsFor("s1", attempts).map { it.id })
    }

    @Test
    fun oneTellingHasNothingToCompare() {
        assertNull(StoryTellings.compare(listOf(telling(1, facts(90.0, 140.0, 4.0, 6.0)))))
    }

    @Test
    fun twoTellingsAreShownSideBySideButNeverCalledAChange() {
        val comparison = StoryTellings.compare(
            listOf(telling(2, facts(60.0, 150.0, 1.0, 4.0)), telling(1, facts(120.0, 120.0, 6.0, 8.0)))
        )!!
        assertEquals(1L, comparison.first.completedAt)
        assertEquals(2L, comparison.latest.completedAt)
        assertFalse(comparison.canShowChange)
        assertTrue(comparison.changes.isEmpty())
    }

    @Test
    fun fromThreeTellingsFirstAndLatestAreComparedWithSmallDifferencesCalledTheSame() {
        val comparison = StoryTellings.compare(
            listOf(
                telling(1, facts(120.0, 120.0, 6.0, 8.0), TellingAiBands(mapOf("story_hook" to 2, "story_point" to 2), AssessmentConfidence.MEDIUM)),
                telling(2, facts(100.0, 130.0, 3.0, 7.0)),
                telling(3, facts(117.0, 150.0, 1.0, 7.8), TellingAiBands(mapOf("story_hook" to 4, "story_point" to 3), AssessmentConfidence.MEDIUM))
            )
        )!!
        assertTrue(comparison.canShowChange)
        val byKind = comparison.changes.associateBy { it.kind }
        assertEquals(ChangeDirection.SAME, byKind.getValue(ChangeKind.DURATION).direction) // 3 s apart
        assertEquals(ChangeDirection.HIGHER, byKind.getValue(ChangeKind.PACE).direction)
        assertEquals(ChangeDirection.LOWER, byKind.getValue(ChangeKind.FILLERS).direction)
        assertEquals(ChangeDirection.SAME, byKind.getValue(ChangeKind.PAUSES).direction)
        val ai = byKind.getValue(ChangeKind.AI_STORY_MEAN)
        assertEquals(2.0, ai.first, 1e-9)
        assertEquals(3.5, ai.latest, 1e-9)
        assertEquals(ChangeDirection.HIGHER, ai.direction)
    }

    @Test
    fun missingMeasurementsOrAiBandsLeaveTheirChangesOut() {
        val comparison = StoryTellings.compare(
            listOf(telling(1, null), telling(2, facts(60.0, 140.0, 2.0, 5.0)), telling(3, facts(50.0, 140.0, 2.0, 5.0)))
        )!!
        assertTrue(comparison.canShowChange)
        assertTrue(comparison.changes.isEmpty())
    }

    @Test
    fun aiBandsKeepOnlyStoryKeysInRubricOrder() {
        val bands = TellingAiBands.from(assessment(mapOf("grammar" to 1, "story_point" to 4, "story_hook" to 2)))!!
        assertEquals(listOf("story_hook", "story_point"), bands.bands.keys.toList())
        assertEquals(3.0, bands.mean, 1e-9)
        assertNull(TellingAiBands.from(assessment(mapOf("clarity" to 3))))
    }

    @Test
    fun theUseCaseReadsEachTellingsReportAndAssessment() = runTest {
        val reports = mapOf("r1" to speech(90.0, 140.0, 2.0, 5.0))
        val assessments = mapOf("r1" to listOf(assessment(mapOf("story_turn" to 3))))
        val recordings = object : RecordingRepository {
            override suspend fun saveRecording(recording: RecordingItem, words: List<AsrWord>, report: SpeechReport, asrModelId: String, sessionId: String?) = error("unused")
            override suspend fun getRecording(id: String): RecordingItem? = null
            override fun observeAllRecordings(): Flow<List<RecordingItem>> = flowOf(emptyList())
            override suspend fun getAllRecordings() = emptyList<RecordingItem>()
            override suspend fun getTranscriptWords(recordingId: String) = emptyList<AsrWord>()
            override suspend fun getSpeechReport(recordingId: String): SpeechReport? = reports[recordingId]
            override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> = flowOf(null)
            override suspend fun deleteRecording(id: String) = Unit
            override suspend fun deleteAllRecordings() = Unit
            override suspend fun enforceRetentionPolicy(currentTimeMs: Long) = 0
        }
        val evaluations = object : EvaluationRepository {
            override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> = DomainResult.Success(Unit)
            override suspend fun getAssessment(id: String): AssessmentRecord? = null
            override suspend fun getAssessmentsForRecording(recordingId: String) = assessments[recordingId].orEmpty()
            override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
            override fun observeAssessedRecordingIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
            override suspend fun getAssessmentsForTurn(turnId: String) = emptyList<AssessmentRecord>()
            override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
            override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
        }
        val attempts = listOf(
            ExerciseAttempt("a2", "story_turn", PracticeSessions.sessionIdFor("r2"), 20, storyId = "s"),
            ExerciseAttempt("a1", "story_tell_moment", PracticeSessions.sessionIdFor("r1"), 10, storyId = "s")
        )

        val tellings = LoadStoryTellingsUseCase(recordings, evaluations).load("s", attempts)

        assertEquals(listOf("r1", "r2"), tellings.map { it.recordingId })
        assertEquals(90.0, tellings[0].facts!!.durationSec, 1e-9)
        assertEquals(mapOf("story_turn" to 3), tellings[0].ai!!.bands)
        assertNull(tellings[1].facts)
        assertNull(tellings[1].ai)
    }
}
