package com.assistant.domain.evaluation

import com.assistant.domain.common.DomainResult
import kotlinx.coroutines.flow.Flow

/**
 * Repository interface for persisting and querying validated evaluation assessments
 * conforming to E15 and ARCHITECTURE.md section 13.
 */
interface EvaluationRepository {

    suspend fun saveAssessment(
        record: AssessmentRecord,
        recordingId: String? = null,
        sessionId: String? = null
    ): DomainResult<Unit>

    suspend fun getAssessment(id: String): AssessmentRecord?

    suspend fun getAssessmentsForRecording(recordingId: String): List<AssessmentRecord>

    fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>>

    /**
     * Ids of the recordings that have AI feedback. A recording missing here has none yet, for
     * example because its evaluation failed, and can be evaluated again (PLAN.md U2c).
     */
    fun observeAssessedRecordingIds(): Flow<Set<String>>

    suspend fun getAssessmentsForTurn(turnId: String): List<AssessmentRecord>

    fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>>

    suspend fun deleteAssessment(id: String): DomainResult<Unit>
}
