package com.assistant.testing

import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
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

/** A speech report with the given filler rate and pace; everything else is unremarkable. */
fun speechReport(fillers: Double, wpm: Double = 140.0) = SpeechReport(
    pace = Measured(PaceMetrics(60.0, 55.0, 120, wpm, wpm + 10, emptyList(), 0.1, wpm - 10, wpm + 10, 5.0), MetricConfidence.HIGH),
    pauses = Measured(PauseMetrics(5, 400.0, 900, 5.0, 0.1, 3, 2, 0, emptyList()), MetricConfidence.HIGH),
    fluency = Measured(FluencyMetrics(2, 0, 0, 0, 2.0, fillers, emptyList()), MetricConfidence.HIGH),
    acoustics = Measured(AcousticMetrics(null, LoudnessMetrics(-20.0, 3.0, -35.0, -12.0), 200.0, 0.3, emptyList()), MetricConfidence.HIGH),
    observations = emptyList(), positives = emptyList(), improvementAreas = emptyList()
)

/** No assessments stored: baselines then have measured weaknesses only. */
object NoEvaluations : EvaluationRepository {
    override suspend fun saveAssessment(record: AssessmentRecord, recordingId: String?, sessionId: String?): DomainResult<Unit> = DomainResult.Success(Unit)
    override suspend fun getAssessment(id: String): AssessmentRecord? = null
    override suspend fun getAssessmentsForRecording(recordingId: String) = emptyList<AssessmentRecord>()
    override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
    override fun observeAssessedRecordingIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
    override suspend fun getAssessmentsForTurn(turnId: String) = emptyList<AssessmentRecord>()
    override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> = flowOf(emptyList())
    override suspend fun deleteAssessment(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
}

/** Stores a finished baseline at about 1 000 ms whose fillers are [fillers] per 100 words. */
suspend fun storeFinishedBaseline(recordings: FakeRecordingRepository, learning: LearningRepository, fillers: Double = 8.0) {
    BaselineTasks.ALL.forEachIndexed { i, task ->
        recordings.saveRecording(
            RecordingItem(id = "base$i", filePath = "", durationMs = 60_000L, createdAt = 1_000L + i),
            listOf(AsrWord("hello", 0, 100)), speechReport(fillers), "asr", PracticeSessions.sessionIdFor("base$i")
        )
        learning.recordExerciseAttempt(ExerciseAttempt("ba$i", task.id, PracticeSessions.sessionIdFor("base$i"), 1_000L + i))
    }
}
