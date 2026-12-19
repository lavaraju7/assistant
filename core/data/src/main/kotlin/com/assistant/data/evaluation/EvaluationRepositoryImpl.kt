package com.assistant.data.evaluation

import com.assistant.domain.common.AppDispatchers
import kotlinx.coroutines.CancellationException
import com.assistant.data.db.dao.AssessmentDao
import com.assistant.data.db.entity.AssessmentEntity
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AnswerMode
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.EvaluationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EvaluationRepositoryImpl @Inject constructor(
    private val assessmentDao: AssessmentDao,
    dispatchers: AppDispatchers
) : EvaluationRepository {

    private val ioDispatcher = dispatchers.io

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun saveAssessment(
        record: AssessmentRecord,
        recordingId: String?,
        sessionId: String?
    ): DomainResult<Unit> = withContext(ioDispatcher) {
        try {
            val entity = AssessmentEntity(
                id = record.id,
                turnId = record.turnId.ifBlank { null },
                recordingId = recordingId,
                sessionId = sessionId,
                kind = record.kind.name.lowercase(),
                rubricId = record.rubricId,
                rubricVersion = record.rubricVersion,
                packId = record.packId,
                packVersion = record.packVersion,
                promptVersion = record.promptVersion,
                modelId = record.modelId,
                samplingParameters = record.samplingParameters,
                evidenceJson = json.encodeToString(record.evidence),
                confidence = record.confidence.name,
                reportJson = json.encodeToString(record.report),
                createdAt = record.createdAtMs
            )
            assessmentDao.insertAssessment(entity)
            DomainResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DomainResult.Failure("Failed to persist assessment: ${e.message}", e)
        }
    }

    override suspend fun getAssessment(id: String): AssessmentRecord? = withContext(ioDispatcher) {
        assessmentDao.getAssessmentById(id)?.toDomainOrNull()
    }

    override suspend fun getAssessmentsForRecording(recordingId: String): List<AssessmentRecord> = withContext(ioDispatcher) {
        assessmentDao.getAssessmentsByRecordingId(recordingId).mapNotNull { it.toDomainOrNull() }
    }

    override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> {
        return assessmentDao.observeAssessmentsByRecordingId(recordingId).map { list ->
            list.mapNotNull { it.toDomainOrNull() }
        }
    }

    override fun observeAssessedRecordingIds(): Flow<Set<String>> =
        assessmentDao.observeAssessedRecordingIds().map { it.toSet() }

    override suspend fun getAssessmentsForTurn(turnId: String): List<AssessmentRecord> = withContext(ioDispatcher) {
        assessmentDao.getAssessmentsByTurnId(turnId).mapNotNull { it.toDomainOrNull() }
    }

    override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> {
        return assessmentDao.observeAssessmentsByTurnId(turnId).map { list ->
            list.mapNotNull { it.toDomainOrNull() }
        }
    }

    override suspend fun deleteAssessment(id: String): DomainResult<Unit> = withContext(ioDispatcher) {
        try {
            assessmentDao.deleteAssessmentById(id)
            DomainResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DomainResult.Failure("Failed to delete assessment: ${e.message}", e)
        }
    }

    /** Null for rows of a kind this version no longer has: old interview content assessments (SPEC.md CC3). */
    private fun AssessmentEntity.toDomainOrNull(): AssessmentRecord? =
        if (kind.equals(AssessmentKind.COMMUNICATION.name, ignoreCase = true)) toDomain() else null

    private fun AssessmentEntity.toDomain(): AssessmentRecord {
        val parsedEvidence = try {
            json.decodeFromString<List<String>>(evidenceJson)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val parsedReport = json.decodeFromString<EvaluationReport>(reportJson)

        val parsedConfidence = try {
            AssessmentConfidence.valueOf(confidence.uppercase())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AssessmentConfidence.MEDIUM
        }

        return AssessmentRecord(
            id = id,
            turnId = turnId ?: "",
            kind = AssessmentKind.COMMUNICATION,
            rubricId = rubricId,
            rubricVersion = rubricVersion,
            packId = packId,
            packVersion = packVersion,
            promptVersion = promptVersion,
            modelId = modelId,
            samplingParameters = samplingParameters,
            evidence = parsedEvidence,
            confidence = parsedConfidence,
            report = parsedReport,
            createdAtMs = createdAt,
            // Only a recording carries a voice; a chat turn's assessment is of text (PLAN.md U2a).
            answerMode = if (recordingId.isNullOrBlank()) AnswerMode.TEXT else AnswerMode.SPOKEN
        )
    }
}
