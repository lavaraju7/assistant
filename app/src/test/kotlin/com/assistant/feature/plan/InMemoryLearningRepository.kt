package com.assistant.feature.plan

import com.assistant.domain.learning.EvidenceQuality
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillObservation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Minimal learning repository for P2.4 ViewModel tests: fixed skills, live exercise attempts. */
class InMemoryLearningRepository(private val skills: List<Skill> = emptyList()) : LearningRepository {
    val attempts = MutableStateFlow<List<ExerciseAttempt>>(emptyList())
    override fun getSkillsFlow(): Flow<List<Skill>> = MutableStateFlow(skills)
    override fun getSkill(id: String): Flow<Skill?> = MutableStateFlow(null)
    override suspend fun saveSkill(skill: Skill) {}
    override suspend fun recordObservations(observations: List<SkillObservation>) {}
    override suspend fun getObservationsForSkill(skillId: String) = emptyList<SkillObservation>()
    override suspend fun getAllObservations() = emptyList<SkillObservation>()
    override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> = MutableStateFlow(emptyList())
    override suspend fun getConfirmedMemoryItems() = emptyList<MemoryItem>()
    override suspend fun saveMemoryItem(item: MemoryItem) = item.id
    override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) {}
    override suspend fun deleteMemoryItem(id: String) {}
    override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) {}
    override suspend fun getEvidenceForMemoryItem(memoryItemId: String) = emptyList<MemoryEvidence>()
    override fun getReviewCardsFlow(): Flow<List<ReviewCard>> = MutableStateFlow(emptyList())
    override suspend fun getDueReviewCards(nowMs: Long) = emptyList<ReviewCard>()
    override suspend fun saveReviewCard(card: ReviewCard) {}
    override suspend fun deleteReviewCard(id: String) {}
    override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> = attempts
    override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) { attempts.value = attempts.value + attempt }
    override suspend fun getExerciseAttempts() = attempts.value
    override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) {}
    override suspend fun dismissSkill(skillId: String, nowMs: Long) = Unit
    override suspend fun restoreSkill(skillId: String) = Unit
    override suspend fun clearAll() {}
}
