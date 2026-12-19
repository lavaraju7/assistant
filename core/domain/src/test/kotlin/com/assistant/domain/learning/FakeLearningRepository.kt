package com.assistant.domain.learning

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [LearningRepository] for JVM tests; mirrors the skill foreign key. */
class FakeLearningRepository : LearningRepository {
    val skills = MutableStateFlow<Map<String, Skill>>(emptyMap())
    val observations = mutableListOf<SkillObservation>()
    val cards = MutableStateFlow<Map<String, ReviewCard>>(emptyMap())
    val memoryItems = MutableStateFlow<Map<String, MemoryItem>>(emptyMap())
    val evidence = mutableListOf<MemoryEvidence>()

    override fun getSkillsFlow(): Flow<List<Skill>> = skills.map { it.values.toList() }
    override fun getSkill(id: String): Flow<Skill?> = skills.map { it[id] }
    override suspend fun saveSkill(skill: Skill) { skills.value = skills.value + (skill.id to skill) }
    override suspend fun recordObservations(observations: List<SkillObservation>) {
        observations.forEach { require(it.skillId in skills.value) { "skill row must exist first (FK)" } }
        this.observations += observations
    }
    override suspend fun getObservationsForSkill(skillId: String) = observations.filter { it.skillId == skillId }
    override suspend fun getAllObservations() = observations.toList()
    override fun getMemoryItemsFlow(): Flow<List<MemoryItem>> = memoryItems.map { it.values.toList() }
    override suspend fun getConfirmedMemoryItems() =
        memoryItems.value.values.filter { it.status == MemoryItemStatus.CONFIRMED }
    override suspend fun saveMemoryItem(item: MemoryItem): String {
        memoryItems.value = memoryItems.value + (item.id to item); return item.id
    }
    override suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus) {
        memoryItems.value[id]?.let { memoryItems.value = memoryItems.value + (id to it.copy(status = status)) }
    }
    override suspend fun deleteMemoryItem(id: String) { memoryItems.value = memoryItems.value - id }
    override suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>) { this.evidence += evidence }
    override suspend fun getEvidenceForMemoryItem(memoryItemId: String) = evidence.filter { it.memoryItemId == memoryItemId }
    override fun getReviewCardsFlow(): Flow<List<ReviewCard>> = cards.map { it.values.toList() }
    override suspend fun getDueReviewCards(nowMs: Long) = cards.value.values.filter { it.nextReviewDue <= nowMs }
    override suspend fun saveReviewCard(card: ReviewCard) { cards.value = cards.value + (card.id to card) }
    override suspend fun deleteReviewCard(id: String) { cards.value = cards.value - id }
    override fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>> = MutableStateFlow(emptyList())
    override suspend fun recordExerciseAttempt(attempt: ExerciseAttempt) = Unit
    override suspend fun getExerciseAttempts(): List<ExerciseAttempt> = emptyList()
    override suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality) = Unit
    override suspend fun dismissSkill(skillId: String, nowMs: Long) { skills.value = skills.value.mapValues { (id, s) -> if (id == skillId) s.copy(isDismissed = true) else s } }
    override suspend fun restoreSkill(skillId: String) { skills.value = skills.value.mapValues { (id, s) -> if (id == skillId) s.copy(isDismissed = false) else s } }
    override suspend fun clearAll() = Unit
}
