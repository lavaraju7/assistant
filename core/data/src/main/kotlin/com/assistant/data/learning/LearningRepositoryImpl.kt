package com.assistant.data.learning

import com.assistant.domain.common.AppDispatchers
import com.assistant.data.db.dao.ExerciseAttemptDao
import com.assistant.data.db.dao.MemoryDao
import com.assistant.data.db.dao.ReviewCardDao
import com.assistant.data.db.dao.SkillDao
import com.assistant.data.db.entity.DismissedSkillEntity
import com.assistant.data.db.entity.ExerciseAttemptEntity
import com.assistant.data.db.entity.MemoryEvidenceEntity
import com.assistant.data.db.entity.MemoryItemEntity
import com.assistant.data.db.entity.ReviewCardEntity
import com.assistant.data.db.entity.SkillEntity
import com.assistant.data.db.entity.SkillObservationEntity
import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.MemoryItemType
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LearningRepositoryImpl @Inject constructor(
    private val skillDao: SkillDao,
    private val memoryDao: MemoryDao,
    private val reviewCardDao: ReviewCardDao,
    private val exerciseAttemptDao: ExerciseAttemptDao,
    dispatchers: AppDispatchers
) : LearningRepository {

    private val ioDispatcher = dispatchers.io

    // --- Skills & Observations ---

    override fun getSkillsFlow(): Flow<List<Skill>> {
        return combine(skillDao.getSkillsFlow(), skillDao.getDismissedSkillIdsFlow()) { entities, dismissed ->
            val dismissedIds = dismissed.toSet()
            entities.map { it.toDomain(isDismissed = it.id in dismissedIds) }
        }.flowOn(ioDispatcher)
    }

    override fun getSkill(id: String): Flow<Skill?> {
        return combine(skillDao.getSkillFlow(id), skillDao.getDismissedSkillIdsFlow()) { entity, dismissed ->
            entity?.toDomain(isDismissed = id in dismissed)
        }.flowOn(ioDispatcher)
    }

    override suspend fun saveSkill(skill: Skill) = withContext(ioDispatcher) {
        skillDao.upsertSkill(skill.toEntity())
    }

    override suspend fun dismissSkill(skillId: String, nowMs: Long) = withContext(ioDispatcher) {
        skillDao.dismiss(DismissedSkillEntity(skillId, nowMs))
    }

    override suspend fun restoreSkill(skillId: String) = withContext(ioDispatcher) {
        skillDao.restore(skillId)
    }

    override suspend fun deleteSkill(skillId: String) = withContext(ioDispatcher) {
        // Observations and review cards go with the row (foreign keys cascade); the dismissal has none.
        skillDao.deleteSkill(skillId)
        skillDao.restore(skillId)
    }

    override suspend fun recordObservations(observations: List<SkillObservation>) = withContext(ioDispatcher) {
        skillDao.insertObservations(observations.map { it.toEntity() })
    }

    override suspend fun getObservationsForSkill(skillId: String): List<SkillObservation> = withContext(ioDispatcher) {
        skillDao.getObservationsForSkill(skillId).map { it.toDomain() }
    }

    override suspend fun getAllObservations(): List<SkillObservation> = withContext(ioDispatcher) {
        skillDao.getAllObservations().map { it.toDomain() }
    }

    // --- Personal Memory Items & Evidence ---

    override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> {
        return memoryDao.getMemoryItemsFlow().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(ioDispatcher)
    }

    override suspend fun getConfirmedMemoryItems(): List<MemoryItem> = withContext(ioDispatcher) {
        memoryDao.getConfirmedMemoryItems().map { it.toDomain() }
    }

    override suspend fun saveMemoryItem(item: MemoryItem): String = withContext(ioDispatcher) {
        memoryDao.upsertMemoryItem(item.toEntity())
        item.id
    }

    override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) = withContext(ioDispatcher) {
        memoryDao.updateStatus(id, status.name, System.currentTimeMillis())
    }

    override suspend fun deleteMemoryItem(id: String) = withContext(ioDispatcher) {
        memoryDao.deleteMemoryItem(id)
    }

    override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) = withContext(ioDispatcher) {
        memoryDao.insertEvidence(evidence.map { it.toEntity() })
    }

    override suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidence> = withContext(ioDispatcher) {
        memoryDao.getEvidenceForMemoryItem(memoryItemId).map { it.toDomain() }
    }

    // --- Leitner Review Cards ---

    override fun getReviewCardsFlow(): Flow<List<ReviewCard>> {
        return reviewCardDao.getReviewCardsFlow().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(ioDispatcher)
    }

    override suspend fun getDueReviewCards(nowMs: Long): List<ReviewCard> = withContext(ioDispatcher) {
        reviewCardDao.getDueReviewCards(nowMs).map { it.toDomain() }
    }

    override suspend fun saveReviewCard(card: ReviewCard) = withContext(ioDispatcher) {
        reviewCardDao.upsertReviewCard(card.toEntity())
    }

    override suspend fun deleteReviewCard(id: String) = withContext(ioDispatcher) {
        reviewCardDao.deleteReviewCard(id)
    }

    // --- Exercise Attempts ---

    override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> {
        return exerciseAttemptDao.getAttemptsFlow().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(ioDispatcher)
    }

    override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) = withContext(ioDispatcher) {
        exerciseAttemptDao.insertAttempt(attempt.toEntity())
    }

    override suspend fun getExerciseAttempts(): List<ExerciseAttempt> = withContext(ioDispatcher) {
        exerciseAttemptDao.getAllAttempts().map { it.toDomain() }
    }

    // --- Assessment Feedback (Task 7) ---

    override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) = withContext(ioDispatcher) {
        memoryDao.updateEvidenceQualityByAssessment(assessmentId, quality.name)
    }

    // --- Clear All ---

    override suspend fun clearAll() = withContext(ioDispatcher) {
        skillDao.clearAllSkills()
        skillDao.clearAllObservations()
        skillDao.clearAllDismissed()
        memoryDao.clearAllMemoryItems()
        memoryDao.clearAllEvidence()
        reviewCardDao.clearAllReviewCards()
        exerciseAttemptDao.clearAllAttempts()
    }

    // --- Mappers ---

    private fun SkillEntity.toDomain(isDismissed: Boolean = false): Skill {
        return Skill(
            id = id,
            category = runCatching { SkillCategory.valueOf(category) }.getOrDefault(SkillCategory.COMMUNICATION),
            name = name,
            level = level,
            isProvisional = isProvisional,
            observationCount = observationCount,
            sessionCount = sessionCount,
            spread = spread,
            trend = runCatching { SkillTrend.valueOf(trend) }.getOrDefault(SkillTrend.INSUFFICIENT_DATA),
            lastAssessedAt = lastAssessedAt,
            isDismissed = isDismissed
        )
    }

    private fun Skill.toEntity(): SkillEntity {
        return SkillEntity(
            id = id,
            category = category.name,
            name = name,
            level = level,
            isProvisional = isProvisional,
            observationCount = observationCount,
            sessionCount = sessionCount,
            spread = spread,
            trend = trend.name,
            lastAssessedAt = lastAssessedAt
        )
    }

    private fun SkillObservationEntity.toDomain(): SkillObservation {
        return SkillObservation(
            id = id,
            skillId = skillId,
            sessionId = sessionId,
            turnId = turnId,
            recordingId = recordingId,
            score = score,
            timestamp = timestamp,
            evidence = evidence,
            isPositive = isPositive
        )
    }

    private fun SkillObservation.toEntity(): SkillObservationEntity {
        return SkillObservationEntity(
            id = id,
            skillId = skillId,
            sessionId = sessionId,
            turnId = turnId,
            recordingId = recordingId,
            score = score,
            timestamp = timestamp,
            evidence = evidence,
            isPositive = isPositive
        )
    }

    private fun MemoryItemEntity.toDomain(): MemoryItem {
        return MemoryItem(
            id = id,
            type = runCatching { MemoryItemType.valueOf(type) }.getOrDefault(MemoryItemType.PREFERENCE),
            status = runCatching { MemoryItemStatus.valueOf(status) }.getOrDefault(MemoryItemStatus.CONFIRMED),
            content = content,
            skillId = skillId,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun MemoryItem.toEntity(): MemoryItemEntity {
        return MemoryItemEntity(
            id = id,
            type = type.name,
            status = status.name,
            content = content,
            skillId = skillId,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun MemoryEvidenceEntity.toDomain(): MemoryEvidence {
        return MemoryEvidence(
            id = id,
            memoryItemId = memoryItemId,
            sessionId = sessionId,
            turnId = turnId,
            recordingId = recordingId,
            assessmentId = assessmentId,
            excerpt = excerpt,
            timestamp = timestamp,
            quality = runCatching { EvidenceQuality.valueOf(quality) }.getOrDefault(EvidenceQuality.UNRATED)
        )
    }

    private fun MemoryEvidence.toEntity(): MemoryEvidenceEntity {
        return MemoryEvidenceEntity(
            id = id,
            memoryItemId = memoryItemId,
            sessionId = sessionId,
            turnId = turnId,
            recordingId = recordingId,
            assessmentId = assessmentId,
            excerpt = excerpt,
            timestamp = timestamp,
            quality = quality.name
        )
    }

    private fun ReviewCardEntity.toDomain(): ReviewCard {
        return ReviewCard(
            id = id,
            skillId = skillId,
            topic = topic,
            box = box,
            nextReviewDue = nextReviewDue,
            lastReviewedAt = lastReviewedAt,
            consecutiveSuccesses = consecutiveSuccesses
        )
    }

    private fun ReviewCard.toEntity(): ReviewCardEntity {
        return ReviewCardEntity(
            id = id,
            skillId = skillId,
            topic = topic,
            box = box,
            nextReviewDue = nextReviewDue,
            lastReviewedAt = lastReviewedAt,
            consecutiveSuccesses = consecutiveSuccesses
        )
    }

    private fun ExerciseAttemptEntity.toDomain(): ExerciseAttempt {
        return ExerciseAttempt(
            id = id,
            exerciseId = exerciseId,
            sessionId = sessionId,
            completedAt = completedAt,
            score = score,
            notes = notes,
            storyId = storyId
        )
    }

    private fun ExerciseAttempt.toEntity(): ExerciseAttemptEntity {
        return ExerciseAttemptEntity(
            id = id,
            exerciseId = exerciseId,
            sessionId = sessionId,
            completedAt = completedAt,
            score = score,
            notes = notes,
            storyId = storyId
        )
    }
}
