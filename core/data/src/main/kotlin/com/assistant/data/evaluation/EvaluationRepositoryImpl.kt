package com.assistant.data.evaluation

import kotlinx.coroutines.CancellationException
import com.assistant.data.db.dao.AssessmentDao
import com.assistant.data.db.entity.AssessmentEntity
import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.EvaluationRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : EvaluationRepository {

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
        assessmentDao.getAssessmentById(id)?.toDomain()
    }

    override suspend fun getAssessmentsForRecording(recordingId: String): List<AssessmentRecord> = withContext(ioDispatcher) {
        assessmentDao.getAssessmentsByRecordingId(recordingId).map { it.toDomain() }
    }

    override fun observeAssessmentsForRecording(recordingId: String): Flow<List<AssessmentRecord>> {
        return assessmentDao.observeAssessmentsByRecordingId(recordingId).map { list ->
            list.map { it.toDomain() }
        }
    }

    override suspend fun getAssessmentsForTurn(turnId: String): List<AssessmentRecord> = withContext(ioDispatcher) {
        assessmentDao.getAssessmentsByTurnId(turnId).map { it.toDomain() }
    }

    override fun observeAssessmentsForTurn(turnId: String): Flow<List<AssessmentRecord>> {
        return assessmentDao.observeAssessmentsByTurnId(turnId).map { list ->
            list.map { it.toDomain() }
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

    private fun AssessmentEntity.toDomain(): AssessmentRecord {
        val parsedEvidence = try {
            json.decodeFromString<List<String>>(evidenceJson)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val parsedReport = json.decodeFromString<EvaluationReport>(reportJson)

        val parsedKind = try {
            AssessmentKind.valueOf(kind.uppercase())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AssessmentKind.COMMUNICATION
        }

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
            kind = parsedKind,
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
            createdAtMs = createdAt
        )
    }
}
